package org.sidamp.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.sidamp.player.R
import org.sidamp.player.format.C64ArtRenderer

val C64Black = Color(0xFF0A0A10)
val C64Surface = Color(0xFF151622)
val C64Card = Color(0xFF1E2030)
val C64Yellow = Color(0xFFEDF171)
val C64Cyan = Color(0xFF75CEC8)
val C64LightBlue = Color(0xFF706DEB)
val C64Orange = Color(0xFF8E5029)
val C64LightGrey = Color(0xFFB2B2B2)
val C64LightRed = Color(0xFFB86962)   // C64 color 10, the Retro heart
val HeartRed = Color(0xFFFF4D5E)      // the Modern heart
val LyricMonochromeWhite = Color(0xFFEAECEF)

val C64MonoFontFamily = FontFamily(
    Font(R.font.c64_mono, FontWeight.Normal)
)

fun c64Color(index: Int): Color = Color(C64ArtRenderer.C64_PALETTE[index.coerceIn(0, 15)])

private val SidAmpColorScheme = darkColorScheme(
    primary = C64Yellow,
    onPrimary = Color.Black,
    secondary = C64Cyan,
    onSecondary = Color.Black,
    tertiary = C64LightBlue,
    background = C64Black,
    surface = C64Surface,
    surfaceVariant = C64Card,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = C64LightGrey
)

@Composable
fun SidAmpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SidAmpColorScheme,
        content = content
    )
}

/**
 * Renders the authentic SIDAmp multicolor lightning bolt from bolt.py:
 * White top-left edge ($D025), Yellow body, Orange bottom-right shade ($D026).
 */
@Composable
fun SidAmpBoltIcon(size: Dp = 32.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sx = this.size.width / 44f
        val sy = this.size.height / 44f
        val pts = arrayOf(
            23f to 0f, 40f to 0f, 27f to 15f, 38f to 15f, 9f to 40f, 17f to 22f, 5f to 22f
        )
        fun boltPath(dx: Float, dy: Float): Path = Path().apply {
            pts.forEachIndexed { idx, (px, py) ->
                val x = (px + dx) * sx
                val y = (py + dy) * sy
                if (idx == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(boltPath(3.2f, 3.2f), C64Orange)
        drawPath(boltPath(0.6f, 0.6f), Color.White)
        drawPath(boltPath(1.8f, 1.8f), C64Yellow)
    }
}
