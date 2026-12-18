package org.ft10csync.app.ble

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import org.ft10csync.app.AppCore
import org.ft10csync.app.StepProfile
import org.ft10csync.app.alarm.Ft10cAlarmPacketEncoder
import org.ft10csync.app.alarm.Ft10cAlarmDates
import org.ft10csync.app.alarm.Ft10cAlarmRepository
import org.ft10csync.app.device.BraceletDeviceProfile
import org.ft10csync.app.device.Ft10cDeviceProfile
import java.util.UUID

/**
 * AppCore-owned owner of one FT-10C BLE session and its serialized command path.
 * It is constructed with application context and is retained by AppCore, never by an
 * Activity. UI-facing effects are published as immutable BleUiEvents.
 */
internal class Ft10cBleSessionRuntime(
    context: Context,
    private val handler: Handler,
    private val core: AppCore
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val alarmRepository = Ft10cAlarmRepository(appContext)
    private val oneShotExpiryRunnable = Runnable { sendStoredAlarms("one-shot-expired") }
    @Volatile private var activeDeviceProfile: BraceletDeviceProfile? = null
    private var firmwareVersionRequestedGatt: BluetoothGatt? = null
    private var firmwareVersionPendingGatt: BluetoothGatt? = null
    private val alarmSyncCoordinatorDelegate = lazy {
        org.ft10csync.app.alarm.Ft10cAlarmSyncCoordinator(
            handler = handler,
            send = { alarm, completion ->
                val weekday = (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
                val packet = Ft10cAlarmPacketEncoder.encode(alarm, weekday)
                val hex = packet.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
                if (alarm.isOneShot) {
                    log("ALARM ${alarm.slot}: one-shot date=${alarm.oneShotDate ?: "unknown"}; weekdayMask=${Ft10cAlarmPacketEncoder.effectiveWeekdayMask(alarm, weekday).toString(16).uppercase()}")
                }
                log("ALARM ${alarm.slot}: outgoing packet [$hex]")
                commandChannel.enqueue(
                    name = "ALARM_${alarm.slot}",
                    packet = packet,
                    onCompleted = completion
                )
            },
            logger = ::log
        )
    }
    private val alarmSyncCoordinator by alarmSyncCoordinatorDelegate
    private val commandExecutionState get() = core.commandExecutionState
    private val connectedAddress: String? get() = core.bleConnectionState.connectedAddress
    private val gatt: BluetoothGatt? get() = if (deviceManagerDelegate.isInitialized()) deviceManager.gatt else null

    private val transportLifecycleCoordinator: Ft10cTransportLifecycleCoordinator by lazy {
        Ft10cTransportLifecycleCoordinator(
            cancelProfileRetry = { if (commandOperationsDelegate.isInitialized()) commandOperations.cancelProfile() },
            cancelTimeRetry = { if (commandOperationsDelegate.isInitialized()) commandOperations.cancelTime() },
            cancelHistoryRetry = { if (commandOperationsDelegate.isInitialized()) commandOperations.cancelHistory() },
            cancelVitalHistoryRetry = { if (commandOperationsDelegate.isInitialized()) commandOperations.cancelVitalHistory() },
            cancelGattCommands = { reason -> if (commandChannelDelegate.isInitialized()) commandChannel.cancelAll(reason) },
            cancelConnectionTimeouts = { if (connectionCoordinatorDelegate.isInitialized()) connectionCoordinator.cancelPendingWorkflow() },
            closeGatt = { if (deviceManagerDelegate.isInitialized()) deviceManager.disconnectAndClose() }
        )
    }

    private val connectionCoordinatorDelegate = lazy {
        Ft10cConnectionCoordinator(
            handler = handler,
            transport = deviceManager,
            isConnected = { address -> connectedAddress == address },
            logger = ::log,
            events = core.bleUiEvents,
            listener = object : Ft10cConnectionCoordinator.Listener {
                override fun onBeforeConnect() {
                    connectedAddress?.let { core.bleUiEvents.dispatch(BleUiEvent.GattDisconnected(it)) }
                    transportLifecycleCoordinator.onBeforeConnect()
                    core.sessionLifecycleCoordinator.onBeforeConnect()
                    activeDeviceProfile = null
                    firmwareVersionRequestedGatt = null
                    firmwareVersionPendingGatt = null
                    permissionLossGatt = null
                }
                override fun onBeforeDisconnect(reason: String) {
                    transportLifecycleCoordinator.onBeforeDisconnect(reason)
                    activeDeviceProfile = null
                    firmwareVersionPendingGatt = null
                    firmwareVersionRequestedGatt = null
                    handler.removeCallbacks(oneShotExpiryRunnable)
                    if (alarmSyncCoordinatorDelegate.isInitialized()) alarmSyncCoordinator.onDisconnected()
                    core.sessionLifecycleCoordinator.onDisconnected()
                }
            }
        )
    }
    private val connectionCoordinator: Ft10cConnectionCoordinator by connectionCoordinatorDelegate

    private val gattCallbackRouter: Ft10cGattCallbackRouter by lazy {
        Ft10cGattCallbackRouter(
            sessionEvents = gattSessionEventHandler,
            writeEvents = commandChannel.writeEventHandler,
            onServicesDiscovered = { status -> connectionCoordinator.onServicesDiscovered(status) },
            onPermissionLost = ::handleGattPermissionLost
        )
    }

    private val deviceManagerDelegate = lazy {
        Ft10cBleSessionController(appContext, gattCallbackRouter, core.bleConnectionState).also { it.setLogSink(::log) }
    }
    private val deviceManager: Ft10cBleSessionController by deviceManagerDelegate

    private val gattSessionEventHandler: Ft10cGattSessionEventHandler by lazy {
        Ft10cGattSessionEventHandler(
            profileRegistry = core.deviceProfileRegistry,
            timeServiceUuid = FT10C_SERVICE_UUID,
            timeWriteCharacteristicUuid = FT10C_TIME_WRITE_UUID,
            addressOf = { safeAddress(it.device) ?: "<unknown>" },
            statusName = ::gattStatusName,
            stateName = ::gattStateName,
            properties = ::properties,
            logger = ::log,
            uiEvents = core.bleUiEvents,
            markUnknown = { address -> deviceManager.markUnknown(address) },
            markReady = { address, modelId -> deviceManager.markReady(address, modelId) },
            enableNotifications = { current, profile -> deviceManager.enableNotifications(current, profile) },
            onConnected = { current ->
                activeDeviceProfile = null
                firmwareVersionRequestedGatt = null
                firmwareVersionPendingGatt = null
                connectionCoordinator.onConnected()
                if (commandChannelDelegate.isInitialized()) commandChannel.resetForNewConnection()
                core.historyCoordinator.onConnected()
                core.vitalHistoryCoordinator.onConnected()
                core.timeSyncState.resetAutomaticSyncAttempt()
                log("GATT device=${safeAddress(current.device)}: connected. Discovering services…")
            },
            onDisconnected = { current ->
                connectionCoordinator.onDisconnected()
                activeDeviceProfile = null
                if (firmwareVersionPendingGatt === current) firmwareVersionPendingGatt = null
                if (firmwareVersionRequestedGatt === current) firmwareVersionRequestedGatt = null
                handler.removeCallbacks(oneShotExpiryRunnable)
                if (alarmSyncCoordinatorDelegate.isInitialized()) alarmSyncCoordinator.onDisconnected()
                transportLifecycleCoordinator.onGattDisconnected()
                core.sessionLifecycleCoordinator.onDisconnected()
                log("GATT device=${safeAddress(current.device)}: connection closed")
            },
            onUnknownProfile = { current ->
                activeDeviceProfile = null
                val address = safeAddress(current.device) ?: "<unknown>"
                log("GATT: device $address is not a supported JetSport FT-10C; closing connection")
                deviceManager.failAndClose(address, "unsupported GATT profile")
                transportLifecycleCoordinator.onUnsupportedDevice()
            },
            onMatchedProfile = { current, profile, _, timeWriteAvailable ->
                activeDeviceProfile = profile
                requestFirmwareVersion(current)
                core.syncCoordinator.scheduleConnectionWorkflow(
                    isCurrentConnection = { connectedAddress != null && gatt === current },
                    automaticTimeSyncEnabled = { core.timeSyncState.automaticMode && timeWriteAvailable },
                    automaticTimeSyncAlreadyAttempted = { core.timeSyncState.isAutomaticSyncAttempted() },
                    onProfile = { sendProfile("connect") },
                    onAutomaticTimeSync = {
                        log("AUTO TIME SYNC: starting after profile transfer")
                        syncTime(automatic = true)
                    },
                    onHistory = { requestHistory("connect", force = true) },
                    onBattery = { requestBattery(force = true) }
                )
                // Restore locally configured alarms after the FT-10C profile is confirmed.
                // Writes are serialized by the same GATT command channel as other commands.
                sendStoredAlarms("connect")
            },
            onNotification = { current, characteristicUuid, value ->
                if (characteristicUuid == activeDeviceProfile?.notifyCharacteristicUuid &&
                    firmwareVersionPendingGatt === current &&
                    (value.firstOrNull()?.toInt()?.and(0xFF) == 0xA1)
                ) {
                    firmwareVersionPendingGatt = null
                    val version = Ft10cFirmwareVersion.decode(value)
                    if (version != null) {
                        log("FIRMWARE VERSION: $version")
                    } else {
                        log("FIRMWARE VERSION: rejected malformed A1 response (length=${value.size}; expected A1 + 1..32 printable ASCII bytes)")
                    }
                } else {
                    core.notificationCoordinator.handle(characteristicUuid, value)
                }
            },
            isCurrentGatt = { current -> deviceManager.gatt === current },
            onGattPermissionLost = ::handleGattPermissionLost
        )
    }

    /**
     * Requests the bracelet firmware version once per confirmed GATT session.
     * The request is serialized with all other FT-10C writes and is issued only
     * after the notification CCCD has been confirmed by the session handler.
     */
    private fun requestFirmwareVersion(current: BluetoothGatt) {
        if (firmwareVersionRequestedGatt === current) return
        if (gatt !== current || connectedAddress == null) return

        firmwareVersionRequestedGatt = current
        firmwareVersionPendingGatt = current
        log("FIRMWARE VERSION: requesting version with A1")
        commandChannel.enqueue(
            name = "FIRMWARE_VERSION",
            packet = byteArrayOf(0xA1.toByte()),
            onCompleted = { status, timedOut ->
                if (status != BluetoothGatt.GATT_SUCCESS || timedOut) {
                    if (firmwareVersionPendingGatt === current) firmwareVersionPendingGatt = null
                    log("FIRMWARE VERSION: A1 write ${if (timedOut) "callback timed out" else "failed (status=$status)"}")
                }
            }
        )
    }

    private val commandChannelDelegate = lazy {
        Ft10cGattCommandChannel(
            gattProvider = { gatt },
            // activeDeviceProfile is assigned only after the matching CCCD write succeeds.
            isSessionReady = {
                connectedAddress != null && gatt != null &&
                    activeDeviceProfile?.modelId == Ft10cDeviceProfile.modelId
            },
            scheduler = HandlerFt10cQueueScheduler(handler),
            callbackHandler = handler,
            serviceUuid = FT10C_SERVICE_UUID,
            characteristicUuid = FT10C_TIME_WRITE_UUID,
            logger = ::log,
            addressOf = { safeAddress(it.device) },
            onGattPermissionLost = ::handleGattPermissionLost
        )
    }
    private val commandChannel: Ft10cGattCommandChannel by commandChannelDelegate

    private val commandOperationsDelegate = lazy {
        Ft10cCommandOperations(
            handler = handler,
            gattProvider = { gatt },
            isCurrentConnection = { candidate -> connectedAddress != null && gatt === candidate },
            hasBlePermissions = ::hasBlePermissions,
            requestBlePermissions = { core.bleUiEvents.dispatch(BleUiEvent.BlePermissionsRequired) },
            isFt10cProfileConfirmed = { activeDeviceProfile?.modelId == Ft10cDeviceProfile.modelId },
            profileIsBusy = { commandExecutionState.isBusy || core.timeSyncState.writePending || core.historyCoordinator.isInFlight || core.vitalHistoryCoordinator.isActive },
            timeIsBusy = { commandExecutionState.isBusy || core.historyCoordinator.isInFlight || core.vitalHistoryCoordinator.isActive },
            historyIsBusy = { commandExecutionState.isBusy || core.timeSyncState.writePending || core.vitalHistoryCoordinator.isActive },
            batteryIsBusy = { commandChannel.isBusy || core.timeSyncState.writePending || core.historyCoordinator.isInFlight || core.vitalHistoryCoordinator.isActive || commandExecutionState.isBusy },
            profileProvider = {
                val profile = core.userProfileRepository.load()
                StepProfile(profile.heightCm, profile.weightKg, profile.isMale, profile.ageYears, profile.stepGoal)
            },
            deviceSettingsProvider = {
                org.ft10csync.app.Ft10cDeviceSettings(
                    screenTimeoutSeconds = core.settingsRepository.deviceScreenTimeoutSeconds,
                    raiseToWake = core.settingsRepository.deviceRaiseToWake,
                    timeFormat = core.settingsRepository.deviceTimeFormat,
                    measurementSystem = core.settingsRepository.deviceMeasurementSystem
                )
            },
            timeSyncState = core.timeSyncState,
            historyCoordinator = core.historyCoordinator,
            batteryCoordinator = core.batteryCoordinator,
            notificationCoordinator = core.notificationCoordinator,
            commandExecutionState = commandExecutionState,
            commandChannel = commandChannel,
            serviceUuid = FT10C_SERVICE_UUID,
            characteristicUuid = FT10C_TIME_WRITE_UUID,
            onCommandCompleted = ::onCommandCompleted,
            onTimeStatus = { core.bleUiEvents.dispatch(BleUiEvent.TimeSyncStatus(it)) },
            onCanSyncTimeChanged = { core.bleUiEvents.dispatch(BleUiEvent.CanSyncTimeChanged(it)) },
            logger = ::log,
            onGattPermissionLost = ::handleGattPermissionLost
        )
    }
    private val commandOperations: Ft10cCommandOperations by commandOperationsDelegate

    init {
        core.notificationCoordinator.setVitalHistoryRequestHandler(commandOperations::requestVitalHistory)
    }

    val hasGatt: Boolean get() = gatt != null
    val isConnected: Boolean get() = connectedAddress != null && gatt != null

    fun connect(device: BluetoothDevice, address: String) = connectionCoordinator.connect(device, address)
    fun disconnect(reason: String) = connectionCoordinator.disconnect(reason)
    fun sendProfile(trigger: String) = commandOperations.sendProfile(trigger)
    fun syncTime(automatic: Boolean = false) = commandOperations.syncTime(automatic)

    fun requestHistory(trigger: String, force: Boolean = false) = commandOperations.requestHistory(trigger, force)
    fun requestBattery(force: Boolean = false) = commandOperations.requestBattery(force)
    fun sendStoredAlarms(trigger: String) {
        if (connectedAddress == null || gatt == null || !hasBlePermissions()) {
            log("ALARMS: $trigger sync skipped; no active FT-10C connection or BLE permissions")
            return
        }
        val dueBeforeExpiry = alarmRepository.loadAll().filter { Ft10cAlarmDates.isDue(it) }.map { it.slot }
        val alarms = alarmRepository.expireDueOneShots()
        if (dueBeforeExpiry.isNotEmpty()) log("ALARMS: expired one-shot slots ${dueBeforeExpiry.joinToString(",")}; sending disabled state")
        if (trigger == "connect") alarmSyncCoordinator.onConnectionRestore(alarms)
        else alarmSyncCoordinator.onSettingsChanged(alarms)
        scheduleNextOneShotExpiry(alarms)
    }

    /** Keep one-shot expiry active in the BLE foreground service even when the Activity is backgrounded. */
    private fun scheduleNextOneShotExpiry(alarms: List<org.ft10csync.app.alarm.Ft10cAlarm>) {
        handler.removeCallbacks(oneShotExpiryRunnable)
        if (!isConnected) return
        val now = System.currentTimeMillis()
        val nextDue = alarms.asSequence()
            .filter { it.enabled && it.isOneShot }
            .mapNotNull { Ft10cAlarmDates.scheduledAtMillis(it) }
            .filter { it > now }
            .minOrNull() ?: return
        handler.postDelayed(oneShotExpiryRunnable, (nextDue - now).coerceAtLeast(1L))
    }
    fun cancelHistory() { if (commandOperationsDelegate.isInitialized()) commandOperations.cancelHistory() }

    private var permissionLossGatt: BluetoothGatt? = null

    /** Retires only the GATT instance that actually lost its Android Bluetooth permission. */
    private fun handleGattPermissionLost(current: BluetoothGatt, operation: String) {
        val action = {
            if (deviceManagerDelegate.isInitialized() && deviceManager.gatt === current) {
                if (permissionLossGatt !== current) {
                    permissionLossGatt = current
                    val address = safeAddress(current.device) ?: connectedAddress ?: "<unknown>"
                    log("BLE PERMISSION LOST: operation=$operation; device=$address; gattIdentity=${System.identityHashCode(current)}; retiring current session")
                    if (connectionCoordinatorDelegate.isInitialized()) connectionCoordinator.cancelPendingWorkflow()
                    handler.removeCallbacks(oneShotExpiryRunnable)
                    if (alarmSyncCoordinatorDelegate.isInitialized()) alarmSyncCoordinator.onDisconnected()
                    activeDeviceProfile = null
                    if (firmwareVersionPendingGatt === current) firmwareVersionPendingGatt = null
                    if (firmwareVersionRequestedGatt === current) firmwareVersionRequestedGatt = null
                    transportLifecycleCoordinator.onGattDisconnected()
                    deviceManager.failAndClose(address, "Bluetooth permission lost during $operation")
                    core.sessionLifecycleCoordinator.onDisconnected()
                    core.bleUiEvents.dispatch(BleUiEvent.GattPermissionLost(address, operation))
                }
            } else {
                log("BLE PERMISSION LOST: ignored stale GATT callback; operation=$operation; gattIdentity=${System.identityHashCode(current)}")
            }
        }
        if (android.os.Looper.myLooper() === handler.looper) action() else handler.post(action)
    }

    private fun onCommandCompleted(name: String, status: Int, timedOut: Boolean) {
        commandExecutionState.clearIfMatches(name)
        when (name) {
            "PROFILE" -> log("PROFILE A9: ${if (timedOut) "BLE callback timeout" else "BLE write callback status=$status"}; bracelet-side application is confirmed separately by A9 00")
            "DISPLAY_PREFS" -> log("DISPLAY PREFS A0: ${if (timedOut) "BLE callback timeout" else "BLE write callback status=$status"}")
            "TIME" -> {
                core.timeSyncState.markWriteCompleted()
                core.bleUiEvents.dispatch(BleUiEvent.TimeWriteCompleted(status, timedOut, connectedAddress != null))
            }
            "BATTERY" -> log(if (timedOut) "BATTERY A2: BLE callback timeout; A2 notification may still arrive" else "BATTERY A2 write callback: status=$status; waiting for A2 notification")
            "HISTORY" -> log(if (timedOut) "STEP HISTORY: BLE write callback timeout; waiting for/checking B2 response" else "STEP HISTORY: BLE write callback status=$status")
            "VITAL_HR", "VITAL_BP" -> log("$name BLE write callback: ${if (timedOut) "timeout" else "status=$status"}; waiting for protocol response")
        }
    }

    private fun hasBlePermissions(): Boolean = when {
        Build.VERSION.SDK_INT >= 31 ->
            appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                appContext.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        Build.VERSION.SDK_INT >= 29 ->
            appContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        else ->
            appContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                appContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun log(message: String) = core.appendTechnicalLog(message)
    private fun safeAddress(device: BluetoothDevice): String? = try { device.address } catch (_: SecurityException) { null }
    private fun gattStateName(state: Int): String = when (state) {
        android.bluetooth.BluetoothProfile.STATE_CONNECTED -> "CONNECTED"
        android.bluetooth.BluetoothProfile.STATE_CONNECTING -> "CONNECTING"
        android.bluetooth.BluetoothProfile.STATE_DISCONNECTED -> "DISCONNECTED"
        android.bluetooth.BluetoothProfile.STATE_DISCONNECTING -> "DISCONNECTING"
        else -> "UNKNOWN"
    }
    private fun gattStatusName(status: Int): String = when (status) {
        BluetoothGatt.GATT_SUCCESS -> "GATT_SUCCESS"
        8 -> "GATT_CONN_TIMEOUT"
        19 -> "GATT_CONN_TERMINATE_PEER_USER"
        22 -> "GATT_CONN_TERMINATE_LOCAL_HOST"
        133 -> "GATT_ERROR (133)"
        else -> "status=$status"
    }
    private fun properties(value: Int): String = buildList {
        if (value and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("READ")
        if (value and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("WRITE")
        if (value and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("WRITE_NO_RESPONSE")
        if (value and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("NOTIFY")
        if (value and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("INDICATE")
    }.joinToString("|")

    override fun close() {
        activeDeviceProfile = null
        firmwareVersionPendingGatt = null
        firmwareVersionRequestedGatt = null
        transportLifecycleCoordinator.onRuntimeClose("application runtime closed")
        core.sessionLifecycleCoordinator.onDisconnected()
        core.bleConnectionState.disconnected()
    }

    companion object {
        private val FT10C_SERVICE_UUID: UUID = Ft10cDeviceProfile.serviceUuid
        private val FT10C_TIME_WRITE_UUID: UUID = Ft10cDeviceProfile.writeCharacteristicUuid
    }
}
