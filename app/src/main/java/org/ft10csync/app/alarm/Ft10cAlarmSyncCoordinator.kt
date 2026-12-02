package org.ft10csync.app.alarm

import android.os.Handler

/** Debounces alarm edits and sends only the latest per-slot state, one slot at a time. */
internal class Ft10cAlarmSyncCoordinator(
    private val handler: Handler,
    private val debounceMs: Long = 900L,
    private val send: (Ft10cAlarm, (status: Int, timedOut: Boolean) -> Unit) -> Unit,
    private val logger: (String) -> Unit
) {
    private val lastWritten = mutableMapOf<Int, Ft10cAlarm>()
    private val desired = mutableMapOf<Int, Ft10cAlarm>()
    private val pendingSlots = linkedSetOf<Int>()
    private var activeSlot: Int? = null
    private var connected = false

    private val debounce = Runnable {
        if (!connected) return@Runnable
        (1..3).forEach { slot ->
            val alarm = desired[slot] ?: return@forEach
            if (lastWritten[slot] != alarm && slot != activeSlot) pendingSlots.add(slot)
        }
        pump()
    }

    fun onConnectionRestore(alarms: List<Ft10cAlarm>) {
        handler.removeCallbacks(debounce)
        connected = true
        desired.clear()
        alarms.sortedBy { it.slot }.forEach { desired[it.slot] = it }
        pendingSlots.clear()
        (1..3).forEach { pendingSlots.add(it) }
        logger("ALARMS: full restore requested; queued slots 1-3")
        pump()
    }

    fun onSettingsChanged(alarms: List<Ft10cAlarm>) {
        alarms.forEach { desired[it.slot] = it }
        if (!connected) return
        handler.removeCallbacks(debounce)
        handler.postDelayed(debounce, debounceMs)
        logger("ALARMS: settings saved; debounce ${debounceMs}ms")
    }

    fun onDisconnected() {
        connected = false
        handler.removeCallbacks(debounce)
        pendingSlots.clear()
        activeSlot = null
        // Forget write-state so reconnect always performs a full restore.
        lastWritten.clear()
        logger("ALARMS: sync paused; reconnect will restore all slots")
    }

    private fun pump() {
        if (!connected || activeSlot != null) return
        val slot = pendingSlots.firstOrNull() ?: return
        pendingSlots.remove(slot)
        val alarm = desired[slot] ?: return pump()
        activeSlot = slot
        logger("ALARMS: sending slot $slot")
        send(alarm) { status, timedOut ->
            activeSlot = null
            if (status == 0 && !timedOut) {
                lastWritten[slot] = alarm
                logger("ALARM $slot: BLE write callback status=$status; recorded as lastWritten")
            } else {
                logger("ALARM $slot: write failed status=$status timedOut=$timedOut; not marked synchronized")
            }
            // Only schedule another write if the desired state changed during this operation.
            // Failures do not trigger an immediate retry loop; reconnect restores all slots.
            val latest = desired[slot]
            if (connected && latest != null && latest != alarm) pendingSlots.add(slot)
            pump()
        }
    }
}
