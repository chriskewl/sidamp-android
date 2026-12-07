package org.sidamp.player.format

/**
 * Reads a song's title and artist from its .MUS title card (docs/LIBRARY-AND-SID.md, section 6), for songs
 * without .SAX tags. Works on the card's screen codes, so PETSCII graphics (big letters, frames) split the
 * text instead of turning into stray letters.
 *
 * - Text runs are cut at graphics characters and at gaps of two or more spaces; decoration (`*`, `-`, `=`,
 *   `.`) is trimmed from both ends.
 * - Runs with no letters, dates (`OCTOBER 1989`, `4/91`, `(C) ...`) and phone numbers are skipped.
 * - `BY X`, `RECORDED BY X`, `MUSIC BY X` name the artist; `SID BY X`, `6 VOICE BY X`, `STEREO SID BY:` and
 *   other credits name the arranger, never the artist.
 * - The title is the first run left, joined with the runs after it while they keep spelling the file name
 *   (a title broken over two lines, like THE WAY HE / MAKES ME FEEL).
 * - When the first run doesn't match the file name and the file name is written as words
 *   (`Wedding_Rain.mus`), the file name is the title and the card's first run is the artist.
 * - Without a BY line, the artist is the first run left after the title.
 */
object SongTitleReader {

    data class Result(val title: String?, val artist: String?, val arranger: String?)

    private val MONTHS = listOf(
        "JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE", "JULY", "AUGUST", "SEPTEMBER", "OCTOBER",
        "NOVEMBER", "DECEMBER", "JAN", "FEB", "MAR", "APR", "JUN", "JUL", "AUG", "SEP", "SEPT", "OCT", "NOV", "DEC"
    )
    private val ARTIST_BY = Regex("^(?:BY|RECORDED BY|MUSIC BY|PERFORMED BY|AS PERFORMED BY|ORIGINALLY BY|SUNG BY)[:\\s]+(.+)$")
    private val CREDIT_BY = Regex("^(.*\\S)\\s+BY\\s*:?\\s*(.*)$")
    private val CREDIT_WORDS = Regex("\\b(?:SID|SIDS|VOICE|ARR|ARRANGED|SIDRANGED|STEREO|PROGRAMMED|ENTERED|TRANSCRIBED|LYRICS|FILE|CONVERTED|TYPED|COMPILED|SYNCED|DONE|MUS)\\b")
    private val DECORATION = " *-=.~_#+"

    fun read(c64Lines: List<String>, fileStem: String): Result {
        val runs = c64Lines.flatMap { textRuns(it) }.filter { it.any(Char::isLetter) && !isDate(it) }
        val fileLetters = letters(fileStem)
        val used = BooleanArray(runs.size)
        var artist: String? = null
        var arranger: String? = null

        // Credits first, so they are never taken for the title or the artist.
        var i = 0
        while (i < runs.size) {
            val run = runs[i]
            ARTIST_BY.find(run)?.let { m ->
                if (artist == null) artist = cleanName(m.groupValues[1])
                used[i] = true
            } ?: CREDIT_BY.find(run)?.takeIf { CREDIT_WORDS.containsMatchIn(it.groupValues[1]) }?.let { m ->
                used[i] = true
                val name = cleanName(m.groupValues[2])
                if (name.isNotEmpty()) {
                    if (arranger == null) arranger = name
                } else if (i + 1 < runs.size && !used[i + 1]) {
                    // "STEREO SID BY:" with the name on its own after it.
                    if (arranger == null) arranger = runs[i + 1]
                    used[i + 1] = true
                    i++
                }
            }
            i++
        }

        var title: String? = null
        val first = runs.indices.firstOrNull { !used[it] }
        if (first != null) {
            val firstLetters = letters(runs[first])
            val matchesFile = fileLetters.isNotEmpty() &&
                (fileLetters.startsWith(firstLetters) || firstLetters.startsWith(fileLetters))
            if (!matchesFile && looksLikeWords(fileStem)) {
                title = prettyFileName(fileStem)
            } else {
                var text = runs[first]
                used[first] = true
                var next = first + 1
                // Keep joining while the joined letters still spell (the start of) the file name.
                while (matchesFile && next < runs.size && !used[next] && letters(text).length < fileLetters.length) {
                    val joined = letters(text) + letters(runs[next])
                    if (!(fileLetters.startsWith(joined) || joined.startsWith(fileLetters))) break
                    text = "$text ${runs[next]}"
                    used[next] = true
                    next++
                }
                title = text
            }
        }
        if (artist == null) {
            artist = runs.indices.firstOrNull { !used[it] }?.let { runs[it] }
        }
        return Result(title, artist?.ifBlank { null }, arranger)
    }

    /** The file name as a title: underscores become spaces; names written in capitals stay as they are. */
    fun prettyFileName(stem: String): String =
        stem.replace('_', ' ').replace(Regex("\\s+"), " ").trim()

    private fun looksLikeWords(stem: String) = stem.contains('_') || stem.contains(' ') || stem.any(Char::isLowerCase)

    private fun letters(s: String) = s.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    private fun cleanName(s: String) = s.trim().trim { it in DECORATION || it == ':' }.trim()

    private fun isDate(run: String): Boolean {
        val s = run.uppercase()
        if (s.startsWith("(C)") || s.startsWith("COPYRIGHT")) return true
        if (Regex("^\\(?\\d{3}\\)?[- ]?\\d{3}-\\d{4}$").matches(s)) return true // phone number
        val words = s.split(Regex("[\\s,./-]+")).filter { it.isNotEmpty() }
        return words.isNotEmpty() && words.all { w -> w in MONTHS || w.all(Char::isDigit) }
    }

    /** Splits one card line (U+E000 + screen code per cell) into trimmed text runs. */
    private fun textRuns(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        fun flush() {
            val t = cur.toString().trim { it in DECORATION }
            if (t.isNotEmpty()) out.add(t.replace(Regex("\\s+"), " "))
            cur.setLength(0)
        }
        var spaces = 0
        for (ch in line) {
            val c = textChar(ch)
            if (c == null) { flush(); spaces = 0; continue }
            if (c == ' ') {
                spaces++
                if (spaces >= 2) flush() else cur.append(' ')
                continue
            }
            spaces = 0
            cur.append(c)
        }
        flush()
        return out
    }

    /** A cell's text character, or null for graphics. Reverse video counts as text. */
    private fun textChar(ch: Char): Char? {
        val code = ch.code
        val sc = when {
            code in 0xE000..0xE0FF -> (code - 0xE000) and 0x7F
            code in 0xE100..0xE1FF -> (code - 0xE100) and 0x7F
            else -> return if (ch == ' ') ' ' else ch.takeIf { it.code in 0x20..0x7E }
        }
        return when (sc) {
            0 -> '@'
            in 1..26 -> 'A' + (sc - 1)
            0x1B -> '['
            0x1D -> ']'
            in 0x20..0x3F -> sc.toChar()
            else -> null // £, arrows and every graphics character
        }
    }
}
