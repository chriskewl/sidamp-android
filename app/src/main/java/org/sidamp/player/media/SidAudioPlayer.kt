package org.sidamp.player.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.sidamp.player.settings.PlayerPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.sidamp.player.engine.MultiSidMixer
import org.sidamp.player.cast.CastHub
import org.sidamp.player.cast.CastMeta
import org.sidamp.player.cast.CastState
import kotlinx.coroutines.delay

/** How long a new loop or song load waits for a stopping loop to finish its last write. */
private const val STOP_WAIT_MS = 500L
/** While casting, render this far ahead of the clock so the TV's buffer never runs dry. */
private const val CAST_LEAD_US = 1_000_000L
/** About how far the TV plays behind the phone while casting to the SIDAmp page (lead + the page's buffer). */
private const val CAST_BEHIND_MS = 1_400L
/** The TV gets this long to open the stream before casting gives up with a message. */
private const val LISTENER_TIMEOUT_MS = 12_000L

/**
 * Custom Jetpack Media3 SimpleBasePlayer backed by MultiSidMixer + Hardware-Native PCM AudioTrack.
 * Handles Android & Android Auto AudioFocus (pause on call/other music, duck on navigation voice),
 * ACTION_AUDIO_BECOMING_NOISY (headphone/car unplug), and URGENT_AUDIO real-time priority.
 */
@OptIn(UnstableApi::class)
class SidAudioPlayer(
    looper: Looper,
    private val repository: SongRepository
) : SimpleBasePlayer(looper) {

    private val appContext: Context = repository.appContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(looper)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Match native Android / Android Auto output sample rate (48,000 Hz on car head units & modern phones)
    private val sampleRate: Int = audioManager
        .getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
        ?.toIntOrNull()
        ?.coerceIn(44100, 96000)
        ?: 48000

    private val mixer = MultiSidMixer(sampleRate = sampleRate)

    /** Casting: while a TV is connected the sound goes there instead of this phone's speaker. */
    private val cast = CastHub.get(appContext)
    /** The next loop starts because the last song ended on its own (no jump: the TV keeps its stream). */
    @Volatile private var naturalTransition = false
    /** Paused while casting with the TV still holding the stream: unpausing just tells the TV to play on. */
    @Volatile private var castPaused = false

    private var playlistItems: MutableList<MediaItem> = mutableListOf()
    private var currentIndex: Int = 0
    private var playWhenReadyFlag: Boolean = false
    private var playWhenReadyReason: Int = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    private var resumeOnFocusGain: Boolean = false
    private var hasAudioFocus: Boolean = false
    private var noisyReceiverRegistered: Boolean = false

    private var playbackStateFlag: Int = Player.STATE_IDLE
    private var shuffleFlag: Boolean = false
    /**
     * Shuffle reorders the queue itself (the playing song first, then the rest at random), so
     * Up next, the car's queue and next/previous all agree. This holds the order from before
     * shuffle was turned on, to go back to when it's turned off. Null while shuffle is off.
     */
    private var unshuffledItems: MutableList<MediaItem>? = null
    private var repeatModeFlag: Int = Player.REPEAT_MODE_ALL

    private var renderJob: Job? = null
    private var loadJob: Job? = null

    /** True while the queue is "the whole library": it then grows and shrinks with the library. */
    private var queueFollowsLibrary: Boolean = true
    /** Set once the saved song/queue has been restored at startup (or the listener picked one first). */
    private var restoreDone: Boolean = false
    @Volatile private var currentDurationMs: Long = 180_000L
    /** The AudioTrack the render loop is writing to, so a stop can silence it at once. */
    @Volatile private var activeAudioTrack: AudioTrack? = null
    /** A render loop that has been told to stop but may still be finishing its last write. */
    private var stoppingJob: Job? = null

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                mixer.duckGain = 1.0f
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    playWhenReadyFlag = true
                    playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                    startAudioLoop()
                    invalidateState()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Another music app started playing: yield focus and pause cleanly (no overlapping audio!)
                hasAudioFocus = false
                resumeOnFocusGain = false
                mixer.duckGain = 1.0f
                if (playWhenReadyFlag) {
                    playWhenReadyFlag = false
                    playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                    stopAudioLoop()
                    invalidateState()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // Phone call or voice assistant: pause and auto-resume when finished
                hasAudioFocus = false
                mixer.duckGain = 1.0f
                if (playWhenReadyFlag) {
                    resumeOnFocusGain = true
                    playWhenReadyFlag = false
                    playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                    stopAudioLoop()
                    invalidateState()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Turn-by-turn navigation prompt in Android Auto: duck volume smoothly
                mixer.duckGain = 0.25f
            }
        }
    }

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(audioAttributes)
        .setAcceptsDelayedFocusGain(true)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
        .build()

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && playWhenReadyFlag) {
                resumeOnFocusGain = false
                playWhenReadyFlag = false
                playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                abandonFocus()
                stopAudioLoop()
                invalidateState()
            }
        }
    }

    init {
        cast.pcmRate = sampleRate
        scope.launch {
            // Casting started or stopped: move the sound between the phone and the TV.
            var wasCasting = cast.isCasting
            cast.state.collect { st ->
                val casting = st.phase == CastState.Phase.CASTING
                if (casting != wasCasting) {
                    wasCasting = casting
                    castPaused = false // a new cast (or none): nothing on a TV is paused for us
                    mainHandler.post {
                        // The cast loop ends by itself when the TV goes, so go by whether we should be playing,
                        // not by whether a loop still runs (it may already have stopped).
                        if (playWhenReadyFlag || renderJob?.isActive == true) {
                            stopAudioLoop()
                            if (!casting) {
                                // Back on the phone: the phone rendered about 1.4 s ahead of what the TV played
                                // (our lead plus the page's buffer), so pick up where the TV was.
                                val back = (CAST_BEHIND_MS * mixer.tempoMultiplier).toLong()
                                mixer.seekToMs((mixer.currentPositionMs() - back).coerceAtLeast(0L))
                            }
                            if (playWhenReadyFlag) startAudioLoop()
                            invalidateState()
                        }
                    }
                }
            }
        }
        scope.launch {
            repository.config.collect { cfg ->
                cast.setScreen(cfg.tvScreen.key, cfg.screensaverDouble)
                cast.setLyricStyle(
                    if (cfg.lyricFontMode == org.sidamp.player.settings.LyricFontMode.C64) "c64" else "modern",
                    if (cfg.lyricColorMode == org.sidamp.player.settings.LyricColorMode.ORIGINAL_C64) "c64" else "white",
                    cfg.lyricStyle.name.lowercase()
                )
                mixer.sidModel = cfg.sidModel
                mixer.stereoSeparation = cfg.stereoSeparation
                mixer.masterVolume = cfg.masterVolume
                mixer.monoMirror = cfg.monoMirrorSecondSid
                mixer.gapKillerMode = cfg.gapKillerMode
            }
        }
        scope.launch {
            repository.tempoStep.collect { step ->
                mixer.tempoMultiplier = repository.tempoMultiplierForStep(step)
                mainHandler.post { notifyUiState() }
            }
        }
        scope.launch {
            // Wait until saved folders and files have reloaded, then put the listener back where
            // they left off, and from then on keep the queue in step with the library.
            repository.libraryReady.first { it }
            val resume = repository.preferences.readResume()
            mainHandler.post { restoreLastSession(resume) }
            repository.tracks.collect { tracks -> mainHandler.post { syncQueueWithLibrary(tracks) } }
        }
    }

    /** Shuffles the queue: the playing song stays, everything else follows in a random order. */
    private fun shuffleQueue() {
        if (unshuffledItems == null) unshuffledItems = playlistItems.toMutableList()
        val current = playlistItems.getOrNull(currentIndex) ?: return
        val rest = playlistItems.filterIndexed { i, _ -> i != currentIndex }.shuffled()
        playlistItems = (listOf(current) + rest).toMutableList()
        currentIndex = 0
    }

    /** Back to the order from before shuffle, at the song that's playing. */
    private fun unshuffleQueue() {
        val original = unshuffledItems ?: return
        unshuffledItems = null
        val currentId = playlistItems.getOrNull(currentIndex)?.mediaId
        // The playing item carries the loaded art and credits: keep that copy.
        val current = playlistItems.getOrNull(currentIndex)
        playlistItems = original.map { if (it.mediaId == currentId && current != null) current else it }.toMutableList()
        currentIndex = playlistItems.indexOfFirst { it.mediaId == currentId }.coerceAtLeast(0)
    }

    private fun itemFor(track: PlayableTrack): MediaItem = track.toMediaItem(
        packageName = appContext.packageName,
        isFavorite = track.id in repository.config.value.favorites
    )

    /** Rebuilds the last queue and loads the last song at its saved spot, paused. */
    private fun restoreLastSession(resume: PlayerPreferences.ResumeState) {
        if (restoreDone) return
        restoreDone = true
        if (playlistItems.isNotEmpty()) return // the listener already picked something
        val library = repository.tracks.value
        if (library.isEmpty()) return
        val byId = library.associateBy { it.id }
        val savedQueue = resume.queueIds?.mapNotNull { byId[it] }.orEmpty()
        val queue = savedQueue.ifEmpty { library }
        queueFollowsLibrary = savedQueue.isEmpty()
        playlistItems = queue.map { itemFor(it) }.toMutableList()
        shuffleFlag = resume.shuffle
        repeatModeFlag = resume.repeatMode
        val savedIndex = resume.mediaId?.let { id -> queue.indexOfFirst { it.id == id } } ?: -1
        currentIndex = if (savedIndex >= 0) savedIndex else 0
        if (shuffleFlag) shuffleQueue()
        // Missing song (folder removed, file deleted): start at the top instead.
        loadCurrentTrack(if (savedIndex >= 0) resume.positionMs else 0L)
    }

    /** Keeps the queue matching the library as folders finish scanning or songs are added. */
    private fun syncQueueWithLibrary(tracks: List<PlayableTrack>) {
        if (playlistItems.isEmpty() || tracks.isEmpty()) return
        if (unshuffledItems != null) {
            syncShuffledQueue(tracks)
            return
        }
        val currentId = playlistItems.getOrNull(currentIndex)?.mediaId
        val oldIds = playlistItems.map { it.mediaId }
        val newItems: MutableList<MediaItem> = if (queueFollowsLibrary) {
            tracks.map { t ->
                if (t.id == currentId) playlistItems[currentIndex] else itemFor(t)
            }.toMutableList().also { list ->
                // The playing song vanished from the library: keep it so playback isn't cut off.
                if (currentId != null && list.none { it.mediaId == currentId }) {
                    list.add(currentIndex.coerceAtMost(list.size), playlistItems[currentIndex])
                }
            }
        } else {
            val known = tracks.map { it.id }.toHashSet()
            playlistItems.filterIndexed { i, item -> i == currentIndex || item.mediaId in known }.toMutableList()
        }
        if (newItems.map { it.mediaId } == oldIds) return
        playlistItems = newItems
        currentIndex = newItems.indexOfFirst { it.mediaId == currentId }.coerceAtLeast(0)
        notifyUiState()
        saveResume()
    }

    /** Saves the song, spot, queue, shuffle and repeat, so a restart comes back here. */
    private fun saveResume() {
        val state = resumeSnapshot() ?: return
        scope.launch(Dispatchers.IO) { runCatching { repository.preferences.saveResume(state) } }
    }

    private fun resumeSnapshot(): PlayerPreferences.ResumeState? {
        val id = playlistItems.getOrNull(currentIndex)?.mediaId ?: return null
        return PlayerPreferences.ResumeState(
            mediaId = id,
            positionMs = if (playbackStateFlag == Player.STATE_READY) mixer.currentPositionMs() else 0L,
            queueIds = if (queueFollowsLibrary) null else (unshuffledItems ?: playlistItems).map { it.mediaId },
            shuffle = shuffleFlag,
            repeatMode = repeatModeFlag
        )
    }

    private fun requestFocus(): Boolean {
        if (hasAudioFocus) return true
        val res = audioManager.requestAudioFocus(focusRequest)
        hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        if (hasAudioFocus) mixer.duckGain = 1.0f
        return hasAudioFocus
    }

    private fun abandonFocus() {
        hasAudioFocus = false
        mixer.duckGain = 1.0f
        runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
    }

    private fun registerNoisyReceiver() {
        if (!noisyReceiverRegistered) {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(becomingNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(becomingNoisyReceiver, filter)
            }
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (noisyReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    override fun getState(): State {
        val commands = Player.Commands.Builder()
            .addAll(
                COMMAND_PLAY_PAUSE,
                COMMAND_STOP,
                COMMAND_PREPARE,
                COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                COMMAND_SEEK_TO_MEDIA_ITEM,
                COMMAND_SET_MEDIA_ITEM,
                COMMAND_CHANGE_MEDIA_ITEMS,
                COMMAND_GET_CURRENT_MEDIA_ITEM,
                COMMAND_GET_TIMELINE,
                COMMAND_GET_METADATA,
                COMMAND_SET_SHUFFLE_MODE,
                COMMAND_SET_REPEAT_MODE
            )
            .build()

        val itemDataList = playlistItems.mapIndexed { index, item ->
            // The listed length, never the growing one: a song that plays past its LN would
            // otherwise send Android Auto a new duration every 0.4 s, and the car redraws its
            // whole card (art and background) each time.
            val durUs = if (index == currentIndex && currentDurationMs > 0) {
                mixer.listedDurationMs() * 1000L
            } else {
                val trackDur = repository.findTrack(item.mediaId)?.durationMs ?: 0L
                if (trackDur > 0) trackDur * 1000L else C.TIME_UNSET
            }
            MediaItemData.Builder(item.mediaId.ifBlank { "idx_$index" })
                .setMediaItem(item)
                .setMediaMetadata(item.mediaMetadata)
                .setIsSeekable(true)
                .setDurationUs(durUs)
                .build()
        }

        return State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(playWhenReadyFlag, playWhenReadyReason)
            .setPlaybackState(playbackStateFlag)
            .setPlaylist(itemDataList)
            .setCurrentMediaItemIndex(
                if (itemDataList.isEmpty()) C.INDEX_UNSET else currentIndex.coerceIn(0, itemDataList.lastIndex)
            )
            .setContentPositionMs { minOf(mixer.currentPositionMs(), mixer.listedDurationMs()) }
            // The speed setting: the time bar (phone, lock screen, car) moves between updates at this
            // rate. Left at 1x, it ran ahead at slow speeds and jumped back at every update.
            .setPlaybackParameters(PlaybackParameters(mixer.tempoMultiplier.toFloat()))
            .setShuffleModeEnabled(shuffleFlag)
            .setRepeatMode(repeatModeFlag)
            .build()
    }

    /** Shuffle on: drop songs that left the library, and put new ones at random spots after the playing one. */
    private fun syncShuffledQueue(tracks: List<PlayableTrack>) {
        val original = unshuffledItems ?: return
        val currentId = playlistItems.getOrNull(currentIndex)?.mediaId
        val known = tracks.map { it.id }.toHashSet()
        val newOriginal: MutableList<MediaItem> = if (queueFollowsLibrary) {
            val byId = original.associateBy { it.mediaId }
            tracks.map { t -> byId[t.id] ?: itemFor(t) }.toMutableList()
        } else {
            original.filter { it.mediaId in known || it.mediaId == currentId }.toMutableList()
        }
        val oldIds = playlistItems.map { it.mediaId }
        val kept = playlistItems.filter { it.mediaId in known || it.mediaId == currentId }.toMutableList()
        val keptIds = kept.map { it.mediaId }.toHashSet()
        val added = newOriginal.filter { it.mediaId !in keptIds }
        val index = kept.indexOfFirst { it.mediaId == currentId }.coerceAtLeast(0)
        for (item in added) {
            val at = (index + 1..kept.size).random()
            kept.add(at, item)
        }
        unshuffledItems = newOriginal
        if (kept.map { it.mediaId } == oldIds) return
        playlistItems = kept
        currentIndex = kept.indexOfFirst { it.mediaId == currentId }.coerceAtLeast(0)
        notifyUiState()
        saveResume()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        // Still reloading the library at startup: the restore will load the song (and play it if
        // play was pressed meanwhile), so don't build a queue from a half-loaded library.
        if (playlistItems.isEmpty() && !restoreDone) return Futures.immediateVoidFuture()
        if (playlistItems.isEmpty()) {
            queueFollowsLibrary = true
            val all = repository.tracks.value
            if (all.isNotEmpty()) {
                val pkg = appContext.packageName
                playlistItems = all.map {
                    it.toMediaItem(packageName = pkg, isFavorite = it.id in repository.config.value.favorites)
                }.toMutableList()
                currentIndex = 0
                unshuffledItems = null
                if (shuffleFlag) shuffleQueue()
            }
        }
        if (playlistItems.isNotEmpty() && playbackStateFlag == Player.STATE_IDLE) {
            loadCurrentTrack(startPosMs = 0L)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        resumeOnFocusGain = false
        playWhenReadyReason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
        if (playWhenReady) {
            if (!requestFocus()) {
                playWhenReadyFlag = false
                notifyUiState()
                return Futures.immediateVoidFuture()
            }
            registerNoisyReceiver()
            playWhenReadyFlag = true
            if (playbackStateFlag == Player.STATE_IDLE && playlistItems.isNotEmpty()) {
                loadCurrentTrack(0L)
            } else if (playbackStateFlag == Player.STATE_ENDED) {
                mixer.seekToMs(0L)
                playbackStateFlag = Player.STATE_READY
                startAudioLoop()
            } else {
                startAudioLoop()
            }
        } else {
            playWhenReadyFlag = false
            abandonFocus()
            unregisterNoisyReceiver()
            stopAudioLoop()
            if (cast.isCasting) {
                cast.pause(mixer.currentPositionMs(), mixer.tempoMultiplier)
                castPaused = true
            }
            saveResume() // paused: remember the exact spot
        }
        notifyUiState()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long
    ): ListenableFuture<*> {
        restoreDone = true // the listener's own choice wins over the saved session
        playlistItems = mediaItems.toMutableList()
        queueFollowsLibrary = mediaItems.map { it.mediaId } == repository.tracks.value.map { it.id }
        currentIndex = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, (playlistItems.size - 1).coerceAtLeast(0))
        unshuffledItems = null
        if (shuffleFlag) shuffleQueue()
        val pos = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs.coerceAtLeast(0L)
        if (playlistItems.isNotEmpty()) {
            loadCurrentTrack(pos)
        } else {
            stopAudioLoop()
            playbackStateFlag = Player.STATE_IDLE
            notifyUiState()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int
    ): ListenableFuture<*> {
        if (playlistItems.isEmpty()) return Futures.immediateVoidFuture()

        val targetIdx = when (seekCommand) {
            COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> nextIndex(manual = true)
            COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                if (mixer.currentPositionMs() > 3500L) currentIndex else prevIndex()
            }
            else -> if (mediaItemIndex == C.INDEX_UNSET) currentIndex else mediaItemIndex.coerceIn(0, playlistItems.lastIndex)
        }

        val targetPos = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0L)
        castPaused = false // a jump: the TV starts over from the new spot
        if (targetIdx != currentIndex) {
            currentIndex = targetIdx
            loadCurrentTrack(targetPos)
        } else {
            mixer.seekToMs(targetPos)
            if (cast.isCasting && renderJob?.isActive == true) {
                stopAudioLoop()
                startAudioLoop() // a jump: the TV starts again from here
            }
            repository.updateLiveTelemetry(mixer.activeLyricIndex, mixer.snapshotVoices())
            notifyUiState()
            saveResume()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        if (shuffleModeEnabled != shuffleFlag) {
            shuffleFlag = shuffleModeEnabled
            if (shuffleModeEnabled) shuffleQueue() else unshuffleQueue()
        }
        notifyUiState()
        saveResume()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        repeatModeFlag = repeatMode
        notifyUiState()
        saveResume()
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        resumeOnFocusGain = false
        playWhenReadyFlag = false
        abandonFocus()
        unregisterNoisyReceiver()
        saveResume()
        stopAudioLoop()
        playbackStateFlag = Player.STATE_IDLE
        notifyUiState()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        // Last save before the service goes away (swiped off while paused, or shut down).
        resumeSnapshot()?.let { state ->
            runCatching { runBlocking(Dispatchers.IO) { withTimeoutOrNull(500L) { repository.preferences.saveResume(state) } } }
        }
        resumeOnFocusGain = false
        abandonFocus()
        unregisterNoisyReceiver()
        stopAudioLoop()
        scope.cancel()
        return Futures.immediateVoidFuture()
    }

    private fun loadCurrentTrack(startPosMs: Long) {
        castPaused = false // a new song: the TV starts over
        stopAudioLoop()
        val item = playlistItems.getOrNull(currentIndex) ?: return
        val track = repository.findTrack(item.mediaId) ?: return
        playbackStateFlag = Player.STATE_BUFFERING
        notifyUiState()

        loadJob?.cancel()
        loadJob = scope.launch {
            runCatching {
                val details = repository.loadFullDetails(track)
                // Never load the new song into the mixer while the old loop may still render from it.
                waitForStoppedLoop()
                mixer.loadSong(details.saxSong, repository.config.value)
                if (startPosMs > 0L) mixer.seekToMs(startPosMs)
                currentDurationMs = mixer.durationMs()

                val enrichedItem = track.toMediaItem(
                    packageName = appContext.packageName,
                    artworkPng = details.coverPngBytes,
                    isFavorite = track.id in repository.config.value.favorites,
                    nowPlayingLine = repository.nowPlayingLine(details)
                )
                if (currentIndex in playlistItems.indices) {
                    playlistItems[currentIndex] = enrichedItem
                }
                repository.updateLiveTelemetry(mixer.activeLyricIndex, mixer.snapshotVoices())
                playbackStateFlag = Player.STATE_READY
                notifyUiState()
                mainHandler.post { saveResume() }

                if (playWhenReadyFlag && requestFocus()) {
                    registerNoisyReceiver()
                    startAudioLoop()
                }
            }.onFailure {
                playbackStateFlag = Player.STATE_IDLE
                notifyUiState()
            }
        }
    }

    private fun startAudioLoop() {
        if (renderJob?.isActive == true) return
        // A song is loading: its load starts the loop when ready. Starting now would play the old
        // song still in the mixer for a moment (the "blurp" when Play follows a pick or Shuffle).
        if (playbackStateFlag == Player.STATE_BUFFERING) return
        val previous = stoppingJob
        renderJob = scope.launch(Dispatchers.Default) {
            // Only one AudioTrack at a time: let a stopping loop finish before opening a new one.
            previous?.let { withTimeoutOrNull(STOP_WAIT_MS) { it.join() } }
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }

            if (cast.isCasting) {
                runCastLoop()
                return@launch
            }
            naturalTransition = false

            val framesPerBlock = 960 // Exact 20ms block at 48kHz
            val minBufBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(framesPerBlock * 4 * 4)

            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(audioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(minBufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            val pcmBuffer = ShortArray(framesPerBlock * 2)
            var uiCounter = 0

            activeAudioTrack = audioTrack
            try {
                audioTrack.play()
                while (isActive && playWhenReadyFlag) {
                    val frames = mixer.renderStereoPcm(pcmBuffer, framesPerBlock)
                    if (frames > 0) {
                        audioTrack.write(pcmBuffer, 0, frames * 2)
                    }
                    if (uiCounter++ % 2 == 0) {
                        repository.updateLiveTelemetry(mixer.activeLyricIndex, mixer.snapshotVoices())
                    }
                    if (uiCounter % 20 == 0) {
                        notifyUiState()
                    }
                    if (uiCounter % 250 == 0) {
                        mainHandler.post { saveResume() } // every ~5 s while playing
                    }
                    if (frames < framesPerBlock || mixer.isSongFinished()) {
                        onTrackNaturallyCompleted()
                        break
                    }
                }
            } finally {
                if (activeAudioTrack === audioTrack) activeAudioTrack = null
                runCatching {
                    audioTrack.pause()
                    audioTrack.flush()
                    audioTrack.release()
                }
            }
        }
    }

    private fun tvImages(): Pair<ByteArray?, ByteArray?>? {
        val id = playlistItems.getOrNull(currentIndex)?.mediaId ?: return null
        val d = repository.activeDetails.value?.takeIf { it.trackId == id } ?: return null
        return runCatching { repository.tvImages(d) }.getOrNull()
    }

    /** What identifies the details the TV has: a change means the song's details loaded or changed. */
    private fun castMetaKey(m: CastMeta): String = listOf(
        m.title, m.artist, m.credit, m.lengthMs, m.art?.size, m.picture?.size, m.card?.size, m.lyrics?.length()
    ).joinToString("|")

    private var castLyricsFor: String? = null
    private var castLyricsJson: org.json.JSONObject? = null

    /** The playing song's lyric lines for the TV page (built once per song). */
    private fun castLyrics(): org.json.JSONObject? {
        val id = playlistItems.getOrNull(currentIndex)?.mediaId ?: return null
        val d = repository.activeDetails.value?.takeIf { it.trackId == id } ?: return null
        if (castLyricsFor != id) {
            castLyricsFor = id
            castLyricsJson = runCatching { org.sidamp.player.cast.LyricsJson.of(d.parsedWds) }.getOrNull()
        }
        return castLyricsJson
    }

    /** The song's details for the TV, from the playing item (title, artist, credit line, cover). */
    private fun castMeta(): CastMeta {
        val md = playlistItems.getOrNull(currentIndex)?.mediaMetadata
        return CastMeta(
            title = md?.title?.toString() ?: "SIDAmp",
            artist = md?.artist?.toString().orEmpty(),
            line = md?.albumTitle?.toString().orEmpty(),
            art = md?.artworkData,
            credit = md?.albumTitle?.toString().orEmpty(),
            lengthMs = mixer.listedDurationMs(),
            positionMs = mixer.currentPositionMs(),
            speed = mixer.tempoMultiplier,
            picture = tvImages()?.first,
            card = tvImages()?.second,
            lyrics = castLyrics()
        )
    }

    /**
     * Casting: the same render as the phone, but each block goes to the AAC stream for the TV,
     * paced by the clock (a little ahead, so the TV's buffer stays full). After a jump the song
     * waits until the TV has the stream open, so it starts on the TV from the right spot.
     */
    private suspend fun kotlinx.coroutines.CoroutineScope.runCastLoop() {
        val framesPerBlock = 960
        val pcmBuffer = ShortArray(framesPerBlock * 2)
        var uiCounter = 0
        val meta = castMeta()
        val natural = naturalTransition
        naturalTransition = false
        val resuming = castPaused
        castPaused = false
        when {
            // Unpause: the TV still has the stream and its buffer; keep feeding the same stream.
            resuming && cast.hasListener -> cast.resume(mixer.currentPositionMs(), mixer.tempoMultiplier, meta)
            natural && cast.hasListener -> cast.songChanged(meta)
            else -> cast.load(meta)
        }

        // Wait for the TV to open the stream (it can take a second or two).
        var waitedMs = 0L
        while (isActive && playWhenReadyFlag && cast.isCasting && !cast.hasListener) {
            delay(50)
            waitedMs += 50
            if (waitedMs > LISTENER_TIMEOUT_MS) {
                cast.reportUnreachable()
                return
            }
        }
        val startNs = System.nanoTime()
        var producedUs = 0L
        var sentLyric = -1
        var sentMeta = castMetaKey(meta)
        while (isActive && playWhenReadyFlag && cast.isCasting) {
            val aheadUs = producedUs - (System.nanoTime() - startNs) / 1000
            if (aheadUs > CAST_LEAD_US) {
                delay((aheadUs - CAST_LEAD_US) / 1000 + 1)
                continue
            }
            val frames = mixer.renderStereoPcm(pcmBuffer, framesPerBlock)
            // The sung line, stamped with where this block starts in the TV's stream.
            val lyricNow = mixer.activeLyricIndex
            if (lyricNow != sentLyric) { sentLyric = lyricNow; cast.lyric(lyricNow) }
            if (frames > 0) {
                cast.writePcm(pcmBuffer, frames, sampleRate)
                producedUs += frames * 1_000_000L / sampleRate
            }
            if (uiCounter++ % 2 == 0) {
                repository.updateLiveTelemetry(mixer.activeLyricIndex, mixer.snapshotVoices())
            }
            if (uiCounter % 20 == 0) notifyUiState()
            if (uiCounter % 50 == 0) cast.reportPosition(mixer.currentPositionMs(), mixer.tempoMultiplier)
            if (uiCounter % 250 == 0) cast.lyric(sentLyric) // a TV that joined mid-song gets the sung line too
            // About twice a second: if the song's details have finished loading (or changed), send them again.
            if (uiCounter % 25 == 0) {
                val fresh = castMeta()
                val key = castMetaKey(fresh)
                if (key != sentMeta) {
                    sentMeta = key
                    cast.refreshSong(fresh)
                    cast.lyric(sentLyric)
                }
            }
            if (uiCounter % 250 == 0) mainHandler.post { saveResume() }
            if (frames < framesPerBlock || mixer.isSongFinished()) {
                onTrackNaturallyCompleted()
                break
            }
        }
    }

    /**
     * Stops playback output immediately: the loop is cancelled and its AudioTrack is paused and
     * flushed right away, so no buffered audio of the old song is heard (the "blip" when
     * switching songs). The loop itself finishes in the background; see [waitForStoppedLoop].
     */
    private fun stopAudioLoop() {
        val job = renderJob ?: return
        renderJob = null
        job.cancel()
        activeAudioTrack?.let { track ->
            runCatching {
                track.pause()
                track.flush()
            }
        }
        stoppingJob = job
    }

    private suspend fun waitForStoppedLoop() {
        stoppingJob?.let { withTimeoutOrNull(STOP_WAIT_MS) { it.join() } }
    }

    private fun onTrackNaturallyCompleted() {
        mainHandler.post {
            when (repeatModeFlag) {
                Player.REPEAT_MODE_ONE -> {
                    naturalTransition = true
                    mixer.seekToMs(0L)
                    if (playWhenReadyFlag && requestFocus()) startAudioLoop()
                    invalidateState()
                }
                Player.REPEAT_MODE_OFF -> {
                    if (currentIndex + 1 < playlistItems.size || shuffleFlag) {
                        currentIndex = nextIndex(manual = false)
                        naturalTransition = true
                        loadCurrentTrack(0L)
                    } else {
                        playWhenReadyFlag = false
                        abandonFocus()
                        unregisterNoisyReceiver()
                        playbackStateFlag = Player.STATE_ENDED
                        invalidateState()
                    }
                }
                else -> {
                    currentIndex = nextIndex(manual = false)
                    naturalTransition = true
                    loadCurrentTrack(0L)
                }
            }
        }
    }

    private fun nextIndex(manual: Boolean): Int {
        if (playlistItems.size <= 1) return 0
        // Shuffle: the queue is already in random order. At its end, deal a new random order and go on.
        if (shuffleFlag && currentIndex + 1 >= playlistItems.size) {
            shuffleQueue()
            return 1
        }
        return if (currentIndex + 1 < playlistItems.size) {
            currentIndex + 1
        } else if (manual || repeatModeFlag == Player.REPEAT_MODE_ALL) {
            0
        } else {
            currentIndex
        }
    }

    private fun prevIndex(): Int {
        if (playlistItems.size <= 1) return 0
        return if (currentIndex - 1 >= 0) currentIndex - 1 else playlistItems.lastIndex
    }

    private fun notifyUiState() {
        mainHandler.post { invalidateState() }
    }
}
