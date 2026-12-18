package org.ft10csync.app.ble

/**
 * Application-scoped bookkeeping for the command currently awaiting its GATT write
 * callback. This state belongs to the BLE command domain, not to an Activity screen.
 * The BLE runtime owns access on its serialized callback/command looper; synchronized
 * mutations remain as a defensive boundary for lifecycle callers.
 */
internal class Ft10cCommandExecutionState {
    @Volatile
    private var activeCommand: String? = null

    val pendingWriteKind: String?
        get() = activeCommand

    val isBusy: Boolean
        get() = activeCommand != null

    @Synchronized
    fun markStarted(command: String?) {
        activeCommand = command
    }

    @Synchronized
    fun clearIfMatches(command: String): Boolean {
        if (activeCommand != command) return false
        activeCommand = null
        return true
    }

    @Synchronized
    fun clear() {
        activeCommand = null
    }
}
