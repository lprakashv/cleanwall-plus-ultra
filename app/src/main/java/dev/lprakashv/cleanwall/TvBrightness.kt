package dev.lprakashv.cleanwall

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import java.time.LocalTime
import java.time.ZonedDateTime

internal class TvBrightness(private val context: Context) {
    private val prefs = context.getSharedPreferences("tv_brightness", Context.MODE_PRIVATE)
    private val resolver = context.contentResolver
    private val alarm = context.getSystemService(AlarmManager::class.java)
    private val alarmIntent by lazy {
        PendingIntent.getBroadcast(
            context, 0, Intent(context, BrightnessAlarm::class.java), PendingIntent.FLAG_IMMUTABLE
        )
    }

    val canWrite get() = Settings.System.canWrite(context)
    val scheduled get() = prefs.getBoolean("scheduled", false)
    val percent: Int?
        get() = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
            .takeIf { it in 0..255 }?.let { (it * 100 + 127) / 255 }

    val blocks: List<BrightnessBlock>
        get() = BrightnessSchedule.defaults.mapIndexed { index, default ->
            val minutes = prefs.getInt("start_$index", default.start.toSecondOfDay() / 60)
            BrightnessBlock(
                LocalTime.ofSecondOfDay(minutes.toLong() * 60),
                prefs.getInt("level_$index", default.percent)
            )
        }

    fun setBlock(index: Int, block: BrightnessBlock) {
        prefs.edit()
            .putInt("start_$index", block.start.toSecondOfDay() / 60)
            .putInt("level_$index", block.percent)
            .apply()
        sync()
    }

    fun setScheduled(enabled: Boolean): Boolean {
        if (enabled && !applyCurrentBlock()) return false
        prefs.edit().putBoolean("scheduled", enabled).apply()
        scheduleNext()
        return true
    }

    fun setManual(percent: Int): Boolean {
        if (!writePercent(percent)) return false
        return setScheduled(false)
    }

    fun sync() {
        if (scheduled) applyCurrentBlock()
        scheduleNext()
    }

    private fun applyCurrentBlock(): Boolean =
        writePercent(BrightnessSchedule.active(blocks, LocalTime.now()).percent)

    private fun writePercent(percent: Int): Boolean {
        if (!canWrite) return false
        return try {
            val automatic = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            if (automatic && !Settings.System.putInt(
                    resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )) return false
            Settings.System.putInt(
                resolver, Settings.System.SCREEN_BRIGHTNESS, BrightnessSchedule.toSystemValue(percent)
            )
        } catch (_: SecurityException) {
            false
        }
    }

    private fun scheduleNext() {
        if (!scheduled || !canWrite) {
            alarm.cancel(alarmIntent)
            return
        }
        val next = BrightnessSchedule.nextChange(blocks, ZonedDateTime.now()).toInstant().toEpochMilli()
        // Use a non-waking alarm so a brightness change cannot wake the TV.
        if (Build.VERSION.SDK_INT < 31) {
            alarm.setExact(AlarmManager.RTC, next, alarmIntent)
        } else {
            alarm.set(AlarmManager.RTC, next, alarmIntent)
        }
    }
}

internal class BrightnessAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = TvBrightness(context).sync()
}
