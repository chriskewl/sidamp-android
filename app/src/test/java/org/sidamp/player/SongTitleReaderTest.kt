package org.sidamp.player

import org.junit.Assert.assertEquals
import org.junit.Test
import org.sidamp.player.format.SongTitleReader

class SongTitleReaderTest {
    /** Card text as screen codes (U+E000 + code); '#' stands for a graphics character. */
    private fun card(vararg lines: String) = lines.map { line ->
        line.map { c ->
            when (c) {
                in 'A'..'Z' -> (0xE000 + (c - 'A' + 1)).toChar()
                '#' -> (0xE000 + 0x40).toChar()
                else -> (0xE000 + c.code).toChar()
            }
        }.joinToString("")
    }

    @Test
    fun titleArtistAndArrangerFromAFramedCard() {
        val r = SongTitleReader.read(card("##CHERRY BOMB#######", "# BY JOHN MELLENCAMP #", "# 6 VOICE BY DC STAR & CPR #", "##  JANUARY 1988  ###"), "CHERRYBOMB")
        assertEquals("CHERRY BOMB", r.title)
        assertEquals("JOHN MELLENCAMP", r.artist)
        assertEquals("DC STAR & CPR", r.arranger)
    }

    @Test
    fun titleOverTwoLinesFollowsTheFileName() {
        val r = SongTitleReader.read(card("THE WAY HE      ####", "MAKES ME FEEL   ####", "BARBRA STREISAND####", "STEREO SID BY:  ####", "DC STARR        ####"), "The_Way_He_makes_me_Feel")
        assertEquals("THE WAY HE MAKES ME FEEL", r.title)
        assertEquals("BARBRA STREISAND", r.artist)
        assertEquals("DC STARR", r.arranger)
    }

    @Test
    fun wordyFileNameWinsOverACardInBigLetters() {
        val r = SongTitleReader.read(card("     ###  LIZ STORY  ###", "#########", "     DC STARR     4/91"), "Wedding_Rain")
        assertEquals("Wedding Rain", r.title)
        assertEquals("LIZ STORY", r.artist)
    }

    @Test
    fun byInsideATitleIsNotACredit() {
        assertEquals("STAND BY ME", SongTitleReader.read(card("STAND BY ME"), "STANDBYME").title)
    }
}
