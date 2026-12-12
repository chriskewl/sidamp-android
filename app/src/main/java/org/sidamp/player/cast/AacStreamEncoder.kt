package org.sidamp.player.cast

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import java.nio.ByteOrder

/** ADTS headers: they turn raw AAC frames into a stream any player can join mid-way (like internet radio). */
object Adts {
    private val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    fun rateIndex(sampleRate: Int): Int = RATES.indexOf(sampleRate).let { if (it < 0) 3 else it }

    /** The 7-byte header for one AAC-LC frame of [payloadSize] bytes. */
    fun header(payloadSize: Int, sampleRate: Int, channels: Int): ByteArray {
        val len = payloadSize + 7
        val profile = 1 // AAC LC (object type 2) - 1
        val freq = rateIndex(sampleRate)
        return byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(), // MPEG-4, layer 0, no CRC
            ((profile shl 6) or (freq shl 2) or (channels shr 2)).toByte(),
            (((channels and 3) shl 6) or (len shr 11)).toByte(),
            ((len shr 3) and 0xFF).toByte(),
            (((len and 7) shl 5) or 0x1F).toByte(),
            0xFC.toByte()
        )
    }
}

/**
 * Encodes the player's 16-bit stereo PCM to AAC with Android's own encoder and hands out
 * ADTS frames. Called from the render thread only.
 */
class AacStreamEncoder(private val sampleRate: Int, private val onFrame: (ByteArray) -> Unit) {
    private val channels = 2
    private var codec: MediaCodec? = null
    private var ptsUs = 0L
    private val info = MediaCodec.BufferInfo()

    fun start(): Boolean = runCatching {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        c.start()
        codec = c
        ptsUs = 0L
        true
    }.getOrElse {
        Log.w("SIDAmpCast", "No AAC encoder", it)
        false
    }

    /** Encodes [frames] stereo frames from [pcm] (interleaved L,R). */
    fun encode(pcm: ShortArray, frames: Int) {
        val c = codec ?: return
        var offset = 0 // in shorts
        val total = frames * channels
        while (offset < total) {
            val inIndex = c.dequeueInputBuffer(10_000)
            if (inIndex < 0) { drain(); continue }
            val buf = c.getInputBuffer(inIndex) ?: return
            buf.clear()
            val shorts = minOf(total - offset, buf.remaining() / 2)
            // PCM is little-endian (native order); a fresh ByteBuffer defaults to big-endian.
            val sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
            sb.put(pcm, offset, shorts)
            buf.position(shorts * 2)
            c.queueInputBuffer(inIndex, 0, shorts * 2, ptsUs, 0)
            ptsUs += shorts / channels * 1_000_000L / sampleRate
            offset += shorts
            drain()
        }
    }

    private fun drain() {
        val c = codec ?: return
        while (true) {
            val outIndex = c.dequeueOutputBuffer(info, 0)
            if (outIndex < 0) return
            val buf = c.getOutputBuffer(outIndex)
            if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val frame = ByteArray(7 + info.size)
                System.arraycopy(Adts.header(info.size, sampleRate, channels), 0, frame, 0, 7)
                buf.position(info.offset)
                buf.get(frame, 7, info.size)
                onFrame(frame)
            }
            c.releaseOutputBuffer(outIndex, false)
        }
    }

    fun stop() {
        val c = codec ?: return
        codec = null
        runCatching { c.stop() }
        runCatching { c.release() }
    }
}
