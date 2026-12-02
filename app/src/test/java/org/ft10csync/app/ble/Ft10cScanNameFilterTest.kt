package org.ft10csync.app.ble

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ft10cScanNameFilterTest {
    @Test fun acceptsObservedFt10cName() {
        assertTrue(Ft10cScanCoordinator.isFt10cNameCandidate("FT-10C-93DC"))
    }

    @Test fun acceptsCaseInsensitiveName() {
        assertTrue(Ft10cScanCoordinator.isFt10cNameCandidate("ft-10c-ab12"))
    }

    @Test fun rejectsOtherDevicesAndIncompleteNames() {
        assertFalse(Ft10cScanCoordinator.isFt10cNameCandidate("[LG] webOS TV"))
        assertFalse(Ft10cScanCoordinator.isFt10cNameCandidate("FT-10C"))
        assertFalse(Ft10cScanCoordinator.isFt10cNameCandidate("FT-10Cfoo"))
        assertFalse(Ft10cScanCoordinator.isFt10cNameCandidate(null))
        assertFalse(Ft10cScanCoordinator.isFt10cNameCandidate(""))
    }
}
