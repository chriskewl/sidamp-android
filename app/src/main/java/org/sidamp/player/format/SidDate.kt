package org.sidamp.player.format

/**
 * The .SAX `SD` tag (SID date): when the SID arrangement came out, as `YYYY-MM`, or `YYYY` when only the year
 * is known (spec, "Dates"). Read from a title card when the song has no typed SD: month names, abbreviations,
 * misspellings and numbers all count; a full date keeps only month and year; a two-digit year is 20xx if that year
 * has already come, otherwise 19xx ("10/10/11" is 2011-10, "(C) '58" is 1958); a date before 1982 (before the C64) read from a card
 * is flagged (probably the original song's year, see [isSuspect]);
 * Halloween = 10, Christmas = 12. No month is made up.
 */
object SidDate {
    private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
    private val SHOWN = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    private val YEAR4 = Regex("(?<![0-9])(19[5-9][0-9]|20[0-9][0-9])(?![0-9])")
    private val YEAR_APOS = Regex("'([0-9]{2})(?![0-9])")
    // 3/15/87, 03-15-1987, 3.15.87 (month first, as the US magazines wrote it): month and year only.
    private val NUM_MDY = Regex("(?<![0-9])([0-9]{1,2})[/.-]([0-9]{1,2})[/.-]([0-9]{2}|[0-9]{4})(?![0-9])")
    // 3/87, 03-1987.
    private val NUM_MY = Regex("(?<![0-9])([0-9]{1,2})[/.-]([0-9]{2}|[0-9]{4})(?![0-9])")

    private val ISO = Regex("^([0-9]{4})(?:-([0-9]{2}))?$")
    private val YEAR_FIRST = Regex("^([0-9]{4})[/.\\- ]([0-9]{1,2})(?:[/.\\- ][0-9]{1,2})?$")

    /**
     * A typed SD tag (or index.csv cell) as the spec writes it, YYYY-MM or YYYY. Fixes the formats people type:
     * 01/1989, 1/89, 1989/01, 1989-1, JAN 1989, January '89, 3/15/87... Null when it holds no year.
     */
    fun normalize(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        ISO.find(s)?.let { m ->
            val mo = m.groupValues[2]
            if (mo.isEmpty()) return m.groupValues[1]
            if (mo.toInt() in 1..12) return s
        }
        YEAR_FIRST.find(s)?.let { m ->
            val yr = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            if (yr in 1950..2099) return if (mo in 1..12) "%04d-%02d".format(yr, mo) else "%04d".format(yr)
        }
        return fromCard(listOf(s))
    }

    /**
     * The SID date of a title card (plain text lines), or null when no line holds a year. A date from 1982 on wins
     * over an earlier one on the same card (that one is probably the original song's year), as cgsc-indexer reads it.
     */
    fun fromCard(lines: List<String>): String? {
        val found = lines.mapNotNull { lineDate(it) }
        return found.firstOrNull { !isSuspect(it) } ?: found.firstOrNull()
    }

    private fun lineDate(raw: String): String? {
        run {
            val line = raw.uppercase()
            if (Regex("\\(?[0-9]{3}\\)?[- ]?[0-9]{3}-[0-9]{4}").containsMatchIn(line)) return null // phone number
            NUM_MDY.find(line)?.let { m ->
                val mo = m.groupValues[1].toInt()
                val yr = year(m.groupValues[3])
                if (mo in 1..12 && yr != null) return "%04d-%02d".format(yr, mo)
            }
            NUM_MY.find(line)?.let { m ->
                val mo = m.groupValues[1].toInt()
                val yr = year(m.groupValues[2])
                if (mo in 1..12 && yr != null) return "%04d-%02d".format(yr, mo)
            }
            val month = monthIn(line)
            val yr = YEAR4.find(line)?.groupValues?.get(1)?.toInt()
                ?: YEAR_APOS.find(line)?.groupValues?.get(1)?.let { twoDigit(it.toInt()) }
                ?: if (month != null) Regex("(?<![0-9])([0-9]{2})(?![0-9])").find(line.substringAfter(monthWord(line) ?: ""))
                    ?.groupValues?.get(1)?.let { twoDigit(it.toInt()) } else null
            if (yr != null) return if (month != null) "%04d-%02d".format(yr, month) else "%04d".format(yr)
        }
        return null
    }

    /** Spec: 20xx if that year has already come, otherwise 19xx ("10/10/11" is 2011, "'58" is 1958). */
    private fun twoDigit(n: Int): Int {
        val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        return if (2000 + n <= thisYear) 2000 + n else 1900 + n
    }

    /**
     * A SID date before 1982 (the C64 came out in 1982), read from a title card: flagged by the spec as probably the original song's year
     * (Sidplayer arrangements come later), so players don't credit the arrangement with it.
     */
    fun isSuspect(sd: String): Boolean = sd.take(4).toIntOrNull()?.let { it < 1982 } ?: false

    private fun year(s: String): Int? = when (s.length) {
        2 -> twoDigit(s.toInt())
        4 -> s.toInt().takeIf { it in 1950..2099 }
        else -> null
    }

    private fun words(line: String) = line.split(Regex("[^A-Z]+")).filter { it.length >= 3 }

    private fun monthWord(line: String): String? = words(line).firstOrNull { monthOf(it) != null }

    private fun monthIn(line: String): Int? = words(line).firstNotNullOfOrNull { monthOf(it) }

    /** JANUARY, JAN, JANURARY, SEPT, FEBUARY... = the first three letters; plus HALLOWEEN and CHRISTMAS. */
    private fun monthOf(w: String): Int? {
        if (w == "HALLOWEEN") return 10
        if (w == "CHRISTMAS" || w == "XMAS") return 12
        if (w.length > 10) return null
        val i = MONTHS.indexOf(w.take(3))
        if (i < 0) return null
        // Only month-like words: the whole word must look like the month's name (MARCH, not MARCHING BAND? keep simple).
        val names = listOf("JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE", "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER")
        val name = names[i]
        return if (w.length <= 4 || closeTo(w, name)) i + 1 else null
    }

    /** True when [w] is [name] with at most two letters wrong, missing or extra (misspellings count). */
    private fun closeTo(w: String, name: String): Boolean {
        val d = Array(w.length + 1) { IntArray(name.length + 1) }
        for (i in 0..w.length) d[i][0] = i
        for (j in 0..name.length) d[0][j] = j
        for (i in 1..w.length) for (j in 1..name.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (w[i - 1] == name[j - 1]) 0 else 1)
        }
        return d[w.length][name.length] <= 2
    }

    /** "1987-03" -> "Mar 1987"; "1987" -> "1987"; anything else as it is. */
    fun display(sd: String): String {
        val m = Regex("^([0-9]{4})-([0-9]{2})").find(sd.trim()) ?: return sd.trim()
        val mo = m.groupValues[2].toInt()
        return if (mo in 1..12) "${SHOWN[mo - 1]} ${m.groupValues[1]}" else m.groupValues[1]
    }
}
