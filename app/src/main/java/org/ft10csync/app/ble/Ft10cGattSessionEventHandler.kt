package org.ft10csync.app.ble

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.os.Handler
import android.os.Looper
import android.bluetooth.BluetoothProfile
import org.ft10csync.app.device.BraceletDeviceProfile
import org.ft10csync.app.device.DeviceProfileRegistry
import java.util.UUID

/**
 * Coordinates application-level GATT session events.
 *
 * It owns callback routing and GATT layout inspection only. BluetoothGatt
 * operations remain in Ft10cGattClient/Ft10cBleSessionController; protocol decoding,
 * command queueing and persistence remain in their existing components.
 */
internal class Ft10cGattSessionEventHandler(
    private val profileRegistry: DeviceProfileRegistry,
    private val timeServiceUuid: UUID,
    private val timeWriteCharacteristicUuid: UUID,
    private val addressOf: (BluetoothGatt) -> String,
    private val statusName: (Int) -> String,
    private val stateName: (Int) -> String,
    private val properties: (Int) -> String,
    private val logger: (String) -> Unit,
    private val uiEvents: BleUiEventDispatcher,
    private val markUnknown: (String) -> Unit,
    private val markReady: (String, String) -> Unit,
    private val enableNotifications: (BluetoothGatt, BraceletDeviceProfile) -> Boolean,
    private val onConnected: (BluetoothGatt) -> Unit,
    private val onDisconnected: (BluetoothGatt) -> Unit,
    private val onUnknownProfile: (BluetoothGatt) -> Unit,
    private val onMatchedProfile: (BluetoothGatt, BraceletDeviceProfile, Boolean, Boolean) -> Unit,
    private val onNotification: (BluetoothGatt, UUID, ByteArray) -> Unit,
    private val isCurrentGatt: (BluetoothGatt) -> Boolean,
    private val onGattPermissionLost: (BluetoothGatt, String) -> Unit = { _, _ -> }
) {
    private data class PendingSubscription(
        val profile: BraceletDeviceProfile,
        val timeCharacteristicFound: Boolean,
        val timeWriteAvailable: Boolean,
        val timeout: Runnable
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingSubscriptions = mutableMapOf<BluetoothGatt, PendingSubscription>()
    private val cccdUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
        logger("GATT callback device=${addressOf(gatt)}: connection status=$status (${statusName(status)}) state=$newState (${stateName(newState)})")
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> {
                clearPendingSubscription(gatt, "connection reset")
                uiEvents.dispatch(BleUiEvent.GattConnected(addressOf(gatt)))
                onConnected(gatt)
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
                clearPendingSubscription(gatt, "disconnected")
                uiEvents.dispatch(BleUiEvent.GattDisconnected(addressOf(gatt)))
                onDisconnected(gatt)
            }
        }
    }

    fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        try {
            val services = gatt.services
            logger("GATT callback device=${addressOf(gatt)}: services-discovered status=$status (${statusName(status)}); serviceCount=${services.size}")
            services.forEach { service ->
                logger("SERVICE ${service.uuid}")
                service.characteristics.forEach { characteristic ->
                    logger(" CHAR ${characteristic.uuid} properties=${properties(characteristic.properties)}")
                }
            }
            if (status != BluetoothGatt.GATT_SUCCESS) return

            // Keep service-to-characteristic ownership intact. A device must expose
            // both required FT-10C characteristics under the expected primary service.
            val discoveredServices = services.associate { service ->
                service.uuid to service.characteristics.map { it.uuid }.toSet()
            }
            val matchedProfile = profileRegistry.findForGatt(discoveredServices)

            if (matchedProfile == null) {
                markUnknown(addressOf(gatt))
                logger("DEVICE PROFILE: no registered profile matches this GATT layout; no model-specific commands will be sent; closing unsupported GATT connection")
                uiEvents.dispatch(BleUiEvent.UnsupportedGattDevice(addressOf(gatt)))
                onUnknownProfile(gatt)
                return
            }

            logger("DEVICE PROFILE: matched ${matchedProfile.displayName} (${matchedProfile.modelId}); identity confirmed by GATT UUIDs, not by Bluetooth name or MAC")
            clearPendingSubscription(gatt, "restarting subscription")
            val subscriptionStarted = enableNotifications(gatt, matchedProfile)
            // A permission-loss callback may have retired this GATT synchronously.
            if (!isCurrentGatt(gatt)) return

            val timeCharacteristic = gatt.getService(timeServiceUuid)
                ?.getCharacteristic(timeWriteCharacteristicUuid)
            val timeWriteAvailable = timeCharacteristic != null &&
                timeCharacteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
            if (!subscriptionStarted) {
                logger("GATT subscription: Notification subscription could not be started; dependent workflow withheld")
                uiEvents.dispatch(BleUiEvent.GattSubscriptionFailed(addressOf(gatt)))
                return
            }
            val timeout = Runnable {
                val pending = pendingSubscriptions.remove(gatt) ?: return@Runnable
                if (!isCurrentGatt(gatt)) {
                    logger("GATT subscription timeout ignored: stale session device=${addressOf(gatt)}")
                    return@Runnable
                }
                val reason = "CCCD confirmation was not received within ${SUBSCRIPTION_TIMEOUT_MS}ms"
                logger("GATT subscription TIMEOUT: ${pending.profile.notifyCharacteristicUuid}; $reason")
                uiEvents.dispatch(BleUiEvent.GattSubscriptionFailed(addressOf(gatt)))
            }
            pendingSubscriptions[gatt] = PendingSubscription(matchedProfile, timeCharacteristic != null, timeWriteAvailable, timeout)
            mainHandler.postDelayed(timeout, SUBSCRIPTION_TIMEOUT_MS)
            logger("GATT subscription PENDING: CCCD confirmation required before sync workflow")
        } catch (error: SecurityException) {
            logger("GATT services-discovered: Bluetooth permission lost while inspecting GATT services: ${error.message}")
            onGattPermissionLost(gatt, "onServicesDiscovered")
        }
    }

    fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
        if (descriptor.uuid != cccdUuid) return
        val pending = pendingSubscriptions[gatt] ?: return
        if (descriptor.characteristic.uuid != pending.profile.notifyCharacteristicUuid) return
        mainHandler.removeCallbacks(pending.timeout)
        pendingSubscriptions.remove(gatt)
        if (status != BluetoothGatt.GATT_SUCCESS) {
            val reason = "CCCD write failed (status=$status)"
            logger("GATT subscription FAILED: $reason; dependent workflow withheld")
            uiEvents.dispatch(BleUiEvent.GattSubscriptionFailed(addressOf(gatt)))
            return
        }
        logger("GATT subscription CONFIRMED: ${pending.profile.notifyCharacteristicUuid}; starting connection workflow")
        markReady(addressOf(gatt), pending.profile.modelId)
        uiEvents.dispatch(BleUiEvent.GattProfileReady(
            modelId = pending.profile.modelId,
            timeCharacteristicFound = pending.timeCharacteristicFound,
            timeWriteAvailable = pending.timeWriteAvailable
        ))
        onMatchedProfile(gatt, pending.profile, pending.timeCharacteristicFound, pending.timeWriteAvailable)
    }


    /** Cancels any CCCD timeout as soon as the owning GATT instance is retired. */
    fun onGattClosed(gatt: BluetoothGatt) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            clearPendingSubscription(gatt, "GATT closed")
        } else {
            mainHandler.post { clearPendingSubscription(gatt, "GATT closed") }
        }
    }

    private fun clearPendingSubscription(gatt: BluetoothGatt, reason: String) {
        pendingSubscriptions.remove(gatt)?.let {
            mainHandler.removeCallbacks(it.timeout)
            logger("GATT subscription state reset ($reason)")
        }
    }

    fun onNotification(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        if (!isCurrentGatt(gatt)) {
            logger("GATT callback: ignored notification from stale session device=${addressOf(gatt)}")
            return
        }
        logger("GATT callback device=${addressOf(gatt)}: NOTIFY ${characteristic.uuid} bytes=${value.size}")
        onNotification(gatt, characteristic.uuid, value.copyOf())
    }
    companion object { private const val SUBSCRIPTION_TIMEOUT_MS = 8_000L }
}
