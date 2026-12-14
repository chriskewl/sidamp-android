package org.sidamp.player.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import kotlinx.coroutines.Job
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animate
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.offset
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import org.sidamp.player.media.SongCredits
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.LinearProgressIndicator
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import org.sidamp.player.R
import org.sidamp.player.engine.VoiceTelemetry
import org.sidamp.player.format.C64Bolt
import org.sidamp.player.format.DisplayNames
import org.sidamp.player.media.ActiveSongDetails
import org.sidamp.player.media.PlayableTrack
import org.sidamp.player.media.SongRepository
import org.sidamp.player.media.TrackSource
import org.sidamp.player.settings.AppTheme
import org.sidamp.player.settings.CarCover
import org.sidamp.player.settings.NoPictureCover
import org.sidamp.player.settings.ClockPreference
import org.sidamp.player.settings.GapKillerMode
import org.sidamp.player.settings.LyricColorMode
import org.sidamp.player.settings.LyricFontMode
import org.sidamp.player.settings.LyricStyle
import org.sidamp.player.settings.SidAmpConfig
import org.sidamp.player.settings.SidModel
import org.sidamp.player.settings.SongNameStyle

// ---------------------------------------------------------------- modern theme colors

// Backgrounds: SIDAmp navy in Modern, C64 black in Retro.
internal val ModernBg: Color @Composable get() = if (LocalUiStyle.current.retro) Color.Black else Color(0xFF0E0F15)
internal val ModernPlayerBg: Color @Composable get() = if (LocalUiStyle.current.retro) Color.Black else Color(0xFF1B1D33)
internal val ModernSheetBg: Color @Composable get() = if (LocalUiStyle.current.retro) Color.Black else Color(0xFF101119)
internal val ModernText2 = Color(0xFFB4B6C2)
internal val ModernText3 = Color(0xFF9A9CAB)
internal val ModernChip = Color(0x1FFFFFFF)
internal val ModernTrack = Color(0x33FFFFFF)
private val BoltShade = Color(0xFFC0782C)

/** The art view at the top of Now Playing: the same three views as landscape. */
enum class ArtView(val label: String) { PICTURE("Picture"), CARD("Card"), KEYS("Keys") }

/** The pull-up sheet's tabs. */
enum class SheetTab(val label: String) { UP_NEXT("Up Next"), LYRICS("Lyrics"), INFO("Info") }

private enum class LibraryFilter(val label: String) { ALL("All Songs"), FAVORITES("Favorites"), FOLDERS("Folders"), DISKS("Disks") }

internal fun shownName(name: String, config: SidAmpConfig) =
    DisplayNames.show(name, config.songNameStyle == SongNameStyle.TITLE_CASE)

// ---------------------------------------------------------------- small building blocks

/** The logo bolt: the clean bolt (A) in Modern, the C64 edition's pixel bolt in Retro. */
@Composable
internal fun ModernBolt(height: Dp) {
    if (LocalUiStyle.current.retro) {
        Canvas(Modifier.size(height)) {
            val px = size.width / 40f
            for (row in 0 until C64Bolt.HEIGHT) {
                val line = C64Bolt.ROWS[row]
                for (col in 0 until C64Bolt.WIDTH) {
                    val c = when (line[col]) { 'w' -> c64Color(1); 'y' -> c64Color(7); 'o' -> c64Color(8); else -> continue }
                    drawRect(c, topLeft = androidx.compose.ui.geometry.Offset(col * 2 * px, row * px), size = androidx.compose.ui.geometry.Size(2 * px, px))
                }
            }
        }
        return
    }
    Canvas(Modifier.size(width = height * 54f / 72f, height = height)) {
        val sx = size.width / 54f
        val sy = size.height / 72f
        fun bolt(dx: Float, dy: Float) = Path().apply {
            val pts = listOf(57f to 18f, 79f to 18f, 62f to 40f, 76f to 40f, 38f to 84f, 47f to 55f, 32f to 55f)
            pts.forEachIndexed { i, (x, y) ->
                val px = (x - 31f + dx) * sx
                val py = (y - 17f + dy) * sy
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        drawPath(bolt(4f, 4f), BoltShade)
        drawPath(bolt(0f, 0f), C64Yellow)
    }
}

@Composable
internal fun ModernWordmark(fontSizeSp: Int) {
    if (LocalUiStyle.current.retro) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White)) { append("SID") }
                withStyle(SpanStyle(color = C64Yellow)) { append("Amp") }
            },
            fontFamily = C64MonoFontFamily,
            fontSize = RETRO_TEXT
        )
        return
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White)) { append("SID") }
            withStyle(SpanStyle(color = C64Yellow)) { append("Amp") }
        },
        fontSize = fontSizeSp.sp,
        fontWeight = FontWeight.ExtraBold
    )
}

@Composable
private fun AddMenu(expanded: Boolean, onDismiss: () -> Unit, onAddFolder: () -> Unit, onAddFile: () -> Unit) {
    val retro = LocalUiStyle.current.retro
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text("Add a Music Folder") }, leadingIcon = if (retro) null else ({ Icon(Icons.Default.Folder, null) }),
            onClick = { onDismiss(); onAddFolder() })
        DropdownMenuItem(text = { Text("Add a File (.SAX, .MUS, Disk Image)") }, leadingIcon = if (retro) null else ({ Icon(Icons.Default.Save, null) }),
            onClick = { onDismiss(); onAddFile() })
    }
}

/** A Retro key label: the key in a cyan box, then its word (the C64 edition's style). */
@Composable
private fun RetroKey(key: String, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp)
    ) {
        Text(key, color = Color.Black, modifier = Modifier.background(C64Cyan).padding(horizontal = 4.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = C64LightGrey)
    }
}

@Composable
private fun RoundIconButton(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    iconSize: Dp = 24.dp,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun ModernChipButton(icon: ImageVector?, text: String, highlight: Boolean = false, onClick: (() -> Unit)?) {
    val retro = LocalUiStyle.current.retro
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .height(if (retro) 44.dp else 36.dp)
            .clip(rs(18.dp))
            // Retro: the word alone (yellow when on), like the mockup, so it takes less room.
            .then(if (retro) Modifier else Modifier.background(ModernChip))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = if (retro) 4.dp else 14.dp)
    ) {
        // Retro: text only (Material icons are not PETSCII).
        if (icon != null && !LocalUiStyle.current.retro) Icon(icon, contentDescription = null, tint = if (highlight) C64Yellow else Color.White, modifier = Modifier.size(18.dp))
        Text(text, color = if (highlight) C64Yellow else if (retro) ModernText2 else Color.White, fontSize = sz(13), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(rs(21.dp))
            .background(Color(0x14FFFFFF))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { opt ->
            val on = opt == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(rs(18.dp))
                    .background(if (on) Color.White else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(opt) }
            ) {
                Text(label(opt), color = if (on) Color.Black else Color.White, fontSize = sz(14), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** A square cover for lists: the song's picture, or its generated C64-style cover. */
@Composable
internal fun TrackThumb(repository: SongRepository, track: PlayableTrack, size: Dp, current: Boolean = false) {
    val bmp by produceState<Bitmap?>(null, track.id) { value = runCatching { repository.thumbnailFor(track) }.getOrNull() }
    Box(
        modifier = Modifier.size(size).clip(rs(6.dp)).background(ModernPlayerBg),
        contentAlignment = Alignment.Center
    ) {
        bmp?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                filterQuality = FilterQuality.None,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (current) {
            Box(Modifier.fillMaxSize().background(Color(0xA6000000)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.GraphicEq, contentDescription = "Now playing", tint = C64Yellow, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun TrackRow(
    repository: SongRepository,
    track: PlayableTrack,
    config: SidAmpConfig,
    current: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 4.dp)
    ) {
        TrackThumb(repository, track, 48.dp, current)
        Column(Modifier.weight(1f)) {
            Text(
                shownName(track.title, config),
                color = if (current) C64Yellow else Color.White,
                fontSize = sz(15),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildString {
                append(shownName(track.artist, config).ifBlank { track.folderLabel.substringAfterLast('/') })
                if (track.isSax && track.durationMs > 0) append(" · ").append(formatTime(track.durationMs))
            }
            Text(meta, color = ModernText2, fontSize = sz(13), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

// ---------------------------------------------------------------- Library (home)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ModernLibraryScreen(
    repository: SongRepository,
    tracks: List<PlayableTrack>,
    config: SidAmpConfig,
    currentTrack: PlayableTrack?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayTrack: (PlayableTrack, List<PlayableTrack>) -> Unit,
    onShuffleAll: (List<PlayableTrack>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onAddFolder: () -> Unit,
    onAddFile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit = {}
) {
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    var album by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortAz by rememberSaveable { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }

    fun isDisk(t: PlayableTrack) = t.source is TrackSource.DiskEntry
    val albums = remember(tracks, filter) {
        tracks.filter { if (filter == LibraryFilter.DISKS) isDisk(it) else !isDisk(it) }
            .groupBy { it.folderLabel }
            .toList()
    }
    val shown = remember(tracks, filter, album, query, sortAz, config.favorites) {
        var list = when {
            album != null -> tracks.filter { it.folderLabel == album }
            filter == LibraryFilter.FAVORITES -> tracks.filter { it.id in config.favorites }
            else -> tracks
        }
        if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            list = tracks.filter { q in it.title.lowercase() || q in it.artist.lowercase() || q in it.folderLabel.lowercase() }
        }
        if (sortAz) list.sortedBy { it.title.lowercase() } else list
    }

    Column(Modifier.fillMaxSize().background(ModernBg).statusBarsPadding()) {
        // Top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 4.dp)
        ) {
            if (searching) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search songs, artists, folders") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = ModernPlayerBg,
                        unfocusedContainerColor = ModernPlayerBg,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    shape = rs(24.dp),
                    modifier = Modifier.weight(1f)
                )
                RoundIconButton(Icons.Default.Close, "Close search") { searching = false; query = "" }
            } else {
                ModernBolt(22.dp)
                Spacer(Modifier.width(8.dp))
                ModernWordmark(21)
                Spacer(Modifier.weight(1f))
                if (!LocalUiStyle.current.retro) {
                    RoundIconButton(Icons.Default.Search, "Search") { searching = true }
                    Box {
                        RoundIconButton(Icons.Default.Add, "Add songs") { addMenu = true }
                        AddMenu(addMenu, { addMenu = false }, onAddFolder, onAddFile)
                    }
                    RoundIconButton(Icons.Default.Settings, "Settings", onClick = onOpenSettings)
                }
            }
        }
        // Retro: Find, Add and Settings as C64 keys on their own row between gray rules (as on the canvas).
        if (LocalUiStyle.current.retro && !searching) {
            Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(4.dp).background(RetroGrey))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            ) {
                RetroKey("F", "Find") { searching = true }
                Box {
                    RetroKey("+", "Add") { addMenu = true }
                    AddMenu(addMenu, { addMenu = false }, onAddFolder, onAddFile)
                }
                RetroKey("S", "Settings", onClick = onOpenSettings)
            }
            Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(4.dp).background(RetroGrey))
        }
        // While the folders are rescanned (at start, on coming back, or from Settings): say so.
        val scanning by repository.scanning.collectAsState()
        if (scanning) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                val found by repository.scanFound.collectAsState()
                Text(if (found > 0) "Updating library… $found songs" else "Updating library…", color = ModernText3, fontSize = sz(13))
                Spacer(Modifier.width(12.dp))
                LinearProgressIndicator(
                    color = C64Yellow, trackColor = ModernTrack,
                    modifier = Modifier.weight(1f).height(3.dp)
                )
            }
        }
        // Filter chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)
        ) {
            LibraryFilter.entries.forEach { f ->
                val on = f == filter && album == null
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(rs(17.dp))
                        .background(if (on) Color.White else Color.Transparent)
                        .then(if (on) Modifier else Modifier.border(1.dp, Color(0x33FFFFFF), rs(17.dp)))
                        .clickable(role = Role.Tab) { filter = f; album = null }
                        .padding(horizontal = 16.dp)
                ) {
                    Text(f.label, color = if (on) Color.Black else Color.White, fontSize = sz(14), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        val showAlbums = album == null && query.isBlank() && (filter == LibraryFilter.FOLDERS || filter == LibraryFilter.DISKS)
        Box(Modifier.weight(1f)) {
            if (showAlbums) {
                if (albums.isEmpty()) {
                    EmptyNote(if (filter == LibraryFilter.DISKS) "No disk images yet. Add a .D64 or .D81 with +." else "No folders yet. Add a music folder with +.")
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        items(albums, key = { it.first }) { (name, songs) ->
                            AlbumTile(repository, name, songs, isDisk = filter == LibraryFilter.DISKS) { album = name }
                        }
                    }
                }
            } else {
                Column {
                    if (album != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) {
                            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to ${filter.label}") { album = null }
                            Text(album!!.substringAfterLast('/'), fontSize = sz(18), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { sortAz = !sortAz }
                        ) {
                            if (!LocalUiStyle.current.retro) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, tint = ModernText2, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (sortAz) "A to Z" else "Folder Order", color = ModernText2, fontSize = sz(13), fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.weight(1f))
                        ModernChipButton(Icons.Default.Shuffle, "Shuffle", onClick = { onShuffleAll(shown) })
                    }
                    if (shown.isEmpty()) {
                        EmptyNote(if (filter == LibraryFilter.FAVORITES) "No favorites yet. Tap the star on a song." else "No songs found.")
                    } else {
                        LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                            items(shown, key = { it.id }) { track ->
                                var menu by remember { mutableStateOf(false) }
                                TrackRow(repository, track, config, current = track.id == currentTrack?.id, onClick = { onPlayTrack(track, shown) }) {
                                    Box {
                                        RoundIconButton(Icons.Default.MoreVert, "More options", tint = ModernText3, iconSize = 20.dp) { menu = true }
                                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                            val fav = track.id in config.favorites
                                            DropdownMenuItem(
                                                text = { Text(if (fav) "Remove from favorites" else "Add to favorites") },
                                                leadingIcon = { Icon(if (fav) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder, null) },
                                                onClick = { menu = false; onToggleFavorite(track.id) }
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
        if (currentTrack != null) {
            MiniPlayer(repository, currentTrack, config, isPlaying, positionMs, durationMs, onOpenPlayer, onPlayPause, onNext, onPrev)
        }
    }
}

@Composable
private fun EmptyNote(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = ModernText2, fontSize = sz(15))
    }
}

@Composable
private fun AlbumTile(repository: SongRepository, name: String, songs: List<PlayableTrack>, isDisk: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val four = (songs + songs + songs + songs).take(4)
        Column(Modifier.fillMaxWidth().aspectRatio(1f).clip(rs(10.dp))) {
            for (r in 0..1) Row(Modifier.weight(1f)) {
                for (c in 0..1) Box(Modifier.weight(1f).fillMaxSize()) {
                    val t = four[r * 2 + c]
                    val bmp by produceState<Bitmap?>(null, t.id) { value = runCatching { repository.thumbnailFor(t) }.getOrNull() }
                    bmp?.let {
                        Image(it.asImageBitmap(), null, filterQuality = FilterQuality.None, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        Text(name.substringAfterLast('/'), fontSize = sz(15), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            (if (isDisk) "Disk image · " else "") + if (songs.size == 1) "1 song" else "${songs.size} songs",
            fontSize = sz(13), color = ModernText2
        )
    }
}

@Composable
private fun MiniPlayer(
    repository: SongRepository,
    track: PlayableTrack,
    config: SidAmpConfig,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit
) {
    Column(
        Modifier
            .navigationBarsPadding()
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
            .clip(rs(12.dp))
            .background(ModernPlayerBg)
            .clickable(onClick = onOpen)
    ) {
        val frac = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0x26FFFFFF))) {
            Box(Modifier.fillMaxWidth(frac).height(2.dp).background(C64Yellow))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            TrackThumb(repository, track, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(shownName(track.title, config), color = Color.White, fontSize = sz(14), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(shownName(track.artist, config), fontSize = sz(12), color = ModernText2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Retro: no room for the buttons at one text size; tap the bar for the player.
            if (!LocalUiStyle.current.retro) {
                RoundIconButton(Icons.Default.SkipPrevious, "Previous", onClick = onPrev)
                RoundIconButton(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play", onClick = onPlayPause)
                RoundIconButton(Icons.Default.SkipNext, "Next", onClick = onNext)
            } else Spacer(Modifier.width(8.dp))
        }
    }
}

// ---------------------------------------------------------------- Now Playing

@Composable
internal fun ModernNowPlaying(
    track: PlayableTrack?,
    details: ActiveSongDetails?,
    config: SidAmpConfig,
    isPlaying: Boolean,
    shuffleOn: Boolean,
    repeatMode: Int,
    isFavorite: Boolean,
    positionMs: Long,
    durationMs: Long,
    tempoStep: Int,
    tempoPercent: Int,
    liveVoices: List<VoiceTelemetry>,
    artView: ArtView,
    onArtView: (ArtView) -> Unit,
    onClose: () -> Unit,
    onOpenSheet: (SheetTab) -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTempoStep: (Int) -> Unit,
    onToggleSidModel: () -> Unit,
    /** True while the player is meant to be showing (false while its close slide plays). */
    open: Boolean = true,
    castEnabled: Boolean = false,
    castState: org.sidamp.player.cast.CastState = org.sidamp.player.cast.CastState(),
    onCast: () -> Unit = {}
) {
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    val title = shownName(details?.saxSong?.tags?.get("TI") ?: track?.title ?: "SIDAmp", config)
    val artist = shownName(details?.saxSong?.tags?.get("AR") ?: track?.artist ?: "", config)
    val parts = details?.saxSong?.declaredParts ?: track?.declaredParts ?: 1

    // Swipe down anywhere to close, like the sheet: the player follows the finger; let go past
    // 120 dp (or flick down) and it closes, sliding on from where it is; otherwise it springs back.
    // The drag is read outside the offset, so moving the player never changes what the finger
    // reads (that feedback made it stutter), and nothing but a reopen resets it.
    val closeScope = rememberCoroutineScope()
    var dragDown by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val closeDistance = with(density) { 120.dp.toPx() }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val dragState = rememberDraggableState { dy -> dragDown = (dragDown + dy).coerceAtLeast(0f) }
    LaunchedEffect(open) {
        if (open) {
            settleJob?.cancel()
            dragDown = 0f
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            // The player lies over the Library: catch every tap here, so none reaches a song row underneath.
            .pointerInput(Unit) { detectTapGestures { } }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStarted = { settleJob?.cancel() },
                onDragStopped = { velocity ->
                    if (dragDown > closeDistance || (velocity > 1500f && dragDown > 0f)) {
                        onClose()
                    } else {
                        settleJob?.cancel()
                        settleJob = closeScope.launch {
                            animate(dragDown, 0f, animationSpec = spring()) { v, _ -> dragDown = v }
                        }
                    }
                }
            )
            .offset { IntOffset(0, dragDown.roundToInt()) }
            .background(ModernPlayerBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Handle at the top: only a sign that the player swipes down to minimize (no tap of its own,
        // so a swipe that starts on it goes to the player's swipe).
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
        ) {
            Box(Modifier.width(36.dp).height(4.dp).clip(rs(2.dp)).background(Color(0x4DFFFFFF)))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp)
        ) {
            RoundIconButton(Icons.Default.KeyboardArrowDown, "Close player", iconSize = 28.dp, onClick = onClose)
            Row(
                Modifier.clip(rs(18.dp)).background(ModernChip).padding(3.dp)
            ) {
                ArtView.entries.forEach { v ->
                    val on = v == artView
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(32.dp)
                            .clip(rs(16.dp))
                            .background(if (on) Color.White else Color.Transparent)
                            .clickable(role = Role.Tab) { onArtView(v) }
                            .padding(horizontal = 14.dp)
                    ) { Text(v.label, color = if (on) Color.Black else Color.White, fontSize = sz(13), fontWeight = FontWeight.SemiBold) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
            if (castEnabled) CastButton(castState, onCast)
            Box {
                RoundIconButton(Icons.Default.MoreVert, "More options") { moreMenu = true }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(text = { Text("Song info") }, leadingIcon = { Icon(Icons.Default.Info, null) },
                        onClick = { moreMenu = false; onOpenSheet(SheetTab.INFO) })
                    DropdownMenuItem(text = { Text(if (isFavorite) "Remove from favorites" else "Add to favorites") },
                        leadingIcon = { Icon(if (isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder, null) },
                        onClick = { moreMenu = false; onToggleFavorite() })
                }
            }
            }
        }

        // Art: picture (or cover), title card, or keyboard. It takes the room the rest leaves (up to the
        // full width), so the controls and the Up Next / Lyrics / Info tabs always fit.
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(1f)
                .clip(rs(10.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            when {
                details == null -> Text("Loading…", color = ModernText2)
                artView == ArtView.PICTURE -> Image(
                    bitmap = (details.squareArtBitmap ?: details.coverBitmap).asImageBitmap(),
                    contentDescription = "Song picture",
                    filterQuality = FilterQuality.None,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                artView == ArtView.CARD -> C64PetsciiTitleCardBox(
                    lines = details.musCredits,
                    fallbackTitle = details.saxSong.tags["TI"] ?: track?.title ?: "",
                    fallbackArtist = details.saxSong.tags["AR"] ?: track?.artist ?: "",
                    partCount = details.saxSong.declaredParts,
                    bordered = false
                )
                else -> Box(Modifier.fillMaxSize().padding(8.dp)) {
                    KeyboardMode(track, details, liveVoices, positionMs, durationMs, portrait = true)
                }
            }
        }
        }

        // Title, artist, favorite
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 14.dp)) {
            Column(Modifier.weight(1f).clickable(role = Role.Button) { onOpenSheet(SheetTab.INFO) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = Color.White, fontSize = sz(22), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Song info", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                if (artist.isNotBlank()) Text(artist, fontSize = sz(15), color = ModernText2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // The SID arranger, always credited: they made this rendition.
                val credit = details?.let { d ->
                    listOfNotNull(SongCredits.arranger(d)?.let { "SID by $it" }, SongCredits.sidDate(d)).joinToString(" · ")
                }.orEmpty()
                if (credit.isNotEmpty()) Text(credit, fontSize = sz(14), color = C64Yellow, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RoundIconButton(
                if (isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                if (isFavorite) "Remove from favorites" else "Add to favorites",
                tint = if (!isFavorite) ModernText2 else if (LocalUiStyle.current.retro) C64LightRed else HeartRed,
                onClick = onToggleFavorite
            )
        }

        // Chips: speed, SIDs, SID model (Retro: one PETSCII status box, like the C64 edition)
        if (LocalUiStyle.current.retro) {
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                RetroStatusBox(
                    listOfNotNull(
                        if (config.sidModel == SidModel.MOS_6581) "6581" else "8580", "$parts SID", "Speed $tempoPercent%"
                    )
                ) { showSpeed = !showSpeed }
            }
        } else
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            ModernChipButton(Icons.Default.Speed, "Speed $tempoPercent%", highlight = tempoStep != org.sidamp.player.media.TEMPO_NORMAL) { showSpeed = !showSpeed }
            ModernChipButton(Icons.Default.Equalizer, if (parts >= 2) "Stereo · $parts SIDs" else "Mono · 1 SID", onClick = null)
            ModernChipButton(null, "SID " + if (config.sidModel == SidModel.MOS_6581) "6581" else "8580", onClick = onToggleSidModel)
        }
        if (showSpeed) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SpeedControlStrip(tempoStep, tempoPercent, onTempoStep)
            }
        }

        // Seek bar
        val total = if (durationMs > 0) durationMs else maxOf(positionMs, 1000L)
        Slider(
            value = (positionMs.toFloat() / total).coerceIn(0f, 1f),
            onValueChange = { onSeek((it * total).toLong()) },
            colors = SliderDefaults.colors(thumbColor = C64Yellow, activeTrackColor = C64Yellow, inactiveTrackColor = ModernTrack),
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(positionMs), fontSize = sz(12), color = ModernText2)
            Text(if (durationMs > 0) formatTime(durationMs) else "—", fontSize = sz(12), color = ModernText2)
        }

        // Controls (Retro: the C64 edition's PETSCII buttons, in its order)
        if (LocalUiStyle.current.retro) {
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                RetroControls(
                    isPlaying = isPlaying, shuffleOn = shuffleOn, repeatMode = repeatMode, twoRows = true, scale = 2f,
                    onPrev = onPrev,
                    onPlay = { if (!isPlaying) onPlayPause() },
                    onPause = { if (isPlaying) onPlayPause() },
                    onNext = onNext,
                    onEject = onClose,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat
                )
            }
        } else
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            RoundIconButton(Icons.Default.Shuffle, "Shuffle", tint = if (shuffleOn) C64Yellow else ModernText2, iconSize = 22.dp, onClick = onToggleShuffle)
            RoundIconButton(Icons.Default.SkipPrevious, "Previous", iconSize = 36.dp, onClick = onPrev)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(72.dp).clip(rs(36.dp)).background(Color.White).clickable(role = Role.Button, onClick = onPlayPause)
            ) {
                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play", tint = Color.Black, modifier = Modifier.size(36.dp))
            }
            RoundIconButton(Icons.Default.SkipNext, "Next", iconSize = 36.dp, onClick = onNext)
            RoundIconButton(
                if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                "Repeat",
                tint = if (repeatMode != Player.REPEAT_MODE_OFF) C64Yellow else ModernText2,
                iconSize = 22.dp,
                onClick = onCycleRepeat
            )
        }

        // Tabs: tap one to open the sheet there.
        Column(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            Row(Modifier.fillMaxWidth()) {
                SheetTab.entries.forEach { tab ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f).height(48.dp).clickable(role = Role.Tab) { onOpenSheet(tab) }
                    ) {
                        Text(if (LocalUiStyle.current.retro) tab.label else tab.label.uppercase(), fontSize = sz(14), fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- the pull-up sheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSheet(
    repository: SongRepository,
    initialTab: SheetTab,
    tracks: List<PlayableTrack>,
    queueSource: String = "All Songs",
    currentTrack: PlayableTrack?,
    details: ActiveSongDetails?,
    config: SidAmpConfig,
    isPlaying: Boolean,
    liveLyricIndex: Int,
    onDismiss: () -> Unit,
    onPlayTrack: (PlayableTrack) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit = {},
    onShuffle: () -> Unit,
    shuffleOn: Boolean = false,
    onLyricFont: (LyricFontMode) -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    LaunchedEffect(initialTab) { tab = initialTab }
    // The sheet opens in its own window; measure the status bar and camera cutout here, in the app's window,
    // and keep the sheet's header below them.
    val topInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ModernSheetBg,
        dragHandle = null
    ) {
        Column(Modifier.fillMaxSize().background(ModernPlayerBg).padding(top = topInset)) {
            Column(Modifier.background(ModernPlayerBg).padding(top = 10.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp).clip(rs(2.dp)).background(Color(0x4DFFFFFF)))
                if (currentTrack != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
                        TrackThumb(repository, currentTrack, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(shownName(currentTrack.title, config), color = Color.White, fontSize = sz(15), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(shownName(currentTrack.artist, config), fontSize = sz(13), color = ModernText2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        // Retro: no buttons here; Now Playing has them (Chris, 2026-12-13).
                        if (!LocalUiStyle.current.retro) {
                            RoundIconButton(Icons.Default.SkipPrevious, "Previous", onClick = onPrev)
                            RoundIconButton(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play", onClick = onPlayPause)
                            RoundIconButton(Icons.Default.SkipNext, "Next", onClick = onNext)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    SheetTab.entries.forEach { t ->
                        val on = t == tab
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable(role = Role.Tab) { tab = t }
                        ) {
                            Text(if (LocalUiStyle.current.retro) t.label else t.label.uppercase(), color = if (on) Color.White else ModernText3, fontSize = sz(14), fontWeight = FontWeight.SemiBold)
                            if (on) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(C64Yellow))
                        }
                    }
                }
            }
            when (tab) {
                SheetTab.UP_NEXT -> {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp)) {
                        if (LocalUiStyle.current.retro) {
                            Text("From: $queueSource", fontSize = sz(14), color = ModernText2, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                        } else Column(Modifier.weight(1f)) {
                            Text("PLAYING FROM", fontSize = sz(12), color = ModernText3, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
                            Text(if (queueSource == "All Songs" || queueSource == "Favorites") "Library · $queueSource" else queueSource, fontSize = sz(15), fontWeight = FontWeight.SemiBold)
                        }
                        ModernChipButton(Icons.Default.Shuffle, "Shuffle", highlight = shuffleOn, onClick = onShuffle)
                    }
                    val start = tracks.indexOfFirst { it.id == currentTrack?.id }.coerceAtLeast(0)
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex = start)
                    // Follow the playing song: when the next one starts (or shuffle reorders the queue), scroll to it.
                    LaunchedEffect(currentTrack?.id, tracks.size, start) {
                        if (start in tracks.indices) listState.animateScrollToItem(start)
                    }
                    LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                        itemsIndexed(tracks, key = { _, t -> t.id }) { _, t ->
                            TrackRow(repository, t, config, current = t.id == currentTrack?.id, onClick = { onPlayTrack(t) }) { Spacer(Modifier.width(8.dp)) }
                        }
                    }
                }
                SheetTab.LYRICS -> {
                    // Retro has no Modern / C64 switch here: Retro is the C64 look (Chris, 2026-12-13).
                    if (!LocalUiStyle.current.retro) Row(Modifier.fillMaxWidth().padding(top = 12.dp, end = 16.dp), horizontalArrangement = Arrangement.End) {
                        Segmented(
                            options = listOf(LyricFontMode.MODERN, LyricFontMode.C64),
                            selected = config.lyricFontMode,
                            label = { if (it == LyricFontMode.C64) "C64" else "Modern" },
                            onSelect = onLyricFont,
                            modifier = Modifier.width(170.dp)
                        )
                    }
                    // A little room between the Modern / C64 switch and the song's title card.
                    Box(Modifier.weight(1f).padding(start = 8.dp, end = 8.dp, top = 14.dp)) {
                        LyricsList(details, liveLyricIndex, config.lyricFontMode, config.lyricColorMode, config.lyricStyle)
                    }
                    details?.saxSong?.tags?.get("SY")?.let {
                        Text("Lyrics synced by ${shownName(it, config)}", fontSize = sz(12), color = ModernText3, modifier = Modifier.padding(start = 24.dp, bottom = 16.dp))
                    }
                }
                SheetTab.INFO -> Box(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SongInfoList(details)
                }
            }
        }
    }
}

/** The C64's medium gray (color 12), for Retro descriptions and rules. */
private val RetroGrey = Color(0xFF7B7B7B)

// ---------------------------------------------------------------- Settings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModernSettingsScreen(
    config: SidAmpConfig,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    onAddFolder: () -> Unit,
    onRescan: () -> Unit,
    scanning: Boolean = false,
    lastScan: SongRepository.ScanResult? = null,
    tracks: List<PlayableTrack> = emptyList(),
    savedFiles: Set<String> = emptySet(),
    onRemoveSource: (uri: String, isFolder: Boolean) -> Unit = { _, _ -> },
    onSidModel: (SidModel) -> Unit,
    onClock: (ClockPreference) -> Unit,
    onStereo: (Float) -> Unit,
    onVolume: (Int) -> Unit = {},
    onMonoMirror: (Boolean) -> Unit,
    onGapKiller: (GapKillerMode) -> Unit,
    onSongNames: (SongNameStyle) -> Unit,
    onLyricFont: (LyricFontMode) -> Unit,
    onLyricColor: (LyricColorMode) -> Unit,
    onLyricStyle: (LyricStyle) -> Unit,
    onTheme: (AppTheme) -> Unit,
    onCarCover: (CarCover) -> Unit = {},
    onNoPicture: (NoPictureCover) -> Unit = {},
    onCasting: (Boolean) -> Unit = {},
    onTvScreen: (org.sidamp.player.settings.TvScreen) -> Unit = {},
    onScreensaverDouble: (Boolean) -> Unit = {}
) {
    // Settings is a short list; each row opens its own page (design canvas page "Settings (new)").
    var picker by remember { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(enabled = page != null) { page = null }
    val folderSummary = when (config.savedTreeUris.size) { 0 -> "Add a folder"; 1 -> "1 folder"; else -> "${config.savedTreeUris.size} folders" } +
        if (savedFiles.isNotEmpty()) " · ${savedFiles.size} single file${if (savedFiles.size == 1) "" else "s"}" else ""
    val title = when (page) {
        "library" -> "Library"; "sound" -> "Sound"; "look" -> "Look and Lyrics"
        "casting" -> "Casting"; "auto" -> "Android Auto and Lock Screen"; else -> "Settings"
    }
    Column(Modifier.fillMaxSize().background(ModernBg).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 60.dp).padding(start = 4.dp, end = 16.dp)) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = { if (page != null) page = null else onBack() })
            // Retro: 14 like all Retro text; a long title wraps to a second line instead of running off.
            if (LocalUiStyle.current.retro) Text(
                title, color = Color.Black, fontSize = RETRO_TEXT, lineHeight = 18.sp, maxLines = 2,
                modifier = Modifier.background(Color.White).padding(horizontal = 8.dp, vertical = 2.dp)
            )
            else Text(title, fontSize = sz(20), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            when (page) {
                null -> {
                    Spacer(Modifier.height(8.dp))
                    HubRow(Icons.Default.Folder, "Library",
                        folderSummary + if (tracks.isNotEmpty()) " · ${tracks.size} songs" else "") { page = "library" }
                    HubRow(Icons.Default.GraphicEq, "Sound",
                        "${if (config.sidModel == SidModel.MOS_6581) "6581" else "8580"} · Volume ${config.masterVolume}% · Stereo ${(config.stereoSeparation * 100).toInt()}%") { page = "sound" }
                    HubRow(Icons.Default.TextFields, "Look and Lyrics",
                        "${config.appTheme.label} Theme · ${if (config.lyricFontMode == LyricFontMode.C64) "C64" else "Modern"} Lyrics") { page = "look" }
                    HubRow(Icons.Default.Cast, "Casting",
                        if (config.castingEnabled) "On · ${config.tvScreen.label} on the TV" else "Off") { page = "casting" }
                    HubRow(Icons.Default.DirectionsCar, "Android Auto and Lock Screen",
                        "${config.carCover.label} · ${config.noPictureCover.label} when there's no picture") { page = "auto" }
                    HorizontalDivider(color = ModernTrack, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                    HubRow(Icons.Default.Info, "About SIDAmp", "Version ${appVersion()} · credits, thanks and source code", onClick = onOpenAbout)
                }
                "library" -> {
                    SectionLabel("Your Songs")
                    NavRow("Music Folders", folderSummary,
                        onClick = { if (config.savedTreeUris.isEmpty() && savedFiles.isEmpty()) onAddFolder() else picker = "folders" })
                    NavRow(
                        "Rescan Folders",
                        when {
                            scanning -> "Scanning…"
                            lastScan != null -> "${lastScan.songs} songs · ${lastScan.added} new · ${lastScan.removed} removed"
                            else -> "Find new songs and drop ones you deleted"
                        },
                        onClick = { if (!scanning) onRescan() }
                    )
                    SectionLabel("Names")
                    SegRow(
                        "Song Names", SongNameStyle.entries, config.songNameStyle, { it.label }, onSongNames,
                        // The example follows the choice.
                        if (config.songNameStyle == SongNameStyle.AS_WRITTEN)
                            "Names are shown as the file has them, so capitals stay: \"RUNNIN' DOWN A DREAM\". Files and title cards are never changed."
                        else
                            "Names in capitals are shown as \"Runnin' Down a Dream\". Files and title cards are never changed."
                    )
                }
                "sound" -> {
                    SectionLabel("The SID")
                    SegRow(
                        "SID Chip", listOf(SidModel.MOS_6581, SidModel.MOS_8580), config.sidModel,
                        { if (it == SidModel.MOS_6581) "6581" else "8580" }, onSidModel,
                        if (config.sidModel == SidModel.MOS_8580) "8580 (C64C, C128D): crisp filter, clean headroom."
                        else "6581 (original C64): warmer filter with grit."
                    )
                    SectionLabel("Machine Clock")
                    Text("Sidplayer runs at 60 calls a second either way; this sets the SID's pitch.",
                        fontSize = sz(13), color = ModernText2, modifier = Modifier.padding(horizontal = 20.dp))
                    ClockPreference.entries.forEach { c ->
                        RadioLine(clockLabel(c), clockDetail(c), c == config.clockPreference) { onClock(c) }
                    }
                    SectionLabel("Level and Stereo")
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Row { Text("Volume", fontSize = sz(16), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)); Text("${config.masterVolume}%", color = ModernText2) }
                        Slider(
                            value = config.masterVolume.toFloat(), onValueChange = { onVolume(it.toInt()) },
                            valueRange = 0f..100f, steps = 19,
                            colors = SliderDefaults.colors(thumbColor = C64Yellow, activeTrackColor = C64Yellow, inactiveTrackColor = ModernTrack)
                        )
                        Text("SIDAmp's own level, apart from the phone's volume: match SID songs to your other music.", fontSize = sz(12), color = ModernText3)
                    }
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Row { Text("Stereo Width", fontSize = sz(16), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)); Text("${(config.stereoSeparation * 100).toInt()}%", color = ModernText2) }
                        Slider(
                            value = config.stereoSeparation, onValueChange = onStereo,
                            colors = SliderDefaults.colors(thumbColor = C64Yellow, activeTrackColor = C64Yellow, inactiveTrackColor = ModernTrack)
                        )
                        Row { Text("Mono", fontSize = sz(12), color = ModernText3, modifier = Modifier.weight(1f)); Text("Full", fontSize = sz(12), color = ModernText3) }
                    }
                    SwitchRow("Mono Songs on Both SIDs", "A one-SID song plays through both speakers.", config.monoMirrorSecondSid, onMonoMirror)
                    SectionLabel("Song Endings")
                    GapKillerMode.entries.forEach { m ->
                        RadioLine(gapLabel(m), gapDetail(m), m == config.gapKillerMode) { onGapKiller(m) }
                    }
                }
                "look" -> {
                    SectionLabel("Theme")
                    SegRow(
                        "Theme", AppTheme.entries, config.appTheme, { it.label }, onTheme,
                        if (config.appTheme == AppTheme.RETRO) "The C64 font, C64 colors and the C64 edition's buttons."
                        else "Clean and modern. Title cards and covers stay C64."
                    )
                    SectionLabel("Lyrics")
                    SegRow("Font", listOf(LyricFontMode.MODERN, LyricFontMode.C64), config.lyricFontMode, { if (it == LyricFontMode.C64) "C64" else "Modern" }, onLyricFont)
                    SegRow("Colors", listOf(LyricColorMode.MONOCHROME_WHITE, LyricColorMode.ORIGINAL_C64), config.lyricColorMode,
                        { if (it == LyricColorMode.ORIGINAL_C64) "C64 Colors" else "White" }, onLyricColor)
                    SectionLabel("Current Line")
                    LyricStyle.entries.forEach { st ->
                        RadioLine(lyricStyleLabel(st), lyricStyleDetail(st), st == config.lyricStyle) { onLyricStyle(st) }
                    }
                    Text("Lyrics on the TV follow these too.", fontSize = sz(13), color = ModernText3,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp))
                }
                "casting" -> {
                    Spacer(Modifier.height(6.dp))
                    SwitchRow(
                        "Cast to TVs and Speakers",
                        if (config.castingEnabled) "Shows the Cast button and finds Chromecasts on your Wi-Fi. The sound stays on your home network, about a second behind the phone."
                        else "Shows the Cast button and finds Chromecasts on your Wi-Fi. Off by default: with this off, SIDAmp never uses the network.",
                        config.castingEnabled, onCasting
                    )
                    if (config.castingEnabled) {
                        SectionLabel("TV Screen")
                        Text("What the TV shows while you cast. The title, artist and SID credit show on every screen except the screensaver.",
                            fontSize = sz(13), color = ModernText2, modifier = Modifier.padding(horizontal = 20.dp))
                        org.sidamp.player.settings.TvScreen.entries.forEach { t ->
                            RadioLine(t.label, t.detail, t == config.tvScreen) { onTvScreen(t) }
                        }
                        SwitchRow("Double-Size Screensaver", "The title card at twice the size.", config.screensaverDouble, onScreensaverDouble)
                    }
                }
                "auto" -> {
                    // Radios: three choices don't fit on one line (Chris, 2026-12-14).
                    SectionLabel("Cover")
                    CarCover.entries.forEach { c ->
                        RadioLine(
                            c.label,
                            when (c) {
                                CarCover.PICTURE -> "The song's picture."
                                CarCover.TITLE_CARD -> "The .MUS title card, even when the song has a picture."
                                CarCover.BOTH -> "The .MUS title card above the picture."
                            },
                            c == config.carCover
                        ) { onCarCover(c) }
                    }
                    SectionLabel("No Picture")
                    NoPictureCover.entries.forEach { c ->
                        RadioLine(
                            c.label,
                            when (c) {
                                NoPictureCover.C64_COVER -> "The C64 cover with the song's name."
                                NoPictureCover.TITLE_CARD -> "The .MUS title card."
                            },
                            c == config.noPictureCover
                        ) { onNoPicture(c) }
                    }
                    Text(
                        "What a song without a picture shows. Applies from the next song.",
                        fontSize = sz(13), color = if (LocalUiStyle.current.retro) RetroGrey else ModernText2,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (picker == "folders") {
        ModalBottomSheet(onDismissRequest = { picker = null }, containerColor = ModernPlayerBg) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
                PickerTitle("Music Folders", "Remove takes a folder out of SIDAmp. The files stay on your phone.")
                config.savedTreeUris.sorted().forEach { uri ->
                    val count = tracks.count { it.id.startsWith(uri) }
                    SourceLine(sourceName(uri), "$count song${if (count == 1) "" else "s"}") { onRemoveSource(uri, true) }
                }
                if (savedFiles.isNotEmpty()) {
                    Text("Single files", color = ModernText3, fontSize = sz(13), modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp))
                    savedFiles.sorted().forEach { uri ->
                        val count = tracks.count { it.id == uri || it.id.startsWith("$uri#") }
                        SourceLine(sourceName(uri), "$count song${if (count == 1) "" else "s"}") { onRemoveSource(uri, false) }
                    }
                }
                NavRow("Add a Folder", "Pick another folder of songs", trailing = Icons.Default.Add) { picker = null; onAddFolder() }
            }
        }
    }
}

/** A row of the main Settings list: an icon, the group's name and a line saying what's set. */
@Composable
private fun HubRow(icon: ImageVector, label: String, value: String, onClick: () -> Unit) {
    if (LocalUiStyle.current.retro) {
        // Retro: the name and ">" on one line, what's set under it in gray (no icon box).
        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row { Text(label, color = Color.White, modifier = Modifier.weight(1f)); Text(">", color = C64Cyan) }
            Spacer(Modifier.height(6.dp))
            Text(value, color = RetroGrey)
        }
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick).padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Box(Modifier.size(40.dp).clip(rs(12.dp)).background(Color(0x14FFFFFF)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = C64Yellow, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = sz(16), fontWeight = FontWeight.SemiBold)
            Text(value, fontSize = sz(13), color = ModernText2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = ModernText3, modifier = Modifier.size(20.dp))
    }
}

private fun lyricStyleLabel(s: LyricStyle) = when (s) {
    LyricStyle.HIGHLIGHT -> "Highlight"; LyricStyle.MARKERS -> "Markers"; LyricStyle.REVERSE -> "Reverse"; LyricStyle.LARGER -> "Larger"
}

private fun lyricStyleDetail(s: LyricStyle) = when (s) {
    LyricStyle.HIGHLIGHT -> "The sung line in yellow; lines already sung dim"
    LyricStyle.MARKERS -> "Yellow arrows either side of the sung line"
    LyricStyle.REVERSE -> "The sung line on a yellow bar, C64 style"
    LyricStyle.LARGER -> "The sung line bigger; lines already sung dim"
}

/** "primary:Music/CGSC/DC Star" -> "Music/CGSC/DC Star" (the folder or file as the phone names it). */
private fun sourceName(uri: String): String {
    val decoded = android.net.Uri.decode(uri)
    val path = decoded.substringAfterLast("/tree/").substringAfterLast("/document/").substringAfter(':', decoded)
    return path.ifBlank { decoded.substringAfterLast('/') }
}

@Composable
private fun SourceLine(name: String, detail: String, onRemove: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Icon(Icons.Default.Folder, null, tint = ModernText3)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Color.White, fontSize = sz(15), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, color = ModernText3, fontSize = sz(13))
        }
        if (confirm) {
            TextButton(onClick = { confirm = false }) { Text("Keep", color = ModernText2) }
            TextButton(onClick = { confirm = false; onRemove() }) { Text("Remove", color = Color(0xFFFF7A7A)) }
        } else {
            TextButton(onClick = { confirm = true }) { Text("Remove", color = ModernText2) }
        }
    }
}

private fun clockLabel(c: ClockPreference) = when (c) {
    ClockPreference.AUTO_NTSC -> "Auto, Else NTSC"
    ClockPreference.AUTO_PAL -> "Auto, Else PAL"
    ClockPreference.FORCE_NTSC -> "NTSC"
    ClockPreference.FORCE_PAL -> "PAL"
}

private fun clockDetail(c: ClockPreference) = when (c) {
    ClockPreference.AUTO_NTSC -> "From the song's PAL or NTSC flag; NTSC 1.023 MHz when it doesn't say"
    ClockPreference.AUTO_PAL -> "From the song's PAL or NTSC flag; PAL 0.985 MHz when it doesn't say"
    ClockPreference.FORCE_NTSC -> "Always 1,022,727 Hz, like an American C64"
    ClockPreference.FORCE_PAL -> "Always 985,248 Hz, like a European C64"
}

private fun gapLabel(m: GapKillerMode) = when (m) {
    GapKillerMode.SMART_STRICT -> "Gapless"
    GapKillerMode.NATURAL_1S -> "Natural"
    GapKillerMode.RELAXED_2S -> "Relaxed"
    GapKillerMode.OFF_FULL_HLT -> "Full Length"
}

private fun gapDetail(m: GapKillerMode) = when (m) {
    GapKillerMode.SMART_STRICT -> "The next song starts as soon as the last note has faded."
    GapKillerMode.NATURAL_1S -> "Let the last note ring, then 1 second of quiet."
    GapKillerMode.RELAXED_2S -> "Let the last note ring, then 2 seconds of quiet."
    GapKillerMode.OFF_FULL_HLT -> "Play every rest to the very end of the song."
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
}

@Composable
private fun SectionLabel(text: String) {
    if (LocalUiStyle.current.retro) {
        // Retro: the name in a yellow bar on a gray rule, as the C64 edition draws its sections.
        Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 8.dp).heightIn(min = 22.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(RetroGrey))
            // The bar is as tall as the text (a fixed 16 dp cut the letters in half).
            Text(
                text, color = Color.Black, fontSize = RETRO_TEXT, lineHeight = 18.sp, maxLines = 1, softWrap = false,
                modifier = Modifier.background(C64Yellow).padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        return
    }
    Text(
        text.uppercase(), color = C64Yellow, fontSize = sz(13), fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 8.dp)
    )
}

@Composable
private fun <T> SegRow(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit, note: String? = null) {
    if (LocalUiStyle.current.retro) {
        // Retro: the choices as cells; the chosen one in reverse (light gray).
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(label, color = Color.White)
            Row(Modifier.padding(top = 4.dp).offset(x = (-8).dp)) {
                options.forEach { o ->
                    val on = o == selected
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.heightIn(min = 40.dp).background(if (on) C64LightGrey else Color.Transparent)
                            .clickable(role = Role.RadioButton) { onSelect(o) }.padding(horizontal = 8.dp)
                    ) { Text(text(o), color = if (on) Color.Black else C64Cyan) }
                    Spacer(Modifier.width(4.dp))
                }
            }
            if (note != null) Text(note, color = RetroGrey, modifier = Modifier.padding(top = 4.dp))
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(label, fontSize = sz(16), fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        Segmented(options, selected, text, onSelect, Modifier.fillMaxWidth())
        if (note != null) Text(note, fontSize = sz(13), color = ModernText2, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun NavRow(label: String, value: String, trailing: ImageVector = Icons.Default.KeyboardArrowRight, onClick: () -> Unit) {
    if (LocalUiStyle.current.retro) {
        Column(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row { Text(label, color = Color.White, modifier = Modifier.weight(1f)); Text(">", color = C64Cyan) }
            if (value.isNotBlank()) Text(value, color = C64Cyan, modifier = Modifier.padding(top = 4.dp))
        }
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = sz(16), fontWeight = FontWeight.Medium)
            Text(value, fontSize = sz(13), color = ModernText2)
        }
        Icon(trailing, contentDescription = null, tint = ModernText3, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SwitchRow(label: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    if (LocalUiStyle.current.retro) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = Color.White, modifier = Modifier.weight(1f))
                Text(if (checked) "On" else "Off", color = Color.Black, modifier = Modifier.background(if (checked) C64Cyan else C64LightGrey).padding(horizontal = 8.dp))
            }
            if (note.isNotBlank()) Text(note, color = RetroGrey, modifier = Modifier.padding(top = 4.dp))
        }
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = sz(16), fontWeight = FontWeight.Medium)
            Text(note, fontSize = sz(13), color = ModernText2)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = C64Yellow, checkedThumbColor = Color.Black)
        )
    }
}

@Composable
private fun PickerTitle(title: String, note: String) {
    Text(title, color = Color.White, fontSize = sz(20), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
    Text(note, fontSize = sz(13), color = ModernText2, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp))
}

@Composable
private fun RadioLine(title: String, note: String, selected: Boolean, onClick: () -> Unit) {
    if (LocalUiStyle.current.retro) {
        // Retro: the chosen line is the light-gray reverse bar with ">".
        Column(
            Modifier.fillMaxWidth().background(if (selected) C64LightGrey else Color.Transparent)
                .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text((if (selected) "> " else "  ") + title, color = if (selected) Color.Black else Color.White)
            if (note.isNotBlank()) Text(note, color = if (selected) Color.Black else RetroGrey, modifier = Modifier.padding(top = 6.dp))
        }
        return
    }
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = C64Yellow))
        Column(Modifier.padding(top = 10.dp)) {
            Text(title, color = Color.White, fontSize = sz(16), fontWeight = FontWeight.Medium)
            Text(note, fontSize = sz(13), color = ModernText2)
        }
    }
}

// ---------------------------------------------------------------- About

private val CREDIT_BLUE = Color(0xFFA39BF0)

@Composable
internal fun ModernAboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    var quip by remember { mutableIntStateOf(C64_ABOUT_QUIPS.indices.random()) }

    Column(Modifier.fillMaxSize().background(ModernBg).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(60.dp).padding(start = 4.dp)) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
            Text("About", fontSize = sz(20), fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)) {
                Box(Modifier.size(84.dp).clip(rs(20.dp)).background(ModernPlayerBg), contentAlignment = Alignment.Center) { ModernBolt(52.dp) }
                Spacer(Modifier.width(18.dp))
                Column {
                    ModernWordmark(30)
                    Text("CGSC Sidplayer for Android", fontSize = sz(15), fontWeight = FontWeight.SemiBold, color = CREDIT_BLUE)
                    Text("by Chris Kewl", fontSize = sz(15))
                }
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoLine("Version", appVersion())
                InfoLine("License", "Free software: GPL-3.0-or-later")
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp).fillMaxWidth().clip(rs(14.dp)).background(ModernPlayerBg).padding(14.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.qr_chriskewl),
                    contentDescription = "QR code for chriskewl.com",
                    modifier = Modifier.size(104.dp).clip(rs(6.dp))
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Info and updates", fontSize = sz(13), color = ModernText2)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 32.dp).clickable { open("https://chriskewl.com") }) {
                        Text("chriskewl.com", fontSize = sz(17), fontWeight = FontWeight.Bold, color = C64Cyan)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.OpenInNew, contentDescription = null, tint = C64Cyan, modifier = Modifier.size(16.dp))
                    }
                    Text("Share SIDAmp: a friend can scan this with their phone camera.", fontSize = sz(12), color = ModernText3)
                }
            }
            val (quipText, quipColor) = C64_ABOUT_QUIPS[quip]
            Column(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp).fillMaxWidth().clip(rs(12.dp)).background(Color.Black)
                    .clickable(role = Role.Button) { quip = (quip + 1) % C64_ABOUT_QUIPS.size }.padding(16.dp)
            ) {
                Text(quipText, fontFamily = C64MonoFontFamily, fontSize = sz(13), lineHeight = lh(21), color = c64Color(quipColor))
                Text("Tap for another", fontSize = sz(12), color = ModernText3, modifier = Modifier.padding(top = 8.dp))
            }

            BigHeading("Tribute")
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("Jerry Roth · DRJ5", fontSize = sz(18), fontWeight = FontWeight.Bold)
                Text(
                    "His Sidplayer songs, all composed by ear, were some of the most heard on Q-Link. He put a second SID in his 64 to try " +
                        "Mark Dickenson's stereo player, and at SIDfest '87 his 6-voice Johnny B. Goode blew everyone away. His concert theme " +
                        "plays during every intro of the Stereo Sidplayer.",
                    fontSize = sz(15), color = ModernText2, lineHeight = lh(24), modifier = Modifier.padding(top = 10.dp)
                )
                Text("Thank you for the music, Dr J.", fontSize = sz(15), fontWeight = FontWeight.Bold, color = C64Yellow, modifier = Modifier.padding(top = 14.dp))
                Text("Your music will play on in the hearts of SID fans everywhere.", fontSize = sz(15), fontWeight = FontWeight.SemiBold, color = Color(0xFFE0908A), modifier = Modifier.padding(top = 6.dp))
            }

            BigHeading("Greetz")
            Credit("Mr. Meeseeks", CREDIT_BLUE, "Code, mockups and testing")
            Credit("Craig Chamberlain & Compute!", C64Cyan, "The original Sidplayer and the .MUS, .STR and .WDS formats")
            Credit("Mark Dickenson", Color(0xFF9BE08F), "Creator of the Stereo Sidplayer, the inspiration for SIDAmp")
            Credit("Vanessa Ezekowitz", Color(0xFFE0908A), "Stereo Sidplayer decompilation")
            Credit("Peter Weighill", C64Yellow, "Curator of the CGSC: c64music.co.uk") { open("https://www.c64music.co.uk") }

            BigHeading("Thanks to the testers")
            Credit("Sasiah (My Love)", Color(0xFFE0908A), "aquietalcove.com") { open("https://aquietalcove.com") }
            Credit("Snogpitch", C64Yellow, "Keep on Commodoring")
            Credit("Mieces", CREDIT_BLUE, "miecesworld.com") { open("https://miecesworld.com") }
            Credit("MonroeWorld", Color(0xFF9BE08F), "monroeworld.com") { open("https://monroeworld.com") }
            Credit("Bosbessen", C64Cyan, "Hardware and disk testing")

            Text("...and you, for listening!", fontSize = sz(16), fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, top = 20.dp))
            HorizontalDivider(color = Color(0x1FFFFFFF), modifier = Modifier.padding(top = 24.dp))
            NavRow("Source code", "github.com/chriskewl/sidamp-android", Icons.Default.OpenInNew) { open("https://github.com/chriskewl/sidamp-android") }
            Text("No ads, no tracking. SIDAmp only goes online when you ask it to.", fontSize = sz(13), color = ModernText3, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, fontSize = sz(14), color = ModernText3, modifier = Modifier.width(76.dp))
        Text(value, fontSize = sz(14))
    }
}

@Composable
private fun BigHeading(text: String) {
    Text(text, fontSize = sz(24), fontWeight = FontWeight.Bold, color = C64Yellow, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 34.dp, bottom = 4.dp))
}

@Composable
private fun Credit(name: String, color: Color, desc: String, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(name, fontSize = sz(16), fontWeight = FontWeight.SemiBold, color = color)
        Text(desc, fontSize = sz(14), color = if (onClick != null) C64Cyan else ModernText2)
    }
}
