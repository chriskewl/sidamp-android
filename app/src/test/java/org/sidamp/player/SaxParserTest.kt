package org.sidamp.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.sidamp.player.engine.MultiSidMixer
import org.sidamp.player.engine.SidChip
import org.sidamp.player.engine.SidplayerEngine
import org.sidamp.player.format.PetsciiDecoder
import org.sidamp.player.format.SaxParser
import org.sidamp.player.format.VideoClock
import org.sidamp.player.settings.GapKillerMode
import org.sidamp.player.settings.SidAmpConfig
import org.sidamp.player.settings.SidModel
import java.io.ByteArrayOutputStream

class SaxParserTest {

    private fun sec(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(payload.size and 0xFF)
        out.write((payload.size ushr 8) and 0xFF)
        out.write(payload)
        return out.toByteArray()
    }

    @Test
    fun parsesStereoSaxAndSharesUtlPerSid() {
        // Voice 1 sets UTL=6 (0x16, 0x06) then plays a utility note (0x04, 0x89);
        // Voice 2 immediately plays a utility note (0x04, 0x8C) WITHOUT setting UTL — must inherit UTL=6 on same SID!
        val sharedUtlMus = byteArrayOf(
            0x00, 0x10,
            0x06, 0x00,             // Voice 1 len = 6
            0x04, 0x00,             // Voice 2 len = 4
            0x02, 0x00,             // Voice 3 len = 2
            0x16, 0x06,             // V1: UTL 6
            0x04, 0x89.toByte(),    // V1: Utility note C4 (6 frames)
            0x01, 0x4F,             // V1: HLT
            0x04, 0x8C.toByte(),    // V2: Utility note F4 (must also be 6 frames!)
            0x01, 0x4F,             // V2: HLT
            0x01, 0x4F,             // V3: HLT
            0x00
        )
        val wdsPayload = byteArrayOf(
            0x22, 0x54, 0x45, 0x53, 0x54, 0x22, 0x0D,
            0x48, 0xC5.toByte(), 0xCC.toByte(), 0xCC.toByte(), 0xCF.toByte(), 0x0D,
            0x00
        )
        val raw = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x53, 0x41, 0x58, 0x01, 0x01, 0x06))
            write(sec("FL", byteArrayOf(0x31)))
            write(sec("TI", "Test Song".toByteArray()))
            write(sec("AR", "Chris Kewl".toByteArray()))
            write(sec("LN", byteArrayOf(0x58, 0x02, 0x00))) // 600 ticks = 10.0s @ 60Hz
            write(sec("PT", byteArrayOf(1) + sharedUtlMus))
            write(sec("PT", byteArrayOf(2) + sharedUtlMus))
            write(sec("WD", wdsPayload))
            write(sec("EN", ByteArray(0)))
        }.toByteArray()

        val parsed = SaxParser.parse(raw).getOrThrow()
        assertEquals(2, parsed.declaredParts)
        assertEquals(VideoClock.NTSC, parsed.videoClock)
        assertTrue(parsed.hasLyricsFlag)
        assertEquals(10_000L, parsed.durationMs())

        val wds = PetsciiDecoder.parseWds(parsed.wdsBytes)
        assertNotNull(wds)
        assertEquals("TEST", wds!!.title)
        assertEquals("Hello", wds.lines[0].plainText)
        assertEquals(40, wds.lines[0].c64FullLine.length)

        val engine = SidplayerEngine(parsed.parts[1]!!)
        engine.stepFrame() // Frame 0: both V1 and V2 fetch utility notes -> both must have dur == 6!
        assertEquals(6, engine.voices[0].dur)
        assertEquals(6, engine.voices[1].dur)

        // Verify MultiSidMixer renders at 48kHz and respects acoustic tail
        val mixer = MultiSidMixer(sampleRate = 48000)
        mixer.loadSong(parsed, SidAmpConfig(sidModel = SidModel.MOS_8580, gapKillerMode = GapKillerMode.SMART_STRICT))
        val buf = ShortArray(960 * 2)
        val rendered = mixer.renderStereoPcm(buf, 960)
        assertTrue(rendered > 0)
        assertFalse(mixer.isSongFinished())

        val pcm = FloatArray(512)
        val chip6581 = SidChip(sampleRate = 48000, sidModel = SidModel.MOS_6581)
        chip6581.applyRegisters(engine.registers)
        chip6581.renderSamples(pcm, 512)
    }

    private fun minimalMus(): ByteArray = byteArrayOf(0x00, 0x10, 0, 0, 0, 0, 0, 0, 0, 0)

    @Test
    fun mustUnderstandSectionIsRefusedNotAliased() {
        val head = byteArrayOf(0x53, 0x41, 0x58, 1, 1, 6)
        // $D0 'T' is "PT" with bit 7 set: a different, unknown, must-understand type.
        val bad = head + sec("\u00D0T", byteArrayOf(1) + minimalMus()) +
            sec("PT", byteArrayOf(1) + minimalMus()) + sec("EN", ByteArray(0))
        assertTrue(SaxParser.parse(bad).isFailure)
        // An unknown type without bit 7 is skipped and the song still plays.
        val ok = head + sec("ZZ", byteArrayOf(9, 9)) +
            sec("PT", byteArrayOf(1) + minimalMus()) + sec("EN", ByteArray(0))
        assertTrue(SaxParser.parse(ok).isSuccess)
    }

    @Test
    fun mxSectionSetsPartMixWithOddLeftEvenRightDefault() {
        val head = byteArrayOf(0x53, 0x41, 0x58, 1, 1, 6)
        val pt = { n: Int -> sec("PT", byteArrayOf(n.toByte()) + minimalMus()) }
        val withMx = head + sec("FL", byteArrayOf(0x02)) + sec("MX", byteArrayOf(3, 0)) +
            pt(1) + pt(2) + pt(3) + sec("EN", ByteArray(0))
        val song = SaxParser.parse(withMx).getOrThrow()
        assertEquals(org.sidamp.player.format.PartMix.CENTER, song.mixFor(1))
        assertEquals(org.sidamp.player.format.PartMix.RIGHT, song.mixFor(2)) // byte 0 = default
        assertEquals(org.sidamp.player.format.PartMix.LEFT, song.mixFor(3))  // no byte = default
        val noMx = head + pt(1) + pt(2) + sec("EN", ByteArray(0))
        val plain = SaxParser.parse(noMx).getOrThrow()
        assertEquals(org.sidamp.player.format.PartMix.LEFT, plain.mixFor(1))
        assertEquals(org.sidamp.player.format.PartMix.RIGHT, plain.mixFor(2))
    }

    @Test
    fun lengthTicksArePlayerCallsAt60OnPalAndNtsc() {
        val head = byteArrayOf(0x53, 0x41, 0x58, 1, 1, 6)
        for (fl in listOf(0x08, 0x10, 0x00)) { // PAL, NTSC, unknown
            val raw = head + sec("FL", byteArrayOf(fl.toByte())) +
                sec("LN", byteArrayOf(0x10, 0x0E, 0x00)) + // 3600 ticks
                sec("PT", byteArrayOf(1) + minimalMus()) + sec("EN", ByteArray(0))
            assertEquals(60_000L, SaxParser.parse(raw).getOrThrow().durationMs())
        }
    }

    @Test
    fun pictureSectionsCarryACropByteAndOldLayoutIsSkipped() {
        val head = byteArrayOf(0x53, 0x41, 0x58, 0x01, 0x01, 0x06)
        val part = sec("PT", byteArrayOf(1) + minimalMus())
        val koala = ByteArray(10003)
        // New layout: type, crop, picture.
        val withCrop = head + part + sec("PI", byteArrayOf(1, 2) + koala) + sec("EN", ByteArray(0))
        val pic = SaxParser.parse(withCrop).getOrThrow().picture
        assertNotNull(pic)
        assertEquals(1, pic!!.type)
        assertEquals(2, pic.crop)
        assertEquals(10003, pic.data.size)
        // Old layout (no crop byte) is the wrong size: skipped, and the song still plays.
        val old = head + part + sec("PI", byteArrayOf(1) + koala) + sec("EN", ByteArray(0))
        val song = SaxParser.parse(old).getOrThrow()
        assertEquals(null, song.picture)
        assertTrue(song.parts.containsKey(1))
        // PU: type 128 = an .FPI file (header, optional palette, 49,152 pixel bytes in columns).
        val pu = head + part + sec("PU", byteArrayOf(0x80.toByte(), 0) + fpi(palette = true)) + sec("EN", ByteArray(0))
        val enhanced = SaxParser.parse(pu).getOrThrow().enhancedPicture
        assertNotNull(enhanced)
        assertEquals(128, enhanced!!.type)
        val badPu = head + part + sec("PU", byteArrayOf(0x80.toByte(), 0) + ByteArray(100)) + sec("EN", ByteArray(0))
        assertEquals(null, SaxParser.parse(badPu).getOrThrow().enhancedPicture)
        // Type 129 is reserved now: skipped.
        val reserved = head + part + sec("PU", byteArrayOf(0x81.toByte(), 0) + fpi(palette = false)) + sec("EN", ByteArray(0))
        assertEquals(null, SaxParser.parse(reserved).getOrThrow().enhancedPicture)
    }

    /** A blank .FPI file, with or without its own palette, plus the 304 bytes some files carry. */
    private fun fpi(palette: Boolean): ByteArray {
        val header = byteArrayOf('F'.code.toByte(), 'P'.code.toByte(), 'I'.code.toByte(), 'C'.code.toByte(), 1,
            if (palette) 3 else 0, 0x80.toByte(), 1, 0, 1, 1, 192.toByte(), 0, 0, 0, 0)
        return header + ByteArray(if (palette) 48 else 0) + ByteArray(49152) + ByteArray(304)
    }

    @Test
    fun fpiPixelsAreColumnsWithTheLeftPixelLow() {
        val data = fpi(palette = false)
        // Column 1, row 2: left pixel color 5 (low nibble), right pixel color 10 (high nibble).
        data[16 + 1 * 256 + 2] = 0xA5.toByte()
        val pal = IntArray(16) { it }
        val px = org.sidamp.player.format.FpiPicture.decodeArgb(data, pal)!!
        assertEquals(5, px[2 * 384 + 2])
        assertEquals(10, px[2 * 384 + 3])
        assertEquals(0, px[2 * 384 + 1])
        // With its own palette (flags 3): color 1 is the second R, G, B triple.
        val withPal = fpi(palette = true)
        withPal[16 + 3] = 0x12; withPal[16 + 4] = 0x34; withPal[16 + 5] = 0x56
        withPal[16 + 48] = 0x01 // column 0, row 0: left pixel color 1
        val px2 = org.sidamp.player.format.FpiPicture.decodeArgb(withPal, pal)!!
        assertEquals(0xFF123456.toInt(), px2[0])
    }
}
