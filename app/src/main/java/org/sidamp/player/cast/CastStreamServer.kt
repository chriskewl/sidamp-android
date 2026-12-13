package org.sidamp.player.cast

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit

/**
 * A tiny web server on this phone, only for the Cast device on the same Wi-Fi: it serves the song
 * as a live AAC stream (like internet radio) and the current cover picture. It runs only while
 * casting and answers nothing else.
 */
class CastStreamServer(private val context: Context) {
    private var server: ServerSocket? = null
    private val listeners = CopyOnWriteArrayList<Listener>()
    @Volatile private var art: ByteArray? = null
    /** Every frame since the current song started: a TV that reconnects for the next song's details hears it from its start. */
    private val backlog = ArrayDeque<ByteArray>()
    @Volatile var port: Int = 0
        private set

    private class Listener(val socket: Socket) {
        val queue = LinkedBlockingDeque<ByteArray>()
    }

    /** SIDAmp's TV page keeps one stream for the whole cast: no replay of earlier frames on a reconnect. */
    @Volatile var replayBacklog = true

    /** AAC frames handed to the TV on the current stream (1024 samples each): the TV's stream clock. */
    @Volatile var listenerFrames = 0L
        private set

    fun start(): Boolean {
        if (server != null) return true
        return runCatching {
            val s = ServerSocket(0)
            server = s
            port = s.localPort
            Thread({ acceptLoop(s) }, "cast-http").apply { isDaemon = true }.start()
            true
        }.getOrElse { Log.w(TAG, "Cast server failed", it); false }
    }

    fun stop() {
        markSongStart()
        pcmListeners.forEach { l -> runCatching { l.socket.close() } }
        pcmListeners.clear()
        runCatching { server?.close() }
        server = null
        listeners.forEach { l -> runCatching { l.socket.close() } }
        listeners.clear()
    }

    /** This phone's Wi-Fi address as the TV sees it, or null without a local network. */
    fun localAddress(): InetAddress? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val lp = cm.getLinkProperties(cm.activeNetwork) ?: return null
        return lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
    }

    fun pcmUrl(tag: String): String? = localAddress()?.let { "http://${it.hostAddress}:$port/pcm/$tag.raw" }
    fun streamUrl(tag: String): String? = localAddress()?.let { "http://${it.hostAddress}:$port/stream/$tag.aac" }
    fun artUrl(tag: String): String? = if (art == null) null else localAddress()?.let { "http://${it.hostAddress}:$port/art/$tag.png" }

    fun setArt(png: ByteArray?) { art = png }

    @Volatile private var picture: ByteArray? = null
    @Volatile private var card: ByteArray? = null

    /** The whole picture and the title card for the TV page's screens. */
    fun setImages(pic: ByteArray?, titleCard: ByteArray?) { picture = pic; card = titleCard }

    /** Songs' lyric lines for the TV page, by key (the last few songs, so one still on the TV can fetch its own). */
    private val lyrics = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, ByteArray>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > 4
    })

    /** Keeps a song's lyric lines and gives the address the page fetches them from. */
    fun lyricsUrl(key: String, json: ByteArray): String? {
        lyrics[key] = json
        return localAddress()?.let { "http://${it.hostAddress}:$port/lyrics/$key.json" }
    }

    fun imageUrl(kind: String, tag: String): String? = localAddress()?.let { "http://${it.hostAddress}:$port/$kind/$tag.png" }

    /** One encoded AAC frame for everyone listening. A listener that falls far behind loses its oldest frames. */
    fun broadcast(frame: ByteArray) {
        synchronized(backlog) {
            backlog.addLast(frame)
            while (backlog.size > MAX_BACKLOG) backlog.removeFirst()
        }
        if (listeners.isNotEmpty()) listenerFrames++
        for (l in listeners) {
            l.queue.offerLast(frame)
            while (l.queue.size > MAX_QUEUED) l.queue.pollFirst()
        }
    }

    val hasListener: Boolean get() = listeners.isNotEmpty() || pcmListeners.isNotEmpty()

    // ---- Uncompressed sound (for SIDAmp's TV page, which plays it through Web Audio) ----
    private val pcmListeners = CopyOnWriteArrayList<Listener>()

    /** True while the TV page takes the uncompressed stream (then the AAC encoder can rest). */
    val hasPcmListener: Boolean get() = pcmListeners.isNotEmpty()
    val hasAacListener: Boolean get() = listeners.isNotEmpty()

    /** Stereo sample frames handed to the TV on the uncompressed stream: the TV's stream clock. */
    @Volatile var pcmFramesSent = 0L
        private set

    /** One block of 16-bit little-endian stereo sound for the TV page. */
    fun broadcastPcm(bytes: ByteArray, frames: Int) {
        if (pcmListeners.isEmpty()) return
        pcmFramesSent += frames
        for (l in pcmListeners) {
            l.queue.offerLast(bytes)
            while (l.queue.size > MAX_PCM_QUEUED) l.queue.pollFirst()
        }
    }

    /** A new song starts here: frames before it are no longer replayed to a new connection. */
    fun markSongStart() = synchronized(backlog) { backlog.clear() }

    /** Closes the open stream, so the next song starts fresh on a new connection. */
    fun dropListeners() {
        listeners.forEach { l -> runCatching { l.socket.close() } }
        listeners.clear()
        pcmListeners.forEach { l -> runCatching { l.socket.close() } }
        pcmListeners.clear()
    }

    private fun acceptLoop(s: ServerSocket) {
        while (!s.isClosed) {
            val socket = runCatching { s.accept() }.getOrNull() ?: break
            Thread({ serve(socket) }, "cast-http-client").apply { isDaemon = true }.start()
        }
    }

    private fun serve(socket: Socket) {
        try {
            socket.soTimeout = 10_000
            socket.tcpNoDelay = true // send each sound frame now, not batched up
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return socket.close()
            while (true) { val h = reader.readLine() ?: break; if (h.isEmpty()) break }
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0).orEmpty()
            val path = parts.getOrNull(1).orEmpty()
            val out = socket.getOutputStream()
            when {
                method == "OPTIONS" -> {
                    out.write(("HTTP/1.1 204 No Content\r\nAccess-Control-Allow-Origin: *\r\n" +
                        "Access-Control-Allow-Methods: GET\r\nAccess-Control-Allow-Headers: *\r\nConnection: close\r\n\r\n")
                        .toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    socket.close()
                }
                path.startsWith("/pcm/") -> {
                    out.write(headers("application/octet-stream", null).toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    if (method == "HEAD") return socket.close()
                    pcmListeners.forEach { old -> runCatching { old.socket.close() } }
                    pcmListeners.clear()
                    socket.soTimeout = 0
                    val l = Listener(socket)
                    pcmFramesSent = 0
                    pcmListeners.add(l)
                    pump(l, out, pcmListeners)
                }
                path.startsWith("/stream/") -> {
                    out.write(headers("audio/aac", null).toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    if (method == "HEAD") return socket.close()
                    // A new LOAD makes the TV open a new connection: the old one is done.
                    listeners.forEach { old -> runCatching { old.socket.close() } }
                    listeners.clear()
                    socket.soTimeout = 0
                    val l = Listener(socket)
                    listenerFrames = 0
                    if (replayBacklog) synchronized(backlog) {
                        backlog.forEach { l.queue.offerLast(it) }
                        listenerFrames = backlog.size.toLong()
                    }
                    listeners.add(l)
                    pump(l, out, listeners)
                }
                path.startsWith("/lyrics/") && lyrics[path.removePrefix("/lyrics/").substringBefore('.')] != null -> {
                    val body = lyrics[path.removePrefix("/lyrics/").substringBefore('.')]!!
                    out.write(headers("application/json; charset=utf-8", body.size).toByteArray(Charsets.ISO_8859_1))
                    if (method != "HEAD") out.write(body)
                    out.flush()
                    socket.close()
                }
                (path.startsWith("/pic/") && picture != null) || (path.startsWith("/card/") && card != null) ||
                    (path.startsWith("/art/") && art != null) -> {
                    val png = when {
                        path.startsWith("/pic/") -> picture!!
                        path.startsWith("/card/") -> card!!
                        else -> art!!
                    }
                    out.write(headers("image/png", png.size).toByteArray(Charsets.ISO_8859_1))
                    if (method != "HEAD") out.write(png)
                    out.flush()
                    socket.close()
                }
                else -> {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    socket.close()
                }
            }
        } catch (e: Exception) {
            runCatching { socket.close() }
        }
    }

    private fun pump(l: Listener, out: OutputStream, from: CopyOnWriteArrayList<Listener>) {
        try {
            while (!l.socket.isClosed) {
                val frame = l.queue.pollFirst(1, TimeUnit.SECONDS) ?: continue
                out.write(frame)
                if (l.queue.isEmpty()) out.flush()
            }
        } catch (_: Exception) {
        } finally {
            from.remove(l)
            runCatching { l.socket.close() }
        }
    }

    private fun headers(type: String, length: Int?): String = buildString {
        append("HTTP/1.1 200 OK\r\n")
        append("Content-Type: $type\r\n")
        if (length != null) append("Content-Length: $length\r\n")
        append("Cache-Control: no-cache, no-store\r\n")
        append("Access-Control-Allow-Origin: *\r\n")
        append("Connection: close\r\n\r\n")
    }

    companion object {
        private const val TAG = "SIDAmpCast"
        /** About 10 seconds of AAC frames at 48 kHz (1024 samples each). */
        private const val MAX_QUEUED = 470
        /** About 4 seconds of 20 ms uncompressed blocks. */
        private const val MAX_PCM_QUEUED = 200
        /** About 20 seconds. */
        private const val MAX_BACKLOG = 940
    }
}
