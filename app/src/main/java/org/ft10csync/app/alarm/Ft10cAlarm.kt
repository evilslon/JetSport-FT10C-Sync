package org.ft10csync.app.alarm

/** Weekly FT-10C alarm. Weekday bits: Sunday=0x01 through Saturday=0x40. */
data class Ft10cAlarm(
    val slot: Int,
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    val weekdays: Set<Int> = emptySet()
) {
    init {
        require(slot in 1..3)
        require(hour in 0..23)
        require(minute in 0..59)
        require(weekdays.all { it in 0..6 }) // Sunday=0, Monday=1 ... Saturday=6
    }

    val weekdayMask: Int get() = weekdays.fold(0) { mask, day -> mask or (1 shl day) }
    val daysLabelKey: String get() = when {
        weekdays.size == 7 -> "every_day"
        weekdays.isEmpty() -> "no_days"
        else -> "selected_days"
    }
}

object Ft10cAlarmPacketEncoder {
    /**
     * Firmware-compatible behavior: an enabled alarm with no selected weekdays is sent
     * for the current weekday (Sunday=0 ... Saturday=6), matching the original app.
     * Disabled alarms retain their stored weekday mask.
     */
    fun effectiveWeekdayMask(alarm: Ft10cAlarm, currentWeekday: Int): Int {
        require(currentWeekday in 0..6)
        return if (alarm.enabled && alarm.weekdays.isEmpty()) 1 shl currentWeekday else alarm.weekdayMask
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
