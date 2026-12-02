package org.ft10csync.app.alarm

import android.content.Context

/** Persists the app-owned weekly alarm configuration; it does not read alarm state from the bracelet. */
class Ft10cAlarmRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ft10c_alarms", Context.MODE_PRIVATE)

    fun loadAll(): List<Ft10cAlarm> = (1..3).map { slot ->
        val days = prefs.getStringSet("alarm_${slot}_days", emptySet())?.mapNotNull { it.toIntOrNull() }?.toSet().orEmpty()
        Ft10cAlarm(
            slot = slot,
            enabled = prefs.getBoolean("alarm_${slot}_enabled", false),
            hour = prefs.getInt("alarm_${slot}_hour", 7),
            minute = prefs.getInt("alarm_${slot}_minute", 0),
            weekdays = days
        )
    }

    fun save(alarm: Ft10cAlarm) {
        prefs.edit()
            .putBoolean("alarm_${alarm.slot}_enabled", alarm.enabled)
            .putInt("alarm_${alarm.slot}_hour", alarm.hour)
            .putInt("alarm_${alarm.slot}_minute", alarm.minute)
            .putStringSet("alarm_${alarm.slot}_days", alarm.weekdays.map { it.toString() }.toSet())
            .apply()
    }

    fun saveAll(alarms: List<Ft10cAlarm>) {
        require(alarms.map { it.slot }.toSet() == setOf(1, 2, 3))
        alarms.forEach(::save)
    }
}
