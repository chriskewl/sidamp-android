package org.sidamp.player.cast

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * A connection to one Chromecast (or Google speaker), speaking the Cast v2 protocol ourselves.
 * It launches Google's Default Media Receiver and tells it what to play; the sound itself comes
 * from SIDAmp's own stream on this phone ([CastStreamServer]).
 *
 * Every call is safe from any thread; network work happens on the session's own threads.
 */
class CastSession(
    private val device: CastDevice,
    private val listener: Listener
) {
    interface Listener {
        /** The receiver app is running and ready for [load]. */
        fun onReady(session: CastSession) {}
        /** The SIDAmp TV page couldn't start, so Google's player is used ([reason] from the TV). */
        fun onFallback(reason: String) {}
        /** The TV's own volume, 0..1, whenever it changes. */
        fun onVolume(level: Double) {}
        /** The connection ended: stopped by us, by the TV, or lost ([error] non-null). */
        fun onClosed(error: String?) {}
    }

    private val requestIds = AtomicInteger(1)
    private val writer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "cast-writer").apply { isDaemon = true }
    }
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var out: OutputStream? = null
    @Volatile private var transportId: String? = null
    @Volatile private var appSessionId: String? = null
    @Volatile private var mediaSessionId: Int? = null
    @Volatile private var closed = false
    @Volatile private var readyNotified = false
    @Volatile var volume: Double = -1.0
        private set
    /** The receiver we run: SIDAmp's own TV page, or Google's player if the TV can't open ours. */
    @Volatile private var appId: String = SIDAMP_RECEIVER

    /** True when the TV runs SIDAmp's own page (short buffer, our screens). */
    val isSidAmpPage: Boolean get() = appId == SIDAMP_RECEIVER

    val deviceName: String get() = device.name

    /** Connects and launches the receiver on a background thread; [Listener.onReady] follows. */
    fun start() {
        Thread({ runConnection() }, "cast-reader").apply { isDaemon = true }.start()
    }

    private fun runConnection() {
        try {
            val ctx = SSLContext.getInstance("TLS")
            // Cast devices use their own certificates; we only ever talk to a device found on this network.
            ctx.init(null, arrayOf<TrustManager>(TrustAll), SecureRandom())
            val s = ctx.socketFactory.createSocket() as SSLSocket
            s.connect(InetSocketAddress(device.host, device.port), 6000)
            s.soTimeout = 0
            s.startHandshake()
            socket = s
            out = s.outputStream
            send(PLATFORM, CastMessage.NS_CONNECTION, JSONObject().put("type", "CONNECT"))
            send(PLATFORM, CastMessage.NS_RECEIVER, request("GET_STATUS"))
            send(PLATFORM, CastMessage.NS_RECEIVER, request("LAUNCH").put("appId", appId))
            writer.scheduleWithFixedDelay({
                runCatching { send(PLATFORM, CastMessage.NS_HEARTBEAT, JSONObject().put("type", "PING")) }
            }, 5, 5, TimeUnit.SECONDS)

            val input = DataInputStream(BufferedInputStream(s.inputStream))
            while (!closed) handle(CastMessage.read(input))
        } catch (e: Exception) {
            if (!closed) {
                Log.w(TAG, "Cast connection to ${device.name} ended", e)
                finish(e.message ?: "Connection lost")
            }
        }
    }

    private fun handle(msg: CastMessage) {
        val json = runCatching { JSONObject(msg.payload) }.getOrNull() ?: return
        when (json.optString("type")) {
            "PING" -> send(msg.sourceId, CastMessage.NS_HEARTBEAT, JSONObject().put("type", "PONG"))
            "CLOSE" -> if (msg.sourceId == PLATFORM || msg.sourceId == transportId) finish(null)
            // The SIDAmp page couldn't start here (a TV not yet allowed while the page is unpublished,
            // or no network to load it): fall back to Google's built-in player.
            "LAUNCH_ERROR" -> if (appId != DEFAULT_RECEIVER && !readyNotified) {
                Log.w(TAG, "SIDAmp TV page didn't launch (${json.optString("reason")}); using Google's player")
                listener.onFallback(json.optString("reason").ifBlank { "unknown" })
                appId = DEFAULT_RECEIVER
                send(PLATFORM, CastMessage.NS_RECEIVER, request("LAUNCH").put("appId", appId))
            }
            "RECEIVER_STATUS" -> {
                val status = json.optJSONObject("status") ?: return
                status.optJSONObject("volume")?.let { v ->
                    if (v.has("level")) {
                        volume = v.optDouble("level")
                        listener.onVolume(volume)
                    }
                }
                val apps = status.optJSONArray("applications")
                val app = apps?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                    ?.firstOrNull { it.optString("appId") == appId }
                if (app == null) {
                    // Someone else took the TV over (another app was cast to it), or our app quit.
                    if (readyNotified && transportId != null && apps != null) finish(null)
                    return
                }
                val tid = app.optString("transportId")
                if (tid.isNotEmpty() && tid != transportId) {
                    transportId = tid
                    appSessionId = app.optString("sessionId")
                    send(tid, CastMessage.NS_CONNECTION, JSONObject().put("type", "CONNECT"))
                }
                if (!readyNotified) {
                    readyNotified = true
                    listener.onReady(this)
                }
            }
            "MEDIA_STATUS" -> {
                val list = json.optJSONArray("status") ?: return
                if (list.length() > 0) {
                    val st = list.getJSONObject(0)
                    if (st.has("mediaSessionId")) mediaSessionId = st.optInt("mediaSessionId")
                }
            }
        }
    }

    /** Plays a URL on the TV with the song's title, artist and cover. */
    fun load(url: String, contentType: String, title: String, artist: String, album: String, imageUrl: String?) {
        val tid = transportId ?: return
        val metadata = JSONObject()
            .put("metadataType", 3) // MusicTrackMediaMetadata
            .put("title", title)
            .put("artist", artist)
            .put("albumName", album)
        if (imageUrl != null) metadata.put("images", JSONArray().put(JSONObject().put("url", imageUrl)))
        val media = JSONObject()
            .put("contentId", url)
            .put("contentUrl", url)
            .put("streamType", "LIVE")
            .put("contentType", contentType)
            .put("metadata", metadata)
        mediaSessionId = null
        send(tid, CastMessage.NS_MEDIA, request("LOAD").put("media", media).put("autoplay", true).put("currentTime", 0))
    }

    /** A message to SIDAmp's own TV page (see sidamp-cast/README.md on www.chriskewl.com). */
    fun sendToPage(payload: JSONObject) {
        val tid = transportId ?: return
        send(tid, CastMessage.NS_SIDAMP, payload)
    }

    fun pause() = mediaCommand("PAUSE")
    fun play() = mediaCommand("PLAY")

    private fun mediaCommand(type: String) {
        val tid = transportId ?: return
        val msid = mediaSessionId ?: return
        send(tid, CastMessage.NS_MEDIA, request(type).put("mediaSessionId", msid))
    }

    /** The TV's own volume, 0..1. */
    fun setVolume(level: Double) {
        volume = level.coerceIn(0.0, 1.0)
        send(PLATFORM, CastMessage.NS_RECEIVER, request("SET_VOLUME").put("volume", JSONObject().put("level", volume)))
    }

    /** Stops the receiver on the TV and closes the connection. */
    fun stop() {
        if (isSidAmpPage) runCatching { sendToPage(JSONObject().put("type", "stop")) }
        appSessionId?.let { sid ->
            runCatching { send(PLATFORM, CastMessage.NS_RECEIVER, request("STOP").put("sessionId", sid)) }
        }
        writer.schedule({ finish(null) }, 300, TimeUnit.MILLISECONDS)
    }

    private fun finish(error: String?) {
        if (closed) return
        closed = true
        runCatching { socket?.close() }
        writer.shutdownNow()
        listener.onClosed(error)
    }

    private fun request(type: String) = JSONObject().put("type", type).put("requestId", requestIds.getAndIncrement())

    private fun send(destination: String, namespace: String, payload: JSONObject) {
        if (closed) return
        val msg = CastMessage(SENDER, destination, namespace, payload.toString())
        runCatching {
            writer.execute {
                try {
                    out?.let { CastMessage.write(it, msg) }
                } catch (e: Exception) {
                    Log.w(TAG, "Cast send failed", e)
                }
            }
        }
    }

    private object TrustAll : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        private const val TAG = "SIDAmpCast"
        private const val SENDER = "sender-sidamp"
        private const val PLATFORM = "receiver-0"
        /** Google's Default Media Receiver: built into every Cast device, no registration needed. */
        const val DEFAULT_RECEIVER = "CC1AD845"
        /** SIDAmp's own TV page, registered by Chris Kewl (www.chriskewl.com/sidamp-cast/). */
        const val SIDAMP_RECEIVER = "891460AF"
    }
}
