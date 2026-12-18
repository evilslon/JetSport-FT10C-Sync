package org.ft10csync.app.alarm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Regression coverage for the date/mask lifecycle used by persisted one-shot alarms. */
class Ft10cAlarmLifecycleTest {
    private fun localTime(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun enablingBeforeSelectedTimeTargetsTodayAndPersistsThatDateAcrossMidnight() {
        val enabledAt = localTime(2026, Calendar.DECEMBER, 16, 19, 11)
        val targetDate = Ft10cAlarmDates.dateForNextOccurrence(19, 12, enabledAt)
        val alarm = Ft10cAlarm(
            slot = 1,
            enabled = true,
            hour = 19,
            minute = 12,
            oneShotDate = targetDate,
            oneShotWeekdayMask = Ft10cAlarmDates.weekdayMaskForDate(targetDate)
        )

        assertEquals("2026-12-16", targetDate)
        assertEquals(Ft10cAlarmDates.OneShotStatus.OVERDUE,
            Ft10cAlarmDates.relativeStatus(alarm, localTime(2026, Calendar.DECEMBER, 17, 0, 1)))
        assertEquals(targetDate, alarm.oneShotDate)
    }

    @Test
    fun enablingAtOrAfterSelectedTimeTargetsTomorrow() {
        val enabledAt = localTime(2026, Calendar.DECEMBER, 16, 19, 12)
        assertEquals("2026-12-17", Ft10cAlarmDates.dateForNextOccurrence(19, 12, enabledAt))
    }

    @Test
    fun dueOneShotIsDetectedAtScheduledInstantButWeeklyAlarmNeverExpires() {
        val oneShot = Ft10cAlarm(1, true, 7, 30, emptySet(), "2026-12-17", 0x08)
        val weekly = Ft10cAlarm(2, true, 7, 30, setOf(3))
        val scheduledAt = localTime(2026, Calendar.DECEMBER, 17, 7, 30)

        assertFalse(Ft10cAlarmDates.isDue(oneShot, scheduledAt - 1))
        assertTrue(Ft10cAlarmDates.isDue(oneShot, scheduledAt))
        assertFalse(Ft10cAlarmDates.isDue(weekly, scheduledAt + 86_400_000L))
    }

    @Test
    fun disablingExpiredOneShotRetainsItsDateAndNonZeroMaskForSlotCancellation() {
        val original = Ft10cAlarm(2, true, 19, 12, emptySet(), "2026-12-16", 0x08)
        val disabled = original.copy(enabled = false)

        assertEquals(original.oneShotDate, disabled.oneShotDate)
        assertEquals(original.oneShotWeekdayMask, disabled.oneShotWeekdayMask)
        assertArrayEquals(
            byteArrayOf(0xAB.toByte(), 0x08, 19, 12, 0, 0, 0, 0, 2),
            Ft10cAlarmPacketEncoder.encode(disabled, 4)
        )
    }

    @Test
    fun reenabledOneShotAfterBeingDisabledGetsANewNextOccurrenceDate() {
        val old = Ft10cAlarm(3, false, 8, 0, emptySet(), "2026-12-16", 0x08)
        val enabledAt = localTime(2026, Calendar.DECEMBER, 17, 9, 0)
        val newDate = Ft10cAlarmDates.dateForNextOccurrence(8, 0, enabledAt)
        val reenabled = old.copy(enabled = true, oneShotDate = newDate,
            oneShotWeekdayMask = Ft10cAlarmDates.weekdayMaskForDate(newDate))

        assertEquals("2026-12-18", reenabled.oneShotDate)
        assertEquals(0x20, reenabled.oneShotWeekdayMask)
    }
}
