package org.sidamp.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.sidamp.player.format.SidDate

class SidDateTest {
    @Test fun monthNamesAndYears() {
        assertEquals("1988-01", SidDate.fromCard(listOf("CHERRY BOMB", "BY JOHN MELLENCAMP", "JANUARY 1988")))
        assertEquals("1988-02", SidDate.fromCard(listOf("FEBUARY 1988")))
        assertEquals("1987-09", SidDate.fromCard(listOf("SEPT. '87")))
        assertEquals("1987-10", SidDate.fromCard(listOf("HALLOWEEN 1987")))
        assertEquals("1986-12", SidDate.fromCard(listOf("MERRY CHRISTMAS 1986")))
        assertEquals("1987", SidDate.fromCard(listOf("(C) 1987")))
    }

    @Test fun numbersKeepMonthAndYear() {
        assertEquals("1987-03", SidDate.fromCard(listOf("3/15/87")))
        assertEquals("1989-11", SidDate.fromCard(listOf("11-1989")))
    }

    @Test fun phoneNumbersAndPlainTextAreNotDates() {
        assertNull(SidDate.fromCard(listOf("CALL THE SPRINGBOARD", "(615)-263-0858")))
        assertNull(SidDate.fromCard(listOf("6 VOICE BY DC STAR & CPR")))
    }

    @Test fun typedDatesAreFixed() {
        assertEquals("1989-01", SidDate.normalize("01/1989"))
        assertEquals("1989-01", SidDate.normalize("1/89"))
        assertEquals("1989-01", SidDate.normalize("1989/01"))
        assertEquals("1989-01", SidDate.normalize("1989-1"))
        assertEquals("1989-01", SidDate.normalize("JAN 1989"))
        assertEquals("1989-01", SidDate.normalize("1989-01"))
        assertEquals("1989", SidDate.normalize("1989"))
        assertEquals("1987-03", SidDate.normalize("3/15/87"))
        assertNull(SidDate.normalize("SOMETIME"))
    }

    @Test fun twoDigitYearsBefore85AreThe2000s() {
        assertEquals("2011-10", SidDate.fromCard(listOf("10/10/11")))
        assertEquals("1987-03", SidDate.fromCard(listOf("MARCH '87")))
        assertEquals("2004-06", SidDate.normalize("6/04"))
        assertEquals("1985-01", SidDate.normalize("1/85"))
        assertEquals("1982-07", SidDate.normalize("7/82"))
        assertEquals("1980-01", SidDate.normalize("1/80"))
        assertEquals("2079-01", SidDate.normalize("1/79"))
    }

    @Test fun display() {
        assertEquals("Mar 1987", SidDate.display("1987-03"))
        assertEquals("1987", SidDate.display("1987"))
    }
}
