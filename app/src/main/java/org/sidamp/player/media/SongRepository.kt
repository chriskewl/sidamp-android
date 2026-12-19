package org.sidamp.player.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import android.provider.DocumentsContract
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.sidamp.player.engine.VoiceTelemetry
import org.sidamp.player.format.C64ArtRenderer
import org.sidamp.player.format.C64PicFile
import org.sidamp.player.format.DiskImageReader
import org.sidamp.player.format.IndexCsv
import org.sidamp.player.format.SidDate
import org.sidamp.player.format.SaxPicture
import org.sidamp.player.format.ParsedWds
import org.sidamp.player.format.PetsciiDecoder
import org.sidamp.player.format.SaxParser
import org.sidamp.player.format.SaxSong
import org.sidamp.player.format.SongTitleReader
import org.sidamp.player.format.VideoClock
import org.sidamp.player.format.WdsLyricLine
import org.sidamp.player.settings.PlayerPreferences
import org.sidamp.player.settings.SidAmpConfig
import org.sidamp.player.settings.SongNameStyle
import org.sidamp.player.settings.CarCover
import org.sidamp.player.settings.NoPictureCover
import org.sidamp.player.ui.PetsciiCardRenderer
import org.sidamp.player.format.DisplayNames
import java.util.concurrent.ConcurrentHashMap

data class PlayableTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val folderLabel: String,
    val declaredParts: Int,
    val hasLyrics: Boolean,
    val durationMs: Long,
    val isSax: Boolean,
    val loader: suspend () -> SaxSong,
    /** Where the song lives, so it can be saved in the library index and reloaded without a rescan. */
    val source: TrackSource? = null
) {
    fun toMediaItem(
        packageName: String = "org.sidamp.player",
        artworkPng: ByteArray? = null,
        isFavorite: Boolean = false,
        /** Now Playing's third line for the song that's playing (SIDs, arranger, SID date); null = SIDs and folder. */
        nowPlayingLine: String? = null
    ): MediaItem {
        val shownTitle = DisplayNames.show(title, titleCaseNames)
        val shownArtist = DisplayNames.show(artist, titleCaseNames).ifBlank { "Commodore Sidplayer" }
        val sids = if (declaredParts >= 2) "$declaredParts SID · Stereo" else "1 SID"
        // Lists in the car show the subtitle: artist, then SIDs (and a star for favorites). The playing song's
        // subtitle is what Android Auto's Now Playing shows under the title: artist, SIDs, arranger, SID date.
        val subtitle = if (nowPlayingLine != null) "$shownArtist · $nowPlayingLine" else buildString {
            append(shownArtist)
            append(" · ").append(sids)
            if (hasLyrics) append(" · Lyrics")
            if (isFavorite) append(" · ♥")
        }
        val artUri = SidArtContentProvider.buildArtworkUri(packageName, id)
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(shownTitle)
            .setDisplayTitle(shownTitle)
            .setArtist(shownArtist)
            // Now Playing's third line: SIDs, then the album or folder.
            .setAlbumTitle(nowPlayingLine ?: "$sids · ${DisplayNames.show(album.ifBlank { folderLabel.substringAfterLast('/') }, titleCaseNames)}")
            .setSubtitle(subtitle)
            .setArtworkUri(artUri)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        if (artworkPng != null) {
            metaBuilder.setArtworkData(artworkPng, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    companion object {
        /** Song names as the Settings say (Title Case or As written); kept in step by the repository. */
        @Volatile var titleCaseNames: Boolean = true
    }
}

/** Where a song comes from (stored in the library index). */
sealed class TrackSource {
    data class Demo(val assetPath: String) : TrackSource()
    data class SaxFile(val uri: String) : TrackSource()
    /** A loose .MUS with its partner files (.STR = part 2, .SA3-.SA8 = parts 3-8, .WDS). */
    data class MusFiles(
        val musUri: String,
        val stem: String,
        val parts: Map<Int, String>,
        val wdsUri: String?,
        /** The song's row in its folder's index.csv (cgsc-indexer), if any. */
        val csv: IndexCsv.Song? = null,
        /** The picture file that row names (.PIC, .PGG or .PJJ), if found in the folder. */
        val picUri: String? = null
    ) : TrackSource()
    /** A song inside a disk image; reloaded by reading the image again. */
    data class DiskEntry(val imageUri: String, val imageName: String) : TrackSource()
}

/** A .MUS is at most a few KB (the C64 song buffer is 12K for .MUS + .STR); read up to this much for its title card. */
private const val MUS_READ_LIMIT = 64 * 1024

data class ActiveSongDetails(
    val trackId: String,
    val saxSong: SaxSong,
    val parsedWds: ParsedWds?,
    val musCredits: List<WdsLyricLine>,
    val strCredits: List<WdsLyricLine>,
    /** The song's picture, whole, framed in a square (PU if the song has one, else PI). */
    val pictureBitmap: Bitmap?,
    /** Square album art from the same picture, taken where its crop byte says. */
    val squareArtBitmap: Bitmap?,
    val coverBitmap: Bitmap,
    val coverPngBytes: ByteArray
)

object SidLibraryHub {
    @Volatile
    private var instance: SongRepository? = null

    fun get(context: Context): SongRepository {
        return instance ?: synchronized(this) {
            instance ?: SongRepository(context.applicationContext).also { instance = it }
        }
    }
}

/** Playback speed steps: 10% each, from 10% to 200%. */
const val TEMPO_STEPS = 20
const val TEMPO_NORMAL = 10

class SongRepository(val appContext: Context) {
    val preferences = PlayerPreferences(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val artMemoryCache = ConcurrentHashMap<String, ByteArray>()

    /** True once the built-in songs, saved folders and saved files have all been loaded at startup. */
    private val _libraryReady = MutableStateFlow(false)
    val libraryReady: StateFlow<Boolean> = _libraryReady.asStateFlow()

    /** Folders already scanned this session, so a saved folder is not scanned twice. */
    private val scannedTrees = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val tracksLock = Any()
    private val indexFile = java.io.File(appContext.filesDir, "library-index.json")

    private val _tracks = MutableStateFlow<List<PlayableTrack>>(emptyList())
    val tracks: StateFlow<List<PlayableTrack>> = _tracks.asStateFlow()

    private val _config = MutableStateFlow(SidAmpConfig())
    val config: StateFlow<SidAmpConfig> = _config.asStateFlow()

    private val _activeDetails = MutableStateFlow<ActiveSongDetails?>(null)
    val activeDetails: StateFlow<ActiveSongDetails?> = _activeDetails.asStateFlow()

    private val _liveLyricIndex = MutableStateFlow(0)
    val liveLyricIndex: StateFlow<Int> = _liveLyricIndex.asStateFlow()

    private val _liveVoices = MutableStateFlow<List<VoiceTelemetry>>(emptyList())
    val liveVoices: StateFlow<List<VoiceTelemetry>> = _liveVoices.asStateFlow()

    data class ScanResult(val songs: Int, val added: Int, val removed: Int)

    private val _scanning = MutableStateFlow(false)
    /** True while the library is being rescanned. */
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()
    private val _lastScan = MutableStateFlow<ScanResult?>(null)
    /** What the last rescan found. */
    val lastScan: StateFlow<ScanResult?> = _lastScan.asStateFlow()
    // Starting up counts as a fresh scan (init rescans), so coming back to the app doesn't start a second one.
    @Volatile private var lastScanAt = System.currentTimeMillis()

    private val _scanFound = MutableStateFlow(0)
    /** Songs found so far by the scan that is running. */
    val scanFound: StateFlow<Int> = _scanFound.asStateFlow()

    private val _savedFiles = MutableStateFlow<Set<String>>(emptySet())
    /** Single files added with "Add a file" (not in a music folder). */
    val savedFiles: StateFlow<Set<String>> = _savedFiles.asStateFlow()

    // 1..20 in 10% steps, 10 = 100% normal speed (asked for by testers, 2026-12-12; the C64 edition still uses 9 uneven steps)
    private val _tempoStep = MutableStateFlow(TEMPO_NORMAL)
    val tempoStep: StateFlow<Int> = _tempoStep.asStateFlow()

    init {
        scope.launch {
            loadBuiltInDemo()
            val demos = _tracks.value
            val firstConfig = preferences.configFlow.first()
            _config.value = firstConfig
            PlayableTrack.titleCaseNames = firstConfig.songNameStyle == SongNameStyle.TITLE_CASE
            SidArtContentProvider.setCoverSettings(firstConfig.carCover.ordinal, firstConfig.noPictureCover.ordinal)
            refreshSavedFiles()

            // 1) Instant start: the library index from last time (no folder scanning). The app opens right
            //    away, even with nothing indexed yet; the Library shows "Updating library…" while it scans.
            val cached = runCatching { readLibraryIndex() }.getOrNull().orEmpty()
            setLibrary(demos + cached)
            _libraryReady.value = true

            // Settings changes (Remove a folder, covers, names...) must apply at once, even during a long scan.
            scannedTrees.addAll(firstConfig.savedTreeUris)
            launch { followConfig() }

            // 2) Refresh quietly: rescan saved folders and files, add new songs, drop removed ones.
            runCatching { rescanLibrary(demos, cached, firstConfig.savedTreeUris) }
        }
    }

    private suspend fun followConfig() {
            preferences.configFlow.collect { cfg ->
                val coversChanged = _config.value.carCover != cfg.carCover || _config.value.noPictureCover != cfg.noPictureCover
                _config.value = cfg
                PlayableTrack.titleCaseNames = cfg.songNameStyle == SongNameStyle.TITLE_CASE
                if (coversChanged) coverSettingsChanged()
                for (uriStr in cfg.savedTreeUris) {
                    if (uriStr !in scannedTrees) runCatching { scanFolderTree(Uri.parse(uriStr), persist = false) }
                }
            }
    }

    /**
     * Rescans the saved folders and files, adds new songs and drops removed ones. A folder or file that
     * can't be read right now keeps its songs from [cached] (the library index).
     */
    suspend fun rescanLibrary(
        demos: List<PlayableTrack> = _tracks.value.filter { it.source is TrackSource.Demo },
        cached: List<PlayableTrack> = _tracks.value.filter { it.source != null && it.source !is TrackSource.Demo },
        treeUris: Set<String> = _config.value.savedTreeUris
    ): ScanResult = withContext(Dispatchers.IO) {
        _scanning.value = true
        _scanFound.value = 0
        newFolderStamps.clear()
        try {
            val before = _tracks.value.filter { it.source !is TrackSource.Demo }.map { it.id }.toSet()
            val fresh = mutableListOf<PlayableTrack>()
            for (uriStr in treeUris) {
                scannedTrees.add(uriStr)
                val foundBefore = fresh.size
                runCatching { collectTree(Uri.parse(uriStr), cached) { n -> _scanFound.value = foundBefore + n } }
                    .onSuccess { fresh += it }
                    .onFailure {
                        // A folder that is gone loses its songs; one that can't be read right now keeps them.
                        if (!isGone(Uri.parse(uriStr), tree = true)) fresh += cached.filter { t -> t.id.startsWith(uriStr) }
                    }
            }
            for (uriStr in preferences.readSavedFileUris()) {
                runCatching { collectSingle(Uri.parse(uriStr)) }
                    .onSuccess { fresh += it }
                    .onFailure {
                        if (!isGone(Uri.parse(uriStr), tree = false)) {
                            fresh += cached.filter { t -> t.id == uriStr || t.id.startsWith("$uriStr#") }
                        }
                    }
            }
            folderStamps = HashMap(newFolderStamps)
            val demoIds = demos.map { it.id }.toSet()
            val songs = fresh.filter { it.id !in demoIds }.distinctBy { it.id }
            setLibrary(demos + songs)
            _libraryReady.value = true
            saveLibraryIndex()
            lastScanAt = System.currentTimeMillis()
            val after = songs.map { it.id }.toSet()
            ScanResult(songs = after.size, added = (after - before).size, removed = (before - after).size)
                .also { _lastScan.value = it }
        } finally {
            _scanning.value = false
        }
    }

    /**
     * Takes a music folder (or a single file) out of SIDAmp: forgets it, gives back the permission to read it and
     * drops its songs. The files themselves stay on the phone.
     */
    suspend fun removeSource(uriStr: String, isFolder: Boolean) = withContext(Dispatchers.IO) {
        if (isFolder) preferences.removeSavedTreeUri(uriStr) else preferences.removeSavedFileUri(uriStr)
        scannedTrees.remove(uriStr)
        runCatching {
            appContext.contentResolver.releasePersistableUriPermission(
                Uri.parse(uriStr), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        synchronized(tracksLock) {
            _tracks.value = _tracks.value.filterNot { t ->
                if (isFolder) t.id.startsWith(uriStr) else t.id == uriStr || t.id.startsWith("$uriStr#")
            }
        }
        saveLibraryIndex()
        _savedFiles.value = preferences.readSavedFileUris()
    }


    suspend fun refreshSavedFiles() { _savedFiles.value = preferences.readSavedFileUris() }

    /** True when the file or folder no longer exists (deleted or moved), not merely unreadable for now. */
    private fun isGone(uri: Uri, tree: Boolean): Boolean = runCatching {
        val doc = if (tree) DocumentFile.fromTreeUri(appContext, uri) else DocumentFile.fromSingleUri(appContext, uri)
        doc == null || !doc.exists()
    }.getOrDefault(false)


    /** Rescans when the app comes back to the screen, if the last scan is a few minutes old. */
    fun rescanIfStale() {
        if (_scanning.value || System.currentTimeMillis() - lastScanAt < 3 * 60_000L) return
        scope.launch { runCatching { rescanLibrary() } }
    }

    private val thumbCache = object : LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 400
    }

    /**
     * A small square cover for lists (144 x 144): the song's picture (crop-byte square) for .SAX files that
     * have one, otherwise the generated C64-style cover. Cached in memory.
     */
    suspend fun thumbnailFor(track: PlayableTrack): Bitmap = withContext(Dispatchers.IO) {
        synchronized(thumbCache) { thumbCache[track.id] }?.let { return@withContext it }
        // .SAX files carry their picture; a loose .MUS gets one from its folder's index.csv (PIC).
        val hasPic = track.isSax || (track.source as? TrackSource.MusFiles)?.picUri != null
        val pic = if (hasPic) runCatching { bestPicture(track.loader()) }.getOrNull() else null
        val full = pic?.let { C64ArtRenderer.squareArt(it) }
            ?: C64ArtRenderer.renderFallbackTitleCard(appContext, track.title, track.artist, track.declaredParts, emptyList())
        val small = Bitmap.createScaledBitmap(full, 144, 144, false)
        synchronized(thumbCache) { thumbCache[track.id] = small }
        small
    }

    fun updateLiveTelemetry(lyricIdx: Int, voices: List<VoiceTelemetry>) {
        _liveLyricIndex.value = lyricIdx
        _liveVoices.value = voices
    }

    fun setTempoStep(step: Int) {
        _tempoStep.value = step.coerceIn(1, TEMPO_STEPS)
    }

    // Matches exact C64 SIDAmp main_9vars.s `ptt: .byte 50,62,75,87,100,112,125,150,200`!
    /** Speed in 10% steps: step 1 = 10% ... step 10 = 100% (normal) ... step 20 = 200%. */
    fun tempoMultiplierForStep(step: Int): Double = step.coerceIn(1, TEMPO_STEPS) / 10.0

    /**
     * Built-in songs, in playlist order. They always sit at the top of the list. Test (debug) builds
     * also carry the 8-SID test song from app/src/debug/assets; release builds don't have it.
     */
    private val builtInDemos: List<String>
        get() {
            val present = runCatching { appContext.assets.list("demo")?.toSet() }.getOrNull().orEmpty()
            return listOf("SIDAmp Anthem.sax", "Johnny B Goode.sax", "SAX Roll Call 8.sax").filter { it in present }
        }

    private fun loadBuiltInDemo() {
        val demos = builtInDemos.mapNotNull { file ->
            runCatching {
                val bytes = appContext.assets.open("demo/$file").use { it.readBytes() }
                val meta = SaxParser.parse(bytes, metadataOnly = true).getOrThrow()
                PlayableTrack(
                    id = "asset://demo/$file",
                    title = meta.tags["TI"] ?: file.removeSuffix(".sax"),
                    artist = meta.tags["AR"] ?: "",
                    album = meta.tags["AL"] ?: "SIDAmp Demo Songs",
                    folderLabel = "Built-In Demo",
                    declaredParts = meta.declaredParts,
                    hasLyrics = meta.hasLyricsFlag,
                    durationMs = meta.durationMs(),
                    isSax = true,
                    loader = { SaxParser.parse(bytes, metadataOnly = false).getOrThrow() },
                    source = TrackSource.Demo("demo/$file")
                )
            }.getOrNull()
        }
        if (demos.isEmpty()) return
        // Demos first, then whatever the user has added, keeping both orders.
        val demoIds = demos.map { it.id }.toSet()
        synchronized(tracksLock) { _tracks.value = demos + _tracks.value.filter { it.id !in demoIds } }
    }

    /**
     * Adds one file (song or disk image). With [persist], the file is remembered across restarts:
     * Android's lasting read access is taken and the file is saved in the preferences. Files opened
     * from another app (ACTION_VIEW) usually can't be kept that way and are then not remembered.
     */
    suspend fun importSingleUri(uri: Uri, persist: Boolean = true): PlayableTrack? = withContext(Dispatchers.IO) {
        if (persist) {
            val kept = runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.isSuccess
            if (kept) { preferences.addSavedFileUri(uri.toString()); refreshSavedFiles() }
        }
        val added = collectSingle(uri)
        addOrReplaceTracks(added)
        saveLibraryIndex()
        added.firstOrNull()
    }

    /** Reads one file (song or disk image) into songs, without adding them to the library. */
    private suspend fun collectSingle(uri: Uri): List<PlayableTrack> = withContext(Dispatchers.IO) {
        val doc = DocumentFile.fromSingleUri(appContext, uri)
        val name = doc?.name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "song.sax"
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext emptyList()

        val lower = name.lowercase()
        when {
            DiskImageReader.isSupportedImageName(lower) -> {
                parseDiskImageEntries(uri.toString(), name, bytes)
            }
            lower.endsWith(".sax") || SaxParser.isSaxHeader(bytes) -> {
                val meta = SaxParser.parse(bytes, metadataOnly = true).getOrNull() ?: return@withContext emptyList()
                val track = PlayableTrack(
                    id = uri.toString(),
                    title = meta.tags["TI"]?.ifBlank { null } ?: name.substringBeforeLast('.'),
                    artist = meta.tags["AR"] ?: meta.tags["CO"] ?: "SIDAmp .SAX",
                    album = meta.tags["AL"] ?: "Imported Songs",
                    folderLabel = "Imported Songs",
                    declaredParts = meta.declaredParts,
                    hasLyrics = meta.hasLyricsFlag,
                    durationMs = meta.durationMs(),
                    isSax = true,
                    loader = {
                        val raw = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: bytes
                        SaxParser.parse(raw, metadataOnly = false).getOrThrow()
                    },
                    source = TrackSource.SaxFile(uri.toString())
                )
                listOf(track)
            }
            lower.endsWith(".mus") -> {
                val (musTitle, musArtist) = musTitleAndArtist(bytes, name.substringBeforeLast('.'), "Compute!'s Sidplayer")
                val track = PlayableTrack(
                    id = uri.toString(),
                    title = musTitle,
                    artist = musArtist,
                    album = "Imported .MUS",
                    folderLabel = "Imported Songs",
                    declaredParts = 1,
                    hasLyrics = false,
                    durationMs = 180_000L,
                    isSax = false,
                    loader = {
                        val raw = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: bytes
                        wrapLooseMusAsSax(name.substringBeforeLast('.'), raw, emptyMap(), null)
                    },
                    source = TrackSource.MusFiles(uri.toString(), name.substringBeforeLast('.'), emptyMap(), null)
                )
                listOf(track)
            }
            else -> emptyList()
        }
    }

    suspend fun scanFolderTree(treeUri: Uri, persist: Boolean = true): Int = withContext(Dispatchers.IO) {
        scannedTrees.add(treeUri.toString())
        if (persist) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            preferences.addSavedTreeUri(treeUri.toString())
        }

        // Show it like any rescan: "Updating library… N songs" in the Library, "Scanning…" in Settings.
        _scanning.value = true
        _scanFound.value = 0
        try {
            val before = _tracks.value.map { it.id }.toSet()
            val discovered = collectTree(treeUri) { n -> _scanFound.value = n }
            addOrReplaceTracks(discovered)
            folderStamps = folderStamps + newFolderStamps
            saveLibraryIndex()
            val added = discovered.count { it.id !in before }
            _lastScan.value = ScanResult(
                songs = _tracks.value.count { it.source !is TrackSource.Demo },
                added = added, removed = 0
            )
            discovered.size
        } finally {
            _scanning.value = false
        }
    }

    /** Scans a saved folder into songs, without adding them to the library. */
    private fun collectTree(
        treeUri: Uri,
        cached: List<PlayableTrack> = emptyList(),
        onProgress: (Int) -> Unit = {}
    ): List<PlayableTrack> {
        val rootDoc = DocumentFile.fromTreeUri(appContext, treeUri) ?: error("Folder not readable: $treeUri")
        if (!rootDoc.canRead()) error("Folder not readable: $treeUri")
        val discovered = mutableListOf<PlayableTrack>()
        val tree = treeUri.toString()
        val reuse = ScanReuse(
            cachedByFolder = cached.filter { it.id.startsWith(tree) }.groupBy { it.folderLabel },
            oldStamps = folderStamps
        )
        walkDocumentFolder(treeUri, rootDoc.uri, rootDoc.name ?: "Music Folder", discovered, onProgress, reuse)
        return discovered
    }

    /** What a rescan may reuse: last scan's songs by folder, and each folder's fingerprint from then. */
    private class ScanReuse(val cachedByFolder: Map<String, List<PlayableTrack>>, val oldStamps: Map<String, String>)

    /** One entry of a folder, from a single query for the whole folder (fast; DocumentFile asks per field). */
    private class Doc(val uri: Uri, val name: String?, val isDirectory: Boolean, val size: Long, val modified: Long) {
        val isFile get() = !isDirectory
    }

    private fun listChildren(treeUri: Uri, folderUri: Uri): List<Doc> {
        val parentId = DocumentsContract.getDocumentId(folderUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val out = mutableListOf<Doc>()
        appContext.contentResolver.query(childrenUri, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                out += Doc(
                    uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                    name = c.getString(1),
                    isDirectory = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                    size = if (c.isNull(3)) 0L else c.getLong(3),
                    modified = if (c.isNull(4)) 0L else c.getLong(4)
                )
            }
        }
        return out
    }

    /** Bump when the way songs are read from files changes, so a rescan reads every folder again. */
    private val SCAN_RULES = 2

    /** Fingerprints of scanned folders (their files' names, sizes and dates), kept with the library index. */
    @Volatile private var folderStamps: Map<String, String> = emptyMap()
    private val newFolderStamps = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun walkDocumentFolder(
        treeUri: Uri,
        folderUri: Uri,
        folderLabel: String,
        out: MutableList<PlayableTrack>,
        onProgress: (Int) -> Unit = {},
        reuse: ScanReuse? = null
    ) {
        val children = listChildren(treeUri, folderUri)
        val files = children.filter { it.isFile && it.name != null }
        val byLowerName = files.associateBy { it.name!!.lowercase() }

        // Nothing in this folder changed since the last scan: keep its songs as they were, without reading them.
        val stamp = "s$SCAN_RULES:" + files.sortedBy { it.name }.joinToString("|") { "${it.name}:${it.size}:${it.modified}" }.hashCode()
        newFolderStamps[folderUri.toString()] = stamp
        val unchanged = reuse?.oldStamps?.get(folderUri.toString()) == stamp
        val kept = if (unchanged) reuse?.cachedByFolder?.get(folderLabel).orEmpty() else emptyList()
        if (unchanged && kept.isNotEmpty()) {
            out.addAll(kept)
            for (child in children) if (child.isDirectory) {
                walkDocumentFolder(treeUri, child.uri, "${folderLabel}/${child.name ?: "Subfolder"}", out, onProgress, reuse)
                onProgress(out.size)
            }
            return
        }
        // cgsc-indexer's tags for this folder's loose .MUS songs (read only; never written here).
        // index.tsv (cgsc-indexer 1.0R3 on) wins; index.csv only when there is none. Names match exactly.
        val indexTsv = files.firstOrNull { it.name == IndexCsv.TSV_NAME }
        val indexDoc = indexTsv ?: files.firstOrNull { it.name == IndexCsv.CSV_NAME }
        val csvRows: Map<String, IndexCsv.Song> = indexDoc?.let { doc ->
            runCatching {
                appContext.contentResolver.openInputStream(doc.uri)?.use { IndexCsv.parse(it.readBytes(), tsv = doc === indexTsv) }
            }.getOrNull()
        }.orEmpty()

        for (child in children) {
            if (child.isDirectory) {
                walkDocumentFolder(treeUri, child.uri, "${folderLabel}/${child.name ?: "Subfolder"}", out, onProgress, reuse)
                onProgress(out.size)
                continue
            }
            val name = child.name ?: continue
            val lower = name.lowercase()
            val baseLower = lower.substringBeforeLast('.')

            when {
                lower.endsWith(".sax") -> {
                    val peekBytes = readHeadBytes(child.uri, 512) ?: continue
                    val meta = SaxParser.parse(peekBytes, metadataOnly = true).getOrNull() ?: continue
                    out.add(
                        PlayableTrack(
                            id = child.uri.toString(),
                            title = meta.tags["TI"]?.ifBlank { null } ?: name.substringBeforeLast('.'),
                            artist = meta.tags["AR"] ?: meta.tags["CO"] ?: folderLabel,
                            album = meta.tags["AL"] ?: folderLabel,
                            folderLabel = folderLabel,
                            declaredParts = meta.declaredParts,
                            hasLyrics = meta.hasLyricsFlag,
                            durationMs = meta.durationMs(),
                            isSax = true,
                            loader = {
                                val full = appContext.contentResolver.openInputStream(child.uri)?.use { it.readBytes() }
                                    ?: error("Cannot read ${child.uri}")
                                SaxParser.parse(full, metadataOnly = false).getOrThrow()
                            },
                            source = TrackSource.SaxFile(child.uri.toString())
                        )
                    )
                }
                lower.endsWith(".mus") -> {
                    // index.csv's PART_FILES says which files make up the song; else go by the name.
                    val listed = csvRows[baseLower]?.partFiles.orEmpty().map { it.lowercase() }
                    fun listedPart(ext: String) = listed.firstOrNull { it.endsWith(ext) }?.let { byLowerName[it] }
                    val strDoc = listedPart(".str") ?: byLowerName["$baseLower.str"]
                    val wdsDoc = listedPart(".wds") ?: byLowerName["$baseLower.wds"]
                    val extraParts = (3..8).mapNotNull { n ->
                        (listedPart(".sa$n") ?: byLowerName["$baseLower.sa$n"])?.let { n to it }
                    }.toMap()
                    val partCount = if (extraParts.isNotEmpty()) extraParts.keys.max() else if (strDoc != null) 2 else 1

                    val stem = name.substringBeforeLast('.')
                    val head = readHeadBytes(child.uri, MUS_READ_LIMIT)
                    // A row counts only if its MD5 (when given) still matches this .MUS.
                    val csv = csvRows[stem.lowercase()]?.takeIf { row ->
                        head == null || head.size >= MUS_READ_LIMIT || IndexCsv.fits(row, head)
                    }
                    val picDoc = csv?.pictureFile?.let { byLowerName[it.lowercase()] }
                    val (cardTitle, cardArtist) = musTitleAndArtist(head, stem, folderLabel.substringAfterLast('/'))
                    val musTitle = csv?.tags?.get("TI") ?: cardTitle
                    val musArtist = csv?.tags?.get("AR") ?: cardArtist
                    out.add(
                        PlayableTrack(
                            id = child.uri.toString(),
                            title = musTitle,
                            artist = musArtist,
                            album = csv?.tags?.get("AL") ?: folderLabel,
                            folderLabel = folderLabel,
                            declaredParts = partCount,
                            hasLyrics = wdsDoc != null,
                            durationMs = csv?.lengthTicks?.let { it * 1000L / SaxSong.PLAYER_CALLS_PER_SECOND } ?: 180_000L,
                            isSax = false,
                            loader = {
                                val musBytes = appContext.contentResolver.openInputStream(child.uri)?.use { it.readBytes() }
                                    ?: error("Cannot read .MUS")
                                val partsMap = mutableMapOf<Int, ByteArray>()
                                if (strDoc != null) {
                                    appContext.contentResolver.openInputStream(strDoc.uri)?.use {
                                        partsMap[2] = it.readBytes()
                                    }
                                }
                                for ((pNum, docFile) in extraParts) {
                                    appContext.contentResolver.openInputStream(docFile.uri)?.use {
                                        partsMap[pNum] = it.readBytes()
                                    }
                                }
                                val wdsBytes = wdsDoc?.let {
                                    appContext.contentResolver.openInputStream(it.uri)?.use { s -> s.readBytes() }
                                }
                                val picBytes = picDoc?.let {
                                    runCatching { appContext.contentResolver.openInputStream(it.uri)?.use { s -> s.readBytes() } }.getOrNull()
                                }
                                wrapLooseMusAsSax(stem, musBytes, partsMap, wdsBytes, csv, picBytes, picDoc?.name)
                            },
                            source = TrackSource.MusFiles(
                                musUri = child.uri.toString(),
                                stem = name.substringBeforeLast('.'),
                                parts = buildMap {
                                    if (strDoc != null) put(2, strDoc.uri.toString())
                                    for ((pNum, docFile) in extraParts) put(pNum, docFile.uri.toString())
                                },
                                wdsUri = wdsDoc?.uri?.toString(),
                                csv = csv,
                                picUri = picDoc?.uri?.toString()
                            )
                        )
                    )
                }
                DiskImageReader.isSupportedImageName(lower) -> {
                    val imgBytes = appContext.contentResolver.openInputStream(child.uri)?.use { it.readBytes() }
                    if (imgBytes != null) {
                        out.addAll(parseDiskImageEntries(child.uri.toString(), name, imgBytes))
                    }
                }
            }
        }
    }

    private fun parseDiskImageEntries(
        baseId: String,
        diskName: String,
        imgBytes: ByteArray
    ): List<PlayableTrack> {
        val entries = DiskImageReader.extractFiles(imgBytes)
        val byUpperPath = entries.associateBy { it.path.uppercase() }
        val results = mutableListOf<PlayableTrack>()

        for (entry in entries) {
            val upper = entry.path.uppercase()
            when {
                upper.endsWith(".SAX") || SaxParser.isSaxHeader(entry.data) -> {
                    val meta = SaxParser.parse(entry.data, metadataOnly = true).getOrNull() ?: continue
                    results.add(
                        PlayableTrack(
                            id = "$baseId#${entry.path}",
                            title = meta.tags["TI"]?.ifBlank { null } ?: entry.name.substringBeforeLast('.'),
                            artist = meta.tags["AR"] ?: meta.tags["CO"] ?: diskName,
                            album = meta.tags["AL"] ?: diskName,
                            folderLabel = diskName,
                            declaredParts = meta.declaredParts,
                            hasLyrics = meta.hasLyricsFlag,
                            durationMs = meta.durationMs(),
                            isSax = true,
                            loader = { SaxParser.parse(entry.data, metadataOnly = false).getOrThrow() },
                            source = TrackSource.DiskEntry(baseId, diskName)
                        )
                    )
                }
                upper.endsWith(".MUS") -> {
                    val stem = upper.removeSuffix(".MUS")
                    val strEntry = byUpperPath["$stem.STR"]
                    val wdsEntry = byUpperPath["$stem.WDS"]
                    val extras = (3..8).mapNotNull { n ->
                        byUpperPath["$stem.SA$n"]?.let { n to it.data }
                    }.toMap()
                    val (musTitle, musArtist) = musTitleAndArtist(entry.data, entry.name.substringBeforeLast('.'), diskName)
                    val partCount = if (extras.isNotEmpty()) extras.keys.max() else if (strEntry != null) 2 else 1
                    results.add(
                        PlayableTrack(
                            id = "$baseId#${entry.path}",
                            title = musTitle,
                            artist = musArtist,
                            album = diskName,
                            folderLabel = diskName,
                            declaredParts = partCount,
                            hasLyrics = wdsEntry != null,
                            durationMs = 180_000L,
                            isSax = false,
                            loader = {
                                val companions = mutableMapOf<Int, ByteArray>()
                                if (strEntry != null) companions[2] = strEntry.data
                                companions.putAll(extras)
                                wrapLooseMusAsSax(
                                    entry.name.substringBeforeLast('.'),
                                    entry.data,
                                    companions,
                                    wdsEntry?.data
                                )
                            },
                            source = TrackSource.DiskEntry(baseId, diskName)
                        )
                    )
                }
            }
        }
        return results
    }

    private fun wrapLooseMusAsSax(
        fallbackTitle: String,
        musBytes: ByteArray,
        companions: Map<Int, ByteArray>,
        wdsBytes: ByteArray?,
        csv: IndexCsv.Song? = null,
        picBytes: ByteArray? = null,
        picName: String? = null
    ): SaxSong {
        val allParts = sortedMapOf<Int, ByteArray>()
        allParts[1] = musBytes
        allParts.putAll(companions)
        val credits = PetsciiDecoder.decodeMusCredits(musBytes)
        val tags = linkedMapOf<String, String>()
        tags["TI"] = credits.firstOrNull()?.plainText?.trim()?.ifBlank { null } ?: fallbackTitle
        credits.getOrNull(1)?.plainText?.trim()?.takeIf { it.isNotBlank() }?.let { tags["AR"] = it }
        credits.getOrNull(2)?.plainText?.trim()?.takeIf { it.isNotBlank() }?.let { tags["AN"] = it }
        // cgsc-indexer's tags win over what the title card says; blank ones leave the card's.
        csv?.tags?.let { tags.putAll(it) }
        val picture = picBytes?.let { C64PicFile.normalize(it, picName ?: "") }?.let { (type, data) ->
            SaxPicture(type, csv?.crop ?: 0, data)
        }
        return SaxSong(
            formatVersion = 1,
            minReaderVersion = 1,
            declaredParts = allParts.keys.maxOrNull() ?: 1,
            videoClock = VideoClock.UNKNOWN,
            hasLyricsFlag = wdsBytes != null,
            lengthTicks = csv?.lengthTicks,
            musicEndTicks = csv?.musicEndTicks,
            tags = tags,
            writer = if (csv != null) "LOOSE .MUS/.STR + INDEX.CSV" else "LOOSE .MUS/.STR",
            parts = allParts,
            wdsBytes = wdsBytes,
            picture = picture
        )
    }

    suspend fun loadFullDetails(track: PlayableTrack): ActiveSongDetails = withContext(Dispatchers.IO) {
        val sax = track.loader()
        val musCredits = sax.parts[1]?.let { PetsciiDecoder.decodeMusCredits(it) } ?: emptyList()
        val strCredits = sax.parts[2]?.let { PetsciiDecoder.decodeMusCredits(it) } ?: emptyList()
        val parsedWds = PetsciiDecoder.parseWds(sax.wdsBytes)
        val bestPic = bestPicture(sax)
        val picBmp = bestPic?.let { C64ArtRenderer.decodeSaxPicture(it) }
        val squareBmp = bestPic?.let { C64ArtRenderer.squareArt(it) }
        val generated = generatedCover(sax, track, musCredits)
        // The phone shows the picture or the generated cover; the car and lock screen follow the Car cover settings.
        val coverBmp = squareBmp ?: generated
        val png = C64ArtRenderer.bitmapToPngBytes(carArt(squareBmp, musCredits) { generated })
        artMemoryCache[track.id] = png
        ActiveSongDetails(
            trackId = track.id,
            saxSong = sax,
            parsedWds = parsedWds,
            musCredits = musCredits,
            strCredits = strCredits,
            pictureBitmap = picBmp,
            squareArtBitmap = squareBmp,
            coverBitmap = coverBmp,
            coverPngBytes = png
        ).also { _activeDetails.value = it }
    }

    private var tvImagesFor: String? = null
    private var tvImagesCache: Pair<ByteArray?, ByteArray?> = null to null

    /**
     * For the SIDAmp TV page: the whole picture as the C64 shows it (320 x 200, or 384 x 256 for a C64U picture)
     * and the .MUS title card, as PNGs (null when the song has none). The TV scales them with sharp pixels.
     */
    @Synchronized
    fun tvImages(details: ActiveSongDetails): Pair<ByteArray?, ByteArray?> {
        if (tvImagesFor == details.trackId) return tvImagesCache
        val pic = bestPicture(details.saxSong)?.let { C64ArtRenderer.decodeRaw(it) }?.let { C64ArtRenderer.bitmapToPngBytes(it) }
        val card = if (details.musCredits.isNotEmpty()) {
            runCatching { C64ArtRenderer.bitmapToPngBytes(org.sidamp.player.ui.PetsciiCardRenderer.render(appContext, details.musCredits)) }.getOrNull()
        } else null
        tvImagesFor = details.trackId
        tvImagesCache = pic to card
        return tvImagesCache
    }

    private fun generatedCover(sax: SaxSong, track: PlayableTrack, musCredits: List<WdsLyricLine>) =
        C64ArtRenderer.renderFallbackTitleCard(
            context = appContext,
            title = sax.tags["TI"] ?: track.title,
            artist = sax.tags["AR"] ?: track.artist,
            partCount = sax.declaredParts,
            credits = musCredits
        )

    /**
     * The art Android Auto and the lock screen get (Settings > Car cover): the picture's square, the .MUS title
     * card, or the title card above the picture. A song without a picture gets the C64 cover or its title card
     * (Settings > No picture); a song without title-card text gets the C64 cover.
     */
    private fun carArt(picture: Bitmap?, musCredits: List<WdsLyricLine>, generated: () -> Bitmap): Bitmap {
        val cfg = _config.value
        val card = if (musCredits.isNotEmpty()) runCatching { PetsciiCardRenderer.render(appContext, musCredits) }.getOrNull() else null
        return when {
            picture == null -> if (cfg.noPictureCover == NoPictureCover.TITLE_CARD && card != null) cardSquare(card, null) else generated()
            card == null -> picture
            cfg.carCover == CarCover.TITLE_CARD -> cardSquare(card, null)
            cfg.carCover == CarCover.BOTH -> cardSquare(card, picture)
            else -> picture
        }
    }

    /** A 600 x 600 square: the title card across the width (sharp pixels), with [picture] below it or centered alone. */
    private fun cardSquare(card: Bitmap, picture: Bitmap?): Bitmap {
        val size = 600
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        canvas.drawColor(android.graphics.Color.BLACK)
        val paint = android.graphics.Paint().apply { isFilterBitmap = false; isAntiAlias = false }
        // The car zooms the art a little to fill its card and cuts the sides: keep the title card inside a margin.
        val usable = size * 3 / 4
        val cardH = (card.height * usable.toFloat() / card.width).toInt().coerceAtMost(if (picture != null) size / 2 else usable)
        val cardW = (card.width * cardH.toFloat() / card.height).toInt()
        if (picture == null) {
            val top = (size - cardH) / 2
            canvas.drawBitmap(card, null, android.graphics.Rect((size - cardW) / 2, top, (size + cardW) / 2, top + cardH), paint)
        } else {
            val top = size / 16
            canvas.drawBitmap(card, null, android.graphics.Rect((size - cardW) / 2, top, (size + cardW) / 2, top + cardH), paint)
            val p = size - cardH - top
            canvas.drawBitmap(picture, null, android.graphics.Rect((size - p) / 2, top + cardH, (size + p) / 2, size), paint)
        }
        return out
    }

    /**
     * Now Playing's third line in the car and on the lock screen: SIDs, stereo, who arranged the SID (AN) and
     * when it came out (SD, else read from the title card). "2 SID · Stereo · DC Star · Feb 1988".
     */
    fun nowPlayingLine(details: ActiveSongDetails): String {
        // The SID arranger comes first: they made this rendition (Chris: "they are the star here too").
        val parts = details.saxSong.declaredParts
        val bits = mutableListOf<String>()
        SongCredits.arranger(details)?.let { bits += "SID by $it" }
        SongCredits.sidDate(details)?.let { bits += it }
        bits += if (parts >= 2) "$parts SID · Stereo" else "1 SID"
        return bits.joinToString(" · ")
    }

    /** Spec order for Android: (online cover, not built yet), else the C64U picture (PU), else PI. */
    private fun bestPicture(sax: SaxSong) =
        sax.enhancedPicture?.takeIf { C64ArtRenderer.decodeRaw(it) != null } ?: sax.picture

    fun getOrGenerateArtworkPng(trackId: String): ByteArray? {
        artMemoryCache[trackId]?.let { return it }
        val track = findTrack(trackId) ?: return null
        return runCatching {
            runBlocking(Dispatchers.IO) {
                val sax = track.loader()
                val musCredits = sax.parts[1]?.let { PetsciiDecoder.decodeMusCredits(it) } ?: emptyList()
                val square = bestPicture(sax)?.let { C64ArtRenderer.squareArt(it) }
                val bmp = carArt(square, musCredits) { generatedCover(sax, track, musCredits) }
                C64ArtRenderer.bitmapToPngBytes(bmp).also { artMemoryCache[trackId] = it }
            }
        }.getOrNull()
    }

    /** Car cover settings changed: forget the art made so far (songs get the new art from the next one on). */
    private fun coverSettingsChanged() {
        artMemoryCache.clear()
        val cfg = _config.value
        SidArtContentProvider.setCoverSettings(cfg.carCover.ordinal, cfg.noPictureCover.ordinal)
    }

    fun findTrack(mediaId: String): PlayableTrack? =
        _tracks.value.firstOrNull { it.id == mediaId }

    /**
     * Title and artist of a .MUS without tags: its title card (SongTitleReader), else the file name and
     * [fallbackArtist] (the folder or disk name).
     */
    private fun musTitleAndArtist(musBytes: ByteArray?, stem: String, fallbackArtist: String): Pair<String, String> {
        val card = musBytes?.let { bytes ->
            runCatching {
                SongTitleReader.read(PetsciiDecoder.decodeMusCredits(bytes).map { it.c64FullLine }, stem)
            }.getOrNull()
        }
        val title = card?.title?.ifBlank { null } ?: SongTitleReader.prettyFileName(stem)
        val artist = card?.artist?.ifBlank { null } ?: fallbackArtist
        return title to artist
    }

    private fun readHeadBytes(uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            val buf = ByteArray(maxBytes)
            var total = 0
            while (total < maxBytes) {
                val r = stream.read(buf, total, maxBytes - total)
                if (r <= 0) break
                total += r
            }
            buf.copyOf(total)
        }
    }.getOrNull()

    private fun addOrReplaceTracks(incoming: List<PlayableTrack>) {
        if (incoming.isEmpty()) return
        synchronized(tracksLock) {
            val map = LinkedHashMap<String, PlayableTrack>()
            for (t in _tracks.value) map[t.id] = t
            for (t in incoming) map[t.id] = t
            _tracks.value = map.values.toList()
        }
    }

    private fun setLibrary(all: List<PlayableTrack>) {
        synchronized(tracksLock) { _tracks.value = all }
    }

    // ------------------------------------------------------------------ library index
    // A small JSON file listing every song found (not the built-in ones), so the next start can show
    // the library and restore the last song at once, before the folders are rescanned.

    private fun saveLibraryIndex() {
        val songs = _tracks.value.filter { it.source != null && it.source !is TrackSource.Demo }
        runCatching {
            val arr = org.json.JSONArray()
            for (t in songs) {
                val o = org.json.JSONObject()
                    .put("id", t.id).put("title", t.title).put("artist", t.artist).put("album", t.album)
                    .put("folder", t.folderLabel).put("parts", t.declaredParts).put("lyrics", t.hasLyrics)
                    .put("dur", t.durationMs).put("sax", t.isSax)
                when (val src = t.source) {
                    is TrackSource.SaxFile -> o.put("kind", "sax").put("uri", src.uri)
                    is TrackSource.MusFiles -> {
                        val parts = org.json.JSONObject()
                        src.parts.forEach { (n, u) -> parts.put(n.toString(), u) }
                        o.put("kind", "mus").put("uri", src.musUri).put("stem", src.stem).put("partUris", parts)
                        src.wdsUri?.let { o.put("wds", it) }
                        src.picUri?.let { o.put("pic", it) }
                        src.csv?.let { c ->
                            val tags = org.json.JSONObject()
                            c.tags.forEach { (k, v) -> tags.put(k, v) }
                            o.put("csv", org.json.JSONObject().put("tags", tags).put("ln", c.lengthTicks ?: 0)
                                .put("me", c.musicEndTicks ?: 0).put("picFile", c.pictureFile ?: "").put("crop", c.crop))
                        }
                    }
                    is TrackSource.DiskEntry -> o.put("kind", "disk").put("uri", src.imageUri).put("image", src.imageName)
                    else -> continue
                }
                arr.put(o)
            }
            val tmp = java.io.File(indexFile.parentFile, indexFile.name + ".tmp")
            val stamps = org.json.JSONObject()
            folderStamps.forEach { (k, v) -> stamps.put(k, v) }
            tmp.writeText(org.json.JSONObject().put("version", 1).put("songs", arr).put("folders", stamps).toString())
            tmp.renameTo(indexFile)
        }
    }

    private fun readLibraryIndex(): List<PlayableTrack> {
        if (!indexFile.exists()) return emptyList()
        val root = org.json.JSONObject(indexFile.readText())
        if (root.optInt("version") != 1) return emptyList()
        root.optJSONObject("folders")?.let { f ->
            folderStamps = buildMap { f.keys().forEach { k -> put(k, f.getString(k)) } }
        }
        val arr = root.getJSONArray("songs")
        val out = ArrayList<PlayableTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val uri = o.getString("uri")
            val source: TrackSource = when (o.getString("kind")) {
                "sax" -> TrackSource.SaxFile(uri)
                "mus" -> {
                    val parts = mutableMapOf<Int, String>()
                    o.optJSONObject("partUris")?.let { p -> p.keys().forEach { k -> parts[k.toInt()] = p.getString(k) } }
                    val csv = o.optJSONObject("csv")?.let { c ->
                        val tags = mutableMapOf<String, String>()
                        c.optJSONObject("tags")?.let { t -> t.keys().forEach { k -> tags[k] = t.getString(k) } }
                        IndexCsv.Song(
                            tags = tags,
                            lengthTicks = c.optInt("ln").takeIf { it > 0 },
                            musicEndTicks = c.optInt("me").takeIf { it > 0 },
                            pictureFile = c.optString("picFile").ifBlank { null },
                            crop = c.optInt("crop"),
                            musMd5 = null
                        )
                    }
                    TrackSource.MusFiles(
                        uri, o.optString("stem", "SONG"), parts, o.optString("wds").ifBlank { null },
                        csv, o.optString("pic").ifBlank { null }
                    )
                }
                "disk" -> TrackSource.DiskEntry(uri, o.optString("image", "DISK"))
                else -> continue
            }
            val id = o.getString("id")
            out += PlayableTrack(
                id = id,
                title = o.optString("title"),
                artist = o.optString("artist"),
                album = o.optString("album"),
                folderLabel = o.optString("folder"),
                declaredParts = o.optInt("parts", 1),
                hasLyrics = o.optBoolean("lyrics"),
                durationMs = o.optLong("dur", 180_000L),
                isSax = o.optBoolean("sax"),
                loader = loaderFor(id, source),
                source = source
            )
        }
        return out
    }

    private fun readUriBytes(uri: String): ByteArray =
        appContext.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
            ?: error("Cannot read $uri")

    /** Rebuilds a song's loader from its index entry. */
    private fun loaderFor(id: String, source: TrackSource): suspend () -> SaxSong = when (source) {
        is TrackSource.Demo -> {
            { SaxParser.parse(appContext.assets.open(source.assetPath).use { it.readBytes() }, metadataOnly = false).getOrThrow() }
        }
        is TrackSource.SaxFile -> {
            { SaxParser.parse(readUriBytes(source.uri), metadataOnly = false).getOrThrow() }
        }
        is TrackSource.MusFiles -> {
            {
                val parts = source.parts.mapValues { (_, u) -> readUriBytes(u) }
                val wds = source.wdsUri?.let { runCatching { readUriBytes(it) }.getOrNull() }
                val pic = source.picUri?.let { runCatching { readUriBytes(it) }.getOrNull() }
                wrapLooseMusAsSax(source.stem, readUriBytes(source.musUri), parts, wds, source.csv, pic, source.csv?.pictureFile)
            }
        }
        is TrackSource.DiskEntry -> {
            {
                val image = readUriBytes(source.imageUri)
                val song = parseDiskImageEntries(source.imageUri, source.imageName, image).firstOrNull { it.id == id }
                    ?: error("Song not found on ${source.imageName}")
                song.loader()
            }
        }
    }
}

/** Who arranged a song for the SID, and when: shown wherever the song plays (phone, car, lock screen). */
object SongCredits {
    /** The arranger's name from AN ("STEREO SID BY DC STARR" -> "DC Starr"), or null. */
    fun arranger(details: ActiveSongDetails): String? =
        details.saxSong.tags["AN"]?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { an -> Regex("\\bBY\\s+(.+)$", RegexOption.IGNORE_CASE).find(an)?.groupValues?.get(1)?.trim() ?: an }
            ?.takeIf { it.isNotEmpty() }
            ?.let { DisplayNames.show(it, PlayableTrack.titleCaseNames) }

    /** The SID date as shown ("Sep 1992"): the SD tag, else read from the .MUS title card; or null. */
    fun sidDate(details: ActiveSongDetails): String? =
        (details.saxSong.tags["SD"]?.let { SidDate.normalize(it) }
            ?: SidDate.fromCard(details.musCredits.map { it.plainText }))
            // A date before 1980 is probably the original song's year (spec). Files can't tell a typed SD from one
            // filled in from the card, so, like cgsc-indexer, any SD before 1980 is flagged: the credit line leaves
            // it out (the Info tab still lists it, marked).
            ?.takeUnless { SidDate.isSuspect(it) }
            ?.let { SidDate.display(it) }
}
