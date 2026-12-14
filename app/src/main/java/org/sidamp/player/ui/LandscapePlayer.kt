package org.sidamp.player.ui

import org.sidamp.player.format.DisplayNames
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import androidx.compose.material.icons.filled.KeyboardArrowDown
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import org.sidamp.player.engine.VoiceTelemetry
import org.sidamp.player.format.PartMix
import org.sidamp.player.media.ActiveSongDetails
import org.sidamp.player.media.PlayableTrack
import org.sidamp.player.settings.LyricColorMode
import org.sidamp.player.settings.LyricFontMode
import org.sidamp.player.settings.LyricStyle

/** The four landscape modes, in swipe order. */
internal enum class LandscapeMode { PICTURE, TITLE_CARD, LYRICS, KEYBOARD }

private val InfoLabel = Color(0xFF8F8F8F)
private val TimeGrey = Color(0xFF9E9E9E)
private val VoiceColors = listOf(
    Color(0xFFC46C71), Color(0xFFEDF171), Color(0xFF706DEB),
    Color(0xFFFF9E9E), Color(0xFFA9FF9F), Color(0xFF75CEC8)
)
/** With more than 2 SIDs, color by part (SID) so each of the 8 parts is told apart. */
private val PartColors = listOf(
    Color(0xFFC46C71), Color(0xFFEDF171), Color(0xFF706DEB), Color(0xFFA9FF9F),
    Color(0xFF75CEC8), Color(0xFFDD8855), Color(0xFFB07FD9), Color(0xFFFFFFFF)
)
private val NoteNames = listOf("C-", "C#", "D-", "D#", "E-", "F-", "F#", "G-", "G#", "A-", "A#", "B-")
private const val PAGER_MIDDLE = 10_000 // large page count so swiping wraps around both ways
private const val CONTROLS_HIDE_MS = 4_000L

/**
 * Full-screen landscape player: no app bars, no system bars, screen kept on while playing.
 * Swipe left/right changes the mode (the next one slides in under the finger); a tap shows or
 * hides the control bubble, which also hides itself after a few seconds.
 */
@Composable
internal fun LandscapePlayer(
    track: PlayableTrack?,
    details: ActiveSongDetails?,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    shuffleOn: Boolean,
    repeatMode: Int,
    liveLyricIndex: Int,
    liveVoices: List<VoiceTelemetry>,
    lyricFontMode: LyricFontMode,
    lyricColorMode: LyricColorMode,
    lyricStyle: LyricStyle,
    savedMode: String,
    onModeChange: (String) -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit = {},
    titleCase: Boolean = true,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    tempoStep: Int = org.sidamp.player.media.TEMPO_NORMAL,
    tempoPercent: Int = 100,
    onTempoStep: (Int) -> Unit = {}
) {
    FullScreenWhileShown(keepAwake = isPlaying)

    var hasLyrics by remember { mutableStateOf(false) }
    if (details != null) {
        hasLyrics = details.parsedWds?.let { it.hasDisplayableLyrics && !it.unsupportedPageFormat } == true
    }
    val modes = remember(hasLyrics) {
        LandscapeMode.entries.filter { it != LandscapeMode.LYRICS || hasLyrics }
    }
    // The mode the listener picked is the source of truth. The pager is endless, and lyrics come and go
    // with each song, so the list of modes changes length. Page -> mode goes through an offset that is
    // recomputed in the same frame the list changes, so the page on screen keeps showing the chosen mode:
    // no scrolling, no flash of another mode. Songs without lyrics show the title card in place of LYRICS,
    // without forgetting that lyrics were chosen.
    var chosenMode by rememberSaveable { mutableStateOf(savedMode) }
    val shownMode = modes.firstOrNull { it.name == chosenMode } ?: LandscapeMode.TITLE_CARD
    val pagerState = rememberPagerState(initialPage = PAGER_MIDDLE) { PAGER_MIDDLE * 2 }
    val offset = remember(modes) {
        Math.floorMod(modes.indexOf(shownMode) - pagerState.currentPage, modes.size)
    }
    fun modeAt(page: Int) = modes[Math.floorMod(page + offset, modes.size)]
    LaunchedEffect(pagerState, modes, offset) {
        var lastShown = modeAt(pagerState.settledPage)
        snapshotFlow { pagerState.settledPage }.collect { settled ->
            val mode = modeAt(settled)
            if (mode != lastShown) { // a swipe by the listener
                lastShown = mode
                chosenMode = mode.name
                onModeChange(mode.name)
            }
        }
    }

    var controlsVisible by remember { mutableStateOf(false) }
    var touchCount by remember { mutableIntStateOf(0) } // restarts the hide timer
    LaunchedEffect(controlsVisible, touchCount) {
        if (controlsVisible) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { controlsVisible = !controlsVisible; touchCount++ })
            }
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val mode = modeAt(page)
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                when {
                    details == null -> Text("READY.", fontFamily = C64MonoFontFamily, fontSize = sz(20), color = C64LightBlue)
                    mode == LandscapeMode.PICTURE -> PictureMode(track, details, positionMs, durationMs, titleCase)
                    mode == LandscapeMode.TITLE_CARD -> TitleCardMode(track, details)
                    mode == LandscapeMode.LYRICS -> LyricsMode(details, liveLyricIndex, lyricFontMode, lyricColorMode, lyricStyle)
                    else -> KeyboardMode(track, details, liveVoices, positionMs, durationMs)
                }
            }
        }

        AnimatedVisibility(visible = controlsVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            ControlOverlay(
                track = track,
                details = details,
                titleCase = titleCase,
                isPlaying = isPlaying,
                shuffleOn = shuffleOn,
                repeatMode = repeatMode,
                positionMs = positionMs,
                durationMs = durationMs,
                onAny = { touchCount++ },
                onHide = { controlsVisible = false },
                onPlayPause = onPlayPause,
                onPrev = onPrev,
                onNext = onNext,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onSeek = onSeek,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                tempoStep = tempoStep,
                tempoPercent = tempoPercent,
                onTempoStep = onTempoStep
            )
        }
    }
}

/** Hides the status and navigation bars while shown (an edge swipe shows them briefly). */
@Composable
private fun FullScreenWhileShown(keepAwake: Boolean) {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { insets?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(view, keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * Tap-for-controls, like Spotify and YouTube Music in landscape: the mode dims behind a dark layer, title and
 * artist top left, a hide button top right, the controls in the middle and the seek bar along the bottom.
 */
@Composable
private fun ControlOverlay(
    track: PlayableTrack?,
    details: ActiveSongDetails?,
    titleCase: Boolean,
    isPlaying: Boolean,
    shuffleOn: Boolean,
    repeatMode: Int,
    positionMs: Long,
    durationMs: Long,
    onAny: () -> Unit,
    onHide: () -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    tempoStep: Int,
    tempoPercent: Int,
    onTempoStep: (Int) -> Unit
) {
    val title = DisplayNames.show(details?.saxSong?.tags?.get("TI") ?: track?.title ?: "SIDAmp", titleCase)
    val artist = DisplayNames.show(details?.saxSong?.tags?.get("AR") ?: track?.artist ?: "", titleCase)
    Box(Modifier.fillMaxSize().background(Color(0xA6000000))) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = 28.dp, end = 16.dp, top = 18.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = sz(22), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (artist.isNotBlank()) Text(artist, fontSize = sz(15), color = ModernText2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Speed and favorite, as on Now Playing (testers missed them here).
            SpeedControlStrip(tempoStep, tempoPercent) { onAny(); onTempoStep(it) }
            IconButton(onClick = { onAny(); onToggleFavorite() }, modifier = Modifier.size(48.dp)) {
                Icon(
                    if (isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                    tint = if (!isFavorite) Color.White else if (LocalUiStyle.current.retro) C64LightRed else HeartRed,
                    modifier = Modifier.size(26.dp)
                )
            }
            IconButton(onClick = onHide, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Hide controls", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        if (LocalUiStyle.current.retro) {
            Box(Modifier.align(Alignment.Center)) {
                RetroControls(
                    isPlaying = isPlaying, shuffleOn = shuffleOn, repeatMode = repeatMode, twoRows = false, scale = 2f,
                    onPrev = { onAny(); onPrev() },
                    onPlay = { onAny(); if (!isPlaying) onPlayPause() },
                    onPause = { onAny(); if (isPlaying) onPlayPause() },
                    onNext = { onAny(); onNext() },
                    onEject = onHide,
                    onToggleShuffle = { onAny(); onToggleShuffle() },
                    onCycleRepeat = { onAny(); onCycleRepeat() }
                )
            }
        } else
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier.align(Alignment.Center)
        ) {
            IconButton(onClick = { onAny(); onToggleShuffle() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (shuffleOn) C64Yellow else ModernText2)
            }
            IconButton(onClick = { onAny(); onPrev() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(36.dp))
            }
            IconButton(
                onClick = { onAny(); onPlayPause() },
                modifier = Modifier.size(72.dp).clip(CircleShape),
                colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White, contentColor = Color.Black)
            ) {
                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (isPlaying) "Pause" else "Play", modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = { onAny(); onNext() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = { onAny(); onCycleRepeat() }, modifier = Modifier.size(48.dp)) {
                Icon(
                    if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = "Repeat",
                    tint = if (repeatMode != Player.REPEAT_MODE_OFF) C64Yellow else ModernText2
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 28.dp, vertical = 12.dp)
        ) {
            val total = if (durationMs > 0) durationMs else maxOf(positionMs, 1000L)
            Text(formatTime(positionMs), fontSize = sz(12), color = ModernText2)
            Slider(
                value = (positionMs.toFloat() / total).coerceIn(0f, 1f),
                onValueChange = { onAny(); onSeek((it * total).toLong()) },
                colors = SliderDefaults.colors(thumbColor = C64Yellow, activeTrackColor = C64Yellow, inactiveTrackColor = ModernTrack),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
            )
            Text(if (durationMs > 0) formatTime(durationMs) else "—", fontSize = sz(12), color = ModernText2)
        }
    }
}

private fun timeText(positionMs: Long, durationMs: Long) =
    "${formatTime(positionMs)} / ${formatTime(maxOf(durationMs, positionMs, 1000L))}"

// ---------------------------------------------------------------- 1: picture or song info

@Composable
private fun PictureMode(track: PlayableTrack?, details: ActiveSongDetails, positionMs: Long, durationMs: Long, titleCase: Boolean) {
    val tags = details.saxSong.tags
    val title = DisplayNames.show(tags["TI"] ?: track?.title ?: "SIDAmp", titleCase)
    val artist = DisplayNames.show(tags["AR"] ?: track?.artist ?: "", titleCase)
    // The song's picture (crop-byte square), or its generated C64-style cover.
    val art = details.squareArtBitmap ?: details.coverBitmap
    val parts = details.saxSong.declaredParts
    val meta = listOfNotNull(
        listOfNotNull(tags["AL"]?.let { DisplayNames.show(it, titleCase) }, tags["YR"]).joinToString(" · ").ifBlank { null },
        tags["AN"]?.let { "SID by ${DisplayNames.show(it, titleCase)}" },
        if (parts >= 2) "Stereo · $parts SIDs" else "Mono · 1 SID"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxSize().background(if (LocalUiStyle.current.retro) Color.Black else LandscapeBg).padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        Image(
            bitmap = art.asImageBitmap(),
            contentDescription = "Song picture",
            filterQuality = FilterQuality.None,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxHeight().aspectRatio(1f).clip(rs(12.dp))
        )
        Spacer(Modifier.width(44.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = sz(32), lineHeight = lh(38), fontWeight = FontWeight.Bold, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (artist.isNotBlank()) {
                Text(artist, fontSize = sz(19), color = ModernText2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
            Text(meta.joinToString("\n"), fontSize = sz(14), lineHeight = lh(21), color = ModernText3, modifier = Modifier.padding(top = 14.dp))
            val frac = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.padding(top = 26.dp).fillMaxWidth(0.8f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(ModernTrack)) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(C64Yellow))
            }
            Row(Modifier.fillMaxWidth(0.8f).padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(positionMs), fontSize = sz(12), color = ModernText2)
                Text(if (durationMs > 0) formatTime(durationMs) else "—", fontSize = sz(12), color = ModernText2)
            }
        }
    }
}

private val LandscapeBg = Color(0xFF12131C)

// ---------------------------------------------------------------- 2: the .MUS title card

@Composable
private fun TitleCardMode(track: PlayableTrack?, details: ActiveSongDetails) {
    C64PetsciiTitleCardBox(
        lines = details.musCredits,
        fallbackTitle = details.saxSong.tags["TI"] ?: track?.title ?: "SIDAMP",
        fallbackArtist = details.saxSong.tags["AR"] ?: track?.artist ?: "",
        partCount = details.saxSong.declaredParts,
        bordered = false,
        modifier = Modifier.fillMaxWidth(0.9f)
    )
}

// ---------------------------------------------------------------- 3: lyrics

@Composable
private fun LyricsMode(
    details: ActiveSongDetails,
    liveLyricIndex: Int,
    fontMode: LyricFontMode,
    colorMode: LyricColorMode,
    style: LyricStyle
) {
    val wds = details.parsedWds ?: return
    val listState = rememberLazyListState()
    LaunchedEffect(liveLyricIndex) {
        if (liveLyricIndex in 1..wds.lines.size) {
            listState.animateScrollToItem((liveLyricIndex - 3).coerceAtLeast(0))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(vertical = 20.dp), contentAlignment = Alignment.TopCenter) {
        val textWidth = maxWidth * 0.9f
        val cellSp = with(LocalDensity.current) { (textWidth / 41f).toSp() }
        Column(Modifier.width(textWidth), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = wds.title.ifBlank { details.saxSong.tags["TI"] ?: "" },
                fontFamily = C64MonoFontFamily,
                fontSize = cellSp,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth()
            )
            Box(Modifier.padding(top = 12.dp, bottom = 14.dp).fillMaxWidth().height(2.dp).background(Color(0xFF4A4A4A)))
            LazyColumn(
                state = listState,
                userScrollEnabled = false, // swipes belong to the mode pager
                verticalArrangement = Arrangement.spacedBy(if (fontMode == LyricFontMode.C64) 8.dp else 6.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(wds.lines) { idx, line ->
                    LyricRow(
                        line = line,
                        isCurrent = (idx + 1) == liveLyricIndex,
                        isPast = liveLyricIndex > 0 && (idx + 1) < liveLyricIndex,
                        fontMode = fontMode,
                        colorMode = colorMode,
                        style = style,
                        c64CellSp = cellSp
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 4: retro keyboard

@Composable
internal fun KeyboardMode(
    track: PlayableTrack?,
    details: ActiveSongDetails,
    voices: List<VoiceTelemetry>,
    positionMs: Long,
    durationMs: Long,
    /**
     * The portrait player's art box: no title line (the title is right under the art), keyboards across the whole
     * width with real piano proportions (white keys about 6 times as long as wide), centered (Chris, 2026-12-09).
     */
    portrait: Boolean = false
) {
    val song = details.saxSong
    val partNumbers = song.parts.keys.sorted()
    // Group voices by where their part plays: one keyboard per side (one only for mono).
    fun partOf(v: VoiceTelemetry) = partNumbers.getOrNull((v.voiceNumber - 1) / 3) ?: 1
    val sides: List<Pair<String, List<VoiceTelemetry>>> = if (partNumbers.size <= 1) {
        listOf("SID · VOICES 1-3" to voices)
    } else {
        val left = voices.filter { song.mixFor(partOf(it)) != PartMix.RIGHT }
        val right = voices.filter { song.mixFor(partOf(it)) == PartMix.RIGHT }
        val leftParts = partNumbers.filter { song.mixFor(it) != PartMix.RIGHT }
        val rightParts = partNumbers.filter { song.mixFor(it) == PartMix.RIGHT }
        val leftLabel = if (partNumbers.size == 2) "LEFT SID · VOICES 1-3" else "LEFT · PARTS ${leftParts.joinToString(" ")}"
        val rightLabel = if (partNumbers.size == 2) "RIGHT SID · VOICES 4-6" else "RIGHT · PARTS ${rightParts.joinToString(" ")}"
        listOf(leftLabel to left, rightLabel to right)
    }
    val title = (song.tags["TI"] ?: track?.title ?: "").uppercase()
    val byPart = partNumbers.size > 2
    val colorOf: (VoiceTelemetry) -> Color = { v ->
        if (byPart) PartColors[(partOf(v) - 1).coerceIn(0, PartColors.lastIndex)] else voiceColor(v.voiceNumber)
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().padding(horizontal = if (portrait) 14.dp else 40.dp, vertical = 16.dp),
        contentAlignment = if (portrait) Alignment.Center else Alignment.TopCenter
    ) {
        val kbHeight = if (portrait) {
            // 42 white keys (6 octaves) across the width; each key ~1:6, as on a real piano.
            (maxWidth / 42 * 6.2f).coerceAtMost((maxHeight - 50.dp * sides.size) / sides.size)
        } else ((maxHeight - 90.dp) / sides.size - 40.dp).coerceIn(48.dp, 120.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (portrait) 18.dp else 12.dp)) {
            if (!portrait) Text(
                "$title  ·  ${timeText(positionMs, durationMs)}",
                fontFamily = C64MonoFontFamily, fontSize = sz(13), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            sides.forEach { (label, sideVoices) ->
                Column(Modifier.fillMaxWidth()) {
                    Text(label, fontFamily = C64MonoFontFamily, fontSize = sz(11), color = InfoLabel)
                    Spacer(Modifier.height(6.dp))
                    PianoKeys(sideVoices, colorOf, Modifier.fillMaxWidth().height(kbHeight))
                    Spacer(Modifier.height(6.dp))
                    // One line, never squeezed: with 2 SIDs all voices are listed; with more, only the
                    // voices sounding right now (so 12 voices a side can't push the other keyboard away).
                    val shown = if (byPart) sideVoices.filter { it.gateOn && it.semitone >= 0 } else sideVoices
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.height(16.dp).horizontalScroll(rememberScrollState(), enabled = false)
                    ) {
                        shown.forEach { v ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(10.dp).background(colorOf(v)))
                                Text(
                                    (if (byPart) "P${partOf(v)} " else "V${v.voiceNumber} ") +
                                        if (v.gateOn && v.semitone >= 0) noteName(v.semitone) else "---",
                                    fontFamily = C64MonoFontFamily, fontSize = sz(11), maxLines = 1, softWrap = false,
                                    color = if (v.gateOn) C64LightGrey else InfoLabel
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun voiceColor(voiceNumber: Int) = VoiceColors[(voiceNumber - 1) % VoiceColors.size]

/** C64 Sidplayer style note name: "C-4", "A#4". Semitone 0 = C0. */
private fun noteName(semitone: Int) = NoteNames[semitone % 12] + (semitone / 12)

/** Six octaves, C1-B6. Keys light up in each sounding voice's color. */
@Composable
private fun PianoKeys(voices: List<VoiceTelemetry>, colorOf: (VoiceTelemetry) -> Color, modifier: Modifier) {
    Canvas(modifier.background(Color.Black)) {
        val firstSemitone = 12 // C1
        val octaves = 6
        val whitePattern = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        val whiteCount = octaves * 7
        val whiteW = size.width / whiteCount
        val blackW = whiteW * 0.62f
        val blackH = size.height * 0.62f
        val lit = HashMap<Int, Color>()
        voices.forEach { v -> if (v.gateOn && v.semitone >= 0) lit[v.semitone] = colorOf(v) }

        for (i in 0 until whiteCount) {
            val semitone = firstSemitone + (i / 7) * 12 + whitePattern[i % 7]
            drawRect(
                color = lit[semitone] ?: Color(0xFFDDDDDD),
                topLeft = Offset(i * whiteW, 0f),
                size = Size(whiteW - 2f, size.height)
            )
        }
        for (o in 0 until octaves) {
            for ((afterWhite, step) in listOf(0 to 1, 1 to 3, 3 to 6, 4 to 8, 5 to 10)) {
                val semitone = firstSemitone + o * 12 + step
                val x = (o * 7 + afterWhite + 1) * whiteW - blackW / 2 - 1f
                drawRect(
                    color = lit[semitone] ?: Color(0xFF111111),
                    topLeft = Offset(x, 0f),
                    size = Size(blackW, blackH)
                )
            }
        }
    }
}
