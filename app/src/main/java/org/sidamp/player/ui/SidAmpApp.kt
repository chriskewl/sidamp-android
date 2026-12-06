package org.sidamp.player.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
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

private enum class NavTab(val label: String) {
    PLAYLIST("Playlist"),
    NOW_PLAYING("Playing"),
    LYRICS("Lyrics"),
    SETTINGS("Config")
}

// Authentic rotating Easter-egg quips from C64 SIDAmp build_help.py BLURBS
private val C64_ABOUT_QUIPS = listOf(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SidAmpApp(
    repository: SongRepository,
    controller: MediaController?,
    onPickFolder: () -> Unit,
    onPickFile: () -> Unit
) {
    val tracks by repository.tracks.collectAsState()
    val config by repository.config.collectAsState()
    val activeDetails by repository.activeDetails.collectAsState()
    val liveLyricIdx by repository.liveLyricIndex.collectAsState()
    val liveVoices by repository.liveVoices.collectAsState()
    val tempoStep by repository.tempoStep.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var selectedTab by rememberSaveable { mutableStateOf(NavTab.NOW_PLAYING) }
    // Shared by portrait and landscape, so rotating keeps the picture / title card choice.
    var preferKoalaArt by rememberSaveable { mutableStateOf(true) }
    val isLandscape = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    var isPlaying by remember { mutableStateOf(false) }
    var shuffleOn by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableStateOf(Player.REPEAT_MODE_ALL) }
    var currentMediaId by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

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
    val hasLyricsAvailable = remember(activeDetails, currentTrack) {
        if (activeDetails != null && (currentTrack == null || activeDetails?.trackId == currentTrack.id)) {
            activeDetails?.parsedWds?.hasDisplayableLyrics == true
        } else {
            currentTrack?.hasLyrics == true
        }
    }
    // Grey out Lyrics tab when the current song has no lyrics UNLESS the user is already viewing the Lyrics section!
    val lyricsTabEnabled = (selectedTab == NavTab.LYRICS) || hasLyricsAvailable

    // Landscape: now-playing information only (no top bar, no tabs).
    if (isLandscape) {
        LandscapeNowPlaying(
            track = currentTrack,
            details = activeDetails,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            preferKoalaArt = preferKoalaArt,
            onToggleArt = { preferKoalaArt = !preferKoalaArt }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = C64Black),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SidAmpBoltIcon(size = 28.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Color.White)) { append("SID") }
                                withStyle(SpanStyle(color = C64Yellow)) { append("AMP") }
                            },
                            fontFamily = C64MonoFontFamily,
                            fontSize = 18.sp
                        )
                        Spacer(Modifier.width(10.dp))
                        AssistChip(
                            onClick = { selectedTab = NavTab.SETTINGS },
                            label = {
                                Text(
                                    if (config.sidModel == SidModel.MOS_6581) "6581" else "8580",
                                    fontFamily = C64MonoFontFamily,
                                    fontSize = 11.sp
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = C64Card,
                                labelColor = C64Cyan
                            )
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onPickFile) {
                        Icon(Icons.Default.Description, contentDescription = "Open .SAX / .MUS / .D64 File", tint = C64Cyan)
                    }
                    IconButton(onClick = onPickFolder) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "Add Music Folder", tint = C64Yellow)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = C64Surface) {
                NavigationBarItem(
                    selected = selectedTab == NavTab.PLAYLIST,
                    onClick = { selectedTab = NavTab.PLAYLIST },
                    icon = { Icon(Icons.Default.QueueMusic, contentDescription = null) },
                    label = { Text("Playlist") }
                )
                NavigationBarItem(
                    selected = selectedTab == NavTab.NOW_PLAYING,
                    onClick = { selectedTab = NavTab.NOW_PLAYING },
                    icon = { Icon(Icons.Default.Album, contentDescription = null) },
                    label = { Text("Playing") }
                )
                NavigationBarItem(
                    selected = selectedTab == NavTab.LYRICS,
                    enabled = lyricsTabEnabled,
                    onClick = { if (lyricsTabEnabled) selectedTab = NavTab.LYRICS },
                    icon = { Icon(Icons.Default.Lyrics, contentDescription = null) },
                    label = { Text("Lyrics") }
                )
                NavigationBarItem(
                    selected = selectedTab == NavTab.SETTINGS,
                    onClick = { selectedTab = NavTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Config") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(C64Black)
        ) {
            when (selectedTab) {
                NavTab.PLAYLIST -> PlaylistScreen(
                    tracks = tracks,
                    favorites = config.favorites,
                    currentMediaId = currentMediaId,
                    onSelectTrack = { index ->
                        if (controller != null) {
                            val pkg = context.packageName
                            val queue = tracks.map {
                                it.toMediaItem(packageName = pkg, isFavorite = it.id in config.favorites)
                            }
                            controller.setMediaItems(queue, index, 0L)
                            controller.prepare()
                            controller.play()
                            selectedTab = NavTab.NOW_PLAYING
                        }
                    },
                    onToggleFavorite = { id ->
                        scope.launch { repository.preferences.toggleFavorite(id) }
                    },
                    onPickFolder = onPickFolder,
                    onPickFile = onPickFile
                )

                NavTab.NOW_PLAYING -> NowPlayingScreen(
                    track = currentTrack,
                    details = activeDetails,
                    isPlaying = isPlaying,
                    shuffleOn = shuffleOn,
                    repeatMode = repeatMode,
                    isFavorite = currentMediaId != null && currentMediaId in config.favorites,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    tempoStep = tempoStep,
                    tempoPercent = (repository.tempoMultiplierForStep(tempoStep) * 100.0).toInt(),
                    liveVoices = liveVoices,
                    sidModel = config.sidModel,
                    preferKoalaArt = preferKoalaArt,
                    onToggleArt = { preferKoalaArt = !preferKoalaArt },
                    onOpenSongInfo = { selectedTab = NavTab.LYRICS },
                    onPlayPause = {
                        controller?.let {
                            if (it.playbackState == Player.STATE_IDLE) it.prepare()
                            if (it.isPlaying) it.pause() else it.play()
                        }
                    },
                    onPrev = { controller?.seekToPrevious() },
                    onNext = { controller?.seekToNext() },
                    onSeek = { ms -> controller?.seekTo(ms) },
                    onToggleShuffle = { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } },
                    onCycleRepeat = {
                        controller?.let {
                            it.repeatMode = when (it.repeatMode) {
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                                else -> Player.REPEAT_MODE_ALL
                            }
                        }
                    },
                    onToggleFavorite = {
                        val id = currentMediaId ?: tracks.firstOrNull()?.id
                        if (id != null) scope.launch { repository.preferences.toggleFavorite(id) }
                    },
                    onTempoStep = { repository.setTempoStep(it) }
                )

                NavTab.LYRICS -> LyricsAndInfoScreen(
                    details = activeDetails,
                    liveLyricIndex = liveLyricIdx,
                    lyricFontMode = config.lyricFontMode,
                    lyricColorMode = config.lyricColorMode,
                    lyricStyle = config.lyricStyle
                )

                NavTab.SETTINGS -> ConfigAndAboutScreen(
                    config = config,
                    onSelectSidModel = { scope.launch { repository.preferences.setSidModel(it) } },
                    onSelectClock = { scope.launch { repository.preferences.setClockPreference(it) } },
                    onStereoChange = { scope.launch { repository.preferences.setStereoSeparation(it) } },
                    onMonoMirrorChange = { scope.launch { repository.preferences.setMonoMirror(it) } },
                    onGapKillerModeChange = { scope.launch { repository.preferences.setGapKillerMode(it) } },
                    onLyricFontModeChange = { scope.launch { repository.preferences.setLyricFontMode(it) } },
                    onLyricColorModeChange = { scope.launch { repository.preferences.setLyricColorMode(it) } },
                    onLyricStyleChange = { scope.launch { repository.preferences.setLyricStyle(it) } }
                )
            }
        }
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
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.Black),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(2.dp, C64LightBlue, RoundedCornerShape(8.dp))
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
                    lines.forEach { row ->
                        Text(
                            text = renderC64PetsciiRow(row),
                            style = tightStyle,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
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

@Composable
private fun PlaylistScreen(
    tracks: List<PlayableTrack>,
    favorites: Set<String>,
    currentMediaId: String?,
    onSelectTrack: (Int) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPickFolder: () -> Unit,
    onPickFile: () -> Unit
) {
    var filterFavoritesOnly by rememberSaveable { mutableStateOf(false) }
    val displayed = remember(tracks, favorites, filterFavoritesOnly) {
        if (filterFavoritesOnly) tracks.filter { it.id in favorites } else tracks
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !filterFavoritesOnly,
                onClick = { filterFavoritesOnly = false },
                label = { Text("All (${tracks.size})") }
            )
            FilterChip(
                selected = filterFavoritesOnly,
                onClick = { filterFavoritesOnly = true },
                label = { Text("Favorites (${tracks.count { it.id in favorites }})") }
            )
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = onPickFolder, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Folder", fontSize = 12.sp)
            }
            OutlinedButton(onClick = onPickFile, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(".SAX/.D64", fontSize = 12.sp)
            }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            itemsIndexed(displayed, key = { _, t -> t.id }) { _, track ->
                val active = track.id == currentMediaId
                val fav = track.id in favorites
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (active) Color(0xFF282C48) else C64Surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val masterIdx = tracks.indexOfFirst { it.id == track.id }
                            if (masterIdx >= 0) onSelectTrack(masterIdx)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                color = if (active) C64Yellow else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${track.artist} • ${track.folderLabel}",
                                color = C64LightGrey,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BadgePill(
                                    text = if (track.isSax) ".SAX" else ".MUS",
                                    color = C64LightBlue
                                )
                                BadgePill(
                                    text = if (track.declaredParts >= 2) "${track.declaredParts}x SID STEREO" else "MONO",
                                    color = if (track.declaredParts >= 2) C64Cyan else C64LightGrey
                                )
                                if (track.hasLyrics) {
                                    BadgePill(text = "+WORDS", color = C64Yellow)
                                }
                            }
                        }
                        IconButton(onClick = { onToggleFavorite(track.id) }) {
                            Icon(
                                imageVector = if (fav) Icons.Default.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Favorite",
                                tint = if (fav) C64Yellow else C64LightGrey
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgePill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(text = text, color = color, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPlayingScreen(
    track: PlayableTrack?,
    details: ActiveSongDetails?,
    isPlaying: Boolean,
    shuffleOn: Boolean,
    repeatMode: Int,
    isFavorite: Boolean,
    positionMs: Long,
    durationMs: Long,
    tempoStep: Int,
    tempoPercent: Int,
    liveVoices: List<VoiceTelemetry>,
    sidModel: SidModel,
    preferKoalaArt: Boolean,
    onToggleArt: () -> Unit,
    onOpenSongInfo: () -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTempoStep: (Int) -> Unit
) {
    var showKeyboardVisualizer by rememberSaveable { mutableStateOf(true) }
    var showSpeedControl by rememberSaveable { mutableStateOf(false) }
    val hasKoalaArt = details?.pictureBitmap != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (details != null) {
            if (hasKoalaArt && preferKoalaArt) {
                Image(
                    bitmap = details.pictureBitmap!!.asImageBitmap(),
                    contentDescription = "C64 Koala / Doodle Artwork",
                    filterQuality = FilterQuality.None,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .border(2.dp, C64LightBlue, RoundedCornerShape(8.dp))
                )
            } else {
                // Direct C64 40-column font Title Card rendering (replaces rasterized title-card image!)
                C64PetsciiTitleCardBox(
                    lines = details.musCredits,
                    fallbackTitle = details.saxSong.tags["TI"] ?: track?.title ?: "SIDAMP",
                    fallbackArtist = details.saxSong.tags["AR"] ?: track?.artist ?: "",
                    partCount = details.saxSong.declaredParts
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = details?.saxSong?.tags?.get("TI") ?: track?.title ?: "Ready to Play",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = C64Yellow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = details?.saxSong?.tags?.get("AR") ?: track?.artist ?: "Select a .SAX or .MUS track",
                    fontSize = 14.sp,
                    color = C64Cyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasKoalaArt) {
                IconButton(onClick = onToggleArt) {
                    Icon(
                        Icons.Default.Image,
                        contentDescription = "Toggle Koala Picture / C64 Title Card",
                        tint = if (preferKoalaArt) C64Yellow else C64LightGrey
                    )
                }
            }
            IconButton(onClick = { showSpeedControl = !showSpeedControl }) {
                Icon(
                    Icons.Default.Speed,
                    contentDescription = "Tempo Speed",
                    // Yellow whenever the song is not at normal speed, so a changed tempo is never hidden.
                    tint = when {
                        tempoStep != 5 -> C64Yellow
                        showSpeedControl -> C64Cyan
                        else -> C64LightGrey
                    }
                )
            }
            IconButton(onClick = { showKeyboardVisualizer = !showKeyboardVisualizer }) {
                Icon(
                    Icons.Default.Piano,
                    contentDescription = "Toggle C64 Keyboard View",
                    tint = if (showKeyboardVisualizer) C64Cyan else C64LightGrey
                )
            }
            IconButton(onClick = onOpenSongInfo) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = "Song Info & .SAX Tags",
                    tint = C64LightGrey
                )
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    if (isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) C64Yellow else C64LightGrey
                )
            }
        }

        if (showKeyboardVisualizer) {
            Spacer(Modifier.height(8.dp))
            C64VoiceKeyboardView(voices = liveVoices)
        }

        Spacer(Modifier.height(8.dp))

        val safeTotal = maxOf(durationMs, positionMs, 1000L)
        Slider(
            value = (positionMs.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f),
            onValueChange = { frac -> onSeek((frac * safeTotal).toLong()) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(positionMs), fontFamily = C64MonoFontFamily, fontSize = 11.sp, color = Color.White)
            Text(
                "${sidModel.name.replace('_', ' ')} • ${details?.saxSong?.declaredParts ?: 1} SID" +
                    if (tempoStep != 5) " • SPEED $tempoPercent%" else "",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = C64LightGrey
            )
            Text(formatTime(safeTotal), fontFamily = C64MonoFontFamily, fontSize = 11.sp, color = Color.White)
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    Icons.Default.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffleOn) C64Yellow else C64LightGrey
                )
            }
            IconButton(onClick = onPrev) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
            }
            FilledIconButton(
                onClick = onPlayPause,
                modifier = Modifier.size(62.dp)
            ) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play / Pause",
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onCycleRepeat) {
                Icon(
                    if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = "Repeat Mode",
                    tint = if (repeatMode != Player.REPEAT_MODE_OFF) C64Yellow else C64LightGrey
                )
            }
        }

        if (showSpeedControl) {
            Spacer(Modifier.height(8.dp))
            SpeedControlStrip(
                tempoStep = tempoStep,
                tempoPercent = tempoPercent,
                onTempoStep = onTempoStep
            )
        }
    }
}

/**
 * Compact tempo control: - SPEED 100% +. Steps follow the C64 SIDAmp table (1..9, 5 = 100%).
 * Tapping the label returns to normal speed.
 */
@Composable
private fun SpeedControlStrip(tempoStep: Int, tempoPercent: Int, onTempoStep: (Int) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(C64Card)
            .padding(horizontal = 4.dp)
    ) {
        IconButton(onClick = { onTempoStep(tempoStep - 1) }, enabled = tempoStep > 1) {
            Icon(Icons.Default.Remove, contentDescription = "Slower")
        }
        Text(
            "SPEED $tempoPercent%",
            fontFamily = C64MonoFontFamily,
            fontSize = 13.sp,
            color = if (tempoStep == 5) Color.White else C64Yellow,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = tempoStep != 5) { onTempoStep(5) }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        IconButton(onClick = { onTempoStep(tempoStep + 1) }, enabled = tempoStep < 9) {
            Icon(Icons.Default.Add, contentDescription = "Faster")
        }
    }
}

/**
 * Landscape view: only the now-playing information. The Koala/Doodle picture with title and
 * artist, or the song's own title card. Tapping the picture or card switches between the two
 * when the song has a picture. Playback is controlled from the notification, headset or car.
 */
@Composable
private fun LandscapeNowPlaying(
    track: PlayableTrack?,
    details: ActiveSongDetails?,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    preferKoalaArt: Boolean,
    onToggleArt: () -> Unit
) {
    // Full screen: hide the status and navigation bars while this view is up. A swipe from an
    // edge shows them briefly; rotating back to portrait brings them back for good.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { insets?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    // Keep the screen awake while a song plays in this view; let it sleep when paused.
    DisposableEffect(view, isPlaying) {
        view.keepScreenOn = isPlaying
        onDispose { view.keepScreenOn = false }
    }

    val title = details?.saxSong?.tags?.get("TI") ?: track?.title ?: "SIDAMP"
    val artist = details?.saxSong?.tags?.get("AR") ?: track?.artist ?: ""
    val hasArt = details?.pictureBitmap != null
    val toggleMod = if (hasArt) Modifier.clickable { onToggleArt() } else Modifier
    val timeText = "${formatTime(positionMs)} / ${formatTime(maxOf(durationMs, positionMs, 1000L))}"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(C64Black)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        if (details == null) {
            Text("READY.", fontFamily = C64MonoFontFamily, fontSize = 20.sp, color = C64LightBlue)
        } else if (hasArt && preferKoalaArt) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize()) {
                Image(
                    bitmap = details.pictureBitmap!!.asImageBitmap(),
                    contentDescription = "C64 Koala / Doodle Artwork",
                    filterQuality = FilterQuality.None,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .border(2.dp, C64LightBlue, RoundedCornerShape(8.dp))
                        .then(toggleMod)
                )
                Spacer(Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                        color = C64Yellow, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (artist.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(artist, fontSize = 22.sp, color = C64Cyan, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(timeText, fontFamily = C64MonoFontFamily, fontSize = 16.sp, color = C64LightGrey)
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                C64PetsciiTitleCardBox(
                    lines = details.musCredits,
                    fallbackTitle = title,
                    fallbackArtist = artist,
                    partCount = details.saxSong.declaredParts,
                    modifier = Modifier.fillMaxWidth(0.8f).then(toggleMod)
                )
                Spacer(Modifier.height(16.dp))
                Text(timeText, fontFamily = C64MonoFontFamily, fontSize = 16.sp, color = C64LightGrey)
            }
        }
    }
}

@Composable
private fun C64VoiceKeyboardView(voices: List<VoiceTelemetry>) {
    val voiceColors = listOf(
        Color(0xFF813338), C64Yellow, Color(0xFF2E2C9B),
        Color(0xFFC46C71), Color(0xFFA9FF9F), C64LightBlue
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = C64Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(8.dp)) {
            Text(
                "VOICE MONITOR (C1–B6)",
                fontSize = 10.sp,
                fontFamily = C64MonoFontFamily,
                color = C64LightGrey
            )
            Spacer(Modifier.height(4.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .background(Color(0xFF0E0F18))
            ) {
                val totalSemitones = 72
                val keyW = size.width / totalSemitones
                val blackPattern = setOf(1, 3, 6, 8, 10)

                for (s in 0 until totalSemitones) {
                    val isBlack = (s % 12) in blackPattern
                    drawRect(
                        color = if (isBlack) Color(0xFF1A1C2A) else Color(0xFF343850),
                        topLeft = Offset(s * keyW, 0f),
                        size = Size((keyW - 1f).coerceAtLeast(1f), if (isBlack) size.height * 0.6f else size.height)
                    )
                }

                voices.forEachIndexed { idx, v ->
                    if (v.gateOn && v.semitone >= 12) {
                        val slot = (v.semitone - 12).coerceIn(0, totalSemitones - 1)
                        val col = voiceColors[idx % voiceColors.size]
                        drawRect(
                            color = col,
                            topLeft = Offset(slot * keyW, 0f),
                            size = Size(keyW.coerceAtLeast(3f), size.height)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsAndInfoScreen(
    details: ActiveSongDetails?,
    liveLyricIndex: Int,
    lyricFontMode: LyricFontMode,
    lyricColorMode: LyricColorMode,
    lyricStyle: LyricStyle
) {
    val hasLyrics = details?.parsedWds?.hasDisplayableLyrics == true
    var showTagsTab by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val wds = details?.parsedWds
    LaunchedEffect(liveLyricIndex, showTagsTab) {
        if (!showTagsTab && wds != null && liveLyricIndex in 1..wds.lines.size) {
            listState.animateScrollToItem((liveLyricIndex - 2).coerceAtLeast(0))
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showTagsTab,
                onClick = { showTagsTab = false },
                label = { Text("Karaoke Lyrics (.WDS)") },
                leadingIcon = { Icon(Icons.Default.Lyrics, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = showTagsTab,
                onClick = { showTagsTab = true },
                label = { Text("Song Info & .SAX Tags") },
                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }

        Spacer(Modifier.height(8.dp))

        if (!showTagsTab) {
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
                    Text(
                        "NO LYRICS FOR THIS SONG",
                        fontFamily = C64MonoFontFamily,
                        fontSize = 13.sp,
                        color = C64LightGrey
                    )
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
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (details != null) {
                    val clockLabel = when (details.saxSong.videoClock) {
                        VideoClock.NTSC -> "NTSC (60 Hz / 1.023 MHz)"
                        VideoClock.PAL -> "PAL Crystal (60 Hz CIA / 0.985 MHz)"
                        VideoClock.UNKNOWN -> "Auto (60 Hz Sidplayer CIA)"
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(".SAX CONTAINER METADATA", color = C64Yellow, fontFamily = C64MonoFontFamily, fontSize = 13.sp)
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
                                InfoPair(SaxParser.TAG_LABELS[code] ?: code, value)
                            }
                            details.saxSong.writer?.let { InfoPair("Made With (WR)", it) }
                        }
                    }

                    if (details.musCredits.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "ORIGINAL .MUS PETSCII TITLE CARD",
                            color = C64Cyan,
                            fontFamily = C64MonoFontFamily,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        C64PetsciiTitleCardBox(
                            lines = details.musCredits,
                            fallbackTitle = "",
                            fallbackArtist = "",
                            partCount = details.saxSong.declaredParts
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricRow(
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
            else -> buildColoredOrMonoC64(line, colorMode, isPast = isPast && style == LyricStyle.HIGHLIGHT)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(3.dp))
                .padding(vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = annotated,
                style = tightStyle,
                maxLines = 1,
                softWrap = false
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
                    val c = if (isPast && style == LyricStyle.HIGHLIGHT) C64LightGrey else LyricMonochromeWhite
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
            Text(
                text = textAnnotated,
                fontFamily = FontFamily.SansSerif,
                fontSize = 16.sp,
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
            fontSize = 12.sp,
            modifier = Modifier.width(138.dp)
        )
        Text(
            text = value,
            color = Color.White,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun ConfigAndAboutScreen(
    config: SidAmpConfig,
    onSelectSidModel: (SidModel) -> Unit,
    onSelectClock: (ClockPreference) -> Unit,
    onStereoChange: (Float) -> Unit,
    onMonoMirrorChange: (Boolean) -> Unit,
    onGapKillerModeChange: (GapKillerMode) -> Unit,
    onLyricFontModeChange: (LyricFontMode) -> Unit,
    onLyricColorModeChange: (LyricColorMode) -> Unit,
    onLyricStyleChange: (LyricStyle) -> Unit
) {
    val context = LocalContext.current
    var quipIndex by remember { mutableIntStateOf((C64_ABOUT_QUIPS.indices).random()) }
    val (quipText, quipColorIdx) = C64_ABOUT_QUIPS[quipIndex]

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. SID Chip Model Selection (6581 vs 8580)
        Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "SID CHIP MODEL (6581 VS 8580)",
                    color = C64Yellow,
                    fontFamily = C64MonoFontFamily,
                    fontSize = 13.sp
                )
                SidModel.entries.forEach { model ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (config.sidModel == model) C64Card else Color.Transparent)
                            .clickable { onSelectSidModel(model) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.sidModel == model,
                            onClick = { onSelectSidModel(model) }
                        )
                        Column(Modifier.padding(start = 6.dp)) {
                            Text(model.label, fontWeight = FontWeight.Bold, color = Color.White)
                            Text(model.subtitle, fontSize = 12.sp, color = C64LightGrey)
                        }
                    }
                }
            }
        }

        // 2. Playback, Stereo & Smart Acoustic Gap Killer
        Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("PLAYBACK & STEREO", color = C64Cyan, fontFamily = C64MonoFontFamily, fontSize = 13.sp)

                Text("Stereo Separation (${(config.stereoSeparation * 100).toInt()}%)", fontSize = 13.sp)
                Slider(
                    value = config.stereoSeparation,
                    onValueChange = onStereoChange
                )

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mirror Mono Songs to 2nd SID")
                        Text("Dual-SID fullness for 3-voice .MUS songs", fontSize = 12.sp, color = C64LightGrey)
                    }
                    Switch(checked = config.monoMirrorSecondSid, onCheckedChange = onMonoMirrorChange)
                }

                HorizontalDivider(color = C64Card)
                Text("Gap Killer (End-of-Track Silence)", fontWeight = FontWeight.SemiBold)
                GapKillerMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onGapKillerModeChange(mode) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.gapKillerMode == mode,
                            onClick = { onGapKillerModeChange(mode) }
                        )
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(mode.label, fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
                            Text(mode.subtitle, fontSize = 11.sp, color = C64LightGrey)
                        }
                    }
                }

                HorizontalDivider(color = C64Card)
                Text("C64 Master Crystal Timing", fontWeight = FontWeight.SemiBold)
                ClockPreference.entries.forEach { pref ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectClock(pref) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = config.clockPreference == pref, onClick = { onSelectClock(pref) })
                        Text(pref.label, fontSize = 13.sp)
                    }
                }
            }
        }

        // 3. Lyrics Display Customization (C64 vs Modern Font, Monochrome White vs Original C64 Colors, Highlight Style)
        Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LYRICS DISPLAY", color = C64Yellow, fontFamily = C64MonoFontFamily, fontSize = 13.sp)

                Text("Lyric Font Style", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                LyricFontMode.entries.forEach { fm ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onLyricFontModeChange(fm) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = config.lyricFontMode == fm, onClick = { onLyricFontModeChange(fm) })
                        Text(fm.label, fontSize = 13.sp)
                    }
                }

                HorizontalDivider(color = C64Card)
                Text("Lyric Text Color", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                LyricColorMode.entries.forEach { cm ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onLyricColorModeChange(cm) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = config.lyricColorMode == cm, onClick = { onLyricColorModeChange(cm) })
                        Text(cm.label, fontSize = 13.sp)
                    }
                }

                HorizontalDivider(color = C64Card)
                Text("Karaoke Lyric Highlight Style", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                LyricStyle.entries.forEach { st ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onLyricStyleChange(st) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = config.lyricStyle == st, onClick = { onLyricStyleChange(st) })
                        Text(st.label, fontSize = 13.sp)
                    }
                }
            }
        }

        // 4. Authentic SIDAmp About, Greetz, Testers & Jerry Roth (Dr. J) Tribute!
        Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SidAmpBoltIcon(size = 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Color.White)) { append("SID") }
                                withStyle(SpanStyle(color = C64Yellow)) { append("AMP ") }
                                withStyle(SpanStyle(color = C64LightGrey)) { append("V1.0R2") }
                            },
                            fontFamily = C64MonoFontFamily,
                            fontSize = 15.sp
                        )
                        Text("CGSC SIDPLAYER FOR ANDROID & AUTO", fontFamily = C64MonoFontFamily, fontSize = 10.sp, color = C64LightBlue)
                    }
                }

                Text("BY CHRIS KEWL", fontFamily = C64MonoFontFamily, fontSize = 12.sp, color = Color.White)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(C64Card)
                        .clickable { openUrl("https://chriskewl.com") }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("INFO & UPDATES: ", fontFamily = C64MonoFontFamily, fontSize = 10.sp, color = C64LightGrey)
                    Text("CHRISKEWL.COM", fontFamily = C64MonoFontFamily, fontSize = 11.sp, color = C64Cyan)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = C64Cyan, modifier = Modifier.size(14.dp))
                }

                // Tappable rotating C64 Easter-Egg Quip Banner (all 10 quips from build_help.py!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF0E0F18))
                        .clickable { quipIndex = (quipIndex + 1) % C64_ABOUT_QUIPS.size }
                        .padding(10.dp)
                ) {
                    Text(
                        text = "“$quipText”",
                        fontFamily = C64MonoFontFamily,
                        fontSize = 11.sp,
                        color = c64Color(quipColorIdx)
                    )
                }

                HorizontalDivider(color = C64Card)
                Text("GREETZ", fontFamily = C64MonoFontFamily, fontSize = 12.sp, color = C64Yellow)
                CreditEntry("MR. MEESEEKS", 14, "Android & C64 Co-Dev, Engine, Mockups & Testing (\"Caaan do!\")")
                CreditEntry("CRAIG CHAMBERLAIN & COMPUTE!", 3, "The original Sidplayer and the .MUS, .STR and .WDS formats")
                CreditEntry("MARK DICKINSON", 13, "Creator of the Stereo Sidplayer, the inspiration for SIDAmp")
                CreditEntry("VANESSA EZEKOWITZ", 10, "Stereo Sidplayer decompilation")
                CreditEntry(
                    name = "PETER WEIGHILL",
                    colorIdx = 7,
                    desc = "Curator of the CGSC: C64MUSIC.CO.UK",
                    url = "https://www.c64music.co.uk",
                    onOpenUrl = ::openUrl
                )

                HorizontalDivider(color = C64Card)
                Text("IN MEMORIAM & SPECIAL TRIBUTE", fontFamily = C64MonoFontFamily, fontSize = 12.sp, color = C64Cyan)
                CreditEntry(
                    "JERRY ROTH (DR. J / DRJ5)",
                    7,
                    "Master Q-Link & Columbus Ohio SID Convention Sidranger — thank you for the timeless rock & roll SID arrangements that still light up every SID chip."
                )

                HorizontalDivider(color = C64Card)
                Text("THANKS TO THE TESTERS", fontFamily = C64MonoFontFamily, fontSize = 12.sp, color = C64Yellow)
                CreditEntry("SASIAH (MY LOVE)", 10, "AQUIETALCOVE.COM", "https://aquietalcove.com", ::openUrl)
                CreditEntry("SNOGPITCH", 7, "KEEP ON COMMODORING")
                CreditEntry("MIECES", 14, "MIECESWORLD.COM", "https://miecesworld.com", ::openUrl)
                CreditEntry("MONROEWORLD", 13, "MONROEWORLD.COM", "https://monroeworld.com", ::openUrl)
                CreditEntry("BOSBESSEN", 8, "Hardware & Disk Testing")

                Spacer(Modifier.height(2.dp))
                Text("...AND YOU, FOR LISTENING!", fontFamily = C64MonoFontFamily, fontSize = 11.sp, color = Color.White)
                Text(
                    "Free Software: GPL-3.0-or-later • Package: org.sidamp.player • Zero telemetry, zero ads.",
                    fontSize = 11.sp,
                    color = C64LightGrey
                )
            }
        }
    }
}

@Composable
private fun CreditEntry(
    name: String,
    colorIdx: Int,
    desc: String,
    url: String? = null,
    onOpenUrl: ((String) -> Unit)? = null
) {
    Column(
        modifier = if (url != null && onOpenUrl != null) {
            Modifier.fillMaxWidth().clickable { onOpenUrl(url) }.padding(vertical = 2.dp)
        } else {
            Modifier.fillMaxWidth().padding(vertical = 2.dp)
        }
    ) {
        Text(name, fontFamily = C64MonoFontFamily, fontSize = 11.sp, color = c64Color(colorIdx))
        Text(
            desc,
            fontSize = 12.sp,
            color = if (url != null) C64Cyan else C64LightGrey
        )
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%d:%02d".format(m, s)
}
