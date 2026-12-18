package org.ft10csync.app.alarm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class Ft10cAlarmPacketEncoderTest {
    private fun packet(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test fun mondayAlarmSlot1() {
        assertArrayEquals(packet(0xAB, 0x02, 7, 13, 2, 10, 2, 0, 1),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(1, true, 7, 13, setOf(1)), 0))
    }

    @Test fun wedFridaySlot2() {
        assertArrayEquals(packet(0xAB, 0x28, 8, 26, 2, 10, 2, 0, 2),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(2, true, 8, 26, setOf(3, 5)), 0))
    }

    @Test fun disabledWeeklyAlarmRetainsWeekdayMask() {
        assertArrayEquals(packet(0xAB, 0x41, 9, 41, 0, 0, 0, 0, 3),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(3, false, 9, 41, setOf(0, 6)), 0))
    }

    @Test fun oneShotCancellationRetainsPersistedWednesdayMask() {
        val alarm = Ft10cAlarm(2, false, 19, 12, emptySet(), "2026-12-16", 0x08)
        assertArrayEquals(packet(0xAB, 0x08, 19, 12, 0, 0, 0, 0, 2),
            Ft10cAlarmPacketEncoder.encode(alarm, 4))
    }

    @Test fun oneShotEnabledUsesPersistedDateMaskNotCurrentWeekday() {
        val alarm = Ft10cAlarm(2, true, 19, 12, emptySet(), "2026-12-16", 0x08)
        assertArrayEquals(packet(0xAB, 0x08, 19, 12, 2, 10, 2, 0, 2),
            Ft10cAlarmPacketEncoder.encode(alarm, 4))
    }

    @Test fun oneShotDateDeterminesWeekdayMask() {
        assertEquals(0x08, Ft10cAlarmDates.weekdayMaskForDate("2026-12-16"))
    }

    @Test fun oneShotRelativeLabelChangesAfterMidnightWithoutChangingTargetDate() {
        val alarm = Ft10cAlarm(1, true, 0, 15, emptySet(), "2026-12-17", 0x08)
        val beforeMidnight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 23, 59, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val afterMidnight = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 17, 0, 1, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(Ft10cAlarmDates.OneShotStatus.TOMORROW, Ft10cAlarmDates.relativeStatus(alarm, beforeMidnight))
        assertEquals(Ft10cAlarmDates.OneShotStatus.TODAY, Ft10cAlarmDates.relativeStatus(alarm, afterMidnight))
        assertEquals("2026-12-17", alarm.oneShotDate)
    }

    @Test fun oneShotBecomesOverdueAfterItsScheduledTime() {
        val alarm = Ft10cAlarm(1, true, 7, 30, emptySet(), "2026-12-17", 0x08)
        val afterScheduledTime = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 17, 7, 31, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(Ft10cAlarmDates.OneShotStatus.OVERDUE, Ft10cAlarmDates.relativeStatus(alarm, afterScheduledTime))
        assertEquals(true, Ft10cAlarmDates.isDue(alarm, afterScheduledTime))
    }

    @Test fun targetTimeAlreadyReachedSchedulesTomorrow() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 19, 12, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val target = Ft10cAlarmDates.dateForNextOccurrence(19, 12, now)
        val expected = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, 1) }
        assertEquals(Ft10cAlarmDates.formatDate(expected.timeInMillis), target)
    }

    @Test fun targetTimeStillAheadSchedulesToday() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 19, 11, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val target = Ft10cAlarmDates.dateForNextOccurrence(19, 12, now)
        assertEquals(Ft10cAlarmDates.formatDate(now), target)
    }
}
