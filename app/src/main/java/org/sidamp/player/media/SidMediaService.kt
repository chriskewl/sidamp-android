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
import org.sidamp.player.MainActivity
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
        const val FOLDER_PREFIX = "folder:"

        const val CMD_TOGGLE_FAVORITE = "org.sidamp.player.TOGGLE_FAVORITE"
        const val CMD_TOGGLE_SID_MODEL = "org.sidamp.player.TOGGLE_SID_MODEL"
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

        serviceScope.launch {
            repository.config.collect {
                mediaLibrarySession?.setCustomLayout(buildCustomButtons())
            }
        }
        serviceScope.launch {
            repository.tracks.collect {
                mediaLibrarySession?.notifyChildrenChanged(ROOT_ID, 3, null)
                mediaLibrarySession?.notifyChildrenChanged(TAB_ALL_SONGS, it.size, null)
            }
        }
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

    private fun buildCustomButtons(): ImmutableList<CommandButton> {
        val currentId = player.currentMediaItem?.mediaId
        val isFav = currentId != null && currentId in repository.config.value.favorites
        val model = repository.config.value.sidModel

        val favBtn = CommandButton.Builder()
            .setDisplayName(if (isFav) "Unfavorite" else "Favorite")
            .setIconResId(
                if (isFav) android.R.drawable.btn_star_big_on else android.R.drawable.btn_star_big_off
            )
            .setSessionCommand(SessionCommand(CMD_TOGGLE_FAVORITE, Bundle.EMPTY))
            .build()

        val chipBtn = CommandButton.Builder()
            .setDisplayName(if (model == SidModel.MOS_6581) "SID: 6581" else "SID: 8580")
            .setIconResId(android.R.drawable.ic_menu_preferences)
            .setSessionCommand(SessionCommand(CMD_TOGGLE_SID_MODEL, Bundle.EMPTY))
            .build()

        return ImmutableList.of(favBtn, chipBtn)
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
                putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
                putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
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
            val pkg = packageName
            val favSet = repository.config.value.favorites
            val allTracks = repository.tracks.value

            if (parentId == TAB_ALL_SONGS || parentId == TAB_FAVORITES || parentId.startsWith(FOLDER_PREFIX)) {
                lastBrowsedParentId = parentId
            }

            val items: List<MediaItem> = when (parentId) {
                ROOT_ID -> listOf(
                    browsableFolder(TAB_ALL_SONGS, "All Songs (${allTracks.size})", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    browsableFolder(TAB_FAVORITES, "Favorites (${allTracks.count { it.id in favSet }})", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    browsableFolder(TAB_FOLDERS, "Folders & Disks", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
                )
                TAB_ALL_SONGS -> allTracks.map { it.toMediaItem(packageName = pkg, isFavorite = it.id in favSet) }
                TAB_FAVORITES -> allTracks.filter { it.id in favSet }.map { it.toMediaItem(packageName = pkg, isFavorite = true) }
                TAB_FOLDERS -> {
                    allTracks.groupBy { it.folderLabel }.map { (folderName, songs) ->
                        browsableFolder(
                            "$FOLDER_PREFIX$folderName",
                            "$folderName (${songs.size})",
                            MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
                        )
                    }
                }
                else -> if (parentId.startsWith(FOLDER_PREFIX)) {
                    val folder = parentId.removePrefix(FOLDER_PREFIX)
                    allTracks.filter { it.folderLabel == folder }.map {
                        it.toMediaItem(packageName = pkg, isFavorite = it.id in favSet)
                    }
                } else {
                    emptyList()
                }
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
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

        private fun browsableFolder(id: String, title: String, mediaType: Int): MediaItem =
            MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(title)
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(mediaType)
                        .build()
                )
                .build()
    }
}
