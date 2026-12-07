package org.sidamp.player.format

data class ColoredSpan(
    val c64Text: String,
    val modernText: String,
    val c64ColorIndex: Int,
    val reverseVideo: Boolean = false
)

data class WdsLyricLine(
    val index: Int,
    val spans: List<ColoredSpan>,
    val c64FullLine: String,
    val plainText: String,
    val hasOwnReverse: Boolean = false
)

data class ParsedWds(
    val title: String,
    val c64Title: String,
    val lines: List<WdsLyricLine>,
    val unsupportedPageFormat: Boolean = false
) {
    val hasDisplayableLyrics: Boolean
        get() = !unsupportedPageFormat && lines.any { it.plainText.isNotBlank() || it.spans.isNotEmpty() }
}

object PetsciiDecoder {
    // Matches coltab in SIDAmp build_saver.py:
    // .byte 144,5,28,159,156,30,31,158,129,149,150,151,152,153,154,155
    private val COLOR_CODES = mapOf(
        144 to 0,  // Black
        5 to 1,    // White
        28 to 2,   // Red
        159 to 3,  // Cyan
        156 to 4,  // Purple
        30 to 5,   // Green
        31 to 6,   // Blue
        158 to 7,  // Yellow
        129 to 8,  // Orange
        149 to 9,  // Brown
        150 to 10, // Light Red
        151 to 11, // Dark Grey
        152 to 12, // Medium Grey
        153 to 13, // Light Green
        154 to 14, // Light Blue
        155 to 15  // Light Grey
    )

    private const val PUA_UPPER_BASE = 0xE000
    private const val PUA_MIXED_BASE = 0xE100

    fun parseWds(raw: ByteArray?): ParsedWds? {
        if (raw == null || raw.isEmpty()) return null
        if ((raw[0].toInt() and 0xFF) == 0xFF) {
            return ParsedWds(title = "", c64Title = "", lines = emptyList(), unsupportedPageFormat = true)
        }

        val rawLines = mutableListOf<ByteArray>()
        var start = 0
        var i = 0
        while (i < raw.size) {
            val b = raw[i].toInt() and 0xFF
            if (b == 0) {
                if (i > start) rawLines.add(raw.copyOfRange(start, i))
                break
            }
            if (b == 13 || b == 10) {
                rawLines.add(raw.copyOfRange(start, i))
                if (b == 13 && i + 1 < raw.size && (raw[i + 1].toInt() and 0xFF) == 10) i++
                start = i + 1
            }
            i++
        }
        if (rawLines.isEmpty() && start < raw.size) {
            rawLines.add(raw.copyOfRange(start, raw.size))
        }
        if (rawLines.isEmpty()) return null

        val titleLine = decodeStyledLine(
            bytes = rawLines[0],
            index = 0,
            defaultColor = 1,
            stripOuterQuotes = true,
            upperCaseSet = false,
            centerTo40Cols = true
        )
        val body = rawLines.drop(1).mapIndexed { idx, lineBytes ->
            decodeStyledLine(
                bytes = lineBytes,
                index = idx + 1,
                defaultColor = 14,
                stripOuterQuotes = false,
                upperCaseSet = false,
                centerTo40Cols = true
            )
        }
        return ParsedWds(
            title = titleLine.plainText.trim(),
            c64Title = titleLine.c64FullLine,
            lines = body,
            unsupportedPageFormat = false
        )
    }

    /**
     * Matches SIDAmp ui.s `credit`: decodes up to 7 lines of .MUS/.STR PETSCII credits (default White = 1,
     * max 38 visible cells per row, centered on a 40-column grid).
     */
    fun decodeMusCredits(musBytes: ByteArray): List<WdsLyricLine> {
        if (musBytes.size < 8) return emptyList()
        val l1 = (musBytes[2].toInt() and 0xFF) or ((musBytes[3].toInt() and 0xFF) shl 8)
        val l2 = (musBytes[4].toInt() and 0xFF) or ((musBytes[5].toInt() and 0xFF) shl 8)
        val l3 = (musBytes[6].toInt() and 0xFF) or ((musBytes[7].toInt() and 0xFF) shl 8)
        val textOffset = 8 + l1 + l2 + l3
        if (textOffset >= musBytes.size) return emptyList()

        val creditBytes = musBytes.copyOfRange(textOffset, musBytes.size)
        val rawRows = mutableListOf<ByteArray>()
        var start = 0
        for (p in creditBytes.indices) {
            val b = creditBytes[p].toInt() and 0xFF
            if (b == 0) {
                if (p > start) rawRows.add(creditBytes.copyOfRange(start, p))
                break
            }
            if (b == 13) {
                rawRows.add(creditBytes.copyOfRange(start, p))
                start = p + 1
                if (rawRows.size >= 7) break
            }
        }
        // Trim trailing completely empty CR lines while keeping intentional spacer lines inside the card
        while (rawRows.isNotEmpty() && rawRows.last().isEmpty()) {
            rawRows.removeAt(rawRows.lastIndex)
        }
        return rawRows.mapIndexed { idx, rowBytes ->
            decodeStyledLine(
                bytes = rowBytes,
                index = idx,
                defaultColor = 1, // ui.s: lda #1 ($0286 = White at card start)
                stripOuterQuotes = false,
                upperCaseSet = true,
                // The card is Sidplayer's 32-column text window: rows are laid out with spaces and
                // must stay left-aligned to each other. Centering each row on its own shifts rows
                // whose trailing spaces were left off, breaking big PETSCII letters apart. The
                // window as a whole is centered when drawn (PetsciiCardRenderer).
                centerTo40Cols = false,
                maxCols = 40
            )
        }
    }

    fun decodeFilenamePetscii(raw: ByteArray): String = buildString {
        for (bByte in raw) {
            val b = bByte.toInt() and 0xFF
            if (b == 0xA0) break
            when {
                b == 0x5F -> append(' ')
                b in 0xC1..0xDA -> append((b and 0x7F).toChar())
                b in 32..126 -> append(b.toChar())
            }
        }
    }.trim()

    private fun decodeStyledLine(
        bytes: ByteArray,
        index: Int,
        defaultColor: Int,
        stripOuterQuotes: Boolean,
        upperCaseSet: Boolean,
        centerTo40Cols: Boolean,
        maxCols: Int = 38
    ): WdsLyricLine {
        var curColor = defaultColor
        var reverse = false
        var hasOwnReverse = false

        var lastNonSpace = -1
        for (k in bytes.indices.reversed()) {
            val v = bytes[k].toInt() and 0xFF
            if (v != 32 && !isControlCode(v)) {
                lastNonSpace = k
                break
            }
        }
        var firstVisible = -1
        for (k in bytes.indices) {
            val v = bytes[k].toInt() and 0xFF
            if (!isControlCode(v)) {
                firstVisible = k
                break
            }
        }

        // First pass: count visible characters (capped at 38 like ui.s & build_saver.py)
        var visibleCount = 0
        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            if (stripOuterQuotes && b == 34 && (i == firstVisible || i == lastNonSpace)) continue
            if (isControlCode(b)) continue
            if (visibleCount < maxCols) visibleCount++
        }

        val leftPad = if (centerTo40Cols) ((40 - visibleCount) / 2).coerceAtLeast(0) else 0
        val rightPad = if (centerTo40Cols) (40 - leftPad - visibleCount).coerceAtLeast(0) else 0

        val spans = mutableListOf<ColoredSpan>()
        val c64Buf = StringBuilder()
        val modBuf = StringBuilder()
        val c64Line = StringBuilder()
        val plain = StringBuilder()

        fun flush() {
            if (c64Buf.isNotEmpty() || modBuf.isNotEmpty()) {
                spans.add(ColoredSpan(c64Buf.toString(), modBuf.toString(), curColor, reverse))
                c64Buf.setLength(0)
                modBuf.setLength(0)
            }
        }

        if (leftPad > 0) {
            val padStr = " ".repeat(leftPad)
            spans.add(ColoredSpan(padStr, "", defaultColor, false))
            c64Line.append(padStr)
        }

        var emitted = 0
        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            if (stripOuterQuotes && b == 34 && (i == firstVisible || i == lastNonSpace)) continue
            val mappedColor = COLOR_CODES[b]
            if (mappedColor != null) {
                flush()
                curColor = mappedColor
                continue
            }
            if (b == 18) {
                flush()
                reverse = true
                hasOwnReverse = true
                continue
            }
            if (b == 146) {
                flush()
                reverse = false
                continue
            }
            if (isControlCode(b)) continue
            if (emitted >= maxCols) continue
            emitted++

            val sc = if (upperCaseSet) petsciiToUpperScreenCode(b) else petsciiToMixedScreenCode(b)
            val rvsSc = if (reverse) (sc or 0x80) else sc
            val puaChar = ((if (upperCaseSet) PUA_UPPER_BASE else PUA_MIXED_BASE) + rvsSc).toChar()
            val modChar = mapModernChar(b, upperCaseSet)

            c64Buf.append(puaChar)
            c64Line.append(puaChar)
            modBuf.append(modChar)
            plain.append(modChar)
        }
        flush()

        if (rightPad > 0) {
            val padStr = " ".repeat(rightPad)
            spans.add(ColoredSpan(padStr, "", defaultColor, false))
            c64Line.append(padStr)
        }

        return WdsLyricLine(
            index = index,
            spans = spans,
            c64FullLine = c64Line.toString(),
            plainText = plain.toString(),
            hasOwnReverse = hasOwnReverse
        )
    }

    private fun isControlCode(b: Int): Boolean = b in 0..31 || b in 128..159

    // Exact match to SIDAmp studio_2edit.s p2s (Upper/Graphics charset)
    private fun petsciiToUpperScreenCode(b: Int): Int = when {
        b < 0x40 -> b and 0x3F
        b < 0x60 -> b and 0x3F
        b < 0x80 -> b - 0x20
        b < 0xC0 -> b - 0x40
        b == 0xFF -> 0x5E
        else -> b and 0x7F
    }

    // Exact match to SIDAmp build_saver.py p2s (Words mixed-case charset)
    private fun petsciiToMixedScreenCode(b: Int): Int = when {
        b == 255 -> 94
        b < 64 -> b
        b < 96 -> if (b in 65..90) b else (b and 0x1F)
        b < 128 -> b - 32
        b < 192 -> b - 64
        b in 193..218 -> b and 0x3F
        else -> b and 0x7F
    }

    private fun mapModernChar(b: Int, upperCaseSet: Boolean): Char {
        if (!upperCaseSet) {
            return when (b) {
                in 65..90 -> b.toChar()
                in 97..122 -> (b - 32).toChar()
                in 193..218 -> (b - 96).toChar()
                0x60, 0xC0 -> '─'
                in 32..95 -> b.toChar()
                else -> ' '
            }
        } else {
            return when (b) {
                in 65..90 -> b.toChar()
                in 193..218 -> (b - 128).toChar()
                0x60, 0xC0, 0x64, 0x66, 0xA4, 0xE4 -> '─'
                0x7D, 0xDD, 0x67, 0x68 -> '│'
                0x75 -> '╭'
                0x69 -> '╮'
                0x6A -> '╰'
                0x6B -> '╯'
                0xB0 -> '┌'
                0xAE -> '┐'
                0xAD -> '└'
                0xBD -> '┘'
                in 32..95 -> b.toChar()
                else -> ' '
            }
        }
    }
}
