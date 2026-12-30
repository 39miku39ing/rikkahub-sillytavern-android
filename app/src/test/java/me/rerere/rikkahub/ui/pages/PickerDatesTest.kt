package me.rerere.rikkahub.ui.pages

import me.rerere.rikkahub.ui.pages.couple.anniversaryDate
import me.rerere.rikkahub.ui.pages.couple.daysUntilAnniversary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PickerDatesTest {
    private val pacific = ZoneId.of("America/Los_Angeles")
    private val shanghai = ZoneId.of("Asia/Shanghai")

    @Test
    fun pickerAndCalendarRoundTripLocalMidnightOnBothSidesOfUtc() {
        val picked = Instant.parse("2026-01-01T00:00:00Z").toEpochMilli()
        val date = dateFromPickerMillis(picked)
        assertEquals(LocalDate.of(2026, 1, 1), date)
        assertEquals(Instant.parse("2026-01-01T08:00:00Z").toEpochMilli(), date.localStartMillis(pacific))
        assertEquals(Instant.parse("2025-12-31T16:00:00Z").toEpochMilli(), date.localStartMillis(shanghai))
        for (zone in listOf(pacific, shanghai)) {
            assertEquals(picked, localDateAt(date.localStartMillis(zone), zone).toDatePickerMillis())
        }
    }

    @Test
    fun pickerAnniversariesKeepTheirDateWhileOrdinaryInstantsUseLocalTime() {
        val picked = Instant.parse("2026-01-01T00:00:00Z").toEpochMilli()
        assertEquals(LocalDate.of(2026, 1, 1), anniversaryDate(picked, pacific))
        assertEquals(LocalDate.of(2025, 12, 31), anniversaryDate(picked + 1, pacific))
        assertEquals(LocalDate.of(2026, 1, 1), anniversaryDate(picked - 1, shanghai))
    }

    @Test
    fun countdownCountsCalendarDaysAcrossSpringForwardInBothDirections() {
        val today = localDateAt(Instant.parse("2026-03-09T06:30:00Z").toEpochMilli(), pacific)
        val event = anniversaryDate(Instant.parse("2026-03-09T00:00:00Z").toEpochMilli(), pacific)
        assertEquals(1L, daysUntilAnniversary(event, false, today))
        assertEquals(-1L, daysUntilAnniversary(today, false, event))
        assertEquals(0L, daysUntilAnniversary(event, false, event))
    }

    @Test
    fun yearlyAnniversariesUseLocalTodayAndRollOverAtYearEnd() {
        val date = anniversaryDate(Instant.parse("2020-01-01T00:00:00Z").toEpochMilli(), pacific)
        assertEquals(1L, daysUntilAnniversary(date, true, LocalDate.of(2026, 12, 31)))
        assertEquals(0L, daysUntilAnniversary(date, true, LocalDate.of(2027, 1, 1)))
        val leap = LocalDate.of(2024, 2, 29)
        assertEquals(0L, daysUntilAnniversary(leap, true, LocalDate.of(2026, 3, 1)))
        assertEquals(1L, daysUntilAnniversary(leap, true, LocalDate.of(2028, 2, 28)))
    }
}
