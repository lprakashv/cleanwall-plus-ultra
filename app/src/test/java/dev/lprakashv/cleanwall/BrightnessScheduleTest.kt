package dev.lprakashv.cleanwall

import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class BrightnessScheduleTest {
    @Test
    fun editedStartsDetermineBlockOrderAndWrapMidnight() {
        val morning = BrightnessBlock(LocalTime.of(8, 30), 75)
        val night = BrightnessBlock(LocalTime.of(23, 25), 15)
        val blocks = listOf(night, morning)

        assertEquals(night, BrightnessSchedule.active(blocks, LocalTime.MIDNIGHT))
        assertEquals(night, BrightnessSchedule.active(blocks, LocalTime.of(8, 29)))
        assertEquals(morning, BrightnessSchedule.active(blocks, LocalTime.of(8, 30)))
        assertEquals(night, BrightnessSchedule.active(blocks, LocalTime.of(23, 25)))
    }

    @Test
    fun alarmWrapsToTomorrowWhenNowEqualsTheLastStart() {
        val now = ZonedDateTime.parse("2026-12-27T22:00:00+05:30[Asia/Kolkata]")
        assertEquals(
            ZonedDateTime.parse("2026-12-28T06:00:00+05:30[Asia/Kolkata]"),
            BrightnessSchedule.nextChange(BrightnessSchedule.defaults, now)
        )
    }

    @Test
    fun alarmRecomputesTheNextStartInLocalTimeAfterAnOffsetChange() {
        val now = ZonedDateTime.parse("2026-03-07T23:00:00-05:00[America/New_York]")
        assertEquals(
            ZonedDateTime.parse("2026-03-08T06:00:00-04:00[America/New_York]"),
            BrightnessSchedule.nextChange(BrightnessSchedule.defaults, now)
        )
    }

    @Test
    fun systemBrightnessKeepsTheScreenAboveZero() {
        assertEquals(13, BrightnessSchedule.toSystemValue(0))
        assertEquals(51, BrightnessSchedule.toSystemValue(20))
        assertEquals(255, BrightnessSchedule.toSystemValue(100))
    }

    @Test
    fun dpadStepsToTheNextLevelInEitherDirectionAndStopsAtTheLimits() {
        assertEquals(40, BrightnessSchedule.stepPercent(42, -1))
        assertEquals(45, BrightnessSchedule.stepPercent(42, 1))
        assertEquals(35, BrightnessSchedule.stepPercent(40, -1))
        assertEquals(5, BrightnessSchedule.stepPercent(5, -1))
        assertEquals(100, BrightnessSchedule.stepPercent(100, 1))
    }
}
