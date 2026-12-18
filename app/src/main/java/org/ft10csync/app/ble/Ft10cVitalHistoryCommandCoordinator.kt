package org.ft10csync.app.ble

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.os.Handler
import org.ft10csync.app.sync.Ft10cVitalHistoryCoordinator
import java.util.UUID

/** Serializes the two offline vital-history requests through the existing GATT command channel. */
internal class Ft10cVitalHistoryCommandCoordinator(
    private val handler: Handler,
    private val gattProvider: () -> BluetoothGatt?,
    private val isCurrentConnection: (BluetoothGatt) -> Boolean,
    private val hasBlePermissions: () -> Boolean,
    private val isBusy: () -> Boolean,
    private val notificationCoordinator: Ft10cNotificationCoordinator,
    private val commandChannel: Ft10cGattCommandChannel,
    private val serviceUuid: UUID,
    private val characteristicUuid: UUID,
    private val setPendingWriteKind: (String?) -> Unit,
    private val onCommandCompleted: (String, Int, Boolean) -> Unit,
    private val logger: (String) -> Unit,
    private val onGattPermissionLost: (BluetoothGatt, String) -> Unit = { _, _ -> }
) {
    private var retry: Runnable? = null
    private var retries = 0

    fun request(stream: Ft10cVitalHistoryCoordinator.Stream) {
        val gatt = gattProvider()
        if (gatt == null || !isCurrentConnection(gatt) || !hasBlePermissions()) {
            logger("VITAL HISTORY $stream: no active FT-10C connection/permission; request skipped")
            return
        }
        if (commandChannel.isBusy || isBusy()) {
            if (retry != null) return
            if (retries >= MAX_RETRIES) {
                logger("VITAL HISTORY $stream: command channel remained busy; retry budget exhausted")
                retries = 0
                return
            }
            retries++
            lateinit var scheduled: Runnable
            scheduled = Runnable {
                if (retry === scheduled) retry = null
                if (gattProvider() === gatt && isCurrentConnection(gatt)) request(stream)
            }
            retry = scheduled
            handler.postDelayed(scheduled, RETRY_DELAY_MS)
            logger("VITAL HISTORY $stream: command channel busy; deferred retry $retries/$MAX_RETRIES")
            return
        }
        val characteristic = try {
            gatt.getService(serviceUuid)?.getCharacteristic(characteristicUuid)
        } catch (error: SecurityException) {
            logger("VITAL HISTORY characteristic lookup: Bluetooth permission denied: ${error.message}")
            onGattPermissionLost(gatt, "VITAL HISTORY characteristic lookup")
            return
        }
        if (characteristic == null || characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0) {
            logger("VITAL HISTORY $stream: 0x33F1 unavailable or not writable")
            return
        }
        retries = 0
        val name = if (stream == Ft10cVitalHistoryCoordinator.Stream.HR) "VITAL_HR" else "VITAL_BP"
        val packet = if (stream == Ft10cVitalHistoryCoordinator.Stream.HR) byteArrayOf(0xE6.toByte(), 0xFA.toByte()) else byteArrayOf(0xC8.toByte(), 0xFA.toByte())
        commandChannel.enqueue(
            name = name,
            packet = packet,
            onStarted = { setPendingWriteKind(name) },
            onAccepted = {
                retry?.let(handler::removeCallbacks); retry = null
                notificationCoordinator.onVitalRequestAccepted(stream)
                logger("VITAL HISTORY TX $stream FA accepted")
            },
            onCompleted = { status, timedOut -> onCommandCompleted(name, status, timedOut) }
        )
    }

    fun cancelPending() { retry?.let(handler::removeCallbacks); retry = null; retries = 0 }

    companion object {
        private const val RETRY_DELAY_MS = 1500L
        private const val MAX_RETRIES = 12
    }
}
