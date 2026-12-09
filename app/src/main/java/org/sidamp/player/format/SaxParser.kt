package org.sidamp.player.format

/** FL video bits. Information only: timing is 60 player calls a second on both. */
enum class VideoClock { UNKNOWN, PAL, NTSC }

/**
 * A picture section: PI (type 1 Koala, 2 Doodle) or PU (C64U: 128 full screen, 129 with its own palette).
 * [crop] says where square album art comes from: 0 middle (default), 1 left, 2 right; others = middle.
 */
data class SaxPicture(val type: Int, val crop: Int, val data: ByteArray) {
    companion object {
        const val KOALA = 1
        const val DOODLE = 2
        const val C64U_FULL = 128
        const val C64U_FULL_PALETTE = 129
        const val KOALA_SIZE = 10003
        const val DOODLE_SIZE = 9218
        const val C64U_PIXELS_SIZE = 384 * 256 / 2 // 4 bits a pixel
        const val C64U_PALETTE_SIZE = 48 // 16 colors x R, G, B
    }
}

enum class PartMix { LEFT, RIGHT, CENTER }

data class SaxSong(
    val formatVersion: Int,
    val minReaderVersion: Int,
    val declaredParts: Int,
    val videoClock: VideoClock,
    val hasLyricsFlag: Boolean,
    val lengthTicks: Int?,
    val musicEndTicks: Int?,
    val tags: Map<String, String>,
    val writer: String?,
    val parts: Map<Int, ByteArray>,
    val wdsBytes: ByteArray?,
    /** PI: the classic picture every C64 can show. */
    val picture: SaxPicture?,
    /** MX section: one byte per music part, in part order (0 default, 1 left, 2 right, 3 center). */
    val mixBytes: ByteArray? = null,
    /** PU: the C64U enhanced picture (proposal, 2026-12-06). Android prefers it over PI. */
    val enhancedPicture: SaxPicture? = null
) {
    /**
     * Where a part (1-8) plays, per MX. A missing byte, 0, or an unknown value falls back to the
     * default: odd parts left, even parts right.
     */
    fun mixFor(partNumber: Int): PartMix {
        val b = mixBytes?.getOrNull(partNumber - 1)?.toInt()?.and(0xFF) ?: 0
        return when (b) {
            1 -> PartMix.LEFT
            2 -> PartMix.RIGHT
            3 -> PartMix.CENTER
            else -> if (partNumber % 2 == 1) PartMix.LEFT else PartMix.RIGHT
        }
    }

    /** LN in milliseconds. A tick is one player call: 60 a second on PAL and NTSC (spec, 2026-12-06). */
    fun durationMs(): Long {
        val ticks = lengthTicks ?: return 0L
        return ticks * 1000L / PLAYER_CALLS_PER_SECOND
    }

    companion object {
        /** Sidplayer's own CIA timer calls the player 60 times a second whatever the video system. */
        const val PLAYER_CALLS_PER_SECOND = 60L
    }
}

object SaxParser {
    const val SUPPORTED_READER_VERSION = 1
    val KNOWN_TAGS = listOf("TI", "AR", "AL", "YR", "GN", "CO", "AN", "LY", "SY", "TK", "BP", "RD", "SD")
    private val KNOWN_TAG_SET = KNOWN_TAGS.toSet()

    val TAG_LABELS = mapOf(
        "TI" to "Title",
        "AR" to "Artist",
        "AL" to "Album",
        "YR" to "Year",
        "GN" to "Genre",
        "CO" to "Composer",
        "AN" to "SIDranged By",
        "LY" to "Lyricist",
        "SY" to "Synced By",
        "TK" to "Track",
        "BP" to "BPM",
        "RD" to "Released",
        "SD" to "SID Date",
        "WR" to "Packaged With"
    )

    fun isSaxHeader(bytes: ByteArray): Boolean =
        bytes.size >= 6 &&
            bytes[0] == 0x53.toByte() &&
            bytes[1] == 0x41.toByte() &&
            bytes[2] == 0x58.toByte()

    fun parse(bytes: ByteArray, metadataOnly: Boolean = false): Result<SaxSong> = runCatching {
        require(isSaxHeader(bytes)) { "CAN'T READ .SAX: Missing SAX magic header" }
        val formatVer = bytes[3].toInt() and 0xFF
        val minReader = bytes[4].toInt() and 0xFF
        require(minReader <= SUPPORTED_READER_VERSION) {
            "NEEDS NEWER SIDAMP (requires reader v$minReader)"
        }
        var pos = (bytes[5].toInt() and 0xFF).coerceAtLeast(6)

        var flByte: Int? = null
        var lnTicks: Int? = null
        var meTicks: Int? = null
        var writer: String? = null
        val tags = linkedMapOf<String, String>()
        val parts = sortedMapOf<Int, ByteArray>()
        var wds: ByteArray? = null
        var pic: SaxPicture? = null
        var picU: SaxPicture? = null
        var mix: ByteArray? = null
        val seenTypes = mutableSetOf<String>()

        while (pos + 4 <= bytes.size) {
            val b0 = bytes[pos].toInt() and 0xFF
            val b1 = bytes[pos + 1].toInt() and 0xFF
            // Bit 7 of the first letter marks a must-understand type. It is part of the type code,
            // so $D0 'T' is a different (unknown) type from "PT", never an alias of it.
            val mustUnderstand = (b0 and 0x80) != 0
            val type = String(byteArrayOf(b0.toByte(), b1.toByte()), Charsets.ISO_8859_1)
            val len = (bytes[pos + 2].toInt() and 0xFF) or ((bytes[pos + 3].toInt() and 0xFF) shl 8)
            pos += 4

            if (type == "EN") break
            // No format-1 type has bit 7 set, so a reader-1 player refuses every such section.
            if (mustUnderstand) error("NEEDS NEWER SIDAMP (unknown section " + String.format("%02X%02X", b0, b1) + ")")
            if (metadataOnly && (type == "PT" || type == "WD" || type == "PI" || type == "PU")) break

            val safeEnd = (pos + len).coerceAtMost(bytes.size)
            val slice = bytes.copyOfRange(pos, safeEnd)
            val truncated = safeEnd < pos + len
            pos = safeEnd

            when {
                type == "FL" -> if (seenTypes.add("FL") && slice.size == 1) {
                    flByte = slice[0].toInt() and 0xFF
                }
                type == "LN" -> if (seenTypes.add("LN") && slice.size == 3) {
                    lnTicks = read24LE(slice)
                }
                type == "ME" -> if (seenTypes.add("ME") && slice.size == 3) {
                    meTicks = read24LE(slice)
                }
                type == "WR" -> if (seenTypes.add("WR")) {
                    writer = sanitizeTagText(slice)
                }
                type in KNOWN_TAG_SET -> if (seenTypes.add(type)) {
                    tags[type] = sanitizeTagText(slice)
                }
                type == "PT" -> if (slice.size >= 9 && !truncated) {
                    val partNum = slice[0].toInt() and 0xFF
                    if (partNum in 1..8 && !parts.containsKey(partNum)) {
                        parts[partNum] = slice.copyOfRange(1, slice.size)
                    }
                }
                type == "MX" -> if (seenTypes.add("MX")) {
                    mix = slice
                }
                type == "WD" -> if (seenTypes.add("WD")) {
                    wds = slice
                }
                // PI and PU: type byte, crop byte, then the picture. A picture of the wrong size (including
                // files saved before the crop byte existed) is skipped, as the spec says.
                type == "PI" -> if (seenTypes.add("PI") && slice.size >= 2 && !truncated) {
                    val picType = slice[0].toInt() and 0xFF
                    val payload = slice.copyOfRange(2, slice.size)
                    val valid = (picType == SaxPicture.KOALA && payload.size == SaxPicture.KOALA_SIZE) ||
                        (picType == SaxPicture.DOODLE && payload.size == SaxPicture.DOODLE_SIZE)
                    if (valid) pic = SaxPicture(picType, slice[1].toInt() and 0xFF, payload)
                }
                type == "PU" -> if (seenTypes.add("PU") && slice.size >= 2 && !truncated) {
                    val picType = slice[0].toInt() and 0xFF
                    val payload = slice.copyOfRange(2, slice.size)
                    val valid = (picType == SaxPicture.C64U_FULL && payload.size == SaxPicture.C64U_PIXELS_SIZE) ||
                        (picType == SaxPicture.C64U_FULL_PALETTE &&
                            payload.size == SaxPicture.C64U_PIXELS_SIZE + SaxPicture.C64U_PALETTE_SIZE)
                    if (valid) picU = SaxPicture(picType, slice[1].toInt() and 0xFF, payload)
                }
                else -> Unit // unknown, not must-understand: skip it
            }
            if (truncated) break
        }

        require(metadataOnly || parts.containsKey(1)) {
            "CAN'T READ .SAX: Missing required PT part 1 (.MUS)"
        }

        val fl = flByte ?: 0
        val declaredParts = if (parts.isNotEmpty()) maxOf((fl and 0x07) + 1, parts.keys.max()) else (fl and 0x07) + 1
        val videoClock = when ((fl ushr 3) and 0x03) {
            1 -> VideoClock.PAL
            2 -> VideoClock.NTSC
            else -> VideoClock.UNKNOWN
        }
        val hasLyrics = (fl and 0x20) != 0 || wds != null

        SaxSong(
            formatVersion = formatVer,
            minReaderVersion = minReader,
            declaredParts = declaredParts,
            videoClock = videoClock,
            hasLyricsFlag = hasLyrics,
            lengthTicks = lnTicks,
            musicEndTicks = meTicks,
            tags = tags,
            writer = writer,
            parts = parts,
            wdsBytes = wds,
            picture = pic,
            mixBytes = mix,
            enhancedPicture = picU
        )
    }

    private fun read24LE(b: ByteArray): Int =
        (b[0].toInt() and 0xFF) or
            ((b[1].toInt() and 0xFF) shl 8) or
            ((b[2].toInt() and 0xFF) shl 16)

    fun sanitizeTagText(b: ByteArray): String = buildString(b.size.coerceAtMost(64)) {
        for (i in 0 until b.size.coerceAtMost(64)) {
            val c = (b[i].toInt() and 0xFF).toChar()
            append(if (c.code in 32..126 && c !in "\\^_`{|}~") c else ' ')
        }
    }.trim()
}
