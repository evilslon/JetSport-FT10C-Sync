package org.ft10csync.app.ble

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.os.Handler
import org.ft10csync.app.Ft10cProfileEncoder
import org.ft10csync.app.Ft10cDeviceSettings
import org.ft10csync.app.Ft10cDisplayPreferencesEncoder
import org.ft10csync.app.StepProfile

/**
 * Owns the FT-10C A9 profile command workflow independently of Activity UI.
 *
 * Connection ownership and UI feedback are injected by the application-owned BLE runtime.
 * Packet construction and serialized GATT writes remain independent of Activity UI.
 */
internal class Ft10cProfileCommandCoordinator(
    private val handler: Handler,
    private val gattProvider: () -> BluetoothGatt?,
    private val isCurrentConnection: (BluetoothGatt) -> Boolean,
    private val hasBlePermissions: () -> Boolean,
    private val isFt10cProfileConfirmed: () -> Boolean,
    private val isOtherWorkflowBusy: () -> Boolean,
    private val profileProvider: () -> StepProfile,
    private val deviceSettingsProvider: () -> Ft10cDeviceSettings,
    private val commandChannel: Ft10cGattCommandChannel,
    private val serviceUuid: java.util.UUID,
    private val characteristicUuid: java.util.UUID,
    private val setPendingWriteKind: (String?) -> Unit,
    private val onCommandCompleted: (String, Int, Boolean) -> Unit,
    private val logger: (String) -> Unit,
    private val onGattPermissionLost: (BluetoothGatt, String) -> Unit = { _, _ -> }
) {
    private var retry: Runnable? = null

    fun send(trigger: String) {
        val currentGatt = gattProvider() ?: return
        if (!isCurrentConnection(currentGatt) || !hasBlePermissions()) return
        if (!isFt10cProfileConfirmed()) {
            logger("PROFILE A9: blocked; active device has no verified FT-10C profile")
            return
        }
        if (commandChannel.isBlockedUntilReconnect) {
            logger("PROFILE A9: command queue is blocked after a write timeout; reconnect before retrying")
            cancelRetry()
            return
        }
        if (commandChannel.isBusy || isOtherWorkflowBusy()) {
            scheduleRetry(currentGatt, trigger)
            return
        }
        val characteristic = try {
            currentGatt.getService(serviceUuid)?.getCharacteristic(characteristicUuid)
        } catch (error: SecurityException) {
            logger("PROFILE characteristic lookup: Bluetooth permission denied: ${error.message}")
            onGattPermissionLost(currentGatt, "PROFILE characteristic lookup")
            return
        }
        if (characteristic == null || characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0) {
            logger("PROFILE A9: 0x33F1 WRITE unavailable")
            return
        }
        val profile = profileProvider()
        val deviceSettings = deviceSettingsProvider()
        val packet = try {
            Ft10cProfileEncoder.encode(profile, deviceSettings)
        } catch (error: Exception) {
            logger("PROFILE A9: invalid profile: ${error.message}")
            return
        }
        cancelRetry()
        val displayPreferencesPacket = Ft10cDisplayPreferencesEncoder.encode(deviceSettings)
        commandChannel.enqueue(
            name = "PROFILE",
            packet = packet,
            onStarted = { setPendingWriteKind("PROFILE") },
            onAccepted = {
                logger("PROFILE A9 TX accepted by Android; trigger=$trigger; height=${profile.heightCm} weight=${profile.weightKg} age=${profile.ageYears} sex=${if (profile.isMale) "male" else "female"} stepGoal=${profile.stepGoal}; timeout=${deviceSettings.normalizedScreenTimeoutSeconds}s raiseToWake=${deviceSettings.raiseToWake}; HEX=${packet.toHex()}")
            },
            onCompleted = { status, timedOut -> onCommandCompleted("PROFILE", status, timedOut) }
        )
        commandChannel.enqueue(
            name = "DISPLAY_PREFS",
            packet = displayPreferencesPacket,
            onStarted = { setPendingWriteKind("DISPLAY_PREFS") },
            onAccepted = {
                logger("DISPLAY PREFS A0 TX accepted by Android; units=${deviceSettings.normalizedMeasurementSystem}; time=${deviceSettings.normalizedTimeFormat}; HEX=${displayPreferencesPacket.toHex()}")
            },
            onCompleted = { status, timedOut -> onCommandCompleted("DISPLAY_PREFS", status, timedOut) }
        )
    }

    fun cancelPending() {
        cancelRetry()
    }

    private fun scheduleRetry(gatt: BluetoothGatt, trigger: String) {
        if (retry != null) return
        logger("PROFILE A9: GATT busy; retry in 2s (trigger=$trigger)")
        val next = Runnable {
            retry = null
            if (isCurrentConnection(gatt) && gattProvider() === gatt) send(trigger)
        }
        retry = next
        handler.postDelayed(next, RETRY_DELAY_MS)
    }

    private fun cancelRetry() {
        retry?.let(handler::removeCallbacks)
        retry = null
    }

    private fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    private companion object {
        const val RETRY_DELAY_MS = 2_000L
    }
}
