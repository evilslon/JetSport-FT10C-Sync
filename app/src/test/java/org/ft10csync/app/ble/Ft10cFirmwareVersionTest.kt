package org.ft10csync.app.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Ft10cFirmwareVersionTest {
    @Test
    fun decodesA1AsciiVersion() {
        val packet = byteArrayOf(
            0xA1.toByte(),
            *"S10ADV00204".toByteArray(Charsets.US_ASCII)
        )

        assertEquals("S10ADV00204", Ft10cFirmwareVersion.decode(packet))
    }

    @Test
    fun rejectsWrongOpcode() {
        val packet = byteArrayOf(0xA2.toByte(), *"S10ADV00204".toByteArray(Charsets.US_ASCII))

        assertNull(Ft10cFirmwareVersion.decode(packet))
    }

    @Test
    fun rejectsEmptyVersion() {
        assertNull(Ft10cFirmwareVersion.decode(byteArrayOf(0xA1.toByte())))
    }

    @Test
    fun rejectsVersionLongerThan32Bytes() {
        val packet = byteArrayOf(0xA1.toByte(), *ByteArray(33) { 'A'.code.toByte() })

        assertNull(Ft10cFirmwareVersion.decode(packet))
    }

    @Test
    fun rejectsNonPrintableAndNonAsciiBytes() {
        assertNull(Ft10cFirmwareVersion.decode(byteArrayOf(0xA1.toByte(), 0x53, 0x00, 0x31)))
        assertNull(Ft10cFirmwareVersion.decode(byteArrayOf(0xA1.toByte(), 0x53, 0x7F.toByte())))
        assertNull(Ft10cFirmwareVersion.decode(byteArrayOf(0xA1.toByte(), 0x53, 0x80.toByte())))
    }

    @Test
    fun acceptsPrintableAsciiPunctuationAndSpaces() {
        val packet = byteArrayOf(0xA1.toByte(), *"S10 ADV-00204".toByteArray(Charsets.US_ASCII))

        assertEquals("S10 ADV-00204", Ft10cFirmwareVersion.decode(packet))
    }
}
