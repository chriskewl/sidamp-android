package org.sidamp.player.cast

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream

/**
 * One Cast v2 message (the protocol's "CastMessage" protobuf), written and read by hand so SIDAmp
 * needs no Google library. On the wire each message is a 4-byte big-endian length, then the protobuf:
 *   1 protocol_version (varint, 0) · 2 source_id · 3 destination_id · 4 namespace ·
 *   5 payload_type (varint, 0 = text) · 6 payload_utf8 · 7 payload_binary
 */
data class CastMessage(
    val sourceId: String,
    val destinationId: String,
    val namespace: String,
    val payload: String
) {
    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        writeVarintField(out, 1, 0)
        writeStringField(out, 2, sourceId)
        writeStringField(out, 3, destinationId)
        writeStringField(out, 4, namespace)
        writeVarintField(out, 5, 0)
        writeStringField(out, 6, payload)
        return out.toByteArray()
    }

    /** The message with its 4-byte length in front, ready for the socket. */
    fun frame(): ByteArray {
        val body = encode()
        val n = body.size
        return byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) + body
    }

    companion object {
        const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
        const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
        const val NS_MEDIA = "urn:x-cast:com.google.cast.media"
        /** SIDAmp's own messages to its TV page (www.chriskewl.com/sidamp-cast). */
        const val NS_SIDAMP = "urn:x-cast:org.sidamp.cast"

        /** Biggest message we accept from a Cast device (they are a few KB at most). */
        const val MAX_MESSAGE = 1 shl 20

        fun decode(bytes: ByteArray): CastMessage {
            var src = ""; var dst = ""; var ns = ""; var payload = ""
            var i = 0
            while (i < bytes.size) {
                val (key, afterKey) = readVarint(bytes, i)
                i = afterKey
                val field = (key ushr 3).toInt()
                when ((key and 7).toInt()) {
                    0 -> i = readVarint(bytes, i).second
                    2 -> {
                        val (len, afterLen) = readVarint(bytes, i)
                        val end = afterLen + len.toInt()
                        require(len >= 0 && end <= bytes.size) { "Cast message cut short" }
                        val text = String(bytes, afterLen, len.toInt(), Charsets.UTF_8)
                        when (field) {
                            2 -> src = text
                            3 -> dst = text
                            4 -> ns = text
                            6 -> payload = text
                        }
                        i = end
                    }
                    5 -> i += 4
                    1 -> i += 8
                    else -> throw IllegalArgumentException("Unknown protobuf wire type")
                }
            }
            return CastMessage(src, dst, ns, payload)
        }

        /** Reads one framed message; throws at the end of the stream. */
        fun read(input: DataInputStream): CastMessage {
            val n = input.readInt()
            require(n in 0..MAX_MESSAGE) { "Cast message too long: $n" }
            val body = ByteArray(n)
            input.readFully(body)
            return decode(body)
        }

        fun write(out: OutputStream, msg: CastMessage) {
            out.write(msg.frame())
            out.flush()
        }

        private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
            var v = value
            while (true) {
                if (v and 0x7FL.inv() == 0L) { out.write(v.toInt()); return }
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
        }

        private fun writeVarintField(out: ByteArrayOutputStream, field: Int, value: Long) {
            writeVarint(out, (field shl 3).toLong())
            writeVarint(out, value)
        }

        private fun writeStringField(out: ByteArrayOutputStream, field: Int, value: String) {
            val b = value.toByteArray(Charsets.UTF_8)
            writeVarint(out, ((field shl 3) or 2).toLong())
            writeVarint(out, b.size.toLong())
            out.write(b)
        }

        private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int> {
            var result = 0L
            var shift = 0
            var i = start
            while (true) {
                require(i < bytes.size && shift < 64) { "Bad varint" }
                val b = bytes[i++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result to i
                shift += 7
            }
        }
    }
}
