package org.ft10csync.app

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class Ft10cDisplayPreferencesEncoderTest {
    @Test fun encodesMetric24Hour() {
        assertArrayEquals(hex("A0 01 01"), Ft10cDisplayPreferencesEncoder.encode(Ft10cDeviceSettings()))
    }

    @Test fun encodesMetric12Hour() {
        assertArrayEquals(
            hex("A0 01 02"),
            Ft10cDisplayPreferencesEncoder.encode(Ft10cDeviceSettings(timeFormat = "H12"))
        )
    }

    @Test fun encodesImperial24Hour() {
        assertArrayEquals(
            hex("A0 02 01"),
            Ft10cDisplayPreferencesEncoder.encode(Ft10cDeviceSettings(measurementSystem = "IMPERIAL"))
        )
    }

    @Test fun encodesImperial12Hour() {
        assertArrayEquals(
            hex("A0 02 02"),
            Ft10cDisplayPreferencesEncoder.encode(
                Ft10cDeviceSettings(measurementSystem = "IMPERIAL", timeFormat = "H12")
            )
        )
    }

    private fun hex(value: String) = value.split(" ").map { it.toInt(16).toByte() }.toByteArray()
}
