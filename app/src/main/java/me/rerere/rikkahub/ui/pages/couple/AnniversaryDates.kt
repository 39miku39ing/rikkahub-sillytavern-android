package me.rerere.rikkahub.ui.pages.couple

import me.rerere.rikkahub.ui.pages.dateFromPickerMillis
import me.rerere.rikkahub.ui.pages.localDateAt
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

internal fun anniversaryDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    // Picker selections are UTC midnights. Legacy defaults and tools can also store actual instants.
    if (millis % TimeUnit.DAYS.toMillis(1) == 0L) dateFromPickerMillis(millis) else localDateAt(millis, zone)

internal fun daysUntilAnniversary(date: LocalDate, yearly: Boolean, today: LocalDate): Long {
    // Preserve Calendar's March 1 rollover for February 29 in non-leap years.
    fun inYear(year: Int) = LocalDate.of(year, date.month, 1).plusDays(date.dayOfMonth - 1L)

    val target = if (yearly) {
        val candidate = inYear(today.year)
        if (candidate < today) inYear(today.year + 1) else candidate
    } else {
        date
    }
    return ChronoUnit.DAYS.between(today, target)
}
