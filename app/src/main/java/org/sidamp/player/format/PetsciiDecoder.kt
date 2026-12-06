package org.sidamp.player.format

data class ColoredSpan(
    val text: String,
    val c64ColorIndex: Int,
    val reverseVideo: Boolean = false
)

data class WdsLyricLine(
    val index: Int,
    val spans: List<ColoredSpan>,
    val plainText: String,
    val hasOwnReverse: Boolean = false
)

data class ParsedWds(
    val title: String,
    val lines: List<WdsLyricLine>,
    val unsupportedPageFormat: Boolean = false
)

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

    fun parseWds(raw: ByteArray?): ParsedWds? {
        if (raw == null || raw.isEmpty()) return null
        if ((raw[0].toInt() and 0xFF) == 0xFF) {
            return ParsedWds(title = "", lines = emptyList(), unsupportedPageFormat = true)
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

        val titleLine = decodeStyledLine(rawLines[0], index = 0, defaultColor = 1, stripOuterQuotes = true)
        val body = rawLines.drop(1).mapIndexed { idx, lineBytes ->
            decodeStyledLine(lineBytes, index = idx + 1, defaultColor = 14, stripOuterQuotes = false)
        }
        return ParsedWds(
            title = titleLine.plainText.trim(),
            lines = body,
            unsupportedPageFormat = false
        )
    }

    fun decodeMusCredits(musBytes: ByteArray): List<WdsLyricLine> {
        if (musBytes.size < 8) return emptyList()
        val l1 = (musBytes[2].toInt() and 0xFF) or ((musBytes[3].toInt() and 0xFF) shl 8)
        val l2 = (musBytes[4].toInt() and 0xFF) or ((musBytes[5].toInt() and 0xFF) shl 8)
        val l3 = (musBytes[6].toInt() and 0xFF) or ((musBytes[7].toInt() and 0xFF) shl 8)
        val textOffset = 8 + l1 + l2 + l3
        if (textOffset >= musBytes.size) return emptyList()

        val creditBytes = musBytes.copyOfRange(textOffset, musBytes.size)
        val lines = mutableListOf<WdsLyricLine>()
        var start = 0
        var idx = 0
        for (p in creditBytes.indices) {
            val b = creditBytes[p].toInt() and 0xFF
            if (b == 0) {
                if (p > start) {
                    lines.add(decodeStyledLine(creditBytes.copyOfRange(start, p), idx++, defaultColor = 15, stripOuterQuotes = false, upperCaseSet = true))
                }
                break
            }
            if (b == 13) {
                lines.add(decodeStyledLine(creditBytes.copyOfRange(start, p), idx++, defaultColor = 15, stripOuterQuotes = false, upperCaseSet = true))
                start = p + 1
                if (lines.size >= 6) break
            }
        }
        return lines.filter { it.plainText.isNotBlank() }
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
        upperCaseSet: Boolean = false
    ): WdsLyricLine {
        var curColor = defaultColor
        var reverse = false
        var hasOwnReverse = false
        val spans = mutableListOf<ColoredSpan>()
        val buf = StringBuilder()
        val plain = StringBuilder()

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

        fun flush() {
            if (buf.isNotEmpty()) {
                spans.add(ColoredSpan(buf.toString(), curColor, reverse))
                buf.setLength(0)
            }
        }

        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            if (stripOuterQuotes && b == 34 && (i == firstVisible || i == lastNonSpace)) {
                continue
            }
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

            val ch = mapPetsciiChar(b, upperCaseSet)
            buf.append(ch)
            plain.append(ch)
        }
        flush()
        return WdsLyricLine(
            index = index,
            spans = spans,
            plainText = plain.toString(),
            hasOwnReverse = hasOwnReverse
        )
    }

    private fun isControlCode(b: Int): Boolean = b in 0..31 || b in 128..159

    private fun mapPetsciiChar(b: Int, upperCaseSet: Boolean): Char {
        if (!upperCaseSet) {
            // Sidplayer .WDS mixed-case convention (matches p2s in build_saver.py):
            // 65..90 = 'A'..'Z', 193..218 ($C1..$DA) = 'a'..'z'
            return when (b) {
                in 65..90 -> b.toChar()
                in 97..122 -> (b - 32).toChar()
                in 193..218 -> (b - 96).toChar() // $C1 (193) -> 'a' (97)
                0x60, 0xC0 -> '─' // Horizontal line
                in 32..126 -> b.toChar()
                else -> ' '
            }
        } else {
            // Upper-case / graphics PETSCII used in .MUS credit blocks
            return when (b) {
                in 65..90 -> b.toChar()
                in 193..218 -> (b - 128).toChar()
                0x60, 0xC0, 0xA4, 0xE4, 0xA6, 0xE6 -> '─'
                0x7D, 0xDD, 0x67, 0x68 -> '│'
                0x75, 0xB0 -> '┌'
                0x69, 0xAE -> '┐'
                0x6A, 0xAD -> '└'
                0x6B, 0xBD -> '┘'
                in 32..95 -> b.toChar()
                else -> ' '
            }
        }
    }
}
