package org.ft10csync.app.ble

/**
 * Decodes the FT-10C A1 firmware-version notification.
 *
 * Wire format: A1 followed by 1..32 printable ASCII bytes.
 */
internal object Ft10cFirmwareVersion {
    private const val RESPONSE_OPCODE = 0xA1
    private const val MIN_VERSION_BYTES = 1
    private const val MAX_VERSION_BYTES = 32

    fun decode(packet: ByteArray): String? {
        if (packet.size !in (MIN_VERSION_BYTES + 1)..(MAX_VERSION_BYTES + 1)) return null
        if ((packet[0].toInt() and 0xFF) != RESPONSE_OPCODE) return null

        val versionBytes = packet.copyOfRange(1, packet.size)
        if (versionBytes.any { byte ->
                val value = byte.toInt() and 0xFF
                value !in 0x20..0x7E
            }) return null

        return versionBytes.toString(Charsets.US_ASCII)
    }
}
