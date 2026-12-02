package org.ft10csync.app.sync

import org.ft10csync.app.protocol.Ft10cHrHistoryRecord
import org.junit.Assert.*
import org.junit.Test

class Ft10cVitalHistoryCoordinatorTest {
    private fun hrRecord() = byteArrayOf(0xE6.toByte(), 0x07, 0xEA.toByte(), 0x0B, 0x10, 0x0E, 0x33, 0x51)

    @Test fun acceptsRecordAndCompletesOnlyOnMatchingEnd() {
        val coordinator = Ft10cVitalHistoryCoordinator()
        assertTrue(coordinator.begin(Ft10cVitalHistoryCoordinator.Stream.HR))
        val record = coordinator.accept(hrRecord()) as Ft10cVitalHistoryCoordinator.PacketResult.Record
        assertEquals(1, record.count)
        assertTrue(record.value is Ft10cHrHistoryRecord)
        val end = coordinator.accept(byteArrayOf(0xE6.toByte(), 0xFD.toByte(), 0x6C)) as Ft10cVitalHistoryCoordinator.PacketResult.Completed
        assertEquals(Ft10cVitalHistoryCoordinator.Stream.HR, end.stream)
        assertEquals(1, end.records.size)
        assertTrue(end.valid)
        assertFalse(coordinator.isActive)
    }

    @Test fun malformedPacketInvalidatesWholeSession() {
        val coordinator = Ft10cVitalHistoryCoordinator()
        coordinator.begin(Ft10cVitalHistoryCoordinator.Stream.HR)
        assertTrue(coordinator.accept(byteArrayOf(0xE6.toByte(), 1)) is Ft10cVitalHistoryCoordinator.PacketResult.Invalid)
        val end = coordinator.accept(byteArrayOf(0xE6.toByte(), 0xFD.toByte())) as Ft10cVitalHistoryCoordinator.PacketResult.Completed
        assertFalse(end.valid)
        assertEquals(0, end.records.size)
    }

    @Test fun timeoutBlocksUntilFreshConnection() {
        val coordinator = Ft10cVitalHistoryCoordinator()
        coordinator.begin(Ft10cVitalHistoryCoordinator.Stream.BP)
        assertEquals(Ft10cVitalHistoryCoordinator.Stream.BP, coordinator.onTimeout()?.stream)
        assertEquals(Ft10cVitalHistoryCoordinator.RequestDecision.BLOCKED_UNTIL_RECONNECT, coordinator.requestDecision())
        coordinator.onConnected()
        assertEquals(Ft10cVitalHistoryCoordinator.RequestDecision.READY, coordinator.requestDecision())
    }

    @Test fun refusesConcurrentStream() {
        val coordinator = Ft10cVitalHistoryCoordinator()
        assertTrue(coordinator.begin(Ft10cVitalHistoryCoordinator.Stream.HR))
        assertFalse(coordinator.begin(Ft10cVitalHistoryCoordinator.Stream.BP))
    }
}
