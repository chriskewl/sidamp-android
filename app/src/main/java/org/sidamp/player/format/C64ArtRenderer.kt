package org.sidamp.player.format

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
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

    fun decodeSaxPicture(pic: SaxPicture): Bitmap? = when (pic.type) {
        1 -> decodeKoala(pic.data)
        2 -> decodeDoodle(pic.data)
        else -> null
    }

    fun decodeKoala(data: ByteArray): Bitmap? {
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
        val raw = Bitmap.createBitmap(pixels, 320, 200, Bitmap.Config.ARGB_8888)
        // Square 640x640 letterboxed canvas so Android Auto & Lock Screen never crop the C64 frame!
        return frameIntoSquare(raw)
    }

    fun decodeDoodle(data: ByteArray): Bitmap? {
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
        val raw = Bitmap.createBitmap(pixels, 320, 200, Bitmap.Config.ARGB_8888)
        return frameIntoSquare(raw)
    }

    /**
     * Generates a crisp C64 Title Card + SIDAmp Lightning Bolt cover bitmap when a song has no PI art.
     */
    fun renderFallbackTitleCard(
        title: String,
        artist: String,
        partCount: Int,
        credits: List<WdsLyricLine>
    ): Bitmap {
        val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Deep C64 Black/Blue CRT backdrop
        canvas.drawColor(0xFF0A0A12.toInt())

        // Outer C64 Light Blue border
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 8f
        paint.color = C64_PALETTE[14]
        canvas.drawRect(16f, 16f, 496f, 496f, paint)
        paint.style = Paint.Style.FILL

        // C64 Rainbow stripes across bottom
        val stripes = intArrayOf(2, 8, 7, 5, 14)
        stripes.forEachIndexed { idx, colIdx ->
            paint.color = C64_PALETTE[colIdx]
            canvas.drawRect(24f, 436f + idx * 10f, 488f, 444f + idx * 10f, paint)
        }

        // Draw SIDAmp Lightning Bolt top-center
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
        drawBolt(198f, 48f, 2.8f, C64_PALETTE[8]) // Orange shade
        drawBolt(190f, 40f, 2.8f, C64_PALETTE[1]) // White highlight
        drawBolt(194f, 44f, 2.8f, C64_PALETTE[7]) // Yellow bolt

        // SIDAmp Header
        paint.typeface = Typeface.MONOSPACE
        paint.isFakeBoldText = true
        paint.textSize = 34f
        paint.textAlign = Paint.Align.CENTER
        paint.color = C64_PALETTE[1]
        canvas.drawText("SIDAMP  •  ${if (partCount >= 2) "${partCount * 3}-VOICE" else "3-VOICE"}", 256f, 198f, paint)

        // Song Title & Artist
        paint.textSize = 26f
        paint.color = C64_PALETTE[7]
        canvas.drawText(title.take(26), 256f, 246f, paint)

        if (artist.isNotBlank()) {
            paint.textSize = 20f
            paint.isFakeBoldText = false
            paint.color = C64_PALETTE[3]
            canvas.drawText(artist.take(32), 256f, 280f, paint)
        }

        // Original .MUS PETSCII credit lines
        paint.textSize = 15f
        paint.isFakeBoldText = true
        var y = 324f
        credits.take(4).forEach { line ->
            val col = line.spans.firstOrNull()?.c64ColorIndex ?: 15
            paint.color = C64_PALETTE[col.coerceIn(1, 15)]
            canvas.drawText(line.plainText.trim().take(34), 256f, y, paint)
            y += 24f
        }

        return bmp
    }

    fun bitmapToPngBytes(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun frameIntoSquare(raw320x200: Bitmap): Bitmap {
        val square = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        canvas.drawColor(0xFF000000.toInt())
        val scaled = Bitmap.createScaledBitmap(raw320x200, 640, 400, false)
        canvas.drawBitmap(scaled, 0f, 120f, null)
        return square
    }
}
