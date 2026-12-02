package org.ft10csync.app.protocol

import org.junit.Assert.*
import org.junit.Test

class Ft10cVitalHistoryParserTest {
    @Test fun parsesCapturedHrPacketAndEndMarker() {
        val packet = hex("E6 07 EA 0B 10 0E 33 51")
        val event = Ft10cVitalHistoryParser.parseHr(packet)
        assertTrue(event is Ft10cVitalHistoryEvent.HrRecord)
        val r = (event as Ft10cVitalHistoryEvent.HrRecord).value
        assertEquals(2026, r.year); assertEquals(11, r.month); assertEquals(16, r.day)
        assertEquals(14, r.hour); assertEquals(51, r.minute); assertEquals(81, r.bpm)
        assertEquals("E6 07 EA 0B 10 0E 33 51", r.rawHex)
        assertEquals(Ft10cVitalHistoryEvent.End(Ft10cVitalHistoryEvent.End.Type.HR, 0x6C),
            Ft10cVitalHistoryParser.parseHr(hex("E6 FD 6C")))
    }

    @Test fun parsesCapturedBpPacketAndEndMarker() {
        val packet = hex("C8 07 EA 0B 1C 0F 24 78 47")
        val event = Ft10cVitalHistoryParser.parseBp(packet)
        assertTrue(event is Ft10cVitalHistoryEvent.BpRecord)
        val r = (event as Ft10cVitalHistoryEvent.BpRecord).value
        assertEquals(2026, r.year); assertEquals(11, r.month); assertEquals(28, r.day)
        assertEquals(15, r.hour); assertEquals(36, r.minute)
        assertEquals(120, r.systolic); assertEquals(71, r.diastolic)
        assertEquals(Ft10cVitalHistoryEvent.End(Ft10cVitalHistoryEvent.End.Type.BP, 3),
            Ft10cVitalHistoryParser.parseBp(hex("C8 FD 03")))
    }

    @Test fun rejectsWrongHeadersLengthsAndInvalidDates() {
        assertTrue(Ft10cVitalHistoryParser.parseHr(hex("E6 00")) is Ft10cVitalHistoryEvent.Invalid)
        assertTrue(Ft10cVitalHistoryParser.parseHr(hex("C8 07 EA 0B 10 0E 33 51")) is Ft10cVitalHistoryEvent.Invalid)
        assertTrue(Ft10cVitalHistoryParser.parseBp(hex("C8 07 EA 02 1E 0F 24 78 47")) is Ft10cVitalHistoryEvent.Invalid)
        assertTrue(Ft10cVitalHistoryParser.parseBp(hex("C8 07 EA 0B 1C 18 24 78 47")) is Ft10cVitalHistoryEvent.Invalid)
    }

    @Test fun validatesLeapDay() {
        assertTrue(Ft10cVitalHistoryParser.parseHr(hex("E6 07 E8 02 1D 00 00 50")) is Ft10cVitalHistoryEvent.HrRecord)
        assertTrue(Ft10cVitalHistoryParser.parseHr(hex("E6 07 E9 02 1D 00 00 50")) is Ft10cVitalHistoryEvent.Invalid)
    }

    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()
}
