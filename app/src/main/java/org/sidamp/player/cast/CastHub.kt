package org.sidamp.player.cast

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the phone shows about casting. */
data class CastState(
    val phase: Phase = Phase.IDLE,
    val deviceName: String? = null,
    /** The TV's own volume, 0..1, or -1 while unknown. */
    val volume: Double = -1.0,
    /** Why casting stopped on its own, shown once to the user. */
    val error: String? = null
) {
    enum class Phase { IDLE, CONNECTING, CASTING }
    val active: Boolean get() = phase != Phase.IDLE
}

/** The song details the TV shows (Google's player: cover, title, artist and a third line). */
data class CastMeta(val title: String, val artist: String, val line: String, val art: ByteArray?)

/**
 * The one place casting lives: device discovery, the connection to the TV, the local stream
 * server and the AAC encoder. The UI starts and stops casting here; the player asks it where to
 * send its sound ([isCasting], [writePcm]) and what to tell the TV ([load], [pause]).
 */
class CastHub private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    val discovery = CastDiscovery(appContext)
    private val server = CastStreamServer(appContext)
    private var session: CastSession? = null
    private var encoder: AacStreamEncoder? = null
    private var encoderRate = 0
    private var loadCount = 0
    private var lastMeta: CastMeta? = null

    private val _state = MutableStateFlow(CastState())
    val state: StateFlow<CastState> = _state.asStateFlow()

    /** True once the TV is ready: the player then sends its sound here instead of the phone's speaker. */
    val isCasting: Boolean get() = _state.value.phase == CastState.Phase.CASTING

    /** True while the TV has the stream open (the player waits for it, so the song starts on the TV). */
    val hasListener: Boolean get() = server.hasListener

    fun connect(device: CastDevice) {
        main.post {
            session?.let { old -> old.stop() }
            session = null
            if (!server.start()) {
                _state.value = CastState(error = "Couldn't start casting on this phone")
                return@post
            }
            _state.value = CastState(CastState.Phase.CONNECTING, device.name)
            var self: CastSession? = null
            val s = CastSession(device, object : CastSession.Listener {
                override fun onReady(session: CastSession) {
                    main.post {
                        if (this@CastHub.session !== session) return@post
                        _state.value = _state.value.copy(phase = CastState.Phase.CASTING)
                    }
                }
                override fun onVolume(level: Double) {
                    main.post { _state.value = _state.value.copy(volume = level) }
                }
                override fun onClosed(error: String?) {
                    main.post { if (self != null && self === this@CastHub.session) end(error?.let { "Lost the connection to ${device.name}" }) }
                }
            })
            self = s
            session = s
            s.start()
        }
    }

    /** Stop casting: the TV's player closes and the song comes back to this phone. */
    fun disconnect() {
        main.post {
            session?.stop()
            end(null)
        }
    }

    private fun end(error: String?) {
        main.removeCallbacks(pendingLoad)
        session = null
        server.stop()
        stopEncoder()
        _state.value = CastState(error = error)
    }

    fun clearError() {
        if (_state.value.error != null) _state.value = _state.value.copy(error = null)
    }

    private val pendingLoad = Runnable { lastMeta?.let { sendLoad(it) } }

    /**
     * A jump (new song picked, seek, resume): the TV drops what it buffered and starts the stream
     * again from here, with this song's details.
     */
    fun load(meta: CastMeta) {
        main.removeCallbacks(pendingLoad)
        server.dropListeners()
        server.markSongStart()
        lastMeta = meta
        main.post { sendLoad(meta) }
    }

    /**
     * The next song follows on its own (no gap in the stream). The TV is still playing the end of
     * the last one for a few seconds, so its details change a little later; the reconnect then
     * replays this song from its first note.
     */
    fun songChanged(meta: CastMeta) {
        server.markSongStart()
        lastMeta = meta
        main.removeCallbacks(pendingLoad)
        main.postDelayed(pendingLoad, TV_DELAY_MS)
    }

    private fun sendLoad(meta: CastMeta) {
        run {
            val s = session ?: return@run
            if (!isCasting) return@run
            server.setArt(meta.art)
            val tag = "s${++loadCount}"
            val url = server.streamUrl(tag)
            if (url == null) {
                s.stop()
                end("This phone isn't on a Wi-Fi network")
                return@run
            }
            s.load(url, "audio/aac", meta.title, meta.artist, meta.line, server.artUrl(tag))
        }
    }

    fun pause() { main.post { session?.pause() } }

    /** Unpause on the TV: it plays on from its own buffer, so it resumes at once, at the same spot. */
    fun resume() { main.post { session?.play() } }

    fun setVolume(level: Double) {
        main.post {
            session?.setVolume(level)
            _state.value = _state.value.copy(volume = level.coerceIn(0.0, 1.0))
        }
    }

    /** Called by the player's render thread: encode and send one block of sound to the TV. */
    @Synchronized
    fun writePcm(pcm: ShortArray, frames: Int, sampleRate: Int) {
        if (!isCasting) return
        if (encoder == null || encoderRate != sampleRate) {
            encoder?.stop()
            encoderRate = sampleRate
            encoder = AacStreamEncoder(sampleRate) { server.broadcast(it) }.takeIf { it.start() }
        }
        encoder?.encode(pcm, frames)
    }

    @Synchronized
    private fun stopEncoder() {
        encoder?.stop()
        encoder = null
    }

    /** The TV never opened the stream: usually Wi-Fi that keeps devices apart (guest networks). */
    fun reportUnreachable() {
        main.post {
            val name = _state.value.deviceName ?: "The TV"
            session?.stop()
            end("$name couldn't reach this phone. Check that both are on the same Wi-Fi (not a guest network).")
        }
    }

    companion object {
        /** About how far the TV plays behind the phone: our lead plus the TV's own buffer. */
        private const val TV_DELAY_MS = 3500L
        @Volatile private var instance: CastHub? = null
        fun get(context: Context): CastHub = instance ?: synchronized(this) {
            instance ?: CastHub(context).also { instance = it }
        }
    }
}
