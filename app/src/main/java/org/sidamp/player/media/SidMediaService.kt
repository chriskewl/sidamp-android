package org.sidamp.player.media

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.media3.common.Player
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import com.google.common.util.concurrent.SettableFuture
import org.sidamp.player.MainActivity
import org.sidamp.player.R
import org.sidamp.player.format.DisplayNames
import org.sidamp.player.settings.SidModel

/**
 * MediaLibraryService exposing SIDAmp to Android Auto head units, Bluetooth, Wear OS, and Lock Screen.
 */
@OptIn(UnstableApi::class)
class SidMediaService : MediaLibraryService() {

    companion object {
        const val ROOT_ID = "sidamp_root"
        const val TAB_ALL_SONGS = "sidamp_all"
        const val TAB_FAVORITES = "sidamp_favorites"
        const val TAB_FOLDERS = "sidamp_folders"
        const val TAB_DISKS = "sidamp_disks"
        const val FOLDER_PREFIX = "folder:"

        const val CMD_TOGGLE_FAVORITE = "org.sidamp.player.TOGGLE_FAVORITE"
        const val CMD_TOGGLE_SID_MODEL = "org.sidamp.player.TOGGLE_SID_MODEL"
        const val CMD_TOGGLE_SHUFFLE = "org.sidamp.player.TOGGLE_SHUFFLE"
        const val CMD_CYCLE_PLAY_MODE = "org.sidamp.player.CYCLE_PLAY_MODE"

        private const val STYLE_BROWSABLE = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        private const val STYLE_PLAYABLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        private const val STYLE_LIST = 1
        private const val STYLE_GRID = 2
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repository: SongRepository
    private lateinit var player: SidAudioPlayer
    private var mediaLibrarySession: MediaLibrarySession? = null
    @Volatile private var lastBrowsedParentId: String = TAB_ALL_SONGS

    override fun onCreate() {
        super.onCreate()
        repository = SidLibraryHub.get(this)
        player = SidAudioPlayer(Looper.getMainLooper(), repository)

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(sessionActivityIntent)
            .setCustomLayout(buildCustomButtons())
            .build()

        var lastNames: Any? = null
        serviceScope.launch {
            repository.config.collect { cfg ->
                mediaLibrarySession?.setCustomLayout(buildCustomButtons())
                // Names or favorites changed: the car's lists show them, so refresh every tab.
                val names = cfg.songNameStyle to cfg.favorites
                if (lastNames != null && lastNames != names) refreshTabs()
                lastNames = names
            }
        }
        serviceScope.launch {
            repository.tracks.collect { refreshTabs() }
        }
        // The star follows the song that's playing; shuffle and play mode follow the player.
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaLibrarySession?.setCustomLayout(buildCustomButtons())
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                mediaLibrarySession?.setCustomLayout(buildCustomButtons())
            }
            override fun onRepeatModeChanged(repeatMode: Int) {
                mediaLibrarySession?.setCustomLayout(buildCustomButtons())
            }
        })
    }

    private fun refreshTabs() {
        val session = mediaLibrarySession ?: return
        val n = repository.tracks.value.size
        session.notifyChildrenChanged(ROOT_ID, 4, null)
        for (tab in listOf(TAB_ALL_SONGS, TAB_FAVORITES, TAB_FOLDERS, TAB_DISKS)) session.notifyChildrenChanged(tab, n, null)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaLibrarySession?.run {
            player.release()
            release()
        }
        mediaLibrarySession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * The car's buttons beside play: Favorite and the SID chip first (Android Auto shows these next to the
     * transport controls), then shuffle and play mode (under the car's "more" button). Our own icons.
     */
    private fun buildCustomButtons(): ImmutableList<CommandButton> {
        val currentId = player.currentMediaItem?.mediaId
        val isFav = currentId != null && currentId in repository.config.value.favorites
        val model = repository.config.value.sidModel
        val shuffle = player.shuffleModeEnabled
        val repeat = player.repeatMode

        val favBtn = CommandButton.Builder()
            .setDisplayName(if (isFav) "Unfavorite" else "Favorite")
            .setIconResId(if (isFav) R.drawable.ic_auto_heart_on else R.drawable.ic_auto_heart)
            .setSessionCommand(SessionCommand(CMD_TOGGLE_FAVORITE, Bundle.EMPTY))
            .build()
        val chipBtn = CommandButton.Builder()
            .setDisplayName(if (model == SidModel.MOS_6581) "SID chip: 6581" else "SID chip: 8580")
            .setIconResId(if (model == SidModel.MOS_6581) R.drawable.ic_auto_chip_6581 else R.drawable.ic_auto_chip_8580)
            .setSessionCommand(SessionCommand(CMD_TOGGLE_SID_MODEL, Bundle.EMPTY))
            .build()
        val shuffleBtn = CommandButton.Builder()
            .setDisplayName(if (shuffle) "Shuffle: on" else "Shuffle: off")
            .setIconResId(if (shuffle) R.drawable.ic_auto_shuffle_on else R.drawable.ic_auto_shuffle)
            .setSessionCommand(SessionCommand(CMD_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .build()
        val modeBtn = CommandButton.Builder()
            .setDisplayName(
                when (repeat) {
                    Player.REPEAT_MODE_ALL -> "Play mode: loop all"
                    Player.REPEAT_MODE_ONE -> "Play mode: loop 1"
                    else -> "Play mode: to the end"
                }
            )
            .setIconResId(
                when (repeat) {
                    Player.REPEAT_MODE_ALL -> R.drawable.ic_auto_repeat_all
                    Player.REPEAT_MODE_ONE -> R.drawable.ic_auto_repeat_one
                    else -> R.drawable.ic_auto_repeat_off
                }
            )
            .setSessionCommand(SessionCommand(CMD_CYCLE_PLAY_MODE, Bundle.EMPTY))
            .build()
        return ImmutableList.of(favBtn, chipBtn, shuffleBtn, modeBtn)
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val base = super.onConnect(session, controller)
            val sessionCommands = base.availableSessionCommands.buildUpon()
                .add(SessionCommand(CMD_TOGGLE_FAVORITE, Bundle.EMPTY))
                .add(SessionCommand(CMD_TOGGLE_SID_MODEL, Bundle.EMPTY))
                .add(SessionCommand(CMD_TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(CMD_CYCLE_PLAY_MODE, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(base.availablePlayerCommands)
                .setAvailableSessionCommands(sessionCommands)
                .setCustomLayout(buildCustomButtons())
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_TOGGLE_FAVORITE -> {
                    val curId = player.currentMediaItem?.mediaId
                    if (!curId.isNullOrBlank()) {
                        serviceScope.launch {
                            repository.preferences.toggleFavorite(curId)
                            mediaLibrarySession?.setCustomLayout(buildCustomButtons())
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                CMD_TOGGLE_SID_MODEL -> {
                    serviceScope.launch {
                        val next = if (repository.config.value.sidModel == SidModel.MOS_6581) {
                            SidModel.MOS_8580
                        } else {
                            SidModel.MOS_6581
                        }
                        repository.preferences.setSidModel(next)
                        mediaLibrarySession?.setCustomLayout(buildCustomButtons())
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                CMD_TOGGLE_SHUFFLE -> {
                    player.shuffleModeEnabled = !player.shuffleModeEnabled
                    mediaLibrarySession?.setCustomLayout(buildCustomButtons())
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                CMD_CYCLE_PLAY_MODE -> {
                    // Same cycle as the phone: loop all -> loop 1 -> to the end -> loop all.
                    player.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                        else -> Player.REPEAT_MODE_ALL
                    }
                    mediaLibrarySession?.setCustomLayout(buildCustomButtons())
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val extra = Bundle().apply {
                // Content-style hints so Android Auto renders crisp grid/list icons cleanly
                putInt(STYLE_BROWSABLE, STYLE_LIST)
                putInt(STYLE_PLAYABLE, STYLE_LIST)
            }
            val rootParams = LibraryParams.Builder()
                .setExtras(extra)
                .build()
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("SIDAmp")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (repository.libraryReady.value || parentId == ROOT_ID) {
                return Futures.immediateFuture(childrenNow(parentId, params))
            }
            // Android Auto can start SIDAmp without the phone app: wait (a few seconds at most) for the
            // library to load from its saved index, instead of answering with an empty list.
            val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch {
                withTimeoutOrNull(8_000) { repository.libraryReady.first { it } }
                result.set(childrenNow(parentId, params))
            }
            return result
        }

        private fun childrenNow(parentId: String, params: LibraryParams?): LibraryResult<ImmutableList<MediaItem>> {
            val pkg = packageName
            val favSet = repository.config.value.favorites
            val allTracks = repository.tracks.value

            val pkgName = pkg
            fun isDisk(t: PlayableTrack) = t.source is TrackSource.DiskEntry
            fun albums(tracks: List<PlayableTrack>) = tracks.groupBy { it.folderLabel }.map { (folder, songs) ->
                browsableFolder(
                    "$FOLDER_PREFIX$folder",
                    DisplayNames.show(folder.substringAfterLast('/'), PlayableTrack.titleCaseNames),
                    MediaMetadata.MEDIA_TYPE_ALBUM,
                    subtitle = if (songs.size == 1) "1 song" else "${songs.size} songs",
                    artworkUri = SidArtContentProvider.buildArtworkUri(pkgName, songs.first().id)
                )
            }
            if (parentId == TAB_ALL_SONGS || parentId == TAB_FAVORITES || parentId.startsWith(FOLDER_PREFIX)) {
                lastBrowsedParentId = parentId
            }

            val items: List<MediaItem> = when (parentId) {
                // The same four places as the phone's Library: All songs, Favorites, Folders, Disks.
                ROOT_ID -> listOf(
                    browsableFolder(TAB_ALL_SONGS, "All songs", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, childStyle = STYLE_LIST),
                    browsableFolder(TAB_FAVORITES, "Favorites", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, childStyle = STYLE_LIST),
                    browsableFolder(TAB_FOLDERS, "Folders", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, childStyle = STYLE_GRID),
                    browsableFolder(TAB_DISKS, "Disks", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, childStyle = STYLE_GRID)
                )
                TAB_ALL_SONGS -> allTracks.map { it.toMediaItem(packageName = pkg, isFavorite = it.id in favSet) }
                TAB_FAVORITES -> allTracks.filter { it.id in favSet }.map { it.toMediaItem(packageName = pkg, isFavorite = true) }
                TAB_FOLDERS -> albums(allTracks.filterNot { isDisk(it) })
                TAB_DISKS -> albums(allTracks.filter { isDisk(it) })
                else -> if (parentId.startsWith(FOLDER_PREFIX)) {
                    val folder = parentId.removePrefix(FOLDER_PREFIX)
                    allTracks.filter { it.folderLabel == folder }.map {
                        it.toMediaItem(packageName = pkg, isFavorite = it.id in favSet)
                    }
                } else {
                    emptyList()
                }
            }
            return LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val track = repository.findTrack(mediaId)
                ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            val fav = mediaId in repository.config.value.favorites
            return Futures.immediateFuture(
                LibraryResult.ofItem(track.toMediaItem(packageName = packageName, isFavorite = fav), null)
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val pkg = packageName
            val favs = repository.config.value.favorites
            val resolved = mediaItems.map { req ->
                repository.findTrack(req.mediaId)?.toMediaItem(packageName = pkg, isFavorite = req.mediaId in favs) ?: req
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val pkg = packageName
            val favs = repository.config.value.favorites
            if (mediaItems.size == 1) {
                val selectedId = mediaItems[0].mediaId
                val all = repository.tracks.value
                // Expand single-song tap on Android Auto into the active folder/favorites/all-songs queue!
                val contextList = when {
                    lastBrowsedParentId == TAB_FAVORITES -> all.filter { it.id in favs }
                    lastBrowsedParentId.startsWith(FOLDER_PREFIX) -> {
                        val folder = lastBrowsedParentId.removePrefix(FOLDER_PREFIX)
                        all.filter { it.folderLabel == folder }
                    }
                    else -> all
                }.let { list -> if (list.any { it.id == selectedId }) list else all }

                val idx = contextList.indexOfFirst { it.id == selectedId }
                if (idx >= 0) {
                    val fullQueue = contextList.map {
                        it.toMediaItem(packageName = pkg, isFavorite = it.id in favs)
                    }.toMutableList()
                    return Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(fullQueue, idx, startPositionMs.coerceAtLeast(0L))
                    )
                }
            }
            val resolved = mediaItems.map { req ->
                repository.findTrack(req.mediaId)?.toMediaItem(packageName = pkg, isFavorite = req.mediaId in favs) ?: req
            }.toMutableList()
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(resolved, startIndex.coerceAtLeast(0), startPositionMs.coerceAtLeast(0L))
            )
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val matches = searchTracks(query)
            session.notifySearchResultChanged(browser, query, matches.size, params)
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val pkg = packageName
            val favs = repository.config.value.favorites
            val matches = searchTracks(query).map { it.toMediaItem(packageName = pkg, isFavorite = it.id in favs) }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(matches), params))
        }

        private fun searchTracks(query: String): List<PlayableTrack> {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return repository.tracks.value
            return repository.tracks.value.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q) ||
                    it.folderLabel.lowercase().contains(q)
            }
        }

        private fun browsableFolder(
            id: String,
            title: String,
            mediaType: Int,
            subtitle: String? = null,
            artworkUri: android.net.Uri? = null,
            childStyle: Int? = null
        ): MediaItem {
            val meta = MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
            if (subtitle != null) meta.setSubtitle(subtitle)
            if (artworkUri != null) meta.setArtworkUri(artworkUri)
            if (childStyle != null) {
                // How the car lays out this tab's contents: a list of songs, or a grid of album covers.
                meta.setExtras(Bundle().apply {
                    putInt(STYLE_BROWSABLE, childStyle)
                    putInt(STYLE_PLAYABLE, STYLE_LIST)
                })
            }
            return MediaItem.Builder().setMediaId(id).setMediaMetadata(meta.build()).build()
        }
    }
}
