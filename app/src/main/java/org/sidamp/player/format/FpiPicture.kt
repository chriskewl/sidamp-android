package org.sidamp.player.format

// NOTE (2026-12-21): the C64U full-color format is Aleksi Eeben's Upic (384 x 256, raw 49,152-byte .upic + .vpl
// palette); .FPI is only Run Stop Restored's wrapper around the same pixels. The .SAX PU section will hold Upic data
// once its exact layout is settled with Upic's own notes (all three SIDAmps follow it). Until then this reads the
// .FPI layout of the 2026-12-11 spec. Credit Aleksi Eeben wherever these pictures are shown, imported or made.
/**
 * A C64U picture as an .FPI file (Chris Kewl's converter), as a .SAX's PU section holds it (spec of 2026-12-11):
 * - Header, 16 bytes: "FPIC", version (1), flags, width (384, low byte first), height (256, low byte first),
 *   1 byte (1), byte-columns (192), 4 bytes of 0.
 * - Flags 3: the picture's own palette follows the header, 48 bytes, 16 colors as R, G, B, color 0 first.
 *   Otherwise the standard C64 colors.
 * - Pixels, 49,152 bytes, in columns: 192 columns one byte (two pixels) wide and 256 rows tall, top to bottom,
 *   left column first. In each byte the low nibble is the left pixel, the high nibble the right one.
 * - Some files end with 304 more bytes (for older firmware): ignored.
 */
object FpiPicture {
    const val WIDTH = 384
    const val HEIGHT = 256
    const val HEADER = 16
    const val PALETTE = 48
    const val PIXEL_BYTES = WIDTH * HEIGHT / 2

    private fun u16(d: ByteArray, i: Int) = (d[i].toInt() and 0xFF) or ((d[i + 1].toInt() and 0xFF) shl 8)

    /** Whether [data] is an .FPI file this reader can show. */
    fun isValid(data: ByteArray): Boolean {
        if (data.size < HEADER + PIXEL_BYTES) return false
        if (data[0] != 'F'.code.toByte() || data[1] != 'P'.code.toByte() || data[2] != 'I'.code.toByte() || data[3] != 'C'.code.toByte()) return false
        if (u16(data, 6) != WIDTH || u16(data, 8) != HEIGHT) return false
        return data.size >= pixelStart(data) + PIXEL_BYTES
    }

    private fun hasPalette(data: ByteArray) = (data[5].toInt() and 3) == 3
    private fun pixelStart(data: ByteArray) = HEADER + if (hasPalette(data)) PALETTE else 0

    /** The picture as 384 x 256 ARGB pixels, rows top to bottom, or null if [data] isn't a usable .FPI. */
    fun decodeArgb(data: ByteArray, c64Palette: IntArray): IntArray? {
        if (!isValid(data)) return null
        val palette = if (hasPalette(data)) IntArray(16) { i ->
            val o = HEADER + i * 3
            (0xFF shl 24) or ((data[o].toInt() and 0xFF) shl 16) or ((data[o + 1].toInt() and 0xFF) shl 8) or (data[o + 2].toInt() and 0xFF)
        } else c64Palette
        val start = pixelStart(data)
        val out = IntArray(WIDTH * HEIGHT)
        for (col in 0 until WIDTH / 2) {
            val colStart = start + col * HEIGHT
            for (row in 0 until HEIGHT) {
                val v = data[colStart + row].toInt() and 0xFF
                val o = row * WIDTH + col * 2
                out[o] = palette[v and 0x0F]       // left pixel: low nibble
                out[o + 1] = palette[v ushr 4]     // right pixel: high nibble
            }
        }
        return out
    }
}
