package org.sidamp.player.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.font.FontSynthesis
import org.sidamp.player.settings.AppTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.sidamp.player.engine.VoiceTelemetry
import org.sidamp.player.format.SaxParser
import org.sidamp.player.format.SidDate
import org.sidamp.player.format.VideoClock
import org.sidamp.player.format.WdsLyricLine
import org.sidamp.player.media.ActiveSongDetails
import org.sidamp.player.media.PlayableTrack
import org.sidamp.player.media.SongRepository
import org.sidamp.player.settings.ClockPreference
import org.sidamp.player.settings.GapKillerMode
import org.sidamp.player.settings.LyricColorMode
import org.sidamp.player.settings.LyricFontMode
import org.sidamp.player.settings.LyricStyle
import org.sidamp.player.settings.SidAmpConfig
import org.sidamp.player.settings.SidModel
import org.sidamp.player.settings.SongNameStyle

// Authentic rotating Easter-egg quips from C64 SIDAmp build_help.py BLURBS
internal val C64_ABOUT_QUIPS = listOf(
    "TWO SIDS ARE BETTER THAN ONE." to 7,
    "STEREO SINCE 1982, MORE OR LESS." to 14,
    "NO SIDS WERE HARMED IN THE MAKING." to 13,
    "SIDAMP: IT REALLY WHIPS THE LLAMA'S ASS!" to 7,
    "THE LLAMAS APPROVE THIS MESSAGE — GREETZ TO JEFF MINTER!" to 13,
    "ROADS? WHERE WE'RE GOING, WE DON'T NEED ROADS." to 8,
    "CIRCLE GETS THE SQUARE!" to 5,
    "EVERYTHING IS FINE. NOTHING IS RUINED." to 10,
    "COMPUTER OVER. VIRUS = VERY YES." to 10,
    "NOBODY — CALLS ME — CHICKEN!" to 8
)

@Composable
fun SidAmpApp(
    repository: SongRepository,
    controller: MediaController?,
    onPickFolder: () -> Unit,
    onPickFile: () -> Unit
) {
    val config by repository.config.collectAsState()
    val retro = config.appTheme == AppTheme.RETRO
    // White is the default text color everywhere (otherwise Text with no color falls back to black).
    CompositionLocalProvider(LocalUiStyle provides UiStyle(retro), LocalContentColor provides Color.White) {
        if (retro) {
            // Retro: every Text without a size of its own is 14 too (the default was Material's 16).
            ProvideTextStyle(LocalTextStyle.current.copy(fontFamily = C64MonoFontFamily, fontSynthesis = FontSynthesis.None, fontSize = RETRO_TEXT, lineHeight = 18.sp)) {
                SidAmpAppContent(repository, controller, onPickFolder, onPickFile)
            }
        } else {
            SidAmpAppContent(repository, controller, onPickFolder, onPickFile)
        }
    }
}

@Composable
private fun SidAmpAppContent(
    repository: SongRepository,
    controller: MediaController?,
    onPickFolder: () -> Unit,
    onPickFile: () -> Unit
) {
    val tracks by repository.tracks.collectAsState()
    val libraryReady by repository.libraryReady.collectAsState()
    val config by repository.config.collectAsState()
    val activeDetails by repository.activeDetails.collectAsState()
    val liveLyricIdx by repository.liveLyricIndex.collectAsState()
    val liveVoices by repository.liveVoices.collectAsState()
    val tempoStep by repository.tempoStep.collectAsState()
    val scope = rememberCoroutineScope()
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val context = LocalContext.current

    // Portrait: the Library is home; Now Playing opens over it; Settings and About are pages of their own.
    var page by rememberSaveable { mutableStateOf("library") }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var artView by rememberSaveable { mutableStateOf(ArtView.PICTURE) }
    var sheetTab by remember { mutableStateOf<SheetTab?>(null) }
    // Last landscape mode, kept across rotations.
    var landscapeMode by rememberSaveable { mutableStateOf(LandscapeMode.PICTURE.name) }
    val isLandscape = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    var isPlaying by remember { mutableStateOf(false) }
    var shuffleOn by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableStateOf(Player.REPEAT_MODE_ALL) }
    var currentMediaId by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    // The player's queue in play order (shuffled when shuffle is on), for Up next.
    var queueIds by remember { mutableStateOf<List<String>>(emptyList()) }
    DisposableEffect(controller) {
        val c = controller
        fun readQueue() {
            if (c != null) queueIds = List(c.mediaItemCount) { c.getMediaItemAt(it).mediaId }
        }
        readQueue()
        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = readQueue()
        }
        c?.addListener(listener)
        onDispose { c?.removeListener(listener) }
    }

    LaunchedEffect(controller) {
        while (true) {
            if (controller != null) {
                isPlaying = controller.isPlaying
                shuffleOn = controller.shuffleModeEnabled
                repeatMode = controller.repeatMode
                currentMediaId = controller.currentMediaItem?.mediaId
                positionMs = controller.currentPosition.coerceAtLeast(0L)
                durationMs = controller.duration.coerceAtLeast(0L)
            }
            delay(120L)
        }
    }

    val currentTrack = tracks.firstOrNull { it.id == currentMediaId } ?: tracks.firstOrNull()

    // Casting (Settings > Casting, off by default): look for TVs only while the app is on screen.
    val castHub = remember { org.sidamp.player.cast.CastHub.get(appContext) }
    val castState by castHub.state.collectAsState()
    var castSheet by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleStartEffect(config.castingEnabled) {
        if (config.castingEnabled) castHub.discovery.start() else castHub.discovery.stop()
        onStopOrDispose { castHub.discovery.stop() }
    }
    LaunchedEffect(castState.error) {
        castState.error?.let { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            castHub.clearError()
        }
    }

    // Startup: saved folders, disk images and files are reloading; the last song comes back after.
    if (!libraryReady) {
        LoadingLibraryScreen(songsFound = tracks.size)
        return
    }

    val onPlayPause: () -> Unit = {
        controller?.let {
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            if (it.isPlaying) it.pause() else it.play()
        }
    }
    val onPrev: () -> Unit = { controller?.seekToPrevious() }
    val onNext: () -> Unit = { controller?.seekToNext() }
    val onToggleShuffle: () -> Unit = { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    val onCycleRepeat: () -> Unit = {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                else -> Player.REPEAT_MODE_ALL
            }
        }
    }
    // The queue is the whole library (it follows the library); start at the song that was tapped.
    // Shuffle stays as it is unless asked (Shuffle all turns it on): tapping a song used to switch it off.
    /** Plays [track] with [list] as the queue: the Library view it was picked from (All Songs, Favorites, a folder...). */
    fun playTrack(track: PlayableTrack, shuffle: Boolean? = null, list: List<PlayableTrack> = tracks) {
        val c = controller ?: return
        val pkg = context.packageName
        val source = list.ifEmpty { tracks }
        val queue = source.map { it.toMediaItem(packageName = pkg, isFavorite = it.id in config.favorites) }
        val index = source.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        if (shuffle != null) c.shuffleModeEnabled = shuffle
        c.setMediaItems(queue, index, 0L)
        c.prepare()
        c.play()
    }
    val toggleFavorite: (String) -> Unit = { id -> scope.launch { repository.preferences.toggleFavorite(id) } }

    // Landscape: full-screen player (no top bar, no tabs). Swipe = mode, tap = controls.
    if (isLandscape) {
        LandscapePlayer(
            track = currentTrack,
            details = activeDetails,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            shuffleOn = shuffleOn,
            repeatMode = repeatMode,
            liveLyricIndex = liveLyricIdx,
            liveVoices = liveVoices,
            lyricFontMode = config.lyricFontMode,
            lyricColorMode = config.lyricColorMode,
            lyricStyle = config.lyricStyle,
            savedMode = landscapeMode,
            onModeChange = { landscapeMode = it },
            onPlayPause = onPlayPause,
            onPrev = onPrev,
            onNext = onNext,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onSeek = { ms -> controller?.seekTo(ms) },
            titleCase = config.songNameStyle == SongNameStyle.TITLE_CASE,
            isFavorite = currentTrack?.id?.let { it in config.favorites } == true,
            onToggleFavorite = { currentTrack?.id?.let { toggleFavorite(it) } },
            tempoStep = tempoStep,
            tempoPercent = Math.round(repository.tempoMultiplierForStep(tempoStep) * 100.0).toInt(),
            onTempoStep = { repository.setTempoStep(it) }
        )
        return
    }

    BackHandler(enabled = playerOpen || page != "library") {
        when {
            playerOpen -> playerOpen = false
            page == "about" -> page = "settings"
            else -> page = "library"
        }
    }

    Box(Modifier.fillMaxSize().background(ModernBg)) {
        when (page) {
            "settings" -> ModernSettingsScreen(
                config = config,
                onBack = { page = "library" },
                onOpenAbout = { page = "about" },
                onAddFolder = onPickFolder,
                onRescan = { scope.launch { runCatching { repository.rescanLibrary() } } },
                scanning = repository.scanning.collectAsState().value,
                lastScan = repository.lastScan.collectAsState().value,
                tracks = tracks,
                savedFiles = repository.savedFiles.collectAsState().value,
                onRemoveSource = { uri, isFolder ->
                    scope.launch {
                        val result = runCatching { repository.removeSource(uri, isFolder) }
                        android.widget.Toast.makeText(
                            appContext,
                            result.fold(
                                { if (isFolder) "Folder removed" else "File removed" },
                                { "Couldn't remove it: ${it.javaClass.simpleName} ${it.message ?: ""}".trim() }
                            ),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                },
                onSidModel = { scope.launch { repository.preferences.setSidModel(it) } },
                onClock = { scope.launch { repository.preferences.setClockPreference(it) } },
                onStereo = { scope.launch { repository.preferences.setStereoSeparation(it) } },
                onVolume = { scope.launch { repository.preferences.setMasterVolume(it) } },
                onMonoMirror = { scope.launch { repository.preferences.setMonoMirror(it) } },
                onTvScreen = { t -> scope.launch { repository.preferences.setTvScreen(t) } },
                onScreensaverDouble = { d -> scope.launch { repository.preferences.setScreensaverDouble(d) } },
                onCasting = { on ->
                    scope.launch { repository.preferences.setCastingEnabled(on) }
                    if (!on) org.sidamp.player.cast.CastHub.get(appContext).disconnect()
                },
                onGapKiller = { scope.launch { repository.preferences.setGapKillerMode(it) } },
                onSongNames = { scope.launch { repository.preferences.setSongNameStyle(it) } },
                onLyricFont = { scope.launch { repository.preferences.setLyricFontMode(it) } },
                onLyricColor = { scope.launch { repository.preferences.setLyricColorMode(it) } },
                onLyricStyle = { scope.launch { repository.preferences.setLyricStyle(it) } },
                onTheme = { scope.launch { repository.preferences.setAppTheme(it) } },
                onCarCover = { scope.launch { repository.preferences.setCarCover(it) } },
                onNoPicture = { scope.launch { repository.preferences.setNoPictureCover(it) } }
            )
            "about" -> ModernAboutScreen(onBack = { page = "settings" })
            else -> ModernLibraryScreen(
                repository = repository,
                tracks = tracks,
                config = config,
                currentTrack = currentTrack,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                onPlayTrack = { t, list -> playTrack(t, list = list); playerOpen = true },
                // Shuffle plays only the songs in view (Favorites, a folder...), not the whole library.
                onShuffleAll = { list -> list.randomOrNull()?.let { playTrack(it, shuffle = true, list = list); playerOpen = true } },
                onToggleFavorite = toggleFavorite,
                onAddFolder = onPickFolder,
                onAddFile = onPickFile,
                onOpenSettings = { page = "settings" },
                onOpenPlayer = { playerOpen = true },
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrev = onPrev
            )
        }

        AnimatedVisibility(
            visible = playerOpen,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            ModernNowPlaying(
                track = currentTrack,
                details = activeDetails,
                config = config,
                isPlaying = isPlaying,
                shuffleOn = shuffleOn,
                repeatMode = repeatMode,
                isFavorite = currentTrack != null && currentTrack.id in config.favorites,
                positionMs = positionMs,
                durationMs = durationMs,
                tempoStep = tempoStep,
                tempoPercent = Math.round(repository.tempoMultiplierForStep(tempoStep) * 100.0).toInt(),
                liveVoices = liveVoices,
                artView = artView,
                onArtView = { artView = it },
                open = playerOpen,
                castEnabled = config.castingEnabled,
                castState = castState,
                onCast = { castSheet = true },
                onClose = { playerOpen = false },
                onOpenSheet = { sheetTab = it },
                onPlayPause = onPlayPause,
                onPrev = onPrev,
                onNext = onNext,
                onSeek = { ms -> controller?.seekTo(ms) },
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onToggleFavorite = { currentTrack?.let { toggleFavorite(it.id) } },
                onTempoStep = { repository.setTempoStep(it) },
                onToggleSidModel = {
                    scope.launch {
                        repository.preferences.setSidModel(
                            if (config.sidModel == SidModel.MOS_6581) SidModel.MOS_8580 else SidModel.MOS_6581
                        )
                    }
                }
            )
        }
    }

    if (castSheet) {
        CastSheet(
            castHub, shownName(currentTrack?.title ?: "", config),
            tvScreen = config.tvScreen,
            onTvScreen = { t -> scope.launch { repository.preferences.setTvScreen(t) } },
            lyricsC64 = config.lyricFontMode == org.sidamp.player.settings.LyricFontMode.C64,
            onLyricsC64 = { c64 ->
                scope.launch {
                    repository.preferences.setLyricFontMode(
                        if (c64) org.sidamp.player.settings.LyricFontMode.C64 else org.sidamp.player.settings.LyricFontMode.MODERN
                    )
                }
            }
        ) { castSheet = false }
    }

    sheetTab?.let { tab ->
        val sheetQueue = run {
            val byId = tracks.associateBy { it.id }
            queueIds.mapNotNull { byId[it] }.ifEmpty { tracks }
        }
        PlayerSheet(
            repository = repository,
            initialTab = tab,
            tracks = sheetQueue,
            queueSource = queueSourceLabel(sheetQueue, tracks, config.favorites),
            currentTrack = currentTrack,
            details = activeDetails,
            config = config,
            isPlaying = isPlaying,
            liveLyricIndex = liveLyricIdx,
            onDismiss = { sheetTab = null },
            // A song in Up next: jump to it in the queue as it stands (keeps the shuffled order).
            onPlayTrack = { t ->
                val at = queueIds.indexOf(t.id)
                val c = controller
                if (at >= 0 && c != null) { c.seekTo(at, 0L); c.play() } else playTrack(t)
            },
            onPlayPause = onPlayPause,
            onNext = onNext,
            onPrev = onPrev,
            onShuffle = onToggleShuffle,
            shuffleOn = shuffleOn,
            onLyricFont = { scope.launch { repository.preferences.setLyricFontMode(it) } }
        )
    }
}

/**
 * Renders an exact 40-column C64 PETSCII Title Card (up to 7 rows) directly using the bundled
 * 8x8 C64 TrueType font — crisp vector geometry at any screen width with zero bitmap scaling blur!
 */
@Composable
fun C64PetsciiTitleCardBox(
    lines: List<WdsLyricLine>,
    fallbackTitle: String,
    fallbackArtist: String,
    partCount: Int,
    modifier: Modifier = Modifier,
    bordered: Boolean = true
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.Black),
        shape = RoundedCornerShape(if (bordered) 8.dp else 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .then(if (bordered) Modifier.border(2.dp, C64LightBlue, RoundedCornerShape(8.dp)) else Modifier)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val boxWidth = maxWidth
            val density = LocalDensity.current
            // Fit 40 exact C64 8x8 character cells cleanly across the available width
            val cellSp = with(density) { (boxWidth / 40.5f).toSp() }
            val tightStyle = TextStyle(
                fontFamily = C64MonoFontFamily,
                fontSize = cellSp,
                lineHeight = cellSp,
                letterSpacing = 0.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both
                )
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (lines.isNotEmpty()) {
                    // Pixel-exact 40 x 8x8 grid (see PetsciiCardRenderer), scaled with sharp pixels.
                    val context = LocalContext.current
                    val card = remember(lines) { PetsciiCardRenderer.render(context, lines) }
                    Image(
                        bitmap = card.asImageBitmap(),
                        contentDescription = lines.joinToString(" ") { it.plainText.trim() },
                        filterQuality = FilterQuality.None,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(card.width.toFloat() / card.height)
                    )
                } else {
                    Text(
                        text = fallbackTitle.uppercase().take(38),
                        style = tightStyle.copy(color = C64Yellow),
                        maxLines = 1,
                        softWrap = false
                    )
                    if (fallbackArtist.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = fallbackArtist.uppercase().take(38),
                            style = tightStyle.copy(color = C64Cyan),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (partCount >= 2) "${partCount * 3}-VOICE STEREO SID" else "3-VOICE MONO SID",
                        style = tightStyle.copy(color = C64LightGrey),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

private fun renderC64PetsciiRow(line: WdsLyricLine) = buildAnnotatedString {
    if (line.spans.isEmpty()) {
        append(" ".repeat(40))
        return@buildAnnotatedString
    }
    for (sp in line.spans) {
        if (sp.c64Text.isEmpty()) continue
        // Reverse video is already baked into glyphs 128..255 of C64MonoFontFamily, so fg = C64 color, bg = Black!
        withStyle(SpanStyle(color = c64Color(sp.c64ColorIndex))) {
            append(sp.c64Text)
        }
    }
}

/**
 * Compact tempo control: - SPEED 100% +. 10% steps from 10% to 200% (step 10 = 100%).
 * Tapping the label returns to normal speed.
 */
@Composable
internal fun SpeedControlStrip(tempoStep: Int, tempoPercent: Int, onTempoStep: (Int) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(rs(20.dp))
            .background(C64Card)
            .padding(horizontal = 4.dp)
    ) {
        IconButton(onClick = { onTempoStep(tempoStep - 1) }, enabled = tempoStep > 1) {
            Icon(Icons.Default.Remove, contentDescription = "Slower")
        }
        Text(
            "Speed $tempoPercent%",
            fontFamily = C64MonoFontFamily,
            fontSize = sz(13),
            color = if (tempoStep == org.sidamp.player.media.TEMPO_NORMAL) Color.White else C64Yellow,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = tempoStep != org.sidamp.player.media.TEMPO_NORMAL) { onTempoStep(org.sidamp.player.media.TEMPO_NORMAL) }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        IconButton(onClick = { onTempoStep(tempoStep + 1) }, enabled = tempoStep < org.sidamp.player.media.TEMPO_STEPS) {
            Icon(Icons.Default.Add, contentDescription = "Faster")
        }
    }
}

/** The song's lyrics (.WDS), following the song: the current line scrolls into view. */
@Composable
internal fun LyricsList(
    details: ActiveSongDetails?,
    liveLyricIndex: Int,
    lyricFontMode: LyricFontMode,
    lyricColorMode: LyricColorMode,
    lyricStyle: LyricStyle
) {
    val hasLyrics = details?.parsedWds?.hasDisplayableLyrics == true
    val listState = rememberLazyListState()
    val wds = details?.parsedWds
    LaunchedEffect(liveLyricIndex) {
        if (wds != null && liveLyricIndex in 1..wds.lines.size) {
            listState.animateScrollToItem((liveLyricIndex - 2).coerceAtLeast(0))
        }
    }
    Column(Modifier.fillMaxSize()) {
            when {
                wds == null || !hasLyrics -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (details != null && details.musCredits.isNotEmpty()) {
                        C64PetsciiTitleCardBox(
                            lines = details.musCredits,
                            fallbackTitle = details.saxSong.tags["TI"] ?: "",
                            fallbackArtist = details.saxSong.tags["AR"] ?: "",
                            partCount = details.saxSong.declaredParts
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    Text("No lyrics for this song", fontSize = 15.sp, color = ModernText2)
                }
                wds.unsupportedPageFormat -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("PAGE-STYLE .WDS FORMAT NOT SUPPORTED", fontFamily = C64MonoFontFamily, fontSize = 12.sp, color = C64Yellow)
                }
                else -> {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val boxWidth = maxWidth
                        val density = LocalDensity.current
                        val c64CellSp = with(density) { (boxWidth / 41.5f).toSp() }

                        Column(Modifier.fillMaxSize()) {
                            if (wds.title.isNotBlank()) {
                                Text(
                                    text = wds.title,
                                    fontFamily = if (lyricFontMode == LyricFontMode.C64) C64MonoFontFamily else FontFamily.SansSerif,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (lyricFontMode == LyricFontMode.C64) c64CellSp else 16.sp,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                )
                            }
                            LazyColumn(
                                state = listState,
                                verticalArrangement = Arrangement.spacedBy(if (lyricFontMode == LyricFontMode.C64) 2.dp else 5.dp),
                                contentPadding = PaddingValues(vertical = 24.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(wds.lines) { idx, line ->
                                    val isCurrent = (idx + 1) == liveLyricIndex
                                    val isPast = liveLyricIndex > 0 && (idx + 1) < liveLyricIndex
                                    LyricRow(
                                        line = line,
                                        isCurrent = isCurrent,
                                        isPast = isPast,
                                        fontMode = lyricFontMode,
                                        colorMode = lyricColorMode,
                                        style = lyricStyle,
                                        c64CellSp = c64CellSp
                                    )
                                }
                            }
                        }
                    }
                }
            }
    }
}

/** Song info: the title card, then the metadata (tags and timing). */
@Composable
internal fun SongInfoList(details: ActiveSongDetails?) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (details != null) {
                    val clockLabel = when (details.saxSong.videoClock) {
                        VideoClock.NTSC -> "NTSC (60 Hz / 1.023 MHz)"
                        VideoClock.PAL -> "PAL Crystal (60 Hz CIA / 0.985 MHz)"
                        VideoClock.UNKNOWN -> "Auto (60 Hz Sidplayer CIA)"
                    }
                    // The title card first (Chris, 2026-12-14), then the metadata; neither name says .MUS or .SAX,
                    // since a song can come from either.
                    if (details.musCredits.isNotEmpty()) {
                        Text(
                            "PETSCII TITLE CARD",
                            color = C64Cyan,
                            fontFamily = C64MonoFontFamily,
                            fontSize = sz(12),
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        C64PetsciiTitleCardBox(
                            lines = details.musCredits,
                            fallbackTitle = "",
                            fallbackArtist = "",
                            partCount = details.saxSong.declaredParts
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("METADATA", color = C64Yellow, fontFamily = C64MonoFontFamily, fontSize = sz(13))
                            InfoPair("SID Parts", "${details.saxSong.declaredParts} (${details.saxSong.declaredParts * 3} Voices)")
                            InfoPair("Timing / Clock", clockLabel)
                            details.saxSong.lengthTicks?.let {
                                InfoPair("Duration", "${formatTime(details.saxSong.durationMs())} ($it LN ticks)")
                            }
                            details.saxSong.musicEndTicks?.let { InfoPair("ME Gapless End", "$it ticks") }
                            if (details.saxSong.mixBytes != null) {
                                val mixText = (1..8).filter { details.saxSong.parts.containsKey(it) }
                                    .joinToString("  ") { "$it:" + details.saxSong.mixFor(it).name.take(1) }
                                InfoPair("Mix (MX)", mixText)
                            }
                            for ((code, value) in details.saxSong.tags) {
                                val shown = if (code == "SD") SidDate.normalize(value)?.let { sd ->
                                    SidDate.display(sd) + if (SidDate.isSuspect(sd)) "  ⚠ before 1980" else ""
                                } ?: value else value
                                InfoPair(SaxParser.TAG_LABELS[code] ?: code, shown)
                            }
                            details.saxSong.writer?.let { InfoPair("Made With (WR)", it) }
                        }
                    }
                }
            }
}

@Composable
internal fun LyricRow(
    line: WdsLyricLine,
    isCurrent: Boolean,
    isPast: Boolean,
    fontMode: LyricFontMode,
    colorMode: LyricColorMode,
    style: LyricStyle,
    c64CellSp: androidx.compose.ui.unit.TextUnit
) {
    val isC64Font = (fontMode == LyricFontMode.C64)
    val bg = if (isCurrent && style == LyricStyle.REVERSE && !line.hasOwnReverse) C64Yellow else Color.Transparent

    if (isC64Font) {
        // Exact 40-column C64 grid rendering with bundled C64 PETSCII font
        val tightStyle = TextStyle(
            fontFamily = C64MonoFontFamily,
            fontSize = c64CellSp,
            lineHeight = c64CellSp,
            letterSpacing = 0.sp,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.Both
            )
        )
        val raw40 = line.c64FullLine.padEnd(40, ' ').take(40)
        val annotated = when {
            isCurrent && style == LyricStyle.HIGHLIGHT -> buildAnnotatedString {
                withStyle(SpanStyle(color = C64Yellow)) { append(raw40) }
            }
            isCurrent && style == LyricStyle.REVERSE && !line.hasOwnReverse -> buildAnnotatedString {
                withStyle(SpanStyle(color = Color.Black, background = C64Yellow)) { append(raw40) }
            }
            isCurrent && style == LyricStyle.MARKERS -> buildAnnotatedString {
                withStyle(SpanStyle(color = C64Yellow)) { append(">") }
                val middle = buildColoredOrMonoC64(line, colorMode, isPast = false)
                // Trim first and last padding cell to fit > and < cleanly in 40 columns
                append(middle.subSequence(1.coerceAtMost(middle.length), (middle.length - 1).coerceAtLeast(1)))
                withStyle(SpanStyle(color = C64Yellow)) { append("<") }
            }
            isCurrent && style == LyricStyle.LARGER -> {
                // The sung line, larger: trimmed so it fits (wrapping to a second row if it must).
                val full = buildColoredOrMonoC64(line, colorMode, isPast = false)
                val start = full.text.indexOfFirst { it != ' ' }.coerceAtLeast(0)
                val end = (full.text.indexOfLast { it != ' ' } + 1).coerceAtLeast(start)
                full.subSequence(start, end)
            }
            else -> buildColoredOrMonoC64(line, colorMode, isPast = isPast && style.dimsPast)
        }
        val larger = isCurrent && style == LyricStyle.LARGER
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(3.dp))
                .padding(vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = annotated,
                style = if (larger) tightStyle.copy(fontSize = c64CellSp * 1.4f, lineHeight = c64CellSp * 1.6f) else tightStyle,
                textAlign = TextAlign.Center,
                maxLines = if (larger) 2 else 1,
                softWrap = larger
            )
        }
    } else {
        // Clean Modern Sans-Serif lyric mode
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(4.dp))
                .padding(vertical = 3.dp, horizontal = 6.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            if (isCurrent && style == LyricStyle.MARKERS) {
                Text("> ", color = C64Yellow, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            val textAnnotated = when {
                isCurrent && style == LyricStyle.HIGHLIGHT -> buildAnnotatedString {
                    withStyle(SpanStyle(color = C64Yellow, fontWeight = FontWeight.Bold)) {
                        append(line.plainText.trim().ifBlank { " " })
                    }
                }
                isCurrent && style == LyricStyle.REVERSE && !line.hasOwnReverse -> buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.Black, fontWeight = FontWeight.Bold)) {
                        append(line.plainText.trim().ifBlank { " " })
                    }
                }
                colorMode == LyricColorMode.MONOCHROME_WHITE -> buildAnnotatedString {
                    val c = if (isPast && style.dimsPast) C64LightGrey else LyricMonochromeWhite
                    withStyle(SpanStyle(color = c)) {
                        append(line.plainText.trim().ifBlank { " " })
                    }
                }
                else -> buildAnnotatedString {
                    if (line.spans.isEmpty()) append(" ")
                    for (sp in line.spans) {
                        if (sp.modernText.isEmpty()) continue
                        val fg = if (sp.reverseVideo) Color.Black else c64Color(sp.c64ColorIndex)
                        val spanBg = if (sp.reverseVideo) c64Color(sp.c64ColorIndex) else Color.Transparent
                        withStyle(SpanStyle(color = fg, background = spanBg)) {
                            append(sp.modernText)
                        }
                    }
                }
            }
            val larger = isCurrent && style == LyricStyle.LARGER
            Text(
                text = textAnnotated,
                fontFamily = FontFamily.SansSerif,
                fontSize = if (larger) 22.sp else 16.sp,
                fontWeight = if (larger) FontWeight.Bold else null,
                lineHeight = if (larger) 28.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                textAlign = TextAlign.Center
            )
            if (isCurrent && style == LyricStyle.MARKERS) {
                Text(" <", color = C64Yellow, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}

private fun buildColoredOrMonoC64(
    line: WdsLyricLine,
    colorMode: LyricColorMode,
    isPast: Boolean
) = buildAnnotatedString {
    if (line.spans.isEmpty()) {
        append(" ".repeat(40))
        return@buildAnnotatedString
    }
    for (sp in line.spans) {
        if (sp.c64Text.isEmpty()) continue
        val col = when {
            colorMode == LyricColorMode.MONOCHROME_WHITE -> if (isPast) C64LightGrey else LyricMonochromeWhite
            else -> c64Color(sp.c64ColorIndex)
        }
        withStyle(SpanStyle(color = col)) {
            append(sp.c64Text)
        }
    }
}

@Composable
private fun InfoPair(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = "$label:",
            color = C64LightGrey,
            fontFamily = FontFamily.Monospace,
            fontSize = sz(12),
            modifier = Modifier.width(138.dp)
        )
        Text(
            text = value,
            color = Color.White,
            fontFamily = FontFamily.Monospace,
            fontSize = sz(12)
        )
    }
}

internal fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%d:%02d".format(m, s)
}

/** Shown at startup while saved folders, disk images and files reload. */
@Composable
private fun LoadingLibraryScreen(songsFound: Int) {
    Box(
        modifier = Modifier.fillMaxSize().background(C64Black),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SidAmpBoltIcon(size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Text("SID", fontFamily = C64MonoFontFamily, fontSize = sz(30), color = Color.White)
                Text("AMP", fontFamily = C64MonoFontFamily, fontSize = sz(30), color = C64Yellow)
            }
            Spacer(Modifier.height(28.dp))
            Text("CUEING UP YOUR SONGS...", fontFamily = C64MonoFontFamily, fontSize = sz(14), color = C64LightGrey)
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(
                color = C64Yellow,
                trackColor = Color(0xFF262838),
                modifier = Modifier.width(200.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (songsFound == 1) "1 SONG FOUND" else "$songsFound SONGS FOUND",
                fontFamily = C64MonoFontFamily,
                fontSize = sz(11),
                color = Color(0xFF8F8F8F)
            )
        }
    }
}

/** Where the queue came from, for Up Next's "From:" line: All Songs, Favorites, a folder or disk, or Picked Songs. */
internal fun queueSourceLabel(queue: List<PlayableTrack>, all: List<PlayableTrack>, favorites: Set<String>): String = when {
    queue.isEmpty() || queue.size == all.size -> "All Songs"
    queue.all { it.id in favorites } -> "Favorites"
    queue.map { it.folderLabel }.distinct().size == 1 -> queue.first().folderLabel.substringAfterLast('/')
    else -> "Picked Songs"
}
