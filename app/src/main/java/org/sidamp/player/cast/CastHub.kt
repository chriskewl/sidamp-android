package org.sidamp.player.cast

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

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
data class CastMeta(
    val title: String,
    val artist: String,
    val line: String,
    val art: ByteArray?,
    /** For SIDAmp's TV page: the credit line ("SID by ..."), length, position and speed. */
    val credit: String = "",
    val lengthMs: Long = 0,
    val positionMs: Long = 0,
    val speed: Double = 1.0,
    /** The whole picture (as the C64 shows it) and the .MUS title card, for the TV page's screens. */
    val picture: ByteArray? = null,
    val card: ByteArray? = null,
    /** The song's lyric lines (see [LyricsJson]), or null. */
    val lyrics: org.json.JSONObject? = null
)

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
    /**
     * Keeps this phone's Wi-Fi fully awake while casting. Without it Android's Wi-Fi power saving sends
     * the stream in bursts, and the TV's sound drops out and comes back.
     */
    private val wifiLock: WifiManager.WifiLock? = runCatching {
        val wm = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wm.createWifiLock(mode, "SIDAmp:cast").apply { setReferenceCounted(false) }
    }.getOrNull()
    private var session: CastSession? = null
    private var encoder: AacStreamEncoder? = null
    private var encoderRate = 0
    /** The player's sample rate (48 kHz on most phones), sent to the TV page for its Web Audio player. */
    @Volatile var pcmRate = 48000
    private var loadCount = 0
    private var lastMeta: CastMeta? = null
    /** True when the TV runs SIDAmp's own page; false with Google's player (the fallback). */
    @Volatile private var pageMode = false

    /** True while casting to SIDAmp's own TV page (its screens can be chosen). */
    val onSidAmpPage: Boolean get() = pageMode && isCasting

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
            runCatching { wifiLock?.acquire() }
            var self: CastSession? = null
            val s = CastSession(device, object : CastSession.Listener {
                override fun onReady(session: CastSession) {
                    main.post {
                        if (this@CastHub.session !== session) return@post
                        pageMode = session.isSidAmpPage
                        server.replayBacklog = !pageMode
                        if (pageMode) {
                            // One stream for the whole cast: the page keeps it open and stays near its live edge.
                            val url = server.streamUrl("live")
                            if (url == null) {
                                session.stop()
                                end("This phone isn't on a Wi-Fi network")
                                return@post
                            }
                            // The page tries the uncompressed stream first (Web Audio, about half a second
                            // behind) and falls back to the AAC one in its audio player.
                            val msg = JSONObject().put("type", "stream").put("url", url)
                            server.pcmUrl("live")?.let { msg.put("pcm", it) }
                            msg.put("rate", if (encoderRate > 0) encoderRate else pcmRate)
                            session.sendToPage(msg)
                            session.sendToPage(screenJson())
                            session.sendToPage(JSONObject().put("type", "volume").put("level", pageVolume))
                        }
                        _state.value = _state.value.copy(
                            phase = CastState.Phase.CASTING,
                            volume = if (pageMode) pageVolume else _state.value.volume
                        )
                    }
                }
                override fun onFallback(reason: String) {
                    main.post {
                        _state.value = _state.value.copy(
                            error = "${device.name} couldn't open the SIDAmp TV page ($reason), so it's using Google's player."
                        )
                    }
                }
                override fun onVolume(level: Double) {
                    // On the SIDAmp page the slider sets the page's own volume (a Chromecast on HDMI often
                    // keeps its output fixed and ignores volume), so the device's level doesn't move it.
                    main.post { if (!pageMode) _state.value = _state.value.copy(volume = level) }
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
        runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
        main.removeCallbacks(pendingLoad)
        pageMode = false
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
        lastPageMeta = meta
        if (pageMode) {
            // The page keeps its stream: drop what it has buffered and show the song now.
            sendPage(JSONObject().put("type", "flush"))
            sendPage(songJson(meta, at = null))
            sendPage(stateJson(true, meta.positionMs, meta.speed))
            return
        }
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
        lastPageMeta = meta
        if (pageMode) {
            // The page switches the screen when its sound reaches this song's first note.
            sendPage(songJson(meta, streamSeconds()))
            sendPage(stateJson(true, meta.positionMs, meta.speed))
            return
        }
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

    @Volatile private var screen = "album"
    @Volatile private var screenSize = 1

    /** What the TV shows (Settings > Casting > TV screen, or the Cast sheet). */
    fun setScreen(key: String, double: Boolean) {
        val size = if (double) 2 else 1
        if (key == screen && size == screenSize) return
        screen = key
        screenSize = size
        if (pageMode) sendPage(screenJson())
    }

    private fun screenJson() = JSONObject().put("type", "screen").put("screen", screen).put("size", screenSize)
        .put("lyricFont", lyricFont).put("lyricColor", lyricColor).put("lyricStyle", lyricStyle)

    @Volatile private var lyricFont = "c64"
    @Volatile private var lyricColor = "white"
    @Volatile private var lyricStyle = "highlight"

    /** The phone's lyric settings, which the TV's lyrics follow. */
    fun setLyricStyle(font: String, color: String, style: String) {
        if (font == lyricFont && color == lyricColor && style == lyricStyle) return
        lyricFont = font; lyricColor = color; lyricStyle = style
        if (pageMode) sendPage(screenJson())
    }

    /** Seconds of sound sent to the TV so far: the clock the page plays by. */
    private fun streamSeconds(): Double =
        if (server.hasPcmListener) server.pcmFramesSent.toDouble() / pcmRate
        else server.listenerFrames * 1024.0 / (if (encoderRate > 0) encoderRate else 48000)

    /**
     * The sung line changed (the song's FLG count, as the phone's lyrics use it). Called just before the
     * block it changed in goes to the TV, so the page shows it when that sound plays.
     */
    fun lyric(index: Int) {
        if (!pageMode || !isCasting) return
        sendPage(JSONObject().put("type", "lyric").put("index", index).put("at", streamSeconds()))
    }

    fun pause(positionMs: Long = 0, speed: Double = 1.0) {
        if (pageMode) sendPage(stateJson(false, positionMs, speed)) else main.post { session?.pause() }
    }

    /** Unpause on the TV: it plays on from its own buffer, so it resumes at once, at the same spot. */
    fun resume(positionMs: Long = 0, speed: Double = 1.0, meta: CastMeta? = null) {
        if (pageMode) {
            // The TV may have joined since the last song message (or missed it): send the song with every play.
            (meta ?: lastPageMeta)?.let { lastPageMeta = it; sendPage(songJson(it, at = null)) }
            sendPage(stateJson(true, positionMs, speed))
        } else main.post { session?.play() }
    }

    private var lastPageMeta: CastMeta? = null
    private var reports = 0

    /** Keeps the TV page's time bar in step (about once a second while playing); the song goes again every 10 s. */
    fun reportPosition(positionMs: Long, speed: Double) {
        if (!pageMode) return
        if (++reports % 10 == 0) lastPageMeta?.let { sendPage(songJson(it, at = null)) }
        sendPage(stateJson(true, positionMs, speed))
    }

    /**
     * The song's details changed while it plays (they finish loading after the song starts: cover, picture,
     * title card, lyrics, length, credit): send them again, so the TV never keeps the first, incomplete ones.
     */
    fun refreshSong(meta: CastMeta) {
        if (!pageMode || !isCasting) return
        lastPageMeta = meta
        sendPage(songJson(meta, at = null))
    }

    private fun sendPage(json: JSONObject) {
        main.post { session?.sendToPage(json) }
    }

    private fun songJson(meta: CastMeta, at: Double?): JSONObject {
        val tag = "a${++loadCount}"
        server.setArt(meta.art)
        server.setImages(meta.picture, meta.card)
        val o = JSONObject().put("type", "song")
            .put("title", meta.title).put("artist", meta.artist)
            .put("credit", meta.credit).put("lengthMs", meta.lengthMs)
        server.artUrl(tag)?.let { o.put("art", it) }
        if (meta.picture != null) server.imageUrl("pic", tag)?.let { o.put("picture", it) }
        if (meta.card != null) server.imageUrl("card", tag)?.let { o.put("card", it) }
        // The lyric lines come from the phone over the local network, like the pictures (kept out of the
        // Cast message: songs with long lyrics broke the connection to the TV).
        meta.lyrics?.let { ly ->
            val bytes = ly.toString().toByteArray(Charsets.UTF_8)
            val key = "l" + Integer.toHexString(bytes.contentHashCode())
            server.lyricsUrl(key, bytes)?.let { o.put("lyricsUrl", it) }
        }
        if (at != null) o.put("at", at)
        return o
    }

    private fun stateJson(playing: Boolean, positionMs: Long, speed: Double) = JSONObject()
        .put("type", "state").put("playing", playing).put("positionMs", positionMs).put("speed", speed)

    /** The SIDAmp page's volume (it turns its own sound up or down). */
    @Volatile private var pageVolume = 1.0

    fun setVolume(level: Double) {
        val v = level.coerceIn(0.0, 1.0)
        main.post {
            if (pageMode) {
                pageVolume = v
                session?.sendToPage(JSONObject().put("type", "volume").put("level", v))
            } else session?.setVolume(v)
            _state.value = _state.value.copy(volume = v)
        }
    }

    /** Called by the player's render thread: encode and send one block of sound to the TV. */
    @Synchronized
    fun writePcm(pcm: ShortArray, frames: Int, sampleRate: Int) {
        if (!isCasting) return
        pcmRate = sampleRate
        if (server.hasPcmListener) {
            val bytes = ByteArray(frames * 4)
            var o = 0
            for (i in 0 until frames * 2) {
                val v = pcm[i].toInt()
                bytes[o++] = v.toByte()
                bytes[o++] = (v shr 8).toByte()
            }
            server.broadcastPcm(bytes, frames)
            // Nobody takes the compressed stream: let the encoder rest.
            if (!server.hasAacListener) return
        }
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
