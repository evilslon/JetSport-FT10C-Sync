package org.ft10csync.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Ft10cProfileEncoderTest {
    @Test fun encodesKnownMaleProfileExactly() {
        val actual = Ft10cProfileEncoder.encode(StepProfile(187, 120, true, 45))
        val expected = hex("A9 00 BB 00 78 05 00 00 27 10 01 FE 00 2D 01 00 01 00 00")
        assertEquals(Ft10cProfileEncoder.PACKET_SIZE, actual.size)
        assertArrayEquals(expected, actual)
    }


    @Test fun stepGoalScaleUsesTheSupportedLinearRange() {
        assertEquals(2_000, Ft10cStepGoalScale.normalize(1_000))
        assertEquals(5_000, Ft10cStepGoalScale.normalize(5_000))
        assertEquals(30_000, Ft10cStepGoalScale.normalize(31_000))
        assertEquals(10_000, Ft10cStepGoalScale.DEFAULT_STEPS)
    }

    @Test fun encodesConfiguredStepGoalAsBigEndianWithoutChangingAdjacentFields() {
        val packet = Ft10cProfileEncoder.encode(StepProfile(187, 120, true, 45, 5_000))
        assertEquals(0x13, packet[8].toInt() and 0xFF)
        assertEquals(0x88, packet[9].toInt() and 0xFF)
        assertEquals(0x01, packet[10].toInt() and 0xFF)
        assertEquals(0xFE, packet[11].toInt() and 0xFF)
        assertEquals(0x2D, packet[13].toInt() and 0xFF)
        assertEquals(0x01, packet[14].toInt() and 0xFF)
    }

    @Test fun encodesStepGoalMinimumAndMaximum() {
        val minimum = Ft10cProfileEncoder.encode(StepProfile(187, 120, true, 45, 2_000))
        val maximum = Ft10cProfileEncoder.encode(StepProfile(187, 120, true, 45, 30_000))
        assertEquals(0x07, minimum[8].toInt() and 0xFF)
        assertEquals(0xD0, minimum[9].toInt() and 0xFF)
        assertEquals(0x75, maximum[8].toInt() and 0xFF)
        assertEquals(0x30, maximum[9].toInt() and 0xFF)
    }

    @Test fun encodesFemaleSexAndBigEndianWeight() {
        val actual = Ft10cProfileEncoder.encode(StepProfile(155, 160, false, 45))
        assertEquals(0x9B, actual[2].toInt() and 0xFF)
        assertEquals(0x00, actual[3].toInt() and 0xFF)
        assertEquals(0xA0, actual[4].toInt() and 0xFF)
        assertEquals(0x02, actual[14].toInt() and 0xFF)
    }


    @Test fun encodesConfigurableScreenTimeoutAndRaiseToWake() {
        val disabled = Ft10cProfileEncoder.encode(
            StepProfile(187, 120, true, 45),
            Ft10cDeviceSettings(screenTimeoutSeconds = 10, raiseToWake = false)
        )
        assertEquals(0x0A, disabled[5].toInt() and 0xFF)
        assertEquals(0x00, disabled[10].toInt() and 0xFF)

        val enabled = Ft10cProfileEncoder.encode(
            StepProfile(187, 120, true, 45),
            Ft10cDeviceSettings(screenTimeoutSeconds = 5, raiseToWake = true)
        )
        assertEquals(0x05, enabled[5].toInt() and 0xFF)
        assertEquals(0x01, enabled[10].toInt() and 0xFF)
    }

    @Test fun supportsScreenTimeoutAcrossTheConfiguredRange() {
        val minimum = Ft10cProfileEncoder.encode(
            StepProfile(187, 120, true, 45),
            Ft10cDeviceSettings(screenTimeoutSeconds = 5)
        )
        val maximum = Ft10cProfileEncoder.encode(
            StepProfile(187, 120, true, 45),
            Ft10cDeviceSettings(screenTimeoutSeconds = 99)
        )
        assertEquals(5, minimum[5].toInt() and 0xFF)
        assertEquals(99, maximum[5].toInt() and 0xFF)
    }

    @Test fun clampsScreenTimeoutToSafeRange() {
        val tooShort = Ft10cProfileEncoder.encode(
            StepProfile(187, 120, true, 45),
            Ft10cDeviceSettings(screenTimeoutSeconds = 0)
        )
        val tooLong = Ft10cProfileEncoder.encode(
            StepProfile(187, 120, true, 45),
            Ft10cDeviceSettings(screenTimeoutSeconds = 120)
        )
        assertEquals(5, tooShort[5].toInt() and 0xFF)
        assertEquals(99, tooLong[5].toInt() and 0xFF)
    }

    @Test fun rejectsOutOfRangeProfile() {
        listOf(
            StepProfile(99, 120, true, 45),
            StepProfile(187, 24, true, 45),
            StepProfile(187, 120, true, 4),
            StepProfile(231, 120, true, 45)
        ).forEach { profile ->
            try {
                Ft10cProfileEncoder.encode(profile)
                throw AssertionError("Expected invalid profile to be rejected: $profile")
            } catch (_: IllegalArgumentException) { }
        }
    }

    private fun hex(value: String) = value.split(" ").map { it.toInt(16).toByte() }.toByteArray()
    @Test fun normalizesLegacyIntermediateTimeoutBeforeEncodingA9() {
        val profile = StepProfile(187, 120, true, 45)
        val packet31 = Ft10cProfileEncoder.encode(
            profile,
            Ft10cDeviceSettings(screenTimeoutSeconds = 31)
        )
        val packet61 = Ft10cProfileEncoder.encode(
            profile,
            Ft10cDeviceSettings(screenTimeoutSeconds = 61)
        )
        val packet98 = Ft10cProfileEncoder.encode(
            profile,
            Ft10cDeviceSettings(screenTimeoutSeconds = 98)
        )

        assertEquals(32, packet31[5].toInt() and 0xFF)
        assertEquals(60, packet61[5].toInt() and 0xFF)
        assertEquals(99, packet98[5].toInt() and 0xFF)
    }

}
