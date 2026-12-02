package org.ft10csync.app.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class MeasurementStateTest {
    @Test fun heartRateUpdatePreservesBloodPressure() {
        val initial = MeasurementState().withBloodPressure(120, 80, "10:00:00", 1_000L)
        assertEquals(
            MeasurementState(
                heartRateBpm = 72,
                heartRateTime = "10:01:00",
                heartRateTimestamp = 2_000L,
                systolic = 120,
                diastolic = 80,
                pressureTime = "10:00:00",
                pressureTimestamp = 1_000L
            ),
            initial.withHeartRate(72, "10:01:00", 2_000L)
        )
    }

    @Test fun bloodPressureUpdatePreservesHeartRate() {
        val initial = MeasurementState().withHeartRate(72, "10:00:00", 1_000L)
        assertEquals(
            MeasurementState(
                heartRateBpm = 72,
                heartRateTime = "10:00:00",
                heartRateTimestamp = 1_000L,
                systolic = 121,
                diastolic = 81,
                pressureTime = "10:01:00",
                pressureTimestamp = 2_000L
            ),
            initial.withBloodPressure(121, 81, "10:01:00", 2_000L)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidHeartRateIsRejected() { MeasurementState().withHeartRate(0, "10:00:00") }

    @Test(expected = IllegalArgumentException::class)
    fun invalidBloodPressureIsRejected() { MeasurementState().withBloodPressure(120, 0, "10:00:00") }
}
