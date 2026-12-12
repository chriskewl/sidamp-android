package org.sidamp.player.cast

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream

class CastProtocolTest {
    @Test fun messageRoundTrips() {
        val msg = CastMessage("sender-sidamp", "receiver-0", CastMessage.NS_RECEIVER, """{"type":"LAUNCH","appId":"CC1AD845","requestId":1}""")
        assertEquals(msg, CastMessage.decode(msg.encode()))
    }

    @Test fun exactProtobufBytesForAPing() {
        // Field 1 = 0, 2 = "a", 3 = "b", 4 = "n", 5 = 0, 6 = "p": the layout every Cast device expects.
        val bytes = CastMessage("a", "b", "n", "p").encode()
        val expected = byteArrayOf(0x08, 0x00, 0x12, 0x01, 'a'.code.toByte(), 0x1A, 0x01, 'b'.code.toByte(),
            0x22, 0x01, 'n'.code.toByte(), 0x28, 0x00, 0x32, 0x01, 'p'.code.toByte())
        assertArrayEquals(expected, bytes)
    }

    @Test fun framingHasABigEndianLength() {
        val msg = CastMessage("s", "d", "n", "x".repeat(300))
        val framed = msg.frame()
        val len = ((framed[0].toInt() and 0xFF) shl 24) or ((framed[1].toInt() and 0xFF) shl 16) or
            ((framed[2].toInt() and 0xFF) shl 8) or (framed[3].toInt() and 0xFF)
        assertEquals(framed.size - 4, len)
        val back = CastMessage.read(DataInputStream(ByteArrayInputStream(framed)))
        assertEquals(msg, back)
    }

    @Test fun longPayloadsUseMultiByteLengths() {
        val payload = "é".repeat(200) + "{}" // UTF-8 and over 127 bytes
        val out = ByteArrayOutputStream()
        CastMessage.write(out, CastMessage("s", "d", CastMessage.NS_MEDIA, payload))
        val back = CastMessage.read(DataInputStream(ByteArrayInputStream(out.toByteArray())))
        assertEquals(payload, back.payload)
    }

    @Test fun unknownFieldsAreSkipped() {
        // payload_binary (field 7) and an unknown fixed32 field must not break reading.
        val base = CastMessage("s", "d", "n", "p").encode()
        val extra = byteArrayOf(0x3A, 0x02, 0x01, 0x02, 0x45, 0, 0, 0, 0)
        assertEquals(CastMessage("s", "d", "n", "p"), CastMessage.decode(base + extra))
    }

    @Test fun adtsHeaderFor48kStereo() {
        val h = Adts.header(payloadSize = 371, sampleRate = 48000, channels = 2)
        assertEquals(7, h.size)
        assertEquals(0xFF, h[0].toInt() and 0xFF)
        assertEquals(0xF1, h[1].toInt() and 0xFF)
        // profile LC (1), rate index 3 (48 kHz), channel config 2
        assertEquals((1 shl 6) or (3 shl 2), h[2].toInt() and 0xFF)
        val frameLen = ((h[3].toInt() and 0x03) shl 11) or ((h[4].toInt() and 0xFF) shl 3) or ((h[5].toInt() and 0xFF) ushr 5)
        assertEquals(371 + 7, frameLen)
        assertEquals(2, (h[3].toInt() and 0xC0) ushr 6)
    }

    @Test fun adtsRateIndexes() {
        assertEquals(4, Adts.rateIndex(44100))
        assertEquals(3, Adts.rateIndex(48000))
        assertEquals(3, Adts.rateIndex(12345)) // unknown rates fall back to 48 kHz's index
    }
}
