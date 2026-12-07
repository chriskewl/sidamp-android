package org.sidamp.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.sidamp.player.format.C64PicFile
import org.sidamp.player.format.IndexCsv
import org.sidamp.player.format.SaxPicture

class IndexCsvTest {
    private val csv = "﻿FILE,SOURCE,PARTS,TI,AR,AL,YR,CO,LN,ME,PIC,CROP,MUS_MD5,TEXT\r\n" +
        "Cant_Fight_this_Feeling,MUS,2,Can't Fight This Feeling,REO Speedwagon,Wheels Are Turnin',1984,\"Cronin, Kevin\",12960,12900,Cant_Fight.pic,1,,\"LINE 1 | \"\"QUOTED\"\"\"\r\n" +
        "Batman,MUS,1,,,,,,,,,,,\r\n" +
        "Anthem,SAX,2,SIDAmp Anthem,Chris Kewl,,,,3840,3840,(in .SAX),,,\r\n"

    @Test fun readsMusRowsAndSkipsSax() {
        val rows = IndexCsv.parse(csv.toByteArray())
        assertEquals(setOf("cant_fight_this_feeling", "batman"), rows.keys)
        val s = rows.getValue("cant_fight_this_feeling")
        assertEquals("Can't Fight This Feeling", s.tags["TI"])
        assertEquals("Cronin, Kevin", s.tags["CO"])
        assertEquals(12960, s.lengthTicks)
        assertEquals(12900, s.musicEndTicks)
        assertEquals("Cant_Fight.pic", s.pictureFile)
        assertEquals(1, s.crop)
        assertNull(s.musMd5)
    }

    @Test fun reviewRowsKeepOnlyTheTitleAndPartFilesAreRead() {
        val text = "FILE,SOURCE,PART_FILES,MATCH,TI,AR,AL\r\n" +
            "Song,MUS,Song.mus;Song.str;Song.wds,review,Some Title,Maybe Artist,Maybe Album\r\n" +
            "Good,MUS,Good.mus,manual,Good Title,Real Artist,Real Album\r\n"
        val rows = IndexCsv.parse(text.toByteArray())
        assertEquals(mapOf("TI" to "Some Title"), rows.getValue("song").tags)
        assertEquals(listOf("Song.mus", "Song.str", "Song.wds"), rows.getValue("song").partFiles)
        assertEquals("Real Artist", rows.getValue("good").tags["AR"])
    }

    @Test fun blankCellsLeaveTagsOut() {
        val s = IndexCsv.parse(csv.toByteArray()).getValue("batman")
        assertTrue(s.tags.isEmpty())
        assertNull(s.lengthTicks)
        assertNull(s.pictureFile)
        assertEquals(0, s.crop)
    }

    @Test fun md5MustMatch() {
        val mus = byteArrayOf(1, 2, 3)
        val good = IndexCsv.Song(emptyMap(), null, null, null, 0, "5289df737df57326fcdd22597afb1fac")
        assertTrue(IndexCsv.fits(good, mus))
        assertFalse(IndexCsv.fits(good.copy(musMd5 = "00000000000000000000000000000000"), mus))
    }

    @Test fun picturesTrimAndUnpack() {
        val koala = ByteArray(SaxPicture.KOALA_SIZE + 6).also { it[0] = 0x00; it[1] = 0x60 }
        val (t, d) = C64PicFile.normalize(koala, "x.pic")!!
        assertEquals(SaxPicture.KOALA, t); assertEquals(SaxPicture.KOALA_SIZE, d.size)
        // A packed Koala: load address, then runs of $FE 00 count.
        val packed = java.io.ByteArrayOutputStream().apply {
            write(0x00); write(0x60)
            var left = SaxPicture.KOALA_SIZE - 2
            while (left > 0) { val n = minOf(left, 256); write(0xFE); write(0x00); write(if (n == 256) 0 else n); left -= n }
        }.toByteArray()
        val p = C64PicFile.normalize(packed, "x.pgg")
        assertNotNull(p); assertEquals(SaxPicture.KOALA_SIZE, p!!.second.size)
        assertNull(C64PicFile.normalize(ByteArray(300), "x.pic"))
    }
}
