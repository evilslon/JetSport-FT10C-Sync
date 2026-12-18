package org.ft10csync.app.alarm

import android.content.Context

/** Persists app-owned weekly and one-shot alarm configuration; it cannot read state from the bracelet. */
class Ft10cAlarmRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ft10c_alarms", Context.MODE_PRIVATE)

    @Synchronized
    fun loadAll(nowMillis: Long = System.currentTimeMillis()): List<Ft10cAlarm> = (1..3).map { slot ->
        val days = prefs.getStringSet("alarm_${slot}_days", emptySet())?.mapNotNull { it.toIntOrNull() }?.toSet().orEmpty()
        var alarm = Ft10cAlarm(
            slot = slot,
            enabled = prefs.getBoolean("alarm_${slot}_enabled", false),
            hour = prefs.getInt("alarm_${slot}_hour", 7),
            minute = prefs.getInt("alarm_${slot}_minute", 0),
            weekdays = days,
            oneShotDate = prefs.getString("alarm_${slot}_one_shot_date", null),
            oneShotWeekdayMask = prefs.getInt("alarm_${slot}_one_shot_mask", 0).takeIf { it in 1..0x7F }
        )
        // Migrate an existing enabled no-weekday alarm to an explicit one-shot date.
        if (alarm.enabled && alarm.isOneShot && alarm.oneShotDate == null) {
            val date = Ft10cAlarmDates.dateForNextOccurrence(alarm.hour, alarm.minute, nowMillis)
            alarm = alarm.copy(oneShotDate = date, oneShotWeekdayMask = Ft10cAlarmDates.weekdayMaskForDate(date))
            persist(alarm)
        }
        alarm
    }

    /** Saves edits while preserving the exact date/mask used to program an active one-shot. */
    @Synchronized
    fun saveAll(alarms: List<Ft10cAlarm>, nowMillis: Long = System.currentTimeMillis()): List<Ft10cAlarm> {
        require(alarms.map { it.slot }.toSet() == setOf(1, 2, 3))
        val previous = loadAll(nowMillis).associateBy { it.slot }
        return alarms.sortedBy { it.slot }.map { requested ->
            val old = previous[requested.slot]
            val normalized = when {
                requested.weekdays.isNotEmpty() -> requested.copy(oneShotDate = null, oneShotWeekdayMask = null)
                requested.enabled -> {
                    val canKeepSchedule = old?.enabled == true && old.isOneShot &&
                        old.hour == requested.hour && old.minute == requested.minute &&
                        old.oneShotDate != null && old.oneShotWeekdayMask != null
                    if (canKeepSchedule) requested.copy(
                        oneShotDate = old!!.oneShotDate,
                        oneShotWeekdayMask = old.oneShotWeekdayMask
                    ) else {
                        val date = Ft10cAlarmDates.dateForNextOccurrence(requested.hour, requested.minute, nowMillis)
                        requested.copy(oneShotDate = date, oneShotWeekdayMask = Ft10cAlarmDates.weekdayMaskForDate(date))
                    }
                }
                else -> {
                    val mask = requested.oneShotWeekdayMask ?: old?.oneShotWeekdayMask
                    val date = requested.oneShotDate ?: old?.oneShotDate
                    requested.copy(oneShotDate = date, oneShotWeekdayMask = mask)
                }
            }
            persist(normalized)
            normalized
        }
    }

    /** Disables elapsed one-shot alarms locally; caller then restores/sends the disabled slots. */
    @Synchronized
    fun expireDueOneShots(nowMillis: Long = System.currentTimeMillis()): List<Ft10cAlarm> {
        return loadAll(nowMillis).map { alarm ->
            if (Ft10cAlarmDates.isDue(alarm, nowMillis)) {
                alarm.copy(enabled = false).also {
                    persist(it)
                }
            } else alarm
        }
    }

    private fun persist(alarm: Ft10cAlarm) {
        prefs.edit()
            .putBoolean("alarm_${alarm.slot}_enabled", alarm.enabled)
            .putInt("alarm_${alarm.slot}_hour", alarm.hour)
            .putInt("alarm_${alarm.slot}_minute", alarm.minute)
            .putStringSet("alarm_${alarm.slot}_days", alarm.weekdays.map { it.toString() }.toSet())
            .putString("alarm_${alarm.slot}_one_shot_date", alarm.oneShotDate)
            .putInt("alarm_${alarm.slot}_one_shot_mask", alarm.oneShotWeekdayMask ?: 0)
            .apply()
    }
}
