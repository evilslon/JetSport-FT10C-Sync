package org.ft10csync.app

import org.junit.Assert.assertEquals
import org.junit.Test

class Ft10cScreenTimeoutScaleTest {
    @Test fun mapsAllSliderPositionsToTheExpectedNonLinearValues() {
        val values = (Ft10cScreenTimeoutScale.FIRST_INDEX..Ft10cScreenTimeoutScale.LAST_INDEX)
            .map(Ft10cScreenTimeoutScale::secondsAt)

        assertEquals(54, values.size)
        assertEquals((5..30).toList(), values.take(26))
        assertEquals(listOf(32, 34, 36, 38, 40, 42, 44, 46, 48, 50, 52, 54, 56, 58, 60), values.subList(26, 41))
        assertEquals(listOf(63, 66, 69, 72, 75, 78, 81, 84, 87, 90, 93, 96, 99), values.drop(41))
    }

    @Test fun mapsValidValuesBackToTheirExactSliderPositions() {
        for (index in Ft10cScreenTimeoutScale.FIRST_INDEX..Ft10cScreenTimeoutScale.LAST_INDEX) {
            val seconds = Ft10cScreenTimeoutScale.secondsAt(index)
            assertEquals(index, Ft10cScreenTimeoutScale.indexForSeconds(seconds))
        }
    }

    @Test fun mapsPreviouslyStoredIntermediateValuesToTheNearestAvailableValue() {
        assertEquals(32, Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(31)))
        assertEquals(60, Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(61)))
        assertEquals(63, Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(62)))
        assertEquals(99, Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(98)))
    }

    @Test fun clampsSliderIndexesAndStoredValuesToSupportedRange() {
        assertEquals(5, Ft10cScreenTimeoutScale.secondsAt(-10))
        assertEquals(99, Ft10cScreenTimeoutScale.secondsAt(100))
        assertEquals(5, Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(0)))
        assertEquals(99, Ft10cScreenTimeoutScale.secondsAt(Ft10cScreenTimeoutScale.indexForSeconds(120)))
    }
}
