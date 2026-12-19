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

    @Test fun twoDigitYearsAre20xxOnlyIfThatYearHasCome() {
        val yy = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) % 100
        assertEquals("2011-10", SidDate.fromCard(listOf("10/10/11")))
        assertEquals("1958", SidDate.fromCard(listOf("(C) '58")))
        assertEquals("1987-03", SidDate.fromCard(listOf("MARCH '87")))
        assertEquals("%04d-01".format(2000 + yy), SidDate.normalize("1/%02d".format(yy)))
        assertEquals("%04d-01".format(1900 + yy + 1), SidDate.normalize("1/%02d".format(yy + 1)))
        assertEquals("1985-01", SidDate.normalize("1/85"))
    }

    @Test fun datesBefore1982AreSuspect() {
        assertEquals(true, SidDate.isSuspect("1958"))
        assertEquals(false, SidDate.isSuspect("1987-03"))
        assertEquals(true, SidDate.isSuspect("1981-06"))
        assertEquals(false, SidDate.isSuspect("1982"))
    }

    @Test fun aC64EraDateWinsOverAnEarlierOne() {
        assertEquals("1987-03", SidDate.fromCard(listOf("(C) 1958 ATLANTIC", "SID BY DC STAR 3/87")))
        assertEquals("1958", SidDate.fromCard(listOf("(C) 1958 ATLANTIC")))
    }

    @Test fun display() {
        assertEquals("Mar 1987", SidDate.display("1987-03"))
        assertEquals("1987", SidDate.display("1987"))
    }
}
