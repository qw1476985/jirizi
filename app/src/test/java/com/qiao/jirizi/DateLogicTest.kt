package com.qiao.jirizi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DateLogicTest {
    private fun ev(date: LocalDate, repeat: Repeat = Repeat.NONE, lunar: Boolean = false) =
        Event(1L, "t", date, repeat, lunar = lunar)

    @Test fun monthly31ClampsThenRecovers() {
        val e = ev(LocalDate.of(2026, 1, 31), Repeat.MONTHLY)
        assertEquals(LocalDate.of(2026, 2, 28), e.target(LocalDate.of(2026, 2, 1)))
        assertEquals(LocalDate.of(2026, 3, 31), e.target(LocalDate.of(2026, 3, 1)))
    }

    @Test fun yearlyFeb29ClampsInCommonYear() {
        val e = ev(LocalDate.of(2024, 2, 29), Repeat.YEARLY)
        assertEquals(LocalDate.of(2025, 2, 28), e.target(LocalDate.of(2025, 1, 1)))
        assertEquals(LocalDate.of(2028, 2, 29), e.target(LocalDate.of(2027, 3, 1)))
    }

    @Test fun weeklyRollsForward() {
        val e = ev(LocalDate.of(2026, 12, 7), Repeat.WEEKLY) // Monday
        assertEquals(LocalDate.of(2026, 12, 28), e.target(LocalDate.of(2026, 12, 26)))
    }

    @Test fun lunarNewYearKnownDates() {
        assertEquals(LocalDate.of(2026, 2, 17), Lunar.toSolar(Lunar.Date(2026, 1, 1)))
        assertEquals(LocalDate.of(2027, 2, 6), Lunar.toSolar(Lunar.Date(2027, 1, 1)))
        assertEquals(Lunar.Date(2026, 1, 1), Lunar.fromSolar(LocalDate.of(2026, 2, 17)))
    }

    @Test fun lunarRoundTripAcrossYears() {
        var d = LocalDate.of(2024, 1, 1)
        repeat(1500) {
            val l = Lunar.fromSolar(d)!!
            assertEquals(d, Lunar.toSolar(l))
            d = d.plusDays(1)
        }
    }

    @Test fun lunarInvalidDatesRejected() {
        assertNull(Lunar.toSolar(Lunar.Date(2026, 1, 31)))
        assertNull(Lunar.toSolar(Lunar.Date(1800, 1, 1)))
        // 2026 has no leap month
        assertEquals(0, Lunar.leapMonth(2026))
        assertNull(Lunar.toSolar(Lunar.Date(2026, 6, 1, leap = true)))
    }

    @Test fun lunarYearlyRepeatRolls() {
        // Spring Festival 2026-02-17, yearly lunar -> next is 2027-02-06
        val e = ev(LocalDate.of(2026, 2, 17), Repeat.YEARLY, lunar = true)
        assertEquals(LocalDate.of(2027, 2, 6), e.target(LocalDate.of(2026, 12, 26)))
    }

    @Test fun milestoneDayCounting() {
        val e = ev(LocalDate.of(2026, 1, 1))
        val m = e.nextMilestone(LocalDate.of(2026, 1, 2))!!
        assertEquals("第 100 天", m.label)
        assertEquals(LocalDate.of(2026, 4, 10), m.date) // day 1 = Jan 1
    }

    @Test fun segmentsSkipZeros() {
        val e = ev(LocalDate.of(2027, 1, 1))
        val today = LocalDate.of(2026, 12, 26)
        assertEquals(listOf("6" to "天"), e.segments(0, today))
        assertTrue(e.segments(3, today).isNotEmpty())
    }

    @Test fun jsonRoundTripKeepsRemindMinute() {
        val e = Event(42L, "考研", LocalDate.of(2027, 12, 25), Repeat.NONE, remind = 7, remindMinute = 1200)
        val back = Store.fromJson(Store.toJson(e))
        assertEquals(e, back)
    }

    @Test fun oldJsonWithoutRemindMinuteDefaults9am() {
        val o = Store.toJson(Event(1L, "t", LocalDate.of(2027, 1, 1)))
        o.remove("remindMinute")
        assertEquals(540, Store.fromJson(o).remindMinute)
    }
}
