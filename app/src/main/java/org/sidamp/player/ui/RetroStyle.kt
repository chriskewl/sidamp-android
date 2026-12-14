package org.sidamp.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import org.sidamp.player.format.C64ArtRenderer

/** Which look the app has: Modern (default) or Retro. Provided once at the top of the app. */
data class UiStyle(val retro: Boolean)

val LocalUiStyle = compositionLocalOf { UiStyle(retro = false) }

/** Retro's one text size: a real C64 has one, so every line of Retro text is this size (not lyrics or title cards). */
val RETRO_TEXT = 14.sp

/** A text size: as written in Modern, the one Retro size in Retro. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun sz(n: Int): androidx.compose.ui.unit.TextUnit = if (LocalUiStyle.current.retro) RETRO_TEXT else n.sp

/** A line height to go with [sz]: as written in Modern, a C64-like 18 in Retro. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun lh(n: Int): androidx.compose.ui.unit.TextUnit = if (LocalUiStyle.current.retro) 18.sp else n.sp

/** Rounded corners in Modern, square corners in Retro. */
@Composable
internal fun rs(radius: Dp): Shape = if (LocalUiStyle.current.retro) RectangleShape else RoundedCornerShape(radius)

/**
 * The C64 edition's Now Playing buttons (sidamp-cbm tools/screenkit.py): 5 x 4 PETSCII cells each, a rounded
 * frame and a picture made of half blocks and triangles, drawn with the SIDAmp C64 font. Colors follow the C64:
 * light grey normal, green = the active state (playing / paused), shuffle dark grey when off, play mode yellow
 * (whole list), light red (one song) or light grey (to the end).
 */
object PetsciiButtons {
    enum class Kind { PREV, PLAY, PAUSE, NEXT, EJECT, SHUFFLE_OFF, SHUFFLE_ON, LOOP_ALL, LOOP_ONE, TO_END }

    private fun r(c: Int) = c or 0x80
    private val TOP = intArrayOf(0x55, 0x40, 0x40, 0x40, 0x49)
    private val BOTTOM = intArrayOf(0x4A, 0x40, 0x40, 0x40, 0x4B)
    private val MIDDLE: Map<Kind, Pair<IntArray, IntArray>> = mapOf(
        Kind.PREV to (intArrayOf(0x5D, r(0x61), r(0x69), 0x20, 0x5D) to intArrayOf(0x5D, r(0x61), 0x5F, 0x20, 0x5D)),
        Kind.PLAY to (intArrayOf(0x5D, 0x20, r(0x5F), 0x20, 0x5D) to intArrayOf(0x5D, 0x20, 0x69, 0x20, 0x5D)),
        Kind.PAUSE to (intArrayOf(0x5D, r(0x61), 0x20, 0x61, 0x5D) to intArrayOf(0x5D, r(0x61), 0x20, 0x61, 0x5D)),
        Kind.NEXT to (intArrayOf(0x5D, 0x20, r(0x5F), 0x61, 0x5D) to intArrayOf(0x5D, 0x20, 0x69, 0x61, 0x5D)),
        Kind.EJECT to (intArrayOf(0x5D, r(0x69), r(0x20), r(0x5F), 0x5D) to intArrayOf(0x5D, 0x62, 0x62, 0x62, 0x5D)),
        Kind.SHUFFLE_OFF to (intArrayOf(0x5D, 0x43, 0x43, 0x3E, 0x5D) to intArrayOf(0x5D, 0x43, 0x43, 0x3E, 0x5D)),
        Kind.SHUFFLE_ON to (intArrayOf(0x5D, 0x77, 0x4D, 0x4E, 0x5D) to intArrayOf(0x5D, 0x6F, 0x4E, 0x4D, 0x5D)),
        Kind.LOOP_ALL to (intArrayOf(0x5D, 0x70, 0x40, 0x6E, 0x5D) to intArrayOf(0x5D, 0x3C, 0x40, 0x7D, 0x5D)),
        Kind.LOOP_ONE to (intArrayOf(0x5D, 0x70, 0x40, 0x31, 0x5D) to intArrayOf(0x5D, 0x3C, 0x40, 0x13, 0x5D)),
        Kind.TO_END to (intArrayOf(0x5D, 0x6F, r(0x5F), r(0x61), 0x5D) to intArrayOf(0x5D, 0x78, 0x69, r(0x61), 0x5D))
    )
    private val cache = HashMap<Pair<Kind, Int>, Bitmap>()

    /** The button as a 40 x 32 pixel bitmap (one C64 pixel each), transparent around the drawing. */
    fun bitmap(context: Context, kind: Kind, colorIndex: Int): Bitmap = synchronized(cache) {
        cache.getOrPut(kind to colorIndex) {
            val (m1, m2) = MIDDLE.getValue(kind)
            val rows = arrayOf(TOP, m1, m2, BOTTOM)
            val scale = 4
            val bmp = Bitmap.createBitmap(40 * scale, 32 * scale, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint().apply {
                isAntiAlias = false
                hinting = Paint.HINTING_OFF
                typeface = C64ArtRenderer.getC64Typeface(context)
                textSize = 8f * scale
                color = C64ArtRenderer.C64_PALETTE[colorIndex]
            }
            rows.forEachIndexed { row, codes ->
                codes.forEachIndexed { col, sc ->
                    canvas.drawText((0xE000 + sc).toChar().toString(), (col * 8 * scale).toFloat(), ((row * 8 + 7) * scale).toFloat(), paint)
                }
            }
            bmp
        }
    }
}

/** A PETSCII button: [scale] 1 = 40 x 32 dp. */
@Composable
internal fun RetroButton(kind: PetsciiButtons.Kind, colorIndex: Int, label: String, scale: Float = 2f, onClick: () -> Unit) {
    val context = LocalContext.current
    val bmp = remember(kind, colorIndex) { PetsciiButtons.bitmap(context, kind, colorIndex) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(width = (40 * scale).dp, height = (32 * scale).dp).clickable(role = Role.Button, onClick = onClick)
    ) {
        Image(bmp.asImageBitmap(), contentDescription = label, filterQuality = FilterQuality.None, modifier = Modifier.size(width = (40 * scale).dp, height = (32 * scale).dp))
    }
}

/** The C64 edition's play mode for a Media3 repeat mode: kind and C64 color. */
internal fun playModeButton(repeatMode: Int): Pair<PetsciiButtons.Kind, Int> = when (repeatMode) {
    Player.REPEAT_MODE_ALL -> PetsciiButtons.Kind.LOOP_ALL to 7
    Player.REPEAT_MODE_ONE -> PetsciiButtons.Kind.LOOP_ONE to 10
    else -> PetsciiButtons.Kind.TO_END to 15
}

/** Retro Now Playing controls, in the C64 edition's order: prev, play, pause, next; eject; shuffle, play mode. */
@Composable
internal fun RetroControls(
    isPlaying: Boolean,
    shuffleOn: Boolean,
    repeatMode: Int,
    twoRows: Boolean,
    scale: Float,
    onPrev: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onNext: () -> Unit,
    onEject: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val (modeKind, modeColor) = playModeButton(repeatMode)
    val first: @Composable () -> Unit = {
        RetroButton(PetsciiButtons.Kind.PREV, 15, "Previous", scale, onPrev)
        RetroButton(PetsciiButtons.Kind.PLAY, if (isPlaying) 5 else 15, "Play", scale, onPlay)
        RetroButton(PetsciiButtons.Kind.PAUSE, if (!isPlaying) 5 else 15, "Pause", scale, onPause)
        RetroButton(PetsciiButtons.Kind.NEXT, 15, "Next", scale, onNext)
    }
    val second: @Composable () -> Unit = {
        RetroButton(PetsciiButtons.Kind.EJECT, 15, "Eject", scale, onEject)
        Spacer(Modifier.width((8 * scale).dp))
        RetroButton(
            if (shuffleOn) PetsciiButtons.Kind.SHUFFLE_ON else PetsciiButtons.Kind.SHUFFLE_OFF,
            if (shuffleOn) 15 else 11, if (shuffleOn) "Shuffle on" else "Shuffle off", scale, onToggleShuffle
        )
        RetroButton(modeKind, modeColor, "Play mode", scale, onCycleRepeat)
    }
    if (twoRows) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { first() }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { second() }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            first()
            Spacer(Modifier.width((8 * scale).dp))
            second()
        }
    }
}

/**
 * The retro status line: one PETSCII box split into cells (dark grey lines, light grey text), e.g.
 * ┌────┬─────┬──────────┐ / │8580│2 SID│SPEED 100%│. The last cell is tappable.
 */
@Composable
internal fun RetroStatusBox(cells: List<String>, onLastCell: () -> Unit) {
    val g: (Int) -> Char = { (0xE000 + it).toChar() }
    val dark = c64Color(11)
    val light = c64Color(15)
    val top = g(0x70) + cells.joinToString(g(0x72).toString()) { g(0x40).toString().repeat(it.length) } + g(0x6E)
    val bottom = g(0x6D) + cells.joinToString(g(0x71).toString()) { g(0x40).toString().repeat(it.length) } + g(0x7D)
    val middle = buildAnnotatedString {
        withStyle(SpanStyle(color = dark)) { append(g(0x5D)) }
        cells.forEachIndexed { i, c ->
            withStyle(SpanStyle(color = light)) { append(c) }
            withStyle(SpanStyle(color = dark)) { append(g(0x5D)) }
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(role = Role.Button, onClick = onLastCell)
    ) {
        Text(top, fontFamily = C64MonoFontFamily, fontSize = 16.sp, lineHeight = 16.sp, color = dark, softWrap = false)
        Text(middle, fontFamily = C64MonoFontFamily, fontSize = 16.sp, lineHeight = 16.sp, softWrap = false)
        Text(bottom, fontFamily = C64MonoFontFamily, fontSize = 16.sp, lineHeight = 16.sp, color = dark, softWrap = false)
    }
}

internal val RetroBlack = Color.Black
