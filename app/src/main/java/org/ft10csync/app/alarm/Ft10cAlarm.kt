package org.ft10csync.app.alarm

/** FT-10C alarm. Empty weekdays means a one-shot alarm with a persisted local date. */
data class Ft10cAlarm(
    val slot: Int,
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    val weekdays: Set<Int> = emptySet(),
    /** Local calendar date in yyyy-MM-dd form; used only when [weekdays] is empty. */
    val oneShotDate: String? = null,
    /** Weekday bit sent when programming this one-shot slot; retained for cancellation. */
    val oneShotWeekdayMask: Int? = null
) {
    init {
        require(slot in 1..3)
        require(hour in 0..23)
        require(minute in 0..59)
        require(weekdays.all { it in 0..6 }) // Sunday=0, Monday=1 ... Saturday=6
        require(oneShotWeekdayMask == null || oneShotWeekdayMask in 1..0x7F)
    }

    val weekdayMask: Int get() = weekdays.fold(0) { mask, day -> mask or (1 shl day) }
    val isOneShot: Boolean get() = weekdays.isEmpty()
    val daysLabelKey: String get() = when {
        weekdays.size == 7 -> "every_day"
        weekdays.isEmpty() -> "one_shot"
        else -> "selected_days"
    }
}

object Ft10cAlarmPacketEncoder {
    /**
     * A one-shot alarm is programmed as a weekday alarm on its persisted target date.
     * The same mask is retained while disabled, because a zero mask selects the bracelet's
     * immediate-event path and does not clear a stored alarm slot.
     */
    fun effectiveWeekdayMask(alarm: Ft10cAlarm, currentWeekday: Int): Int {
        require(currentWeekday in 0..6)
        if (alarm.weekdays.isNotEmpty()) return alarm.weekdayMask
        return alarm.oneShotWeekdayMask
            ?: alarm.oneShotDate?.let(Ft10cAlarmDates::weekdayMaskForDate)
            ?: if (alarm.enabled) 1 shl currentWeekday else 0
    }

    fun encode(alarm: Ft10cAlarm, currentWeekday: Int): ByteArray = byteArrayOf(
        0xAB.toByte(), effectiveWeekdayMask(alarm, currentWeekday).toByte(), alarm.hour.toByte(), alarm.minute.toByte(),
        if (alarm.enabled) 0x02 else 0x00,
        if (alarm.enabled) 0x0A else 0x00,
        if (alarm.enabled) 0x02 else 0x00,
        0x00,
        alarm.slot.toByte()
    )

    fun encodeAll(alarms: List<Ft10cAlarm>, currentWeekday: Int): List<ByteArray> {
        require(alarms.map { it.slot }.toSet() == setOf(1, 2, 3))
        return alarms.sortedBy { it.slot }.map { encode(it, currentWeekday) }
    }
}
