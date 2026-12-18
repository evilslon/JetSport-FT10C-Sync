package org.ft10csync.app

import kotlin.math.roundToInt

/** User-configurable FT-10C display and measurement preferences. */
data class Ft10cDeviceSettings(
    val screenTimeoutSeconds: Int = 5,
    val raiseToWake: Boolean = true,
    /** H24 = 24-hour clock, H12 = 12-hour clock. */
    val timeFormat: String = "H24",
    /** METRIC = kilometres, IMPERIAL = miles. */
    val measurementSystem: String = "METRIC"
) {
    val normalizedScreenTimeoutSeconds: Int
        get() = Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(screenTimeoutSeconds))

    companion object {
        const val MIN_SCREEN_TIMEOUT_SECONDS = 5
        const val MAX_SCREEN_TIMEOUT_SECONDS = 99
    }

    val normalizedTimeFormat: String
        get() = if (timeFormat == "H12") "H12" else "H24"

    val normalizedMeasurementSystem: String
        get() = if (measurementSystem == "IMPERIAL") "IMPERIAL" else "METRIC"
}

/** Three-byte A0 display-preferences command, as documented and tested on FT-10C. */
object Ft10cDisplayPreferencesEncoder {
    fun encode(settings: Ft10cDeviceSettings): ByteArray = byteArrayOf(
        0xA0.toByte(),
        if (settings.normalizedMeasurementSystem == "IMPERIAL") 0x02 else 0x01,
        if (settings.normalizedTimeFormat == "H12") 0x02 else 0x01
    )
}


/** Maps a compact, discrete slider to the FT-10C screen-timeout values.
 * 5..30 seconds use 1-second increments, 32..60 use 2-second increments,
 * and 63..99 use 3-second increments.
 */
object Ft10cScreenTimeoutScale {
    const val FIRST_INDEX = 0
    const val LAST_INDEX = 53

    fun secondsAt(index: Int): Int {
        val safeIndex = index.coerceIn(FIRST_INDEX, LAST_INDEX)
        return when {
            safeIndex <= 25 -> 5 + safeIndex
            safeIndex <= 40 -> 30 + (safeIndex - 25) * 2
            else -> 60 + (safeIndex - 40) * 3
        }
    }

    /** Returns the nearest available slider position for any stored timeout. */
    fun indexForSeconds(seconds: Int): Int {
        val safeSeconds = seconds.coerceIn(5, 99)
        return when {
            safeSeconds <= 30 -> safeSeconds - 5
            safeSeconds <= 60 -> 25 + ((safeSeconds - 30) / 2f).roundToInt()
            else -> 40 + ((safeSeconds - 60) / 3f).roundToInt()
        }.coerceIn(FIRST_INDEX, LAST_INDEX)
    }
}
