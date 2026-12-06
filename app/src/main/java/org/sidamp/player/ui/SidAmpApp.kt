package org.sidamp.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import org.sidamp.player.format.WdsLyricLine
import org.sidamp.player.media.ActiveSongDetails
import org.sidamp.player.media.PlayableTrack
import org.sidamp.player.media.SongRepository
import org.sidamp.player.settings.ClockPreference
import org.sidamp.player.settings.LyricStyle
import org.sidamp.player.settings.SidAmpConfig
import org.sidamp.player.settings.SidModel

private enum class NavTab(val label: String) {
    PLAYLIST("Playlist"),
    NOW_PLAYING("Playing"),
    LYRICS("Lyrics"),
    SETTINGS("Config")
}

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

    var selectedTab by rememberSaveable { mutableStateOf(NavTab.NOW_PLAYING) }
    var isPlaying by remember { mutableStateOf(false) }
    var shuffleOn by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableStateOf(Player.REPEAT_MODE_ALL) }
    var currentMediaId by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    // Poll MediaController position smoothly while visible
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
            delay(150L)
        }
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
                                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                                    append("SID")
                                }
                                withStyle(SpanStyle(color = C64Yellow, fontWeight = FontWeight.ExtraBold)) {
                                    append("AMP")
                                }
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 20.sp
                        )
                        Spacer(Modifier.width(10.dp))
                        AssistChip(
                            onClick = { selectedTab = NavTab.SETTINGS },
                            label = {
                                Text(
                                    if (config.sidModel == SidModel.MOS_6581) "6581" else "8580",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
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
                    onClick = { selectedTab = NavTab.LYRICS },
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
                            val queue = tracks.map { it.toMediaItem(isFavorite = it.id in config.favorites) }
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
                    track = tracks.firstOrNull { it.id == currentMediaId } ?: tracks.firstOrNull(),
                    details = activeDetails,
                    isPlaying = isPlaying,
                    shuffleOn = shuffleOn,
                    repeatMode = repeatMode,
                    isFavorite = currentMediaId != null && currentMediaId in config.favorites,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    tempoStep = tempoStep,
                    liveVoices = liveVoices,
                    sidModel = config.sidModel,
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
                    lyricStyle = config.lyricStyle
                )

                NavTab.SETTINGS -> ConfigAndAboutScreen(
                    config = config,
                    onSelectSidModel = { scope.launch { repository.preferences.setSidModel(it) } },
                    onSelectClock = { scope.launch { repository.preferences.setClockPreference(it) } },
                    onStereoChange = { scope.launch { repository.preferences.setStereoSeparation(it) } },
                    onMonoMirrorChange = { scope.launch { repository.preferences.setMonoMirror(it) } },
                    onGaplessChange = { scope.launch { repository.preferences.setGapless(it) } },
                    onLyricStyleChange = { scope.launch { repository.preferences.setLyricStyle(it) } }
                )
            }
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
    liveVoices: List<VoiceTelemetry>,
    sidModel: SidModel,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Cover Art (Koala / Doodle PI or Dynamic PETSCII Title Card)
        if (details != null) {
            Image(
                bitmap = details.coverBitmap.asImageBitmap(),
                contentDescription = "C64 Song Artwork",
                filterQuality = FilterQuality.None, // Crisp nearest-neighbor C64 pixels!
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .border(2.dp, C64LightBlue, RoundedCornerShape(8.dp))
            )
        }

        Spacer(Modifier.height(12.dp))

        // Song Title & Artist + Favorite Star
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = details?.saxSong?.tags?.get("TI") ?: track?.title ?: "Ready to Play",
                    fontSize = 20.sp,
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
            IconButton(onClick = { showKeyboardVisualizer = !showKeyboardVisualizer }) {
                Icon(
                    Icons.Default.Piano,
                    contentDescription = "Toggle C64 Keyboard View",
                    tint = if (showKeyboardVisualizer) C64Cyan else C64LightGrey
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

        // Live C64 Multi-Voice Piano Keyboard Visualizer (matches SIDAmp F3 kbview!)
        if (showKeyboardVisualizer) {
            Spacer(Modifier.height(8.dp))
            C64VoiceKeyboardView(voices = liveVoices)
        }

        Spacer(Modifier.height(8.dp))

        // Scrubber / Progress Bar
        val safeTotal = durationMs.coerceAtLeast(1000L)
        Slider(
            value = (positionMs.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f),
            onValueChange = { frac -> onSeek((frac * safeTotal).toLong()) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(positionMs), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White)
            Text(
                "${sidModel.name.replace('_', ' ')} • ${details?.saxSong?.declaredParts ?: 1} SID",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = C64LightGrey
            )
            Text(formatTime(safeTotal), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White)
        }

        Spacer(Modifier.height(8.dp))

        // Transport Controls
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

        Spacer(Modifier.height(12.dp))

        // C64 SIDAmp Tempo Selector (Keys 1..9, 5 = 100%)
        Text(
            "TEMPO SPEED (5 = 100%)",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = C64LightGrey
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            for (step in 1..9) {
                FilterChip(
                    selected = tempoStep == step,
                    onClick = { onTempoStep(step) },
                    label = { Text("$step", fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                )
            }
        }
    }
}

@Composable
private fun C64VoiceKeyboardView(voices: List<VoiceTelemetry>) {
    val voiceColors = listOf(
        C64Yellow, C64Cyan, C64LightBlue, Color(0xFFA9FF9F), Color(0xFFC46C71), Color(0xFF8E3C97)
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = C64Surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(8.dp)) {
            Text(
                "VOICE MONITOR (C1–B6)",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = C64LightGrey
            )
            Spacer(Modifier.height(4.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(Color(0xFF0E0F18))
            ) {
                val totalSemitones = 72 // Octaves 1..6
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
    lyricStyle: LyricStyle
) {
    var showTagsTab by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val wds = details?.parsedWds
    LaunchedEffect(liveLyricIndex, showTagsTab) {
        if (!showTagsTab && wds != null && liveLyricIndex in 1..wds.lines.size) {
            listState.animateScrollToItem((liveLyricIndex - 1).coerceAtLeast(0))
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
                wds == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("NO LYRICS IN THIS SONG", fontFamily = FontFamily.Monospace, color = C64LightGrey)
                }
                wds.unsupportedPageFormat -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("PAGE-STYLE .WDS FORMAT NOT SUPPORTED", fontFamily = FontFamily.Monospace, color = C64Yellow)
                }
                else -> {
                    if (wds.title.isNotBlank()) {
                        Text(
                            text = wds.title,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        )
                    }
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(vertical = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(wds.lines) { idx, line ->
                            val isCurrent = (idx + 1) == liveLyricIndex
                            LyricRow(line = line, isCurrent = isCurrent, style = lyricStyle)
                        }
                    }
                }
            }
        } else {
            // Song Info & .SAX Tags + Original .MUS Liner Notes
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (details != null) {
                    Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(".SAX CONTAINER METADATA", color = C64Yellow, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            InfoPair("SID Parts", "${details.saxSong.declaredParts} (${details.saxSong.declaredParts * 3} Voices)")
                            InfoPair("Video Clock", details.saxSong.videoClock.name)
                            details.saxSong.lengthTicks?.let { InfoPair("LN Ticks", "$it ticks") }
                            details.saxSong.musicEndTicks?.let { InfoPair("ME Gapless End", "$it ticks") }
                            for ((code, value) in details.saxSong.tags) {
                                InfoPair(SaxParser.TAG_LABELS[code] ?: code, value)
                            }
                            details.saxSong.writer?.let { InfoPair("Packager (WR)", it) }
                        }
                    }

                    if (details.musCredits.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("ORIGINAL .MUS PETSCII CREDITS", color = C64Cyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                details.musCredits.forEach { cLine ->
                                    Text(
                                        text = renderColoredSpans(cLine),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricRow(line: WdsLyricLine, isCurrent: Boolean, style: LyricStyle) {
    val bg = if (isCurrent && style == LyricStyle.REVERSE && !line.hasOwnReverse) C64Yellow else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(4.dp))
            .padding(vertical = 3.dp, horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        if (isCurrent && style == LyricStyle.MARKERS) {
            Text("> ", color = C64Yellow, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        val textAnnotated = when {
            isCurrent && style == LyricStyle.HIGHLIGHT -> buildAnnotatedString {
                withStyle(SpanStyle(color = C64Yellow, fontWeight = FontWeight.ExtraBold)) {
                    append(line.plainText.ifBlank { " " })
                }
            }
            isCurrent && style == LyricStyle.REVERSE && !line.hasOwnReverse -> buildAnnotatedString {
                withStyle(SpanStyle(color = Color.Black, fontWeight = FontWeight.Bold)) {
                    append(line.plainText.ifBlank { " " })
                }
            }
            else -> renderColoredSpans(line)
        }
        Text(
            text = textAnnotated,
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        if (isCurrent && style == LyricStyle.MARKERS) {
            Text(" <", color = C64Yellow, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
    }
}

private fun renderColoredSpans(line: WdsLyricLine) = buildAnnotatedString {
    if (line.spans.isEmpty()) append(" ")
    for (sp in line.spans) {
        val fg = if (sp.reverseVideo) Color.Black else c64Color(sp.c64ColorIndex)
        val bg = if (sp.reverseVideo) c64Color(sp.c64ColorIndex) else Color.Transparent
        withStyle(SpanStyle(color = fg, background = bg)) {
            append(sp.text)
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
            modifier = Modifier.width(136.dp)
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
    onGaplessChange: (Boolean) -> Unit,
    onLyricStyleChange: (LyricStyle) -> Unit
) {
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
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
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

        // 2. Audio & Timing Preferences
        Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("PLAYBACK & STEREO", color = C64Cyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)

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

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Gapless End Cutoff (ME / gcheck)")
                        Text("Advance as soon as the last musical note finishes", fontSize = 12.sp, color = C64LightGrey)
                    }
                    Switch(checked = config.gaplessPlayback, onCheckedChange = onGaplessChange)
                }

                HorizontalDivider(color = C64Card)
                Text("Video Clock Timing", fontWeight = FontWeight.SemiBold)
                ClockPreference.entries.forEach { pref ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectClock(pref) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = config.clockPreference == pref, onClick = { onSelectClock(pref) })
                        Text(pref.label, fontSize = 13.sp)
                    }
                }

                HorizontalDivider(color = C64Card)
                Text("Karaoke Lyric Highlight Style", fontWeight = FontWeight.SemiBold)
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

        // 3. About & Open Source Credits (GPLv3 + Chris Kewl & Mr. Meeseeks)
        Card(colors = CardDefaults.cardColors(containerColor = C64Surface), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SidAmpBoltIcon(size = 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "ABOUT SIDAMP FOR ANDROID v1.0R1",
                        color = C64Yellow,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text("Package: org.sidamp.player", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = C64LightGrey)
                Text("Creator & Original C64 SIDAmp / .SAX Format: Chris Kewl", fontSize = 13.sp, color = Color.White)
                Text("Co-Developer (Android & Android Auto Port): Mr. Meeseeks (\"Caaan do!\")", fontSize = 13.sp, color = C64Cyan)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Free & Open Source Software licensed under the GNU General Public License v3.0 (GPLv3). " +
                        "Zero telemetry, zero ads, and full Android Auto support.",
                    fontSize = 12.sp,
                    color = C64LightGrey
                )
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%d:%02d".format(m, s)
}
