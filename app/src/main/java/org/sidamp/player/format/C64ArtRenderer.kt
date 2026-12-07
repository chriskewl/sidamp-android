package org.sidamp.player.format

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import org.sidamp.player.R
import java.io.ByteArrayOutputStream

object C64ArtRenderer {
    // Authentic Colodore / Pepto 16-color C64 palette (ARGB)
    val C64_PALETTE = intArrayOf(
        0xFF000000.toInt(), // 0  Black
        0xFFFFFFFF.toInt(), // 1  White
        0xFF813338.toInt(), // 2  Red
        0xFF75CEC8.toInt(), // 3  Cyan
        0xFF8E3C97.toInt(), // 4  Purple
        0xFF56AC4D.toInt(), // 5  Green
        0xFF2E2C9B.toInt(), // 6  Blue
        0xFFEDF171.toInt(), // 7  Yellow
        0xFF8E5029.toInt(), // 8  Orange
        0xFF553800.toInt(), // 9  Brown
        0xFFC46C71.toInt(), // 10 Light Red
        0xFF4A4A4A.toInt(), // 11 Dark Grey
        0xFF7B7B7B.toInt(), // 12 Medium Grey
        0xFFA9FF9F.toInt(), // 13 Light Green
        0xFF706DEB.toInt(), // 14 Light Blue
        0xFFB2B2B2.toInt()  // 15 Light Grey
    )

    @Volatile
    private var cachedC64Typeface: Typeface? = null

    fun getC64Typeface(context: Context): Typeface {
        cachedC64Typeface?.let { return it }
        return runCatching {
            ResourcesCompat.getFont(context, R.font.c64_mono) ?: Typeface.MONOSPACE
        }.getOrDefault(Typeface.MONOSPACE).also { cachedC64Typeface = it }
    }

    /** The whole picture, framed in a 640x640 black square (portrait player). */
    fun decodeSaxPicture(pic: SaxPicture): Bitmap? = decodeRaw(pic)?.let { frameIntoSquare(it) }

    /**
     * Square album art taken where the picture's crop byte says (0 middle, 1 left, 2 right), scaled up
     * with sharp pixels: a 200x200 square of a Koala/Doodle (x3 = 600), a 256x256 square of a C64U picture
     * (x2 = 512).
     */
    fun squareArt(pic: SaxPicture): Bitmap? {
        val raw = decodeRaw(pic) ?: return null
        val side = raw.height.coerceAtMost(raw.width)
        val left = when (pic.crop) {
            1 -> 0
            2 -> raw.width - side
            else -> (raw.width - side) / 2
        }
        val square = Bitmap.createBitmap(raw, left, 0, side, side)
        val scale = if (side >= 256) 2 else 3
        return Bitmap.createScaledBitmap(square, side * scale, side * scale, false)
    }

    /** The picture at its own size: 320x200 for Koala/Doodle, 384x256 for a C64U picture. */
    fun decodeRaw(pic: SaxPicture): Bitmap? = when (pic.type) {
        SaxPicture.KOALA -> decodeKoala(pic.data)
        SaxPicture.DOODLE -> decodeDoodle(pic.data)
        SaxPicture.C64U_FULL, SaxPicture.C64U_FULL_PALETTE -> decodeC64uFull(pic.data, pic.type == SaxPicture.C64U_FULL_PALETTE)
        else -> null
    }

    /**
     * PU type 128/129: 384x256, 4 bits a pixel, rows top to bottom. ASSUMED until the spec says: the high
     * nibble is the left pixel; type 129's 48-byte palette follows the pixels as 16 x (R, G, B); type 128
     * uses the C64 palette.
     */
    private fun decodeC64uFull(data: ByteArray, ownPalette: Boolean): Bitmap? {
        val pixelBytes = SaxPicture.C64U_PIXELS_SIZE
        if (data.size != pixelBytes + if (ownPalette) SaxPicture.C64U_PALETTE_SIZE else 0) return null
        val palette = if (ownPalette) IntArray(16) { i ->
            val r = data[pixelBytes + i * 3].toInt() and 0xFF
            val g = data[pixelBytes + i * 3 + 1].toInt() and 0xFF
            val b = data[pixelBytes + i * 3 + 2].toInt() and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        } else C64_PALETTE
        val pixels = IntArray(384 * 256)
        for (i in 0 until pixelBytes) {
            val v = data[i].toInt() and 0xFF
            pixels[i * 2] = palette[v ushr 4]
            pixels[i * 2 + 1] = palette[v and 0x0F]
        }
        return Bitmap.createBitmap(pixels, 384, 256, Bitmap.Config.ARGB_8888)
    }

    private fun decodeKoala(data: ByteArray): Bitmap? {
        if (data.size != 10003) return null
        val bgColor = C64_PALETTE[data[10002].toInt() and 0x0F]
        val pixels = IntArray(320 * 200)
        for (cy in 0 until 25) {
            for (cx in 0 until 40) {
                val cell = cy * 40 + cx
                val scr = data[8002 + cell].toInt() and 0xFF
                val col = data[9002 + cell].toInt() and 0x0F
                val c01 = C64_PALETTE[(scr ushr 4) and 0x0F]
                val c10 = C64_PALETTE[scr and 0x0F]
                val c11 = C64_PALETTE[col]
                for (row in 0 until 8) {
                    val bmpByte = data[2 + cell * 8 + row].toInt() and 0xFF
                    val y = cy * 8 + row
                    for (px in 0 until 4) {
                        val bits = (bmpByte ushr (6 - px * 2)) and 0x03
                        val argb = when (bits) {
                            0 -> bgColor
                            1 -> c01
                            2 -> c10
                            else -> c11
                        }
                        val x = cx * 8 + px * 2
                        pixels[y * 320 + x] = argb
                        pixels[y * 320 + x + 1] = argb
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, 320, 200, Bitmap.Config.ARGB_8888)
    }

    private fun decodeDoodle(data: ByteArray): Bitmap? {
        if (data.size != 9218) return null
        val pixels = IntArray(320 * 200)
        for (cy in 0 until 25) {
            for (cx in 0 until 40) {
                val cell = cy * 40 + cx
                val scr = data[2 + cell].toInt() and 0xFF
                val fg = C64_PALETTE[(scr ushr 4) and 0x0F]
                val bg = C64_PALETTE[scr and 0x0F]
                for (row in 0 until 8) {
                    val bmpByte = data[1026 + cell * 8 + row].toInt() and 0xFF
                    val y = cy * 8 + row
                    for (bit in 0 until 8) {
                        val on = ((bmpByte ushr (7 - bit)) and 1) == 1
                        pixels[y * 320 + cx * 8 + bit] = if (on) fg else bg
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, 320, 200, Bitmap.Config.ARGB_8888)
    }

    /** C64 color pairs for generated covers: background, title, artist (palette indexes). */
    private val COVER_COLORS = arrayOf(
        intArrayOf(6, 7, 14), intArrayOf(0, 14, 15), intArrayOf(11, 1, 15), intArrayOf(2, 1, 15), intArrayOf(9, 7, 15),
        intArrayOf(4, 1, 15), intArrayOf(6, 1, 14), intArrayOf(0, 10, 15), intArrayOf(11, 13, 15), intArrayOf(8, 1, 7)
    )

    /**
     * The cover for a song without a picture (Android Auto, lock screen, Picture mode, Library thumbnails):
     * 600x600, the title in the SIDAmp C64 font on a C64 color, the artist under it, the C64 bolt in the corner.
     * The colors come from the title, so a song always gets the same cover.
     */
    fun renderFallbackTitleCard(
        context: Context?,
        title: String,
        artist: String,
        @Suppress("UNUSED_PARAMETER") partCount: Int,
        @Suppress("UNUSED_PARAMETER") credits: List<WdsLyricLine>
    ): Bitmap {
        val size = 600
        val margin = 48
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val colors = COVER_COLORS[Math.floorMod(title.uppercase().hashCode(), COVER_COLORS.size)]
        canvas.drawColor(C64_PALETTE[colors[0]])
        val paint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            hinting = Paint.HINTING_OFF
            typeface = context?.let { getC64Typeface(it) } ?: Typeface.MONOSPACE
        }
        val titleLines = wrapWords(title.uppercase().trim().ifEmpty { "SIDAMP" }, 10).take(4)
        val longest = titleLines.maxOf { it.length }.coerceAtLeast(1)
        val scale = ((size - 2 * margin) / (8 * longest)).coerceIn(3, 7)
        var y = 60f
        paint.color = C64_PALETTE[colors[1]]
        paint.textSize = 8f * scale
        for (line in titleLines) {
            canvas.drawText(line, margin.toFloat(), y + 7f * scale, paint)
            y += 10f * scale
        }
        paint.color = C64_PALETTE[colors[2]]
        paint.textSize = 24f
        for (line in wrapWords(artist.uppercase().trim(), 20).take(2)) {
            canvas.drawText(line, margin.toFloat(), y + 30f, paint)
            y += 32f
        }
        drawBolt(canvas, size - margin - 60, size - margin - 60, 1.5f)
        return bmp
    }

    /** Draws the C64 bolt (40 x 40 px at [scale] 1) with its top-left corner at [left], [top]. */
    fun drawBolt(canvas: Canvas, left: Int, top: Int, scale: Float) {
        val paint = Paint().apply { isAntiAlias = false }
        for (row in 0 until C64Bolt.HEIGHT) {
            val line = C64Bolt.ROWS[row]
            for (col in 0 until C64Bolt.WIDTH) {
                val c = when (line[col]) {
                    'w' -> C64_PALETTE[1]
                    'y' -> C64_PALETTE[7]
                    'o' -> C64_PALETTE[8]
                    else -> continue
                }
                paint.color = c
                val x = left + col * 2 * scale
                val yy = top + row * scale
                canvas.drawRect(x, yy, x + 2 * scale, yy + scale, paint)
            }
        }
    }

    private fun wrapWords(text: String, width: Int): List<String> {
        val out = mutableListOf<String>()
        var cur = ""
        for (word in text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            var w = word
            while (w.length > width) {
                if (cur.isNotEmpty()) { out.add(cur); cur = "" }
                out.add(w.take(width)); w = w.drop(width)
            }
            cur = if (cur.isEmpty()) w else if (cur.length + 1 + w.length <= width) "$cur $w" else { out.add(cur); w }
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    fun bitmapToPngBytes(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun frameIntoSquare(raw: Bitmap): Bitmap {
        val square = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        canvas.drawColor(0xFF000000.toInt())
        val h = raw.height * 640 / raw.width // 320x200 -> 640x400, 384x256 -> 640x426
        val scaled = Bitmap.createScaledBitmap(raw, 640, h, false)
        canvas.drawBitmap(scaled, 0f, ((640 - h) / 2).toFloat(), null)
        return square
    }
}
