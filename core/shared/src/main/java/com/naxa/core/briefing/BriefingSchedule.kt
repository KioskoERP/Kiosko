package com.naxa.core.briefing

import java.time.LocalTime
import java.time.ZonedDateTime

object BriefingSchedule {
    const val DEFAULT_MORNING = "07:00"
    const val DEFAULT_EVENING = "18:00"

    fun parseTime(value: String): LocalTime {
        require(value.matches(Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$"))) { "Time must use HH:mm" }
        return LocalTime.parse(value)
    }

    /** Next local occurrence; WorkManager can delay execution under Doze/battery restrictions. */
    fun nextRun(now: ZonedDateTime, localTime: String): ZonedDateTime {
        val time = parseTime(localTime)
        val candidate = now.withHour(time.hour).withMinute(time.minute).withSecond(0).withNano(0)
        return if (candidate.isAfter(now)) candidate else candidate.plusDays(1)
    }

    fun delayMillis(now: ZonedDateTime, localTime: String): Long =
        java.time.Duration.between(now, nextRun(now, localTime)).toMillis().coerceAtLeast(0)
}
