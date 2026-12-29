package dev.lprakashv.cleanwall

import android.app.AppOpsManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val HISTORY_DAYS = 7L

internal class AndroidActivityTime(private val context: Context) {
    data class Week(val days: Map<LocalDate, Map<String, Long>>, val todayBlocks: Map<TimeBlock, Long>)

    private val history = context.getSharedPreferences("activity_history", Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    fun hasAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun week(apps: Set<String>): Week? {
        if (!hasAccess()) {
            history.edit().clear().apply()
            return null
        }
        return try {
            val now = Instant.now()
            val zone = ZoneId.systemDefault()
            val today = now.atZone(zone).toLocalDate()
            val firstDay = today.minusDays(HISTORY_DAYS - 1)
            val begin = firstDay.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val included = apps - context.packageName
            val tracker = ForegroundTime(firstDay, zone, included)
            val events = context.getSystemService(UsageStatsManager::class.java)
                .queryEvents(begin, now.toEpochMilli()) ?: return null
            val event = Event()
            var firstEventDay: LocalDate? = null
            while (events.hasNextEvent() && events.getNextEvent(event)) {
                val at = event.timeStamp
                if (firstEventDay == null) firstEventDay = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
                when (event.eventType) {
                    Event.ACTIVITY_RESUMED -> event.packageName?.let { tracker.resume(it, event.className, at) }
                    Event.ACTIVITY_PAUSED, Event.ACTIVITY_STOPPED -> event.packageName?.let { tracker.pause(it, event.className, at) }
                    Event.SCREEN_INTERACTIVE -> tracker.screen(true, at)
                    Event.SCREEN_NON_INTERACTIVE -> tracker.screen(false, at)
                    Event.KEYGUARD_SHOWN -> tracker.keyguard(true, at)
                    Event.KEYGUARD_HIDDEN -> tracker.keyguard(false, at)
                    Event.DEVICE_SHUTDOWN, Event.DEVICE_STARTUP -> tracker.reset(at)
                }
            }
            val previous = history.getString(zone.id, null)
            val saved = previous?.let { runCatching { JSONObject(it) }.getOrNull() }
            val days = activityDays(today, firstEventDay, tracker.finish(now.toEpochMilli())) { date ->
                val counts = saved?.optJSONObject(date.toString())
                counts?.keys()?.asSequence()?.filter { it in included }
                    ?.associateWith { counts.optLong(it) }.orEmpty()
            }
            val current = JSONObject()
            days.forEach { (date, counts) ->
                if (counts.isNotEmpty()) current.put(date.toString(), JSONObject(counts))
            }
            val snapshot = current.toString()
            if (snapshot != previous) history.edit().clear().putString(zone.id, snapshot).apply()
            Week(days, tracker.blocks(today))
        } catch (_: SecurityException) {
            null
        }
    }
}

// Android can discard old events. Fill earlier dates from the last local sample.
internal fun activityDays(
    today: LocalDate,
    firstEventDay: LocalDate?,
    measured: Map<LocalDate, Map<String, Long>>,
    saved: (LocalDate) -> Map<String, Long>
): Map<LocalDate, Map<String, Long>> =
    ((HISTORY_DAYS - 1) downTo 0L).associate { offset ->
        val date = today.minusDays(offset)
        date to if (firstEventDay == null || date < firstEventDay) saved(date) else measured[date].orEmpty()
    }
