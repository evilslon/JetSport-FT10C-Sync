package org.ft10csync.app.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID
import org.ft10csync.app.device.BraceletDeviceProfile
import org.ft10csync.app.device.Ft10cDeviceProfile

/**
 * Owns the FT-10C GATT connection lifecycle and notification subscription.
 * Packet interpretation and command policy remain outside this platform client;
 * serialized writes are coordinated by Ft10cGattCommandChannel.
 */
class Ft10cGattClient(
    private val context: Context,
    private val listener: Listener
) {
    interface Listener {
        fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int)
        fun onServicesDiscovered(gatt: BluetoothGatt, status: Int)
        fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray)
        fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int)
        fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int)
        /** Called whenever this client retires a GATT instance, including explicit closes. */
        fun onGattClosed(gatt: BluetoothGatt)
        /** A protected BluetoothGatt operation failed because BLUETOOTH_CONNECT was unavailable. */
        fun onGattPermissionLost(gatt: BluetoothGatt, operation: String) = Unit
    }

    @Volatile
    var gatt: BluetoothGatt? = null
        private set

    @Volatile private var disconnectIntent: String? = null
    @Volatile private var disconnectIntentAtMs: Long? = null
    @Volatile private var sessionConnectedAtMs: Long? = null
    @Volatile private var lastGattEvent: String = "none"
    @Volatile private var lastGattEventAtMs: Long? = null

    // Android may invoke BluetoothGattCallback methods on an unspecified background
    // thread when connectGatt(..., TRANSPORT_LE) is used. All callback state changes
    // and listener dispatch are therefore serialized onto the main looper.
    private val callbackHandler = Handler(Looper.getMainLooper())

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            callbackHandler.post { handleConnectionStateChange(g, status, newState) }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            callbackHandler.post {
                if (gatt === g) {
                    recordEvent("services-discovered status=$status")
                    listener.onServicesDiscovered(g, status)
                } else {
                    listenerLog("GATT callback from stale session ignored: device=${safeAddress(g)} services-discovered status=$status")
                }
            }
        }

        @Deprecated("Deprecated by Android 13; retained for API 23–32")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            // Read/copy the mutable characteristic value before leaving the platform callback.
            val value = characteristic.value?.copyOf() ?: byteArrayOf()
            callbackHandler.post { handleCharacteristicChanged(g, characteristic, value) }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            val copiedValue = value.copyOf()
            callbackHandler.post { handleCharacteristicChanged(g, characteristic, copiedValue) }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            callbackHandler.post {
                if (gatt === g) {
                    recordEvent("write ${characteristic.uuid} status=$status")
                    listener.onCharacteristicWrite(g, characteristic, status)
                } else {
                    listenerLog("GATT callback from stale session ignored: device=${safeAddress(g)} write=${characteristic.uuid} status=$status")
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            callbackHandler.post {
                if (gatt === g) {
                    recordEvent("descriptor-write ${descriptor.uuid} status=$status")
                    listener.onDescriptorWrite(g, descriptor, status)
                } else {
                    listenerLog("GATT callback from stale session ignored: device=${safeAddress(g)} descriptor=${descriptor.uuid} status=$status")
                }
            }
        }
    }

    private fun handleConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
        if (gatt !== g) {
            listenerLog("BLE LIFECYCLE stale GATT connection callback: device=${safeAddress(g)}, status=$status (${statusNameForDiagnostics(status)}), state=$newState, currentGATT=${gatt?.let { System.identityHashCode(it) } ?: "none"}, callbackGATT=${System.identityHashCode(g)}, disconnectIntent=${disconnectIntent ?: "none/unknown"}")
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                try {
                    g.close()
                } catch (e: SecurityException) {
                    listenerLog("BLE LIFECYCLE stale callback cleanup permission denied: ${e.message}")
                } catch (e: Exception) {
                    listenerLog("BLE LIFECYCLE stale callback cleanup exception=${e.javaClass.simpleName}:${e.message}")
                }
            }
            return
        }
        if (newState == BluetoothProfile.STATE_DISCONNECTED) {
            val intent = disconnectIntent
            val intentAge = disconnectIntentAtMs?.let { System.currentTimeMillis() - it }
            val sessionDuration = sessionConnectedAtMs?.let { System.currentTimeMillis() - it }
            listenerLog("BLE LIFECYCLE DISCONNECT CALLBACK: status=$status (${statusNameForDiagnostics(status)}), state=$newState, device=${safeAddress(g)}, localDisconnectIntent=${intent ?: "NONE (unexpected/system/remote indistinguishable)"}, intentAgeMs=${intentAge ?: "n/a"}, sessionDurationMs=${sessionDuration ?: "n/a"}, lastEvent=$lastGattEvent, lastEventAgeMs=${lastGattEventAtMs?.let { System.currentTimeMillis()-it } ?: "n/a"}, gattIdentity=${System.identityHashCode(g)}")
            // Keep the object available to the listener during its callback; close afterwards.
            listener.onConnectionStateChange(g, status, newState)
            closeIfCurrent(g, "disconnect callback cleanup")
            disconnectIntent = null
            disconnectIntentAtMs = null
            return
        }
        if (newState == BluetoothProfile.STATE_CONNECTED) {
            sessionConnectedAtMs = System.currentTimeMillis()
            lastGattEvent = "CONNECTED callback"
            lastGattEventAtMs = sessionConnectedAtMs
            listenerLog("BLE LIFECYCLE session connected: identity=${System.identityHashCode(g)}, device=${safeAddress(g)}")
            listener.onConnectionStateChange(g, status, newState)
            try {
                val started = g.discoverServices()
                listenerLog("GATT discoverServices() called: accepted=$started")
            } catch (e: SecurityException) {
                listenerLog("GATT discoverServices(): SecurityException: ${e.message}")
                listener.onGattPermissionLost(g, "discoverServices")
            } catch (e: Exception) {
                listenerLog("GATT discoverServices(): ${e.javaClass.simpleName}: ${e.message}")
            }
            return
        }
        listener.onConnectionStateChange(g, status, newState)
    }

    private fun handleCharacteristicChanged(
        g: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        if (gatt === g) {
            recordEvent("notify ${characteristic.uuid}")
            listener.onCharacteristicChanged(g, characteristic, value)
        } else {
            listenerLog("GATT callback from stale session ignored: device=${safeAddress(g)} notify=${characteristic.uuid}")
        }
    }

    @Synchronized
    fun connect(device: BluetoothDevice) {
        listenerLog("BLE LIFECYCLE connect() requested; caller=${callerTrace()}")
        disconnectIntent = null
        disconnectIntentAtMs = null
        val previous = gatt
        if (previous != null) {
            listenerLog("GATT replacing session: closing previous device=${safeAddress(previous)} before new target")
            close()
        }
        val address = try { device.address } catch (e: SecurityException) { "<address permission denied>" }
        listenerLog("GATT connectGatt(): target=$address; transport=LE; autoConnect=false; API=${Build.VERSION.SDK_INT}")
        try {
            val created = device.connectGatt(
                context,
                false,
                callback,
                BluetoothDevice.TRANSPORT_LE
            )
            gatt = created
            listenerLog(if (created != null) "GATT connectGatt(): returned BluetoothGatt instance" else "GATT connectGatt(): returned null")
        } catch (e: SecurityException) {
            gatt = null
            listenerLog("GATT connectGatt(): SecurityException: ${e.message}")
            throw e
        } catch (e: Exception) {
            gatt = null
            listenerLog("GATT connectGatt(): ${e.javaClass.simpleName}: ${e.message}")
            throw e
        }
    }

    /** Enables notifications for the supplied model profile using the Android-version-appropriate API. */
    fun enableNotifications(g: BluetoothGatt, profile: BraceletDeviceProfile): Boolean {
        return try {
            val characteristic = g.getService(profile.serviceUuid)?.getCharacteristic(profile.notifyCharacteristicUuid)
            if (characteristic == null) {
                listenerLog("${profile.displayName}: notify characteristic ${profile.notifyCharacteristicUuid} not found; subscription skipped")
                return false
            }
            if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0) {
                listenerLog("${profile.displayName}: ${profile.notifyCharacteristicUuid} does not declare NOTIFY; subscription skipped")
                return false
            }
            val descriptor = characteristic.getDescriptor(CCCD_UUID)
            if (descriptor == null) {
                listenerLog("${profile.displayName}: CCCD 0x2902 is missing")
                return false
            }
            val localEnabled = g.setCharacteristicNotification(characteristic, true)
            listenerLog("${profile.notifyCharacteristicUuid}: local notification enablement=$localEnabled")
            if (!localEnabled) return false
            val result = if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                if (g.writeDescriptor(descriptor)) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE
            }
            listenerLog("${profile.notifyCharacteristicUuid}: CCCD 0x2902 write requested, result=$result")
            result == BluetoothGatt.GATT_SUCCESS
        } catch (e: SecurityException) {
            listenerLog("${profile.notifyCharacteristicUuid}: permission missing during notification subscription: ${e.message}")
            listener.onGattPermissionLost(g, "enableNotifications")
            false
        } catch (e: Exception) {
            listenerLog("${profile.notifyCharacteristicUuid}: failed to enable notifications ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    /** Backward-compatible FT-10C entry point; protocol behavior is unchanged. */
    fun enableFt10cNotifications(g: BluetoothGatt): Boolean =
        enableNotifications(g, Ft10cDeviceProfile)

    @Synchronized
    fun disconnectAndClose() {
        val old = gatt
        disconnectIntent = "disconnectAndClose()"
        disconnectIntentAtMs = System.currentTimeMillis()
        listenerLog("BLE LIFECYCLE disconnectAndClose requested: device=${old?.let(::safeAddress) ?: "none"}, caller=${callerTrace()}")
        gatt = null
        old?.let { listener.onGattClosed(it) }
        try {
            old?.disconnect()
        } catch (e: SecurityException) {
            listenerLog("BLE LIFECYCLE disconnect() permission denied: ${e.message}")
        } catch (e: Exception) {
            listenerLog("BLE LIFECYCLE disconnect() exception=${e.javaClass.simpleName}:${e.message}")
        }
        try {
            old?.close()
        } catch (e: SecurityException) {
            listenerLog("BLE LIFECYCLE close() permission denied: ${e.message}")
        } catch (e: Exception) {
            listenerLog("BLE LIFECYCLE close() exception=${e.javaClass.simpleName}:${e.message}")
        }
    }

    @Synchronized
    fun close() {
        val old = gatt
        disconnectIntent = "close() (no disconnect call)"
        disconnectIntentAtMs = System.currentTimeMillis()
        listenerLog("BLE LIFECYCLE close requested: device=${old?.let(::safeAddress) ?: "none"}, caller=${callerTrace()}")
        gatt = null
        old?.let { listener.onGattClosed(it) }
        try {
            old?.close()
        } catch (e: SecurityException) {
            listenerLog("BLE LIFECYCLE close() permission denied: ${e.message}")
        } catch (e: Exception) {
            listenerLog("BLE LIFECYCLE close() exception=${e.javaClass.simpleName}:${e.message}")
        }
    }

    private fun safeAddress(g: BluetoothGatt): String = try { g.device.address } catch (_: SecurityException) { "<address permission denied>" } catch (_: Exception) { "<address unavailable>" }

    private fun closeIfCurrent(g: BluetoothGatt, reason: String) {
        synchronized(this) {
            if (gatt === g) {
                listenerLog("BLE LIFECYCLE closeIfCurrent: reason=$reason, device=${safeAddress(g)}, caller=${callerTrace()}")
                gatt = null
                listener.onGattClosed(g)
                try {
                    g.close()
                } catch (e: SecurityException) {
                    listenerLog("BLE LIFECYCLE closeIfCurrent permission denied: ${e.message}")
                } catch (e: Exception) {
                    listenerLog("BLE LIFECYCLE closeIfCurrent exception=${e.javaClass.simpleName}:${e.message}")
                }
            } else {
                listenerLog("BLE LIFECYCLE closeIfCurrent skipped: not-current GATT, reason=$reason, identity=${System.identityHashCode(g)}")
            }
        }
    }

    private fun recordEvent(event: String) { lastGattEvent = event; lastGattEventAtMs = System.currentTimeMillis() }

    private fun callerTrace(): String = Thread.currentThread().stackTrace
        .drop(3).take(6).joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }

    private fun statusNameForDiagnostics(status: Int): String = when (status) {
        BluetoothGatt.GATT_SUCCESS -> "GATT_SUCCESS"
        BluetoothGatt.GATT_FAILURE -> "GATT_FAILURE"
        8 -> "CONNECTION_TIMEOUT (8)"
        19 -> "REMOTE_TERMINATED (19)"
        22 -> "LOCAL_TERMINATED (22)"
        133 -> "GATT_ERROR_133"
        else -> "STATUS_$status"
    }

    // Logging is injected as a tiny callback to avoid coupling this BLE component to Activity/UI.
    private var logSink: ((String) -> Unit)? = null
    fun setLogSink(sink: (String) -> Unit) { logSink = sink }
    private fun listenerLog(message: String) { logSink?.invoke(message) }

    companion object {
        val FT10C_SERVICE_UUID: UUID = Ft10cDeviceProfile.serviceUuid
        val FT10C_NOTIFY_UUID: UUID = Ft10cDeviceProfile.notifyCharacteristicUuid
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
