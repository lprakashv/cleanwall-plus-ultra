package dev.lprakashv.cleanwall

import java.time.LocalTime
import java.time.ZonedDateTime

internal data class BrightnessBlock(val start: LocalTime, val percent: Int)

internal object BrightnessSchedule {
    const val MIN_PERCENT = 5
    const val MAX_PERCENT = 100
    const val THEATRE = 20
    const val BRIGHT_ROOM = 85

    val defaults = listOf(
        BrightnessBlock(LocalTime.of(6, 0), 55),
        BrightnessBlock(LocalTime.of(12, 0), 80),
        BrightnessBlock(LocalTime.of(18, 0), 35),
        BrightnessBlock(LocalTime.of(22, 0), 20)
    )

    fun active(blocks: List<BrightnessBlock>, time: LocalTime): BrightnessBlock =
        blocks.filter { it.start <= time }.maxByOrNull { it.start } ?: blocks.maxBy { it.start }

    fun nextChange(blocks: List<BrightnessBlock>, now: ZonedDateTime): ZonedDateTime {
        val today = now.toLocalDate()
        return listOf(today, today.plusDays(1)).asSequence()
            .flatMap { date -> blocks.asSequence().map { date.atTime(it.start).atZone(now.zone) } }
            .filter { it.isAfter(now) }
            .minBy { it.toInstant() }
    }

    fun toSystemValue(percent: Int): Int = (percent.coerceIn(MIN_PERCENT, MAX_PERCENT) * 255 + 50) / 100

    fun stepPercent(percent: Int, direction: Int): Int {
        val step = 5
        val next = if (direction < 0) ((percent - 1) / step) * step else (percent / step + 1) * step
        return next.coerceIn(MIN_PERCENT, MAX_PERCENT)
    }
}
