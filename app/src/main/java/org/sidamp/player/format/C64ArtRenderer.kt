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

    /**
     * Renders an authentic 640x640 C64 Title Card cover bitmap for Android Auto & Lock Screen
     * using the bundled 8x8 C64 PETSCII TrueType font.
     */
    fun renderFallbackTitleCard(
        context: Context?,
        title: String,
        artist: String,
        partCount: Int,
        credits: List<WdsLyricLine>
    ): Bitmap {
        val bmp = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        paint.isAntiAlias = false

        canvas.drawColor(0xFF000000.toInt())

        // Outer C64 Light Blue frame
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6f
        paint.color = C64_PALETTE[14]
        canvas.drawRect(14f, 14f, 626f, 626f, paint)
        paint.style = Paint.Style.FILL

        // C64 Rainbow stripes along bottom
        val stripes = intArrayOf(2, 8, 7, 5, 14)
        stripes.forEachIndexed { idx, colIdx ->
            paint.color = C64_PALETTE[colIdx]
            canvas.drawRect(24f, 560f + idx * 10f, 616f, 568f + idx * 10f, paint)
        }

        // SIDAmp Lightning Bolt
        val boltPts = arrayOf(
            23f to 0f, 40f to 0f, 27f to 15f, 38f to 15f, 9f to 40f, 17f to 22f, 5f to 22f
        )
        fun drawBolt(dx: Float, dy: Float, scale: Float, color: Int) {
            val path = Path()
            boltPts.forEachIndexed { i, (px, py) ->
                val x = dx + px * scale
                val y = dy + py * scale
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            paint.color = color
            canvas.drawPath(path, paint)
        }
        drawBolt(264f, 46f, 2.8f, C64_PALETTE[8])
        drawBolt(256f, 38f, 2.8f, C64_PALETTE[1])
        drawBolt(260f, 42f, 2.8f, C64_PALETTE[7])

        val tf = if (context != null) getC64Typeface(context) else Typeface.MONOSPACE
        paint.typeface = tf
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 24f
        paint.color = C64_PALETTE[1]
        canvas.drawText("SIDAMP  ${if (partCount >= 2) "${partCount * 3}-VOICE" else "3-VOICE"}", 320f, 198f, paint)

        paint.textSize = 20f
        paint.color = C64_PALETTE[7]
        canvas.drawText(title.uppercase().take(28), 320f, 240f, paint)

        if (artist.isNotBlank()) {
            paint.textSize = 16f
            paint.color = C64_PALETTE[3]
            canvas.drawText(artist.uppercase().take(34), 320f, 274f, paint)
        }

        // Draw exact 40-column PETSCII credit rows with bundled C64 PUA glyphs!
        if (credits.isNotEmpty()) {
            paint.textAlign = Paint.Align.LEFT
            val cellPx = 14f // 40 * 14 = 560px centered inside 640px!
            paint.textSize = cellPx
            val x0 = 40f
            var y = 340f
            credits.take(7).forEach { line ->
                var curX = x0
                for (sp in line.spans) {
                    if (sp.c64Text.isEmpty()) continue
                    paint.color = C64_PALETTE[sp.c64ColorIndex.coerceIn(0, 15)]
                    canvas.drawText(sp.c64Text, curX, y, paint)
                    curX += sp.c64Text.length * cellPx
                }
                y += cellPx
            }
        }

        return bmp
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
