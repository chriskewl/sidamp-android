package org.sidamp.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.sidamp.player.format.SaxParser
import java.io.ByteArrayOutputStream

/**
 * One test per reader rule in docs/SAX-FORMAT.md (master: sidamp-cbm/docs/SAX-FORMAT.md). SIDAmp Desktop starts
 * from this app, so these are the rules both must keep: change a rule here only when the spec changes.
 */
class SaxSpecConformanceTest {
    private fun sec(type: String, payload: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(type.toByteArray(Charsets.ISO_8859_1)); write(payload.size and 0xFF); write((payload.size ushr 8) and 0xFF); write(payload)
    }.toByteArray()
    private fun raw(b0: Int, b1: Int, payload: ByteArray) = byteArrayOf(b0.toByte(), b1.toByte(), payload.size.toByte(), (payload.size ushr 8).toByte()) + payload
    private val mus = byteArrayOf(0x00, 0x10, 0, 0, 0, 0, 0, 0, 0, 0)
    private fun pt(n: Int, body: ByteArray = mus) = sec("PT", byteArrayOf(n.toByte()) + body)
    private fun file(vararg sections: ByteArray, header: ByteArray = byteArrayOf(0x53, 0x41, 0x58, 1, 1, 6), end: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream(); out.write(header); sections.forEach { out.write(it) }
        if (end) out.write(sec("EN", ByteArray(0))); return out.toByteArray()
    }
    private fun parse(b: ByteArray) = SaxParser.parse(b)

    @Test fun headerNeedsMagicAndRefusesANewerMinimumReader() {
        assertTrue(parse(file(pt(1), header = byteArrayOf(0x53, 0x41, 0x58, 1, 2, 6))).isFailure)
        assertTrue(parse(file(pt(1), header = byteArrayOf(0x41, 0x41, 0x58, 1, 1, 6))).isFailure)
        // A newer format version with the same minimum reader still plays.
        assertTrue(parse(file(pt(1), header = byteArrayOf(0x53, 0x41, 0x58, 9, 1, 6))).isSuccess)
    }

    @Test fun headerSizeSaysWhereSectionsStart() {
        val bigger = byteArrayOf(0x53, 0x41, 0x58, 1, 1, 8, 0x7F, 0x7F)
        assertTrue(parse(file(pt(1), header = bigger)).isSuccess)
    }

    @Test fun partOneIsTheOnlyRequiredSection() {
        assertTrue(parse(file(pt(1))).isSuccess)
        assertTrue(parse(file(pt(2))).isFailure)
    }

    @Test fun unknownSectionsAreSkippedButMustUnderstandOnesRefuse() {
        assertTrue(parse(file(sec("ZZ", byteArrayOf(1, 2, 3)), pt(1))).isSuccess)
        assertTrue(parse(file(raw(0xDA, 'Z'.code, byteArrayOf(1)), pt(1))).isFailure)
    }

    @Test fun firstOccurrenceWins() {
        val s = parse(file(sec("TI", "FIRST".toByteArray()), sec("TI", "SECOND".toByteArray()),
            pt(1, mus + 1), pt(1, mus + 2))).getOrThrow()
        assertEquals("FIRST", s.tags["TI"])
        assertEquals(1.toByte(), s.parts[1]!!.last())
    }

    @Test fun readersAcceptAnyOrder() {
        val s = parse(file(pt(1), sec("TI", "LATE".toByteArray()), sec("LN", byteArrayOf(60, 0, 0)))).getOrThrow()
        assertEquals("LATE", s.tags["TI"]); assertEquals(60, s.lengthTicks)
    }

    @Test fun wrongLengthFlLnMeAreIgnored() {
        val s = parse(file(sec("FL", byteArrayOf(1, 1)), sec("LN", byteArrayOf(1, 0)), sec("ME", byteArrayOf(1, 0, 0, 0)), pt(1))).getOrThrow()
        assertNull(s.lengthTicks); assertNull(s.musicEndTicks)
    }

    @Test fun partNumbersOutside1to8AreSkipped() {
        val s = parse(file(pt(1), pt(9), pt(0))).getOrThrow()
        assertEquals(setOf(1), s.parts.keys)
    }

    @Test fun aSectionRunningPastTheEndEndsTheFileThere() {
        val cut = file(pt(1), sec("TI", "OK".toByteArray()), end = false) + byteArrayOf('W'.code.toByte(), 'D'.code.toByte(), 0x10, 0x00, 1, 2)
        val s = parse(cut).getOrThrow()
        assertEquals("OK", s.tags["TI"])
    }

    @Test fun aFileWithoutEnStillPlaysWhenPartOneIsWhole() {
        assertTrue(parse(file(pt(1), end = false)).isSuccess)
    }

    @Test fun tagCharactersOutsideTheSetShowAsSpaces() {
        val s = parse(file(sec("TI", "A\\B^C_D`E{F|G}H~I".toByteArray()), pt(1))).getOrThrow()
        assertEquals("A B C D E F G H I", s.tags["TI"])
    }

    @Test fun flagsGivePartsVideoAndLyrics() {
        // bits 0-2 = parts - 1 (1 = stereo), bits 3-4 = 10 NTSC, bit 5 = lyrics
        val s = parse(file(sec("FL", byteArrayOf((1 or (2 shl 3) or 0x20).toByte())), pt(1), pt(2))).getOrThrow()
        assertEquals(2, s.declaredParts); assertTrue(s.hasLyricsFlag)
    }

    @Test fun pictureOfTheWrongSizeOrUnknownTypeIsSkipped() {
        val koala = ByteArray(10003)
        assertTrue(parse(file(pt(1), sec("PI", byteArrayOf(1, 0) + koala))).getOrThrow().picture != null)
        assertNull(parse(file(pt(1), sec("PI", byteArrayOf(1, 0) + ByteArray(10002)))).getOrThrow().picture)
        assertNull(parse(file(pt(1), sec("PI", byteArrayOf(7, 0) + koala))).getOrThrow().picture)
        // Before the crop byte (type then file): wrong size, skipped.
        assertNull(parse(file(pt(1), sec("PI", byteArrayOf(1) + koala))).getOrThrow().picture)
    }

    @Test fun mxDefaultIsOddLeftEvenRight() {
        val s = parse(file(sec("MX", byteArrayOf(0, 3)), pt(1), pt(2), pt(3))).getOrThrow()
        assertEquals(org.sidamp.player.format.PartMix.LEFT, s.mixFor(1))
        assertEquals(org.sidamp.player.format.PartMix.CENTER, s.mixFor(2))
        assertEquals(org.sidamp.player.format.PartMix.LEFT, s.mixFor(3))
        assertFalse(s.mixFor(4) == org.sidamp.player.format.PartMix.LEFT)
    }
}
