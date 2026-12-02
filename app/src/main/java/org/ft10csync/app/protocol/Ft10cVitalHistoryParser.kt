package org.ft10csync.app.protocol

/**
 * Stateless parser for FT-10C offline HR (E6) and BP (C8) history packets.
 * Packet layouts are based on captured FT-10C traffic and remain explicitly
 * separate from BLE/session orchestration.
 */
data class Ft10cHrHistoryRecord(
    val year: Int, val month: Int, val day: Int,
    val hour: Int, val minute: Int, val bpm: Int,
    val rawHex: String
)

data class Ft10cBpHistoryRecord(
    val year: Int, val month: Int, val day: Int,
    val hour: Int, val minute: Int,
    val systolic: Int, val diastolic: Int,
    val rawHex: String
)

sealed class Ft10cVitalHistoryEvent {
    data class HrRecord(val value: Ft10cHrHistoryRecord) : Ft10cVitalHistoryEvent()
    data class BpRecord(val value: Ft10cBpHistoryRecord) : Ft10cVitalHistoryEvent()
    data class End(val type: Type, val trailingByte: Int?) : Ft10cVitalHistoryEvent() {
        enum class Type { HR, BP }
    }
    data class Invalid(val reason: String) : Ft10cVitalHistoryEvent()
}

object Ft10cVitalHistoryParser {
    const val HR_RECORD_SIZE = 8
    const val BP_RECORD_SIZE = 9
    private const val HR_HEADER = 0xE6
    private const val BP_HEADER = 0xC8
    private const val END_MARKER = 0xFD

    fun parseHr(value: ByteArray): Ft10cVitalHistoryEvent {
        val b = value.map(::u)
        if (b.size >= 2 && b[0] == HR_HEADER && b[1] == END_MARKER)
            return Ft10cVitalHistoryEvent.End(Ft10cVitalHistoryEvent.End.Type.HR, b.getOrNull(2))
        if (b.size != HR_RECORD_SIZE) return invalid("Expected $HR_RECORD_SIZE bytes for E6 record, got ${b.size}")
        if (b[0] != HR_HEADER) return invalid("Unknown HR record header 0x%02X".format(b[0]))
        val date = decodeDateTime(b, 1) ?: return invalid("Invalid HR date/time")
        val bpm = b[7]
        if (bpm !in 1..255) return invalid("Invalid HR value: $bpm")
        return Ft10cVitalHistoryEvent.HrRecord(Ft10cHrHistoryRecord(
            date[0], date[1], date[2], date[3], date[4], bpm, hex(value)
        ))
    }

    fun parseBp(value: ByteArray): Ft10cVitalHistoryEvent {
        val b = value.map(::u)
        if (b.size >= 2 && b[0] == BP_HEADER && b[1] == END_MARKER)
            return Ft10cVitalHistoryEvent.End(Ft10cVitalHistoryEvent.End.Type.BP, b.getOrNull(2))
        if (b.size != BP_RECORD_SIZE) return invalid("Expected $BP_RECORD_SIZE bytes for C8 record, got ${b.size}")
        if (b[0] != BP_HEADER) return invalid("Unknown BP record header 0x%02X".format(b[0]))
        val date = decodeDateTime(b, 1) ?: return invalid("Invalid BP date/time")
        val sys = b[7]
        val dia = b[8]
        // Value ranges are intentionally not constrained here: packet decoding
        // should preserve device values rather than impose medical thresholds.
        return Ft10cVitalHistoryEvent.BpRecord(Ft10cBpHistoryRecord(
            date[0], date[1], date[2], date[3], date[4], sys, dia, hex(value)
        ))
    }

    private fun decodeDateTime(b: List<Int>, offset: Int): IntArray? {
        val year = (b[offset] shl 8) or b[offset + 1]
        val month = b[offset + 2]
        val day = b[offset + 3]
        val hour = b[offset + 4]
        val minute = b[offset + 5]
        if (!validDate(year, month, day) || hour !in 0..23 || minute !in 0..59) return null
        return intArrayOf(year, month, day, hour, minute)
    }

    private fun validDate(year: Int, month: Int, day: Int): Boolean {
        if (year !in 1..9999 || month !in 1..12) return false
        val days = when (month) {
            2 -> if (year % 400 == 0 || (year % 4 == 0 && year % 100 != 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        return day in 1..days
    }
    private fun u(byte: Byte) = byte.toInt() and 0xFF
    private fun hex(bytes: ByteArray) = bytes.joinToString(" ") { "%02X".format(u(it)) }
    private fun invalid(reason: String) = Ft10cVitalHistoryEvent.Invalid(reason)
}
