package org.ft10csync.app.alarm

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class Ft10cAlarmPacketEncoderTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    @Test fun mondayAlarmSlot1() {
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0x02, 0x07, 0x0D, 0x02, 0x0A, 0x02, 0x00, 0x01),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(1, true, 7, 13, setOf(1)), 0))
    }

    @Test fun wedFridaySlot2() {
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0x28, 0x08, 0x1A, 0x02, 0x0A, 0x02, 0x00, 0x02),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(2, true, 8, 26, setOf(3, 5)), 0))
    }

    @Test fun disabledSlot3ZerosControlBytes() {
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0x41, 0x09, 0x29, 0, 0, 0, 0, 3),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(3, false, 9, 41, setOf(0, 6)), 0))
    }

    @Test fun enabledAlarmWithoutDaysFallsBackToCurrentWeekday() {
        val alarm = Ft10cAlarm(2, true, 8, 26, emptySet())
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0x10, 0x08, 0x1A, 0x02, 0x0A, 0x02, 0, 2),
            Ft10cAlarmPacketEncoder.encode(alarm, 4)) // Thursday, bit 4
    }

    @Test fun disabledAlarmWithoutDaysKeepsZeroMask() {
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0x00, 0x07, 0x00, 0, 0, 0, 0, 1),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(1, false, 7, 0, emptySet()), 5))
    }

    @Test fun allDaysMaskIsSevenF() {
        assertArrayEquals(byteArrayOf(0xAB.toByte(), 0x7F, 0x06, 0x30, 0x02, 0x0A, 0x02, 0, 1),
            Ft10cAlarmPacketEncoder.encode(Ft10cAlarm(1, true, 6, 48, (0..6).toSet()), 0))
    }
}
