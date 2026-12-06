package org.sidamp.player.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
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
import org.sidamp.player.format.DiskImageReader
import org.sidamp.player.format.ParsedWds
import org.sidamp.player.format.PetsciiDecoder
import org.sidamp.player.format.SaxParser
import org.sidamp.player.format.SaxSong
import org.sidamp.player.format.VideoClock
import org.sidamp.player.format.WdsLyricLine
import org.sidamp.player.settings.PlayerPreferences
import org.sidamp.player.settings.SidAmpConfig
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
    val loader: suspend () -> SaxSong
) {
    fun toMediaItem(
        packageName: String = "org.sidamp.player",
        artworkPng: ByteArray? = null,
        isFavorite: Boolean = false
    ): MediaItem {
        val subtitle = buildString {
            append(if (declaredParts >= 2) "${declaredParts}x SID Stereo" else "Mono SID")
            if (hasLyrics) append(" • +WORDS")
            if (isFavorite) append(" • ★")
        }
        val artUri = SidArtContentProvider.buildArtworkUri(packageName, id)
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifBlank { "Commodore Sidplayer" })
            .setAlbumTitle(album.ifBlank { folderLabel })
            .setSubtitle(subtitle)
            .setArtworkUri(artUri)
            .setIsBrowsable(false)
            .setIsPlayable(true)
        if (artworkPng != null) {
            metaBuilder.setArtworkData(artworkPng, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metaBuilder.build())
            .build()
    }
}

data class ActiveSongDetails(
    val trackId: String,
    val saxSong: SaxSong,
    val parsedWds: ParsedWds?,
    val musCredits: List<WdsLyricLine>,
    val strCredits: List<WdsLyricLine>,
    val pictureBitmap: Bitmap?,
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

class SongRepository(val appContext: Context) {
    val preferences = PlayerPreferences(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val artMemoryCache = ConcurrentHashMap<String, ByteArray>()

    /** True once the built-in songs, saved folders and saved files have all been loaded at startup. */
    private val _libraryReady = MutableStateFlow(false)
    val libraryReady: StateFlow<Boolean> = _libraryReady.asStateFlow()

    /** Folders already scanned this session, so a saved folder is not scanned twice. */
    private val scannedTrees = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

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

    private val _tempoStep = MutableStateFlow(5) // 1..9, 5 = 100% normal speed (matches C64 SIDAmp)
    val tempoStep: StateFlow<Int> = _tempoStep.asStateFlow()

    init {
        scope.launch {
            loadBuiltInDemo()
            // Startup: reload everything the listener added before, then say the library is ready
            // (the player waits for this before restoring the last song and queue).
            val firstConfig = preferences.configFlow.first()
            _config.value = firstConfig
            for (uriStr in firstConfig.savedTreeUris) {
                runCatching { scanFolderTree(Uri.parse(uriStr), persist = false) }
            }
            for (uriStr in preferences.readSavedFileUris()) {
                runCatching { importSingleUri(Uri.parse(uriStr), persist = false) }
            }
            _libraryReady.value = true
            preferences.configFlow.collect { cfg ->
                _config.value = cfg
                for (uriStr in cfg.savedTreeUris) {
                    if (uriStr !in scannedTrees) runCatching { scanFolderTree(Uri.parse(uriStr), persist = false) }
                }
            }
        }
    }

    fun updateLiveTelemetry(lyricIdx: Int, voices: List<VoiceTelemetry>) {
        _liveLyricIndex.value = lyricIdx
        _liveVoices.value = voices
    }

    fun setTempoStep(step: Int) {
        _tempoStep.value = step.coerceIn(1, 9)
    }

    // Matches exact C64 SIDAmp main_9vars.s `ptt: .byte 50,62,75,87,100,112,125,150,200`!
    fun tempoMultiplierForStep(step: Int): Double = when (step) {
        1 -> 0.50
        2 -> 0.62
        3 -> 0.75
        4 -> 0.87
        5 -> 1.00
        6 -> 1.12
        7 -> 1.25
        8 -> 1.50
        9 -> 2.00
        else -> 1.00
    }

    /** Built-in songs, in playlist order. They always sit at the top of the list. */
    private val builtInDemos = listOf("SIDAmp Anthem.sax", "Johnny B Goode.sax")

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
                    loader = { SaxParser.parse(bytes, metadataOnly = false).getOrThrow() }
                )
            }.getOrNull()
        }
        if (demos.isEmpty()) return
        // Demos first, then whatever the user has added, keeping both orders.
        val demoIds = demos.map { it.id }.toSet()
        _tracks.value = demos + _tracks.value.filter { it.id !in demoIds }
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
            if (kept) preferences.addSavedFileUri(uri.toString())
        }
        val doc = DocumentFile.fromSingleUri(appContext, uri)
        val name = doc?.name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "song.sax"
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext null

        val lower = name.lowercase()
        when {
            DiskImageReader.isSupportedImageName(lower) -> {
                val imported = parseDiskImageEntries(uri.toString(), name, bytes)
                addOrReplaceTracks(imported)
                imported.firstOrNull()
            }
            lower.endsWith(".sax") || SaxParser.isSaxHeader(bytes) -> {
                val meta = SaxParser.parse(bytes, metadataOnly = true).getOrNull() ?: return@withContext null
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
                    }
                )
                addOrReplaceTracks(listOf(track))
                track
            }
            lower.endsWith(".mus") -> {
                val credits = PetsciiDecoder.decodeMusCredits(bytes)
                val track = PlayableTrack(
                    id = uri.toString(),
                    title = credits.firstOrNull()?.plainText?.trim()?.ifBlank { null } ?: name.substringBeforeLast('.'),
                    artist = credits.getOrNull(1)?.plainText?.trim() ?: "Compute!'s Sidplayer",
                    album = "Imported .MUS",
                    folderLabel = "Imported Songs",
                    declaredParts = 1,
                    hasLyrics = false,
                    durationMs = 180_000L,
                    isSax = false,
                    loader = {
                        val raw = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: bytes
                        wrapLooseMusAsSax(name.substringBeforeLast('.'), raw, emptyMap(), null)
                    }
                )
                addOrReplaceTracks(listOf(track))
                track
            }
            else -> null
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

        val rootDoc = DocumentFile.fromTreeUri(appContext, treeUri) ?: return@withContext 0
        val discovered = mutableListOf<PlayableTrack>()
        walkDocumentFolder(rootDoc, rootDoc.name ?: "Music Folder", discovered)
        addOrReplaceTracks(discovered)
        discovered.size
    }

    private fun walkDocumentFolder(
        folder: DocumentFile,
        folderLabel: String,
        out: MutableList<PlayableTrack>
    ) {
        val children = folder.listFiles()
        val byLowerName = children.filter { it.isFile && it.name != null }
            .associateBy { it.name!!.lowercase() }

        for (child in children) {
            if (child.isDirectory) {
                walkDocumentFolder(child, "${folderLabel}/${child.name ?: "Subfolder"}", out)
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
                            }
                        )
                    )
                }
                lower.endsWith(".mus") -> {
                    val strDoc = byLowerName["$baseLower.str"]
                    val wdsDoc = byLowerName["$baseLower.wds"]
                    val extraParts = (3..8).mapNotNull { n ->
                        byLowerName["$baseLower.sa$n"]?.let { n to it }
                    }.toMap()
                    val partCount = if (extraParts.isNotEmpty()) extraParts.keys.max() else if (strDoc != null) 2 else 1

                    out.add(
                        PlayableTrack(
                            id = child.uri.toString(),
                            title = name.substringBeforeLast('.'),
                            artist = folderLabel,
                            album = folderLabel,
                            folderLabel = folderLabel,
                            declaredParts = partCount,
                            hasLyrics = wdsDoc != null,
                            durationMs = 180_000L,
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
                                wrapLooseMusAsSax(name.substringBeforeLast('.'), musBytes, partsMap, wdsBytes)
                            }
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
                            loader = { SaxParser.parse(entry.data, metadataOnly = false).getOrThrow() }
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
                    val credits = PetsciiDecoder.decodeMusCredits(entry.data)
                    val partCount = if (extras.isNotEmpty()) extras.keys.max() else if (strEntry != null) 2 else 1
                    results.add(
                        PlayableTrack(
                            id = "$baseId#${entry.path}",
                            title = credits.firstOrNull()?.plainText?.trim()?.ifBlank { null }
                                ?: entry.name.substringBeforeLast('.'),
                            artist = credits.getOrNull(1)?.plainText?.trim()?.ifBlank { null } ?: diskName,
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
                            }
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
        wdsBytes: ByteArray?
    ): SaxSong {
        val allParts = sortedMapOf<Int, ByteArray>()
        allParts[1] = musBytes
        allParts.putAll(companions)
        val credits = PetsciiDecoder.decodeMusCredits(musBytes)
        val tags = linkedMapOf<String, String>()
        tags["TI"] = credits.firstOrNull()?.plainText?.trim()?.ifBlank { null } ?: fallbackTitle
        credits.getOrNull(1)?.plainText?.trim()?.takeIf { it.isNotBlank() }?.let { tags["AR"] = it }
        credits.getOrNull(2)?.plainText?.trim()?.takeIf { it.isNotBlank() }?.let { tags["AN"] = it }
        return SaxSong(
            formatVersion = 1,
            minReaderVersion = 1,
            declaredParts = allParts.keys.maxOrNull() ?: 1,
            videoClock = VideoClock.UNKNOWN,
            hasLyricsFlag = wdsBytes != null,
            lengthTicks = null,
            musicEndTicks = null,
            tags = tags,
            writer = "LOOSE .MUS/.STR",
            parts = allParts,
            wdsBytes = wdsBytes,
            picture = null
        )
    }

    suspend fun loadFullDetails(track: PlayableTrack): ActiveSongDetails = withContext(Dispatchers.IO) {
        val sax = track.loader()
        val musCredits = sax.parts[1]?.let { PetsciiDecoder.decodeMusCredits(it) } ?: emptyList()
        val strCredits = sax.parts[2]?.let { PetsciiDecoder.decodeMusCredits(it) } ?: emptyList()
        val parsedWds = PetsciiDecoder.parseWds(sax.wdsBytes)
        val picBmp = sax.picture?.let { C64ArtRenderer.decodeSaxPicture(it) }
        val coverBmp = picBmp ?: C64ArtRenderer.renderFallbackTitleCard(
            context = appContext,
            title = sax.tags["TI"] ?: track.title,
            artist = sax.tags["AR"] ?: track.artist,
            partCount = sax.declaredParts,
            credits = musCredits
        )
        val png = C64ArtRenderer.bitmapToPngBytes(coverBmp)
        artMemoryCache[track.id] = png
        ActiveSongDetails(
            trackId = track.id,
            saxSong = sax,
            parsedWds = parsedWds,
            musCredits = musCredits,
            strCredits = strCredits,
            pictureBitmap = picBmp,
            coverBitmap = coverBmp,
            coverPngBytes = png
        ).also { _activeDetails.value = it }
    }

    fun getOrGenerateArtworkPng(trackId: String): ByteArray? {
        artMemoryCache[trackId]?.let { return it }
        val track = findTrack(trackId) ?: return null
        return runCatching {
            runBlocking(Dispatchers.IO) {
                val sax = track.loader()
                val musCredits = sax.parts[1]?.let { PetsciiDecoder.decodeMusCredits(it) } ?: emptyList()
                val bmp = sax.picture?.let { C64ArtRenderer.decodeSaxPicture(it) }
                    ?: C64ArtRenderer.renderFallbackTitleCard(
                        context = appContext,
                        title = sax.tags["TI"] ?: track.title,
                        artist = sax.tags["AR"] ?: track.artist,
                        partCount = sax.declaredParts,
                        credits = musCredits
                    )
                C64ArtRenderer.bitmapToPngBytes(bmp).also { artMemoryCache[trackId] = it }
            }
        }.getOrNull()
    }

    fun findTrack(mediaId: String): PlayableTrack? =
        _tracks.value.firstOrNull { it.id == mediaId }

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
        val map = LinkedHashMap<String, PlayableTrack>()
        for (t in _tracks.value) map[t.id] = t
        for (t in incoming) map[t.id] = t
        _tracks.value = map.values.toList()
    }
}
