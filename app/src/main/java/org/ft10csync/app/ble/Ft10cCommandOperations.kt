package org.ft10csync.app.ble

import android.bluetooth.BluetoothGatt
import android.os.Handler
import org.ft10csync.app.StepProfile
import org.ft10csync.app.Ft10cDeviceSettings
import org.ft10csync.app.sync.Ft10cBatteryCoordinator
import org.ft10csync.app.sync.Ft10cHistoryCoordinator
import org.ft10csync.app.sync.Ft10cTimeSyncState
import org.ft10csync.app.sync.Ft10cVitalHistoryCoordinator
import java.util.UUID

/**
 * Composition boundary for all FT-10C outbound command workflows.
 *
 * The individual coordinators retain their protocol and retry policies; this class
 * owns their construction and exposes five operations plus their cancellation hooks.
 * Ft10cBleSessionRuntime supplies GATT/session facts and UI-event callbacks.
 */
internal class Ft10cCommandOperations(
    handler: Handler,
    gattProvider: () -> BluetoothGatt?,
    isCurrentConnection: (BluetoothGatt) -> Boolean,
    hasBlePermissions: () -> Boolean,
    requestBlePermissions: () -> Unit,
    isFt10cProfileConfirmed: () -> Boolean,
    profileIsBusy: () -> Boolean,
    timeIsBusy: () -> Boolean,
    historyIsBusy: () -> Boolean,
    batteryIsBusy: () -> Boolean,
    profileProvider: () -> StepProfile,
    deviceSettingsProvider: () -> Ft10cDeviceSettings,
    timeSyncState: Ft10cTimeSyncState,
    historyCoordinator: Ft10cHistoryCoordinator,
    batteryCoordinator: Ft10cBatteryCoordinator,
    notificationCoordinator: Ft10cNotificationCoordinator,
    commandExecutionState: Ft10cCommandExecutionState,
    commandChannel: Ft10cGattCommandChannel,
    serviceUuid: UUID,
    characteristicUuid: UUID,
    onCommandCompleted: (String, Int, Boolean) -> Unit,
    onTimeStatus: (String) -> Unit,
    onCanSyncTimeChanged: (Boolean) -> Unit,
    logger: (String) -> Unit,
    onGattPermissionLost: (BluetoothGatt, String) -> Unit = { _, _ -> }
) {
    private val profile = Ft10cProfileCommandCoordinator(
        handler = handler,
        gattProvider = gattProvider,
        isCurrentConnection = isCurrentConnection,
        hasBlePermissions = hasBlePermissions,
        isFt10cProfileConfirmed = isFt10cProfileConfirmed,
        isOtherWorkflowBusy = profileIsBusy,
        profileProvider = profileProvider,
        deviceSettingsProvider = deviceSettingsProvider,
        commandChannel = commandChannel,
        serviceUuid = serviceUuid,
        characteristicUuid = characteristicUuid,
        setPendingWriteKind = commandExecutionState::markStarted,
        onCommandCompleted = onCommandCompleted,
        logger = logger,
        onGattPermissionLost = onGattPermissionLost
    )

    private val time = Ft10cTimeCommandCoordinator(
        handler = handler,
        gattProvider = gattProvider,
        isCurrentConnection = isCurrentConnection,
        hasBlePermissions = hasBlePermissions,
        requestBlePermissions = requestBlePermissions,
        isFt10cProfileConfirmed = isFt10cProfileConfirmed,
        isOtherWorkflowBusy = timeIsBusy,
        timeSyncState = timeSyncState,
        commandChannel = commandChannel,
        serviceUuid = serviceUuid,
        characteristicUuid = characteristicUuid,
        setPendingWriteKind = commandExecutionState::markStarted,
        onCommandCompleted = onCommandCompleted,
        onStatus = onTimeStatus,
        onCanSyncTimeChanged = onCanSyncTimeChanged,
        logger = logger,
        onGattPermissionLost = onGattPermissionLost
    )

    private val history = Ft10cHistoryCommandCoordinator(
        handler = handler,
        gattProvider = gattProvider,
        isCurrentConnection = isCurrentConnection,
        hasBlePermissions = hasBlePermissions,
        isBusy = historyIsBusy,
        historyCoordinator = historyCoordinator,
        notificationCoordinator = notificationCoordinator,
        commandChannel = commandChannel,
        serviceUuid = serviceUuid,
        characteristicUuid = characteristicUuid,
        setPendingWriteKind = commandExecutionState::markStarted,
        onCommandCompleted = onCommandCompleted,
        logger = logger,
        onGattPermissionLost = onGattPermissionLost
    )

    private val vitalHistory = Ft10cVitalHistoryCommandCoordinator(
        handler = handler,
        gattProvider = gattProvider,
        isCurrentConnection = isCurrentConnection,
        hasBlePermissions = hasBlePermissions,
        isBusy = { profileIsBusy() || timeIsBusy() || historyIsBusy() || batteryIsBusy() },
        notificationCoordinator = notificationCoordinator,
        commandChannel = commandChannel,
        serviceUuid = serviceUuid,
        characteristicUuid = characteristicUuid,
        setPendingWriteKind = commandExecutionState::markStarted,
        onCommandCompleted = onCommandCompleted,
        logger = logger,
        onGattPermissionLost = onGattPermissionLost
    )

    private val battery = Ft10cBatteryCommandCoordinator(
        gattProvider = gattProvider,
        isCurrentConnection = isCurrentConnection,
        hasBlePermissions = hasBlePermissions,
        isBusy = batteryIsBusy,
        batteryCoordinator = batteryCoordinator,
        commandChannel = commandChannel,
        serviceUuid = serviceUuid,
        characteristicUuid = characteristicUuid,
        setPendingWriteKind = commandExecutionState::markStarted,
        onCommandCompleted = onCommandCompleted,
        logger = logger,
        onGattPermissionLost = onGattPermissionLost
    )

    fun sendProfile(trigger: String) = profile.send(trigger)
    fun syncTime(automatic: Boolean = false) = time.sync(automatic)
    fun requestHistory(trigger: String, force: Boolean = false) = history.request(trigger, force)
    fun requestBattery(force: Boolean = false) = battery.request(force)
    fun requestVitalHistory(stream: Ft10cVitalHistoryCoordinator.Stream) = vitalHistory.request(stream)

    fun cancelProfile() = profile.cancelPending()
    fun cancelTime() = time.cancelPending()
    fun cancelHistory() = history.cancelPending()
    fun cancelVitalHistory() = vitalHistory.cancelPending()
}
