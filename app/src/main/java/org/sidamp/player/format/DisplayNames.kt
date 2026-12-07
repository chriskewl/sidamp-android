package org.sidamp.player.format

/**
 * How song titles and artists are shown. C64 title cards are written in capitals; with the Title Case
 * setting (the default) a name in capitals is shown as "Runnin' Down a Dream". Display only: files, tags
 * and title cards are never changed, and a name that already has lowercase letters is shown as written.
 */
object DisplayNames {
    private val SMALL = setOf(
        "a", "an", "and", "as", "at", "but", "by", "for", "from", "in", "into", "nor", "of", "on", "or",
        "the", "to", "vs", "with"
    )
    private val ROMAN = Regex("^(?=[MDCLXVI])M*(C[MD]|D?C{0,3})(X[CL]|L?X{0,3})(I[XV]|V?I{0,3})$")
    /** Short names that are initials or acronyms more often than words. */
    private val KEEP = setOf("DC", "DJ", "MC", "TV", "UK", "USA", "US", "ZZ", "AC/DC", "SID", "SIDS", "C64", "CPR", "REM", "UFO", "OK")

    fun show(name: String, titleCase: Boolean): String =
        if (!titleCase || name.any { it.isLowerCase() } || name.none { it.isLetter() }) name else titleCase(name)

    fun titleCase(text: String): String {
        val words = text.split(' ')
        val lastWordIndex = words.indexOfLast { w -> w.any { it.isLetter() } }
        return words.mapIndexed { i, word ->
            val firstWord = words.subList(0, i).none { w -> w.any { it.isLetter() } }
            val afterColon = i > 0 && words[i - 1].endsWith(":")
            casedWord(word, firstWord || i == lastWordIndex || afterColon)
        }.joinToString(" ")
    }

    private fun casedWord(word: String, forceCapital: Boolean): String {
        if (word.isEmpty()) return word
        val core = word.trim { !it.isLetterOrDigit() }
        val upper = core.uppercase()
        // Leave alone: anything with digits (UB40, B-52'S), initials (B., J.R.), known acronyms, Roman numerals.
        if (core.any { it.isDigit() }) return word
        if (upper in KEEP) return word
        if (core.length in 2..4 && ROMAN.matches(upper)) return word
        if (Regex("^([A-Z]\\.)+[A-Z]?$").matches(core) || (core.length == 1 && word.endsWith("."))) return word
        val lower = word.lowercase()
        if (!forceCapital && lower.trim { !it.isLetter() } in SMALL) return lower
        // Capitalize after the start and after - or / (ROCK-N-ROLL -> Rock-N-Roll); apostrophes keep lowercase (DON'T -> Don't).
        val sb = StringBuilder(lower.length)
        var capNext = true
        for (ch in lower) {
            if (ch.isLetter()) {
                sb.append(if (capNext) ch.uppercaseChar() else ch)
                capNext = false
            } else {
                sb.append(ch)
                if (ch == '-' || ch == '/' || ch == '(' || ch == '"') capNext = true
            }
        }
        return sb.toString()
    }
}
