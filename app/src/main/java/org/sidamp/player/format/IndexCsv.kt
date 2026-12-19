package org.sidamp.player.format

import java.security.MessageDigest

/**
 * cgsc-indexer's folder index (github.com/chriskewl/cgsc-indexer, docs/INDEX-TSV.md): one row per song in a
 * folder, with columns named after the .SAX tags. SIDAmp only reads it; cgsc-indexer (and, for folders without
 * one, SIDAmp on the C64) writes it. Used for loose .MUS songs only (a .SAX carries its own tags).
 *
 * Since cgsc-indexer 1.0R3 the file is tab-separated, `index.tsv`; older collections still have `index.csv`.
 * A folder's `index.tsv` wins; `index.csv` is read only when there is no `index.tsv`. Names match exactly.
 */
object IndexCsv {
    const val TSV_NAME = "index.tsv"
    const val CSV_NAME = "index.csv"

    /** The .SAX tags a row can fill in. */
    val TAG_COLUMNS = listOf("TI", "AR", "AL", "YR", "RD", "SD", "GN", "BP", "CO", "LY", "AN", "SY", "TK")

    /** MATCH values whose tags are good; the others (review, none, pending) keep only TI. */
    val GOOD_MATCHES = setOf("auto", "manual", "original")

    /** What a row says about one loose .MUS song. Blank tags are left out, so the song's own text still fills them. */
    data class Song(
        val tags: Map<String, String>,
        val lengthTicks: Int?,
        val musicEndTicks: Int?,
        /** The picture's file name in the same folder (`PIC`), or null. */
        val pictureFile: String?,
        /** Where the square album art comes from (`CROP`: 0 middle, 1 left, 2 right); blank = middle. */
        val crop: Int,
        /** MD5 of the .MUS when the row was written (`MUS_MD5`), to notice a row that no longer fits. */
        val musMd5: String?,
        /** The song's files in part order, then the .WDS (`PART_FILES`), as named in the folder. */
        val partFiles: List<String> = emptyList()
    )

    /**
     * Rows of loose .MUS songs, keyed by the lower-case file name without extension (`FILE`). [tsv] = the file is
     * `index.tsv` (tab-separated, no quoting); else `index.csv`. Columns are found by their header name, never by place.
     */
    fun parse(bytes: ByteArray, tsv: Boolean = false): Map<String, Song> {
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        val rows = if (tsv) readTsv(text) else readCsv(text)
        if (rows.isEmpty()) return emptyMap()
        val header = rows.first().map { it.trim().uppercase() }
        val col = header.withIndex().associate { (i, h) -> h to i }
        val fileCol = col["FILE"] ?: return emptyMap()
        val out = LinkedHashMap<String, Song>()
        for (r in rows.drop(1)) {
            fun cell(name: String): String = col[name]?.let { r.getOrNull(it) }?.trim().orEmpty()
            val file = r.getOrNull(fileCol)?.trim().orEmpty()
            if (file.isEmpty()) continue
            if (cell("SOURCE").equals("SAX", ignoreCase = true)) continue
            // A match still to review (or none found) may have thin tags: keep its title (always set) and let
            // the song's own title card fill in the rest.
            val match = cell("MATCH").lowercase()
            // IDX 0 = a row SIDAmp on the C64 wrote in a folder that had no index: unverified, with a blank MATCH
            // that means nothing. Use only its title, artist and timing until the indexer fills it in.
            val fromC64 = cell("IDX") == "0"
            val trusted = !fromC64 && (match.isEmpty() || match in GOOD_MATCHES)
            val tags = TAG_COLUMNS.filter { trusted || it == "TI" || (fromC64 && it == "AR") }
                .mapNotNull { t -> cell(t).takeIf { it.isNotEmpty() }?.let { t to it.take(64) } }.toMap()
                // A typed SID date like 01/1989 becomes the spec's 1989-01 (dropped if it holds no year).
                .let { m -> m["SD"]?.let { sd -> val n = SidDate.normalize(sd); if (n != null) m + ("SD" to n) else m - "SD" } ?: m }
            out[file.lowercase()] = Song(
                tags = tags,
                lengthTicks = cell("LN").toIntOrNull()?.takeIf { it > 0 },
                musicEndTicks = cell("ME").toIntOrNull()?.takeIf { it > 0 },
                pictureFile = if (fromC64) null else cell("PIC").takeIf { it.isNotEmpty() && !it.startsWith("(") },
                crop = cell("CROP").toIntOrNull()?.takeIf { it in 0..2 } ?: 0,
                musMd5 = if (fromC64) null else cell("MUS_MD5").lowercase().takeIf { it.length == 32 },
                partFiles = if (fromC64) emptyList() else cell("PART_FILES").split(';').map { it.trim() }.filter { it.isNotEmpty() }
            )
        }
        return out
    }

    /** True when [song]'s MD5 is unknown or matches [musBytes] (the whole .MUS). */
    fun fits(song: Song, musBytes: ByteArray): Boolean {
        val want = song.musMd5 ?: return true
        val got = MessageDigest.getInstance("MD5").digest(musBytes).joinToString("") { "%02x".format(it) }
        return got == want
    }

    /**
     * The .tsv: lines split on LF (a trailing CR trimmed), fields on TAB, no quoting at all (a field that starts or
     * ends with a quote keeps it: "Heroes" is a title with its quotes). A short line's missing fields are blank.
     */
    fun readTsv(text: String): List<List<String>> =
        text.split('\n').map { it.removeSuffix("\r") }.filter { it.isNotBlank() }.map { it.split('\t') }

    /** RFC 4180-style CSV: quoted fields with "" escapes, commas and line breaks inside quotes, CRLF or LF. */
    fun readCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { field.append('"'); i++ } else quoted = false
                } else field.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(field.toString()); field.clear() }
                '\r' -> {}
                '\n' -> { row.add(field.toString()); field.clear(); rows.add(row); row = ArrayList() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}

/**
 * A CGSC picture file (.PIC, .PGG, .PJJ) as the .SAX PI section holds it: a 10,003-byte Koala (loads at $6000)
 * or a 9,218-byte Doodle ($5C00). Trims padding from disk copies and unpacks GG/JJ (runs of $FE, value, count;
 * a count of 0 means 256). The same rules as cgsc-indexer's pic.go.
 */
object C64PicFile {
    /** The picture type (1 Koala, 2 Doodle) and its bytes, or null if it isn't one. */
    fun normalize(d: ByteArray, fileName: String): Pair<Int, ByteArray>? {
        if (d.size < 16) return null
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val load = (d[0].toInt() and 0xFF) or ((d[1].toInt() and 0xFF) shl 8)
        val koala = SaxPicture.KOALA_SIZE
        val doodle = SaxPicture.DOODLE_SIZE
        if (load == 0x6000 || (load != 0x5C00 && d.size == koala)) {
            if (ext != "pgg" && d.size >= koala - 1) return SaxPicture.KOALA to d.copyOf(koala)
            val u = unpack(d)
            if (u.size >= koala - 1 && u.size <= koala + 256) return SaxPicture.KOALA to u.copyOf(koala)
        } else if (load == 0x5C00 || d.size == doodle) {
            if (ext != "pjj" && d.size >= 2 + 1024 + 8000 - 1) return SaxPicture.DOODLE to d.copyOf(doodle)
            val u = unpack(d)
            if (u.size >= 2 + 1024 + 8000 && u.size <= doodle + 256) return SaxPicture.DOODLE to u.copyOf(doodle)
        }
        return null
    }

    private fun unpack(d: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(10240)
        out.write(d[0].toInt()); out.write(d[1].toInt())
        var i = 2
        while (i < d.size) {
            if ((d[i].toInt() and 0xFF) == 0xFE && i + 2 < d.size) {
                var n = d[i + 2].toInt() and 0xFF
                if (n == 0) n = 256
                repeat(n) { out.write(d[i + 1].toInt()) }
                i += 3
                continue
            }
            out.write(d[i].toInt())
            i++
        }
        return out.toByteArray()
    }
}
