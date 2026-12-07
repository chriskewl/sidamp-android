package org.sidamp.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import org.sidamp.player.R
import org.sidamp.player.format.WdsLyricLine

/**
 * Draws PETSCII rows exactly like a C64 screen: 40 columns of 8x8 cells, one character per cell,
 * no smoothing, so graphic characters touch their neighbors with no seams or drift. The rows come
 * from PetsciiDecoder.decodeMusCredits, which prints the card onto a virtual C64 screen and crops
 * it to the used cells, so every row has the same width and the same left edge.
 *
 * The SIDAmp C64 Mono font is built on that grid (800 units per em = 8 pixels, 100 units per
 * pixel, ascent 7 px + descent 1 px), and reverse-video characters are separate glyphs, so each
 * cell is just: pick the color, draw the glyph at (column * 8, row * 8 + 7). The bitmap is drawn
 * at [SCALE] times the C64 size and shown with nearest-neighbor scaling.
 */
object PetsciiCardRenderer {
    private const val COLUMNS = 40
    private const val CELL = 8
    private const val WINDOW = 32 // Sidplayer's text window: 5 rows of 32 characters
    private const val SCALE = 4 // 1280 x (rows * 32): every C64 pixel is a 4x4 block

    @Volatile private var typeface: Typeface? = null

    private fun font(context: Context): Typeface =
        typeface ?: (ResourcesCompat.getFont(context, R.font.c64_mono) ?: Typeface.MONOSPACE).also { typeface = it }

    fun render(context: Context, rows: List<WdsLyricLine>): Bitmap {
        val rowCount = rows.size.coerceAtLeast(1)
        // The image is exactly as wide as the card: Sidplayer's 32-column window, or wider (up to
        // the 40-column screen) if a row is longer. Rows all start at its left edge, so they keep
        // the alignment the card was drawn with; the caller centers the image.
        val widest = rows.maxOfOrNull { line -> line.spans.sumOf { it.c64Text.length } } ?: 0
        val cols = widest.coerceIn(1, COLUMNS) // rows come cropped to the card's used cells
        val bitmap = Bitmap.createBitmap(cols * CELL * SCALE, rowCount * CELL * SCALE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.BLACK)
        val paint = Paint().apply {
            typeface = font(context)
            textSize = (CELL * SCALE).toFloat()
            isAntiAlias = false
            isSubpixelText = false
            isFilterBitmap = false
            hinting = Paint.HINTING_OFF
        }
        val baseline = 7 * SCALE // ascent: 7 of the cell's 8 pixel rows sit above the baseline
        rows.forEachIndexed { r, line ->
            var col = 0
            for (span in line.spans) {
                paint.color = c64Color(span.c64ColorIndex).toArgb()
                for (ch in span.c64Text) {
                    if (col >= cols) break
                    if (ch != ' ') {
                        canvas.drawText(ch.toString(), (col * CELL * SCALE).toFloat(), (r * CELL * SCALE + baseline).toFloat(), paint)
                    }
                    col++
                }
            }
        }
        return bitmap
    }
}
