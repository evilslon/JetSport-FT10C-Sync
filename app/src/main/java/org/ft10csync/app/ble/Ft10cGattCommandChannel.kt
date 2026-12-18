package org.ft10csync.app.ble

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

/**
 * Owns the serialized FT-10C command write path for one active GATT session.
 *
 * The channel keeps packet scheduling, Android characteristic writes, and write
 * callback completion together. Application-specific completion reactions remain
 * injected by the owner, so this class does not depend on an Activity or Service.
 */
internal class Ft10cGattCommandChannel(
    private val gattProvider: () -> BluetoothGatt?,
    private val isSessionReady: () -> Boolean,
    scheduler: Ft10cQueueScheduler,
    private val callbackHandler: Handler,
    private val serviceUuid: UUID,
    private val characteristicUuid: UUID,
    private val logger: (String) -> Unit,
    private val addressOf: (BluetoothGatt) -> String?,
    private val onGattPermissionLost: (BluetoothGatt, String) -> Unit = { _, _ -> }
) {
    private val queue = Ft10cCommandQueue(
        scheduler = scheduler,
        writer = ::writePacket,
        logger = logger
    )

    val writeEventHandler = Ft10cGattWriteEventHandler(
        timeWriteCharacteristicUuid = characteristicUuid,
        onWriteCallback = { callbackGatt, status ->
            // Defensive serialization for callers that may still deliver this
            // adapter callback off the owner looper. Recheck GATT identity when
            // consumed because the session may have been replaced in the meantime.
            dispatchQueueAction {
                if (callbackGatt === gattProvider()) {
                    queue.onWriteCallback(status)
                } else {
                    logger("BLE QUEUE: ignored write callback queued by a stale GATT session")
                }
            }
        },
        logger = logger,
        addressOf = addressOf,
        isCurrentGatt = { callbackGatt -> callbackGatt === gattProvider() }
    )

    val isBusy: Boolean
        get() = queue.isBusy

    val isBlockedUntilReconnect: Boolean
        get() = queue.isBlockedUntilReconnect

    fun enqueue(
        name: String,
        packet: ByteArray,
        onStarted: () -> Unit = {},
        onAccepted: () -> Unit = {},
        onCompleted: (status: Int, timedOut: Boolean) -> Unit = { _, _ -> }
    ) {
        // Keep every queue mutation on the same looper as GATT callback handling.
        dispatchQueueAction {
            if (!isSessionReady()) {
                logger("BLE QUEUE: rejected $name; FT-10C profile and notification subscription are not confirmed")
                onCompleted(BluetoothGatt.GATT_FAILURE, false)
                return@dispatchQueueAction
            }
            queue.enqueue(name, packet, onStarted, onAccepted, onCompleted)
        }
    }

    fun resetForNewConnection() {
        dispatchQueueAction { queue.resetForNewConnection() }
    }

    fun cancelAll(reason: String) {
        dispatchQueueAction { queue.cancelAll(reason) }
    }

    private fun dispatchQueueAction(action: () -> Unit) {
        if (Looper.myLooper() === callbackHandler.looper) {
            action()
        } else {
            callbackHandler.post(action)
        }
    }

    private fun writePacket(packet: ByteArray): Int {
        val currentGatt = gattProvider() ?: return BluetoothGatt.GATT_FAILURE
        return try {
            val characteristic = currentGatt.getService(serviceUuid)
                ?.getCharacteristic(characteristicUuid)
                ?: return BluetoothGatt.GATT_FAILURE
            if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0) {
                return BluetoothGatt.GATT_FAILURE
            }
            if (Build.VERSION.SDK_INT >= 33) {
                currentGatt.writeCharacteristic(
                    characteristic,
                    packet.copyOf(),
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                )
            } else {
                @Suppress("DEPRECATION")
                characteristic.setValue(packet.copyOf())
                @Suppress("DEPRECATION")
                if (currentGatt.writeCharacteristic(characteristic)) BluetoothGatt.GATT_SUCCESS
                else BluetoothGatt.GATT_FAILURE
            }
        } catch (error: SecurityException) {
            logger("BLE QUEUE: Bluetooth permission denied during GATT write preparation/write: ${error.message}")
            onGattPermissionLost(currentGatt, "writePacket")
            BluetoothGatt.GATT_FAILURE
        }
    }
}
