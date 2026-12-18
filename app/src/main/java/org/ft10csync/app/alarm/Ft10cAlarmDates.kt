package org.ft10csync.app.alarm

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Local-calendar helpers for one-shot alarm scheduling. */
object Ft10cAlarmDates {
    private const val DATE_PATTERN = "yyyy-MM-dd"

    fun dateForNextOccurrence(hour: Int, minute: Int, nowMillis: Long = System.currentTimeMillis()): String {
        require(hour in 0..23 && minute in 0..59)
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val target = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        return formatDate(target.timeInMillis)
    }

    fun formatDate(millis: Long): String = SimpleDateFormat(DATE_PATTERN, Locale.ROOT).format(Date(millis))

    fun parseDate(value: String): Calendar? = runCatching {
        val format = SimpleDateFormat(DATE_PATTERN, Locale.ROOT).apply { isLenient = false }
        val parsed = format.parse(value) ?: return null
        Calendar.getInstance().apply { time = parsed }
    }.getOrNull()

    fun weekdayMaskForDate(value: String): Int? {
        val calendar = parseDate(value) ?: return null
        val sundayZero = calendar.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
        return 1 shl sundayZero
    }

    fun scheduledAtMillis(alarm: Ft10cAlarm): Long? {
        if (!alarm.isOneShot) return null
        val date = alarm.oneShotDate ?: return null
        val calendar = parseDate(date) ?: return null
        calendar.set(Calendar.HOUR_OF_DAY, alarm.hour)
        calendar.set(Calendar.MINUTE, alarm.minute)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    fun isDue(alarm: Ft10cAlarm, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!alarm.enabled || !alarm.isOneShot) return false
        return scheduledAtMillis(alarm)?.let { nowMillis >= it } ?: false
    }

    /** User-facing relative label; the persisted target date is never recalculated here. */
    fun relativeStatus(alarm: Ft10cAlarm, nowMillis: Long = System.currentTimeMillis()): OneShotStatus {
        if (!alarm.enabled || !alarm.isOneShot) return OneShotStatus.INACTIVE
        val target = alarm.oneShotDate ?: return OneShotStatus.DATE_PENDING
        if (parseDate(target) == null) return OneShotStatus.DATE_PENDING
        val today = formatDate(nowMillis)
        return when {
            target < today -> OneShotStatus.OVERDUE
            target == today -> {
                val scheduledAt = scheduledAtMillis(alarm)
                    ?: return OneShotStatus.DATE_PENDING
                if (nowMillis >= scheduledAt) OneShotStatus.OVERDUE
                else OneShotStatus.TODAY
            }
            else -> OneShotStatus.TOMORROW
        }
    }

    enum class OneShotStatus { INACTIVE, DATE_PENDING, TODAY, TOMORROW, OVERDUE }
}
