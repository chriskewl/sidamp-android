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

    // index.tsv (cgsc-indexer 1.0R3 on): tabs, no quoting, columns found by name in their new order.
    private val tsv = "\uFEFFFILE\tSOURCE\tPARTS\tLYRICS\tLN\tME\tTI\tAR\tAN\tIDX\tMATCH\tCO\tPIC\tCROP\r\n" +
        "Heroes\tMUS\t2\t1\t9000\t8990\t\"Heroes\"\tDavid Bowie\tDC Star\t12\tauto\tBowie, David\tHeroes.pic\t2\r\n" +
        "Short\tMUS\t1\t0\t600\r\n" +
        "C64Made\tMUS\t1\t0\t1200\t1180\tMy Title\tMy Artist\tSomeone\t0\t\r\n" +
        "Anthem\tSAX\t2\t1\t3840\t3816\tSIDAmp Anthem\tChris Kewl\t\t1\tauto\r\n"

    @Test fun tsvTakesFieldsAsTheyAre() {
        val rows = IndexCsv.parse(tsv.toByteArray(), tsv = true)
        assertEquals(setOf("heroes", "short", "c64made"), rows.keys)
        val h = rows.getValue("heroes")
        assertEquals("\"Heroes\"", h.tags["TI"])
        assertEquals("Bowie, David", h.tags["CO"])
        assertEquals("DC Star", h.tags["AN"])
        assertEquals(9000, h.lengthTicks)
        assertEquals(8990, h.musicEndTicks)
        assertEquals("Heroes.pic", h.pictureFile)
        assertEquals(2, h.crop)
    }

    @Test fun tsvShortLinesAreBlank() {
        val s = IndexCsv.parse(tsv.toByteArray(), tsv = true).getValue("short")
        assertEquals(600, s.lengthTicks)
        assertNull(s.musicEndTicks)
        assertTrue(s.tags.isEmpty())
    }

    @Test fun rowsTheC64WroteAreUnverified() {
        val s = IndexCsv.parse(tsv.toByteArray(), tsv = true).getValue("c64made")
        // IDX 0 with a blank MATCH: title, artist and timing only (not the arranger), no picture or MD5.
        assertEquals(mapOf("TI" to "My Title", "AR" to "My Artist"), s.tags)
        assertEquals(1200, s.lengthTicks)
        assertEquals(1180, s.musicEndTicks)
        assertNull(s.pictureFile)
        assertNull(s.musMd5)
    }
}
