package org.ft10csync.app

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.app.Activity
import android.media.RingtoneManager
import android.net.Uri
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.RadioButton
import android.widget.LinearLayout
import android.widget.TextView
import android.view.View
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import org.ft10csync.app.presentation.JetSportComposeHost
import org.ft10csync.app.alarm.Ft10cAlarmRepository
import org.ft10csync.app.alarm.Ft10cAlarm
import org.ft10csync.app.presentation.JetSportTheme
import org.ft10csync.app.data.SettingsRepository
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import org.ft10csync.app.ble.Ft10cScanCoordinator
import org.ft10csync.app.ble.BluetoothStateMonitor
import org.ft10csync.app.ble.BleUiEvent
import org.ft10csync.app.ble.BleConnectionStateStore
import org.ft10csync.app.presentation.AppAction
import org.ft10csync.app.presentation.AppActionCoordinator
import org.ft10csync.app.presentation.DashboardViewModel
import org.ft10csync.app.presentation.DashboardScreenController
import org.ft10csync.app.presentation.HistoryViewModel
import org.ft10csync.app.presentation.ScreenLifecycleCoordinator
import org.ft10csync.app.presentation.ScreenStateStore
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

class MainActivity : ComponentActivity() {
    private val devices = linkedMapOf<String, BluetoothDevice>()
    private val deviceListStateStore = org.ft10csync.app.presentation.DeviceListStateStore()
    private var pendingExportLogContent: String? = null
    private val exportLogRequestCode = 7401
    private var connectionWarningText by mutableStateOf<String?>(null)
    private var todayComposeState by mutableStateOf<org.ft10csync.app.presentation.TodayScreenState?>(null)
    private var historyComposeState by mutableStateOf(org.ft10csync.app.presentation.HistoryUiState())
    private var deviceComposeState by mutableStateOf(org.ft10csync.app.presentation.DeviceUiState())
    private lateinit var screenLifecycle: ScreenLifecycleCoordinator
    private var appLanguage by mutableStateOf("ru")
    private var appDarkTheme by mutableStateOf(false)
    private var appDateFormat by mutableStateOf("DMY")
    private var appTimeFormat by mutableStateOf("H24")
    private var appDeviceSettings by mutableStateOf(Ft10cDeviceSettings())
    private var appStepGoal by mutableIntStateOf(org.ft10csync.app.Ft10cStepGoalScale.DEFAULT_STEPS)
    private var phoneFinderAlertActive by mutableStateOf(false)
    private var phoneFinderSoundEnabled by mutableStateOf(true)
    private var phoneFinderVibrationEnabled by mutableStateOf(true)
    private var phoneFinderRingtoneLabel by mutableStateOf("System default")
    private val phoneFinderRingtonePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val picked: Uri? = getPickedRingtoneUri(data)
            settingsRepository.phoneFinderRingtoneUri = picked?.toString() ?: "__SILENT__"
            refreshPhoneFinderRingtoneLabel()
            log("PHONE FINDER: ringtone selection updated (${phoneFinderRingtoneLabel})")
        }
    }
    private lateinit var dashboardViewModel: DashboardViewModel
    private lateinit var dashboardController: DashboardScreenController
    private lateinit var historyViewModel: HistoryViewModel
    private lateinit var appActionCoordinator: AppActionCoordinator
    private var deviceScanning = false
    // Active bracelet day is domain state, not derived from the phone calendar.
    private var selected: BluetoothDevice? = null
    private var selectedAddress: String? = null
    // Connection lifecycle and GATT session coordination live outside Activity.
    private val bleConnectionState: BleConnectionStateStore get() = appCore.bleConnectionState
    private val connectedAddress: String? get() = bleConnectionState.connectedAddress
    // The BLE service owns AppCore lifetime; this Activity binds to and observes the shared state.
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var appCore: AppCore
    private lateinit var appCoreViewModel: AppCoreViewModel
    private var bleService: Ft10cBleForegroundService? = null
    private var serviceBound = false
    private var pendingConnectDevice: BluetoothDevice? = null
    private var pendingNotificationConnectDevice: BluetoothDevice? = null
    private val bleServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as? Ft10cBleForegroundService.LocalBinder ?: return
            val service = localBinder.service()
            bleService = service
            service.attachCore(appCore)
            appCoreViewModel.transferOwnershipToService()
            log("BLE foreground service took ownership of the runtime")
            pendingConnectDevice?.also { device ->
                pendingConnectDevice = null
                beginGattConnection(device)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            bleService = null
            log("BLE foreground service disconnected from Activity")
        }
    }
    private val alarmRepository by lazy { Ft10cAlarmRepository(this) }
    private var alarmComposeState by mutableStateOf<List<Ft10cAlarm>>(emptyList())
    private val measurementRepository get() = appCore.measurementRepository
    private val settingsRepository get() = appCore.settingsRepository
    private val userProfileRepository get() = appCore.userProfileRepository
    private val activeDayRepository get() = appCore.activeDayRepository
    private val timeSyncState get() = appCore.timeSyncState
    private val syncCoordinator get() = appCore.syncCoordinator
    private val technicalLogStore get() = appCore.technicalLogStore
    private val adapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }
    private var bluetoothUnavailableReason: String? = null
    private val bluetoothStateMonitorDelegate = lazy { BluetoothStateMonitor(this, ::onBluetoothAdapterAvailabilityChanged, ::log) }
    private val bluetoothStateMonitor: BluetoothStateMonitor by bluetoothStateMonitorDelegate

    // The registry currently contains FT-10C only. Other models can be added
    // without changing the common scanner or enabling unverified commands.
    private val deviceProfileRegistry get() = appCore.deviceProfileRegistry

    private val scanCoordinatorDelegate = lazy {
        Ft10cScanCoordinator(
            adapter = adapter ?: error("BluetoothAdapter is unavailable"),
            handler = handler,
            profileRegistry = deviceProfileRegistry,
            listener = object : Ft10cScanCoordinator.Listener {
                override fun onDeviceFound(device: BluetoothDevice, address: String, name: String, rssi: Int) {
                    devices[address] = device
                    if (selectedAddress == address) selected = device
                    runOnUiThread { showOrUpdateDevice(address, name, rssi) }
                }

                override fun onLog(message: String) = log(message)

                override fun onScanStateChanged(scanning: Boolean) {
                    runOnUiThread {
                        deviceScanning = scanning
                        publishDeviceComposeState(scanningOverride = scanning)
                    }
                }

            }
        )
    }
    private val scanCoordinator: Ft10cScanCoordinator by scanCoordinatorDelegate

    override fun onCreate(savedInstanceState: Bundle?) {
        val savedDarkTheme = getSharedPreferences("jetsport_settings", Context.MODE_PRIVATE).getBoolean("dark_theme", false)
        setTheme(if (savedDarkTheme) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(savedInstanceState)
        appCoreViewModel = ViewModelProvider(
            this,
            AppCoreViewModel.Factory(applicationContext, handler)
        )[AppCoreViewModel::class.java]
        appCore = appCoreViewModel.core
        alarmComposeState = alarmRepository.loadAll()
        appStepGoal = userProfileRepository.load().stepGoal
        refreshPhoneFinderRingtoneLabel()
        // Start as a regular started+bound service while the Activity is visible.
        // It is promoted to connectedDevice foreground mode immediately before GATT connect.
        val serviceIntent = Intent(this, Ft10cBleForegroundService::class.java)
        try {
            startService(serviceIntent)
            serviceBound = bindService(serviceIntent, bleServiceConnection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            log("Failed to start BLE service: ${e.javaClass.simpleName}: ${e.message}")
        }
        dashboardViewModel = ViewModelProvider(this, DashboardViewModel.Factory(measurementRepository))[DashboardViewModel::class.java]
        historyViewModel = ViewModelProvider(this, HistoryViewModel.Factory(measurementRepository))[HistoryViewModel::class.java]
        val screenStateStore = ScreenStateStore(
            initialTabIndex = savedInstanceState?.getInt(ScreenStateStore.STATE_ACTIVE_TAB, 0) ?: 0,
            initialHistoryExpanded = savedInstanceState?.getBoolean(ScreenStateStore.STATE_HISTORY_EXPANDED, false) ?: false
        )
        screenLifecycle = ScreenLifecycleCoordinator(
            refreshHistory = ::refreshHistory,
            stateStore = screenStateStore,
            refreshToday = ::refreshDashboard
        )
        dashboardController = DashboardScreenController(
            activeDayRepository = activeDayRepository,
            viewModel = dashboardViewModel,
            profileProvider = ::stepProfile,
            languageProvider = { appLanguage },
            timeFormatProvider = { appTimeFormat },
            logger = ::log,
            initialBatteryPercent = settingsRepository.lastBatteryPercent
        )
        appActionCoordinator = AppActionCoordinator(object : AppActionCoordinator.Handlers {
            override fun showLanguage() = showLanguageDialog()
            override fun showProfile() = showStepProfileDialog()
            override fun scan() = startScan()
            override fun connect() = connectSelected()
            override fun disconnect() = disconnectBracelet("отключено пользователем")
            override fun refreshHistory() {
                this@MainActivity.refreshHistory()
                requestStepHistory("manual")
            }
            override fun syncTime() = syncBraceletTime(automatic = false)
            override fun chooseDateTime() = chooseManualDateTime()
            override fun exportLog() = exportTechnicalLog()
            override fun selectTab(index: Int) = screenLifecycle.onTabSelected(index)
            override fun selectDevice(address: String) = this@MainActivity.selectDevice(address)
            override fun setAutomaticTimeSync(enabled: Boolean) = this@MainActivity.setTimeSyncMode(enabled)
        })
        lifecycleScope.launch {
            appCore.bleUiEvents.events.collect { event ->
                when (event) {
                    is BleUiEvent.PhoneFinderAlertChanged -> phoneFinderAlertActive = event.active
                    BleUiEvent.PhoneFinderActivated -> Unit // The foreground BLE service owns alert playback.
                    BleUiEvent.BlePermissionsRequired -> requestBlePermissions()
                    is BleUiEvent.GattPermissionLost -> {
                        refreshDeviceRows()
                        updateDeviceUiState {
                            copy(connected = false, canConnect = selected != null,
                                canSyncTime = false, canChooseDateTime = false,
                                syncStatus = localizedBleStatus("Bluetooth-разрешение отозвано. Подключение закрыто; предоставь разрешение и подключись снова."))
                        }
                        updateConnectionWarning()
                        publishDeviceComposeState()
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            requestBlePermissions()
                        }
                    }
                    is BleUiEvent.TimeSyncStatus -> {
                        updateDeviceUiState { copy(syncStatus = localizedBleStatus(event.message)) }
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.CanSyncTimeChanged -> {
                        updateDeviceUiState { copy(canSyncTime = event.enabled) }
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.TimeWriteCompleted -> {
                        updateDeviceUiState {
                            copy(
                                canSyncTime = event.connected,
                                syncStatus = when {
                                    event.timedOut -> localizedBleStatus("Нет callback BLE-записи за 5 секунд. Изменение часов не подтверждено.")
                                    event.status == BluetoothGatt.GATT_SUCCESS -> localizedBleStatus("BLE-запись времени завершена. Изменение часов браслета отдельно не подтверждено.")
                                    else -> localizedBleStatus("Ошибка BLE-записи времени: status=${event.status}")
                                }
                            )
                        }
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.GattConnected -> {
                        refreshDeviceRows()
                        updateDeviceUiState { copy(connected = true, canConnect = false) }
                        updateConnectionWarning()
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.GattDisconnected -> {
                        dashboardController.onDisconnected()
                        refreshDeviceRows()
                        updateConnectionWarning()
                        updateDeviceUiState { copy(connected = false, canConnect = selected != null,
                            canSyncTime = false, canChooseDateTime = false,
                            syncStatus = localizedBleStatus("Нет подключения к браслету")) }
                        refreshDashboard()
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.UnsupportedGattDevice -> {
                        updateDeviceUiState { copy(connected = false, canConnect = selected != null,
                            canSyncTime = false, canChooseDateTime = false,
                            syncStatus = localizedBleStatus("Это не JetSport FT-10C. Соединение закрыто; команды не отправлялись.")) }
                        refreshDeviceRows()
                        updateConnectionWarning()
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.GattSubscriptionFailed -> {
                        updateDeviceUiState {
                            copy(canSyncTime = false, canChooseDateTime = false,
                                syncStatus = localizedBleStatus("Не удалось подтвердить подписку на уведомления браслета. Переподключи устройство."))
                        }
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.GattProfileReady -> {
                        updateDeviceUiState { copy(canSyncTime = event.timeWriteAvailable,
                            canChooseDateTime = event.timeCharacteristicFound && connectedAddress != null && !timeSyncState.automaticMode,
                            syncStatus = if (event.timeWriteAvailable) {
                                if (timeSyncState.automaticMode) localizedBleStatus("FT-10C подключён. Передача профиля и синхронизация…") else localizedBleStatus("FT-10C подключён. Выбран ручной режим времени.")
                            } else localizedBleStatus("Характеристика записи времени не найдена")) }
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.GattConnectTimedOut -> {
                        refreshDeviceRows()
                        updateDeviceUiState {
                            copy(connected = false, canConnect = selected != null, canSyncTime = false, canChooseDateTime = false,
                                syncStatus = localizedBleStatus("Не удалось установить GATT-соединение: нет ответа устройства за 15 секунд"))
                        }
                        updateConnectionWarning()
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.GattServiceDiscoveryTimedOut -> {
                        refreshDeviceRows()
                        updateDeviceUiState {
                            copy(connected = false, canConnect = selected != null, canSyncTime = false, canChooseDateTime = false,
                                syncStatus = localizedBleStatus("Браслет подключён, но не ответил на запрос списка GATT-сервисов за 15 секунд"))
                        }
                        updateConnectionWarning()
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.GattServiceDiscoveryFailed -> {
                        refreshDeviceRows()
                        updateDeviceUiState {
                            copy(connected = false, canConnect = selected != null, canSyncTime = false, canChooseDateTime = false,
                                syncStatus = localizedBleStatus("Не удалось получить GATT-сервисы браслета (status=${event.status})"))
                        }
                        updateConnectionWarning()
                        publishDeviceComposeState()
                    }
                    is BleUiEvent.LiveDayChanged -> dashboardController.onLivePacket(event.dayKey)
                    is BleUiEvent.LiveStepsChanged -> {
                        dashboardController.updateStepHistoryStatus("last_hour", event.count)
                        refreshDashboard()
                        refreshHistory()
                    }
                    is BleUiEvent.HistoryProgress -> dashboardController.updateStepHistoryStatus("receiving", event.receivedRecords)
                    is BleUiEvent.HistoryCommitted -> {
                        refreshDashboard()
                        refreshHistory()
                        dashboardController.updateStepHistoryStatus("synced", event.recordCount)
                    }
                    is BleUiEvent.VitalHistoryCommitted -> {
                        refreshDashboard()
                        refreshHistory()
                    }
                    is BleUiEvent.BatteryReceived -> dashboardController.updateBattery(event.percent)
                    is BleUiEvent.HeartRateReceived -> {
                        dashboardController.updateHeartRate(event.bpm, event.time)
                        refreshHistory()
                    }
                    is BleUiEvent.BloodPressureReceived -> {
                        dashboardController.updateBloodPressure(event.systolic, event.diastolic, event.time)
                        refreshHistory()
                    }
                }
            }
        }
        lifecycleScope.launch {
            appCore.bleUiEvents.technicalLogChanges.collect { publishDeviceComposeState() }
        }
        appLanguage = settingsRepository.language
        appDarkTheme = settingsRepository.darkTheme
        appDateFormat = settingsRepository.dateFormat
        appTimeFormat = settingsRepository.timeFormat
        appDeviceSettings = Ft10cDeviceSettings(
            screenTimeoutSeconds = settingsRepository.deviceScreenTimeoutSeconds,
            raiseToWake = settingsRepository.deviceRaiseToWake,
            timeFormat = settingsRepository.deviceTimeFormat,
            measurementSystem = settingsRepository.deviceMeasurementSystem
        )
        refreshPhoneFinderRingtoneLabel()
        buildUi()
        lifecycleScope.launch { dashboardViewModel.state.collect { dashboardController.render(it) } }
        lifecycleScope.launch { historyViewModel.state.collect { state ->
            historyComposeState = state
            state.errorMessage?.let { log("HISTORY DATABASE READ ERROR: $it") }
        } }
        refreshDashboard()
        refreshHistory()
        log("JetSport FT-10C Sync ${BuildConfig.VERSION_NAME} — FT-10C profile, step history, distance and calories")
        log("Detailed notifications are logged only for FT-10C; other devices remain visible without detailed logging.")
        log("Android API=${Build.VERSION.SDK_INT}; manufacturer=${Build.MANUFACTURER}; model=${Build.MODEL}")
        log("Time sync test mode: using the command from JetSport 1.8.0; the actual bracelet clock change is not independently verified.")
    }

    private fun buildUi() {
        // Device connection controls and diagnostics are rendered inside Settings by Compose.
        publishDeviceComposeState()

        updateConnectionWarning()
        val composeRoot = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                JetSportTheme(darkTheme = appDarkTheme) {
                    JetSportComposeHost(
                        language = appLanguage,
                        initialTab = screenLifecycle.activeTabIndex,
                        todayState = todayComposeState,
                        historyState = historyComposeState,
                        historyExpanded = screenLifecycle.historyExpanded,
                        deviceState = deviceComposeState,
                        deviceSettings = appDeviceSettings,
                        stepGoal = appStepGoal,
                        onStepGoalChanged = { requestedGoal ->
                            val normalizedGoal = org.ft10csync.app.Ft10cStepGoalScale.normalize(requestedGoal)
                            if (normalizedGoal != appStepGoal) {
                                appStepGoal = normalizedGoal
                                userProfileRepository.saveStepGoal(normalizedGoal)
                                log("STEP GOAL saved: ${normalizedGoal} steps")
                                if (appCore.bleSessionRuntime.isConnected) sendUserProfileToBracelet("step-goal changed")
                            }
                        },
                        onDeviceSettingsChanged = { next ->
                            val normalized = next.copy(
                                screenTimeoutSeconds = next.screenTimeoutSeconds.coerceIn(Ft10cDeviceSettings.MIN_SCREEN_TIMEOUT_SECONDS, Ft10cDeviceSettings.MAX_SCREEN_TIMEOUT_SECONDS),
                                timeFormat = if (next.timeFormat == "H12") "H12" else "H24",
                                measurementSystem = if (next.measurementSystem == "IMPERIAL") "IMPERIAL" else "METRIC"
                            )
                            if (normalized != appDeviceSettings) {
                                appDeviceSettings = normalized
                                settingsRepository.deviceScreenTimeoutSeconds = normalized.screenTimeoutSeconds
                                settingsRepository.deviceRaiseToWake = normalized.raiseToWake
                                settingsRepository.deviceTimeFormat = normalized.timeFormat
                                settingsRepository.deviceMeasurementSystem = normalized.measurementSystem
                                log("DEVICE SETTINGS saved: timeout=${normalized.screenTimeoutSeconds}s raiseToWake=${normalized.raiseToWake} time=${normalized.timeFormat} units=${normalized.measurementSystem}")
                                if (appCore.bleSessionRuntime.isConnected) sendUserProfileToBracelet("device-settings")
                            }
                        },
                        onHistoryRefresh = { appActionCoordinator.dispatch(AppAction.RefreshHistory) },
                        onHistoryExpandedChanged = screenLifecycle::setHistoryExpanded,
                        onSettingsProfile = { appActionCoordinator.dispatch(AppAction.ShowProfile) },
                        onDeviceScan = { appActionCoordinator.dispatch(AppAction.Scan) },
                        onDeviceConnect = { appActionCoordinator.dispatch(AppAction.Connect) },
                        onDeviceDisconnect = { appActionCoordinator.dispatch(AppAction.Disconnect) },
                        onDeviceSelected = { appActionCoordinator.dispatch(AppAction.SelectDevice(it)) },
                        onSettingsSyncModeChanged = { appActionCoordinator.dispatch(AppAction.SetAutomaticTimeSync(it)) },
                        onSettingsChooseDateTime = { appActionCoordinator.dispatch(AppAction.ChooseDateTime) },
                        onSettingsSyncTime = { appActionCoordinator.dispatch(AppAction.SyncTime) },
                        phoneFinderSoundEnabled = phoneFinderSoundEnabled,
                        onPhoneFinderSoundChanged = { enabled -> phoneFinderSoundEnabled = enabled; settingsRepository.phoneFinderSoundEnabled = enabled; log("PHONE FINDER: sound ${if (enabled) "enabled" else "disabled"}") },
                        phoneFinderVibrationEnabled = phoneFinderVibrationEnabled,
                        onPhoneFinderVibrationChanged = { enabled -> phoneFinderVibrationEnabled = enabled; settingsRepository.phoneFinderVibrationEnabled = enabled; log("PHONE FINDER: vibration ${if (enabled) "enabled" else "disabled"}") },
                        phoneFinderAlertActive = phoneFinderAlertActive,
                        onStopPhoneFinder = { appCore.phoneFinderAlert.stop() },
                        phoneFinderRingtoneLabel = phoneFinderRingtoneLabel,
                        onChoosePhoneFinderRingtone = ::launchPhoneFinderRingtonePicker,
                        onSettingsExportLog = { appActionCoordinator.dispatch(AppAction.ExportLog) },
                        onSettingsLanguageChanged = { next ->
                            if (next != appLanguage) {
                                settingsRepository.language = next
                                appLanguage = next
                                refreshPhoneFinderRingtoneLabel()
                                updateDeviceUiState {
                                    val status = when {
                                        syncStatus.startsWith("Синхронизация при подключении", true) || syncStatus.startsWith("Sync on connection", true) -> automaticSyncStatus(next)
                                        syncStatus.startsWith("Ручной режим.", true) || syncStatus.startsWith("Manual mode.", true) -> manualSyncStatus(next)
                                        syncStatus.startsWith("Выбрано:", true) || syncStatus.startsWith("Selected:", true) -> selectedDateTimeStatus(selectedDateTime, next)
                                        else -> localizedBleStatus(syncStatus, next)
                                    }
                                    copy(syncStatus = status)
                                }
                                publishDeviceComposeState()
                                refreshDashboard()
                                refreshHistory()
                                log("UI language changed to ${next.uppercase(Locale.ROOT)} without restarting BLE connection")
                            }
                        },
                        darkTheme = appDarkTheme,
                        onDarkThemeChanged = { enabled ->
                            settingsRepository.darkTheme = enabled
                            setTheme(if (enabled) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
                            appDarkTheme = enabled
                            log(if (enabled) "Dark theme enabled" else "Light theme enabled")
                        },
                        dateFormat = appDateFormat,
                        timeFormat = appTimeFormat,
                        onTimeFormatChanged = { format ->
                            settingsRepository.timeFormat = format
                            appTimeFormat = format
                            dashboardController.updateTimeFormat()
                            val pattern = displayDateTimePattern(settingsRepository.dateFormat, format)
                            val selected = if (timeSyncState.manualDateTimeChosen) SimpleDateFormat(pattern, Locale.US).format(timeSyncState.manualDateTime.time) else ""
                            updateDeviceUiState { copy(selectedDateTime = selected, syncStatus = if (selected.isNotBlank() && (syncStatus.startsWith("Выбрано:", true) || syncStatus.startsWith("Selected:", true))) selectedDateTimeStatus(selected, appLanguage) else syncStatus) }
                            publishDeviceComposeState()
                            log("Time format changed to $format")
                        },
                        onDateFormatChanged = { format ->
                            settingsRepository.dateFormat = format
                            appDateFormat = format
                            val pattern = displayDateTimePattern(format, appTimeFormat)
                            val selected = if (timeSyncState.manualDateTimeChosen) SimpleDateFormat(pattern, Locale.US).format(timeSyncState.manualDateTime.time) else ""
                            updateDeviceUiState {
                                copy(
                                    selectedDateTime = selected,
                                    syncStatus = if (selected.isNotBlank() && (syncStatus.startsWith("Выбрано:", true) || syncStatus.startsWith("Selected:", true))) selectedDateTimeStatus(selected, appLanguage)
                                        else syncStatus
                                )
                            }
                            publishDeviceComposeState()
                            log("Date format changed to ${if (format == "MDY") "MM.DD.YYYY" else "DD.MM.YYYY"}")
                        },
                        alarms = alarmComposeState,
                        onAlarmsChanged = { changed ->
                            val saved = alarmRepository.saveAll(changed)
                            alarmComposeState = saved
                            log("ALARMS: local configuration saved")
                            if (appCore.bleSessionRuntime.isConnected) appCore.bleSessionRuntime.sendStoredAlarms("settings-change")
                            saved
                        },
                        onAlarmLifecycleRefresh = ::refreshAlarmLifecycleState,
                        onChooseAlarmTime = { slot, hour, minute, onSelected ->
                            TimePickerDialog(this@MainActivity, { _, selectedHour, selectedMinute -> onSelected(selectedHour, selectedMinute) }, hour, minute, appTimeFormat != "H12").show()
                        },
                        connectionWarning = connectionWarningText,
                        onTabSelected = { appActionCoordinator.dispatch(AppAction.SelectTab(it)) }
                    )
                }
            }
        }
        setContentView(composeRoot)
        if (::dashboardController.isInitialized) {
            dashboardController.bindTodayStateListener { todayComposeState = it }
        }
    }

    @Suppress("DEPRECATION")
    private fun getPickedRingtoneUri(data: Intent?): Uri? = if (Build.VERSION.SDK_INT >= 33) {
        data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    } else {
        data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
    }

    private fun refreshPhoneFinderRingtoneLabel() {
        phoneFinderRingtoneLabel = when (val stored = settingsRepository.phoneFinderRingtoneUri) {
            "__SILENT__" -> if (appLanguage == "ru") "Без звука" else "Silent"
            null -> if (appLanguage == "ru") "По умолчанию" else "System default"
            else -> runCatching {
                RingtoneManager.getRingtone(this, Uri.parse(stored))?.getTitle(this)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: if (appLanguage == "ru") "Выбранная мелодия" else "Selected ringtone"
        }
    }

    private fun launchPhoneFinderRingtonePicker() {
        val existing = when (val stored = settingsRepository.phoneFinderRingtoneUri) {
            "__SILENT__" -> null
            null -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            else -> Uri.parse(stored)
        }
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, if (appLanguage == "ru") "Мелодия поиска телефона" else "Phone finder ringtone")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
        }
        phoneFinderRingtonePicker.launch(intent)
    }

    private fun showLanguageDialog() {
        val choices = arrayOf("Русский", "English")
        android.app.AlertDialog.Builder(this)
            .setTitle("Language / Язык")
            .setItems(choices) { _, which ->
                val next = if (which == 0) "ru" else "en"
                settingsRepository.language = next
                appLanguage = next
                refreshPhoneFinderRingtoneLabel()
                // The AppCore BLE runtime survives this UI rebuild; only Compose views are recreated.
                val knownDevices = deviceListStateStore.snapshot()
                buildUi()
                refreshDashboard()
                knownDevices.forEach { row -> showOrUpdateDevice(row.address, row.name, row.rssi) }
                updateConnectionWarning()
                updateDeviceUiState { copy(connected = appCore.bleSessionRuntime.hasGatt && connectedAddress != null,
                    canConnect = selected != null && connectedAddress == null,
                    canSyncTime = connectedAddress != null && !timeSyncState.writePending) }
                log("UI language changed to ${next.uppercase(Locale.ROOT)} without restarting BLE connection")
            }
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(ScreenStateStore.STATE_ACTIVE_TAB, screenLifecycle.activeTabIndex)
        outState.putBoolean(ScreenStateStore.STATE_HISTORY_EXPANDED, screenLifecycle.historyExpanded)
        super.onSaveInstanceState(outState)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun cancelDeferredHistoryRequest() {
        appCore.bleSessionRuntime.cancelHistory()
    }

    private fun requestStepHistory(trigger: String, force: Boolean = false) {
        appCore.bleSessionRuntime.requestHistory(trigger, force)
    }

    private fun stepProfile(): StepProfile {
        val p = userProfileRepository.load()
        return StepProfile(p.heightCm, p.weightKg, p.isMale, p.ageYears, p.stepGoal)
    }


    private fun sendUserProfileToBracelet(trigger: String) {
        appCore.bleSessionRuntime.sendProfile(trigger)
    }

    private fun showStepProfileDialog() {
        val current = stepProfile()
        val heightInput = EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(current.heightCm.toString()) }
        val weightInput = EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(current.weightKg.toString()) }
        val ageInput = EditText(this).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(current.ageYears.toString()) }
        val maleId = View.generateViewId()
        val femaleId = View.generateViewId()
        val genderGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(RadioButton(this@MainActivity).apply {
                id = maleId
                text = if (appLanguage == "ru") "Мужской" else "Male"
            })
            addView(RadioButton(this@MainActivity).apply {
                id = femaleId
                text = if (appLanguage == "ru") "Женский" else "Female"
            })
            check(if (current.isMale) maleId else femaleId)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(this@MainActivity).apply { text = if (appLanguage == "ru") "Рост, см" else "Height, cm" })
            addView(heightInput)
            addView(TextView(this@MainActivity).apply { text = if (appLanguage == "ru") "Вес, кг" else "Weight, kg" })
            addView(weightInput)
            addView(TextView(this@MainActivity).apply { text = if (appLanguage == "ru") "Возраст, лет" else "Age, years" })
            addView(ageInput)
            addView(TextView(this@MainActivity).apply { text = if (appLanguage == "ru") "Пол" else "Sex" })
            addView(genderGroup)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(if (appLanguage == "ru") "Параметры расчёта" else "Calculation profile")
            .setView(content)
            .setNegativeButton(if (appLanguage == "ru") "Отмена" else "Cancel", null)
            .setPositiveButton(if (appLanguage == "ru") "Сохранить" else "Save") { _, _ ->
                val h = heightInput.text.toString().toIntOrNull()
                val w = weightInput.text.toString().toIntOrNull()
                val age = ageInput.text.toString().toIntOrNull()
                if (h == null || h !in 100..230 || w == null || w !in 25..250 || age == null || age !in 5..100) {
                    android.widget.Toast.makeText(this, if (appLanguage == "ru") "Проверь рост (100–230 см), вес (25–250 кг) и возраст (5–100 лет)" else "Check height (100–230 cm), weight (25–250 kg) and age (5–100 years)", android.widget.Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val male = genderGroup.checkedRadioButtonId == maleId
                userProfileRepository.save(h, w, age, male)
                refreshDashboard()
                log("STEP PROFILE: saved height=${h}cm weight=${w}kg age=${age} sex=${if (male) "male" else "female"}")
                if (connectedAddress != null) sendUserProfileToBracelet("profile changed")
            }.show()
    }

    private fun refreshDashboard() {
        if (::dashboardController.isInitialized) dashboardController.refresh()
    }

    private fun refreshHistory() {
        if (::historyViewModel.isInitialized) historyViewModel.refresh()
    }

    private fun selectDevice(address: String) {
        selected = devices[address]
        selectedAddress = address
        updateDeviceUiState { copy(canConnect = selected != null && connectedAddress == null) }
        log("Selected: ${deviceListStateStore.nameFor(address) ?: "BLE device"} / $address")
        refreshDeviceRows()
        publishDeviceComposeState()
    }

    private fun showOrUpdateDevice(address: String, name: String, rssi: Int) {
        deviceListStateStore.upsert(address, name, rssi, selectedAddress, connectedAddress)
        publishDeviceComposeState()
    }

    private fun refreshDeviceRows() {
        deviceListStateStore.refresh(selectedAddress, connectedAddress)
        publishDeviceComposeState()
    }

    private fun startScan() {
        if (scanCoordinatorDelegate.isInitialized() && scanCoordinator.isScanning) {
            log("Scan is already running; duplicate start request ignored")
            return
        }
        if (!hasBlePermissions()) {
            log("Required BLE permissions are missing; requesting permissions")
            requestBlePermissions()
            return
        }
        val bt = adapter
        if (bt == null) { log("BluetoothAdapter is unavailable"); return }
        if (!bt.isEnabled) { log("Bluetooth is disabled"); return }

        // Scanning refreshes discovery results, not the independent active GATT session.
        // Keep the connected device visible even if it emits no advertising packets.
        val activeAddress = connectedAddress
        // Capture the mutable Activity property once; Kotlin cannot smart-cast it
        // safely from inside the linkedSetOf receiver lambda.
        val currentSelectedAddress = selectedAddress
        val keepAddresses = linkedSetOf<String>().apply {
            if (activeAddress != null) add(activeAddress)
            if (currentSelectedAddress != null &&
                (currentSelectedAddress == activeAddress || devices.containsKey(currentSelectedAddress))
            ) {
                add(currentSelectedAddress)
            }
        }
        val previousRows = deviceListStateStore.snapshot().associateBy { it.address }
        val retainedDevices = keepAddresses.mapNotNull { address ->
            val knownDevice = devices[address] ?: runCatching { bt.getRemoteDevice(address) }.getOrNull()
            knownDevice?.let { address to it }
        }.toMap()
        devices.clear()
        devices.putAll(retainedDevices)
        selected = selectedAddress?.let { devices[it] }
        deviceListStateStore.retainAddresses(keepAddresses, selectedAddress, activeAddress)
        // If a retained device was absent from the previous state snapshot, reconstruct its
        // row from Android's BluetoothDevice object instead of silently dropping it.
        keepAddresses.forEach { address ->
            if (!deviceListStateStore.contains(address)) {
                val name = previousRows[address]?.name
                    ?: safeRemoteDeviceName(bt, address)
                    ?: if (address == activeAddress) "FT-10C" else "BLE device"
                showOrUpdateDevice(address, name, previousRows[address]?.rssi ?: -60)
            }
        }
        updateDeviceUiState { copy(canConnect = selected != null && connectedAddress == null) }
        refreshDeviceRows()
        try {
            scanCoordinator.start()
        } catch (e: SecurityException) {
            log("SecurityException during startScan: ${e.message}")
        } catch (e: IllegalStateException) {
            log("IllegalStateException during startScan: ${e.message}")
        } catch (e: Exception) {
            log("startScan failed ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun stopScan(reason: String = "по запросу") {
        if (!scanCoordinatorDelegate.isInitialized()) return
        scanCoordinator.stop(reason)
    }

    private fun connectSelected() {
        if (!hasBlePermissions()) { requestBlePermissions(); return }
        val device = selected ?: return
        stopScan("подключение")
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingNotificationConnectDevice = device
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            return
        }
        if (bleService == null) {
            pendingConnectDevice = device
            log("Waiting for BLE foreground service to become ready before connecting")
            return
        }
        beginGattConnection(device)
    }

    private fun beginGattConnection(device: BluetoothDevice) {
        try {
            // Foreground mode is entered before connectGatt so Android sees the
            // connected-device work as user initiated and continuously visible.
            bleService?.startBleForeground()
                ?: throw IllegalStateException("BLE Foreground Service ещё не подключён")
            appCore.bleSessionRuntime.connect(device, safeAddress(device) ?: "<unknown>")
        } catch (e: SecurityException) {
            bleService?.stopBleForeground()
            log("Missing permission for connection/foreground service: ${e.message}")
        } catch (e: Exception) {
            bleService?.stopBleForeground()
            log("Failed to start GATT connection: ${e.javaClass.simpleName}: ${e.message}")
            runOnUiThread { updateDeviceUiState { copy(syncStatus = localizedBleStatus("Ошибка запуска GATT-подключения")) }; refreshDeviceRows() }
        }
    }

    private fun disconnectBracelet(reason: String) {
        stopScan("отключение браслета")
        appCore.bleSessionRuntime.disconnect(reason)
        bleService?.stopBleForeground()
        updateDeviceUiState { copy(connected = false, canConnect = selected != null, canSyncTime = false, canChooseDateTime = false, syncStatus = localizedBleStatus("Браслет отключён")) }
        updateConnectionWarning()
        refreshDeviceRows()
        publishDeviceComposeState()
        log("GATT closed: $reason")
    }

    private fun updateConnectionWarning() {
        connectionWarningText = if (connectedAddress == null) {
            if (appLanguage == "ru")
                "Браслет не подключён. Нажмите здесь, чтобы открыть настройки подключения."
            else "Bracelet is not connected. Tap here to open connection settings."
        } else null
    }

    private fun hasBlePermissions(): Boolean = when {
        Build.VERSION.SDK_INT >= 31 ->
            checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        Build.VERSION.SDK_INT >= 29 ->
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        else ->
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestBlePermissions() {
        val permissions = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        requestPermissions(permissions, 100)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) {
            permissions.forEachIndexed { i, permission ->
                val granted = grantResults.getOrNull(i) == PackageManager.PERMISSION_GRANTED
                log("Permission $permission = ${if (granted) "GRANTED" else "DENIED"}")
            }
            if (hasBlePermissions()) log("Permissions granted. Tap \"Find Bracelet\" again.")
        } else if (requestCode == 101) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            log("Permission android.permission.POST_NOTIFICATIONS = ${if (granted) "GRANTED" else "DENIED"}; BLE connection will proceed")
            pendingNotificationConnectDevice?.also { device ->
                pendingNotificationConnectDevice = null
                if (bleService == null) pendingConnectDevice = device else beginGattConnection(device)
            }
        }
    }

    private fun localizedBleStatus(message: String, language: String = appLanguage): String {
        val exact = mapOf(
            "Нет подключения к браслету" to "No connection to the bracelet",
            "Bluetooth-разрешение отозвано. Подключение закрыто; предоставь разрешение и подключись снова." to "Bluetooth permission was revoked. The connection was closed; grant permission and reconnect.",
            "Браслет отключён" to "Bracelet disconnected",
            "Характеристика записи времени не найдена" to "Time-write characteristic was not found",
            "Не удалось подтвердить подписку на уведомления браслета. Переподключи устройство." to "Could not confirm the bracelet notification subscription. Reconnect the device.",
            "FT-10C подключён. Передача профиля и синхронизация…" to "FT-10C connected. Sending profile and synchronizing…",
            "FT-10C подключён. Выбран ручной режим времени." to "FT-10C connected. Manual time mode selected.",
            "Синхронизация недоступна для неподдерживаемой модели" to "Time synchronization is unavailable for this unsupported model",
            "Не найдена характеристика 0x33F1" to "Characteristic 0x33F1 was not found",
            "0x33F1 не поддерживает WRITE" to "0x33F1 does not support WRITE",
            "Отправка команды времени…" to "Sending time command…",
            "Запрос записи принят Android. Ожидание BLE callback…" to "Write request accepted by Android. Waiting for BLE callback…",
            "Не удалось установить GATT-соединение: нет ответа устройства за 15 секунд" to "Could not establish GATT connection: device did not respond within 15 seconds",
            "Браслет подключён, но не ответил на запрос списка GATT-сервисов за 15 секунд" to "Bracelet connected but did not respond to the GATT service discovery request within 15 seconds",
            "Ошибка запуска GATT-подключения" to "Failed to start GATT connection",
            "BLE-запись времени завершена. Изменение часов браслета отдельно не подтверждено." to "BLE time write completed. The bracelet clock change has not been independently confirmed.",
            "Нет callback BLE-записи за 5 секунд. Изменение часов не подтверждено." to "No BLE write callback received within 5 seconds. The clock change is not confirmed.",
            "Это не JetSport FT-10C. Соединение закрыто; команды не отправлялись." to "This is not a JetSport FT-10C. Connection closed; no commands were sent."
        )
        if (language == "ru") exact.entries.firstOrNull { it.value == message }?.let { return it.key }
        else exact[message]?.let { return it }
        return when {
            message.startsWith("Не удалось получить GATT-сервисы браслета (status=") -> if (language == "ru") message else message.replace("Не удалось получить GATT-сервисы браслета", "Failed to obtain bracelet GATT services")
            message.startsWith("Failed to obtain bracelet GATT services (status=") -> if (language == "en") message else message.replace("Failed to obtain bracelet GATT services", "Не удалось получить GATT-сервисы браслета")
            message.startsWith("Ошибка BLE-записи времени: status=") -> if (language == "ru") message else message.replace("Ошибка BLE-записи времени", "BLE time-write error")
            message.startsWith("BLE time-write error: status=") -> if (language == "en") message else message.replace("BLE time-write error", "Ошибка BLE-записи времени")
            message.startsWith("Это не JetSport FT-10C.") -> if (language == "ru") message else "This is not a JetSport FT-10C. Connection closed; no commands were sent."
            message.startsWith("Браслет не подключён.") -> if (language == "ru") message else "Bracelet is not connected. Tap here to open connection settings."
            else -> message
        }
    }

    private fun displayDateTimePattern(dateFormat: String, timeFormat: String): String {
        val date = if (dateFormat == "MDY") "MM.dd.yyyy" else "dd.MM.yyyy"
        val time = if (timeFormat == "H12") "h:mm a" else "HH:mm"
        return "$date $time"
    }

    private fun automaticSyncStatus(language: String): String =
        if (language == "ru") "Синхронизация при подключении" else "Sync on connection"

    private fun manualSyncStatus(language: String): String =
        if (language == "ru") "Ручной режим. Выбери дату и время, затем нажми «Синхронизировать время»"
        else "Manual mode. Choose a date and time, then tap Sync Time"

    private fun selectedDateTimeStatus(value: String, language: String): String =
        if (language == "ru") "Выбрано: $value" else "Selected: $value"

    private fun setTimeSyncMode(automatic: Boolean) {
        timeSyncState.automaticMode = automatic
        updateDeviceUiState { copy(automaticSync = automatic) }
        settingsRepository.automaticTimeSync = automatic
        val connected = connectedAddress != null
        updateDeviceUiState { copy(canChooseDateTime = connected && !automatic,
            canSyncTime = connected && !timeSyncState.writePending,
            syncStatus = if (automatic) automaticSyncStatus(appLanguage) else manualSyncStatus(appLanguage)) }
        publishDeviceComposeState()
        log("TIME SYNC MODE: ${if (automatic) "AUTO" else "MANUAL"}")
    }

    private fun chooseManualDateTime() {
        val now = timeSyncState.manualDateTime
        DatePickerDialog(this, { _, year, month, day ->
            timeSyncState.manualDateTime.set(Calendar.YEAR, year)
            timeSyncState.manualDateTime.set(Calendar.MONTH, month)
            timeSyncState.manualDateTime.set(Calendar.DAY_OF_MONTH, day)
            TimePickerDialog(this, { _, hour, minute ->
                timeSyncState.manualDateTime.set(Calendar.HOUR_OF_DAY, hour)
                timeSyncState.manualDateTime.set(Calendar.MINUTE, minute)
                timeSyncState.manualDateTime.set(Calendar.SECOND, 0)
                timeSyncState.manualDateTime.set(Calendar.MILLISECOND, 0)
                timeSyncState.manualDateTimeChosen = true
                val selectedDateTime = SimpleDateFormat(displayDateTimePattern(settingsRepository.dateFormat, settingsRepository.timeFormat), Locale.US).format(timeSyncState.manualDateTime.time)
                updateDeviceUiState { copy(canSyncTime = connectedAddress != null && !timeSyncState.writePending,
                    selectedDateTime = selectedDateTime, syncStatus = selectedDateTimeStatus(selectedDateTime, appLanguage)) }
                publishDeviceComposeState()
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), appTimeFormat != "H12").show()
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun requestBatteryA2(force: Boolean = false) {
        appCore.bleSessionRuntime.requestBattery(force)
    }

    private fun syncBraceletTime(automatic: Boolean = false) {
        appCore.bleSessionRuntime.syncTime(automatic)
    }

    private fun safeAddress(device: BluetoothDevice): String? = try { device.address } catch (_: SecurityException) { null }
    private fun safeDeviceName(device: BluetoothDevice): String? = try { device.name } catch (_: SecurityException) { null }
    private fun safeRemoteDeviceName(adapter: BluetoothAdapter, address: String): String? =
        runCatching {
            safeDeviceName(adapter.getRemoteDevice(address))
        }.getOrNull()

    private fun log(message: String) {
        runOnUiThread {
            // AppCore owns the single journal for both Activity and background BLE events.
            appCore.appendTechnicalLog(message)
            publishDeviceComposeState()
        }
    }

    private fun updateDeviceUiState(transform: org.ft10csync.app.presentation.DeviceUiState.() -> org.ft10csync.app.presentation.DeviceUiState) {
        deviceComposeState = deviceComposeState.transform()
    }

    private fun publishDeviceComposeState(scanningOverride: Boolean? = null) {
        updateDeviceUiState {
            copy(
                devices = deviceListStateStore.snapshot(),
                scanning = scanningOverride ?: deviceScanning,
                canConnect = selected != null && connectedAddress == null,
                connected = connectedAddress != null,
                canSyncTime = canSyncTime && connectedAddress != null && !timeSyncState.writePending,
                canChooseDateTime = canChooseDateTime && connectedAddress != null && !timeSyncState.automaticMode,
                automaticSync = timeSyncState.automaticMode,
                logText = technicalLogSnapshot()
            )
        }
    }

    private fun technicalLogSnapshot(): String = technicalLogStore.snapshot()

    private fun exportTechnicalLog() {
        val snapshot = technicalLogSnapshot()
        if (snapshot.isBlank()) {
            log("Log export: no entries yet")
            return
        }
        pendingExportLogContent = snapshot
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "JetSport_FT10C_log_$stamp.txt")
        }
        try {
            startActivityForResult(intent, exportLogRequestCode)
        } catch (e: Exception) {
            log("LOG EXPORT: cannot open document picker: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    @Deprecated("Deprecated in Android API; retained for compatibility with the project's Activity-based UI")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != exportLogRequestCode || resultCode != RESULT_OK || data?.data == null) return
        val content = pendingExportLogContent ?: technicalLogSnapshot()
        pendingExportLogContent = null
        try {
            contentResolver.openOutputStream(data.data!!, "wt")?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: throw IllegalStateException("Unable to open selected document")
            log("LOG EXPORT: saved ${content.toByteArray(Charsets.UTF_8).size} bytes as TXT")
        } catch (e: Exception) {
            log("LOG EXPORT ERROR: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun validateBleAvailabilityOnResume() {
        if (!hasBlePermissions()) {
            handleBleUnavailable("Необходимые разрешения Bluetooth отозваны или не предоставлены")
            return
        }
        val enabled = try {
            adapter?.isEnabled == true
        } catch (error: SecurityException) {
            false
        }
        if (enabled) {
            onBluetoothAdapterAvailabilityChanged(true)
        } else {
            handleBleUnavailable("Bluetooth is disabled")
        }
    }

    private fun onBluetoothAdapterAvailabilityChanged(enabled: Boolean) {
        if (!enabled) {
            handleBleUnavailable("Bluetooth is disabled")
            return
        }
        if (!hasBlePermissions()) {
            handleBleUnavailable("Необходимые разрешения Bluetooth отозваны или не предоставлены")
            return
        }
        val previousReason = bluetoothUnavailableReason
        bluetoothUnavailableReason = null
        if (previousReason != null) {
            log("Bluetooth enabled; automatic reconnection is not performed")
            updateDeviceUiState {
                copy(
                    connected = false,
                    canConnect = selected != null,
                    canSyncTime = false,
                    canChooseDateTime = false,
                    syncStatus = if (appLanguage == "ru") "Bluetooth включён. Нажмите «Найти браслет» для нового подключения" else "Bluetooth is on. Tap Find bracelet to connect again"
                )
            }
            refreshDeviceRows()
            publishDeviceComposeState()
            updateConnectionWarning()
        }
    }

    private fun handleBleUnavailable(reason: String) {
        if (bluetoothUnavailableReason == reason) return
        bluetoothUnavailableReason = reason
        stopScan(reason)
        runCatching { appCore.bleSessionRuntime.disconnect(reason) }
            .onSuccess { bleService?.stopBleForeground() }
            .onFailure { log("BLE cleanup after availability loss failed: ${it.javaClass.simpleName}: ${it.message}") }
        cancelDeferredHistoryRequest()
        dashboardController.onDisconnected()
        updateDeviceUiState {
            copy(
                connected = false,
                canConnect = false,
                canSyncTime = false,
                canChooseDateTime = false,
                syncStatus = if (appLanguage == "ru") reason else if (reason.contains("permission", true) || reason.contains("разрешен", true)) "Bluetooth permissions are required" else "Bluetooth is turned off"
            )
        }
        updateConnectionWarning()
        refreshDeviceRows()
        publishDeviceComposeState()
        log("BLE unavailable: $reason; scanning and pending synchronization stopped; manual reconnect required")
    }

    /** Refreshes relative one-shot labels and expires due alarms whenever the UI resumes or the scheduled instant arrives. */
    private fun refreshAlarmLifecycleState() {
        if (!::appCore.isInitialized) return
        val before = alarmRepository.loadAll()
        val after = alarmRepository.expireDueOneShots()
        alarmComposeState = after
        val expiredSlots = before.filter { it.enabled && it.isOneShot }
            .filter { old -> after.firstOrNull { it.slot == old.slot }?.enabled == false }
            .map { it.slot }
        if (expiredSlots.isNotEmpty()) {
            log("ALARMS: one-shot slots expired locally: ${expiredSlots.joinToString(",")}; disable queued for next BLE sync")
            if (appCore.bleSessionRuntime.isConnected) {
                appCore.bleSessionRuntime.sendStoredAlarms("one-shot-expired")
            }
        }
    }

    override fun onStart() {
        super.onStart()
        bluetoothStateMonitor.register()
    }

    override fun onStop() {
        // A foreground refresh must never outlive the Activity's foreground visit.
        if (::appCore.isInitialized) syncCoordinator.cancelForegroundRefresh()
        if (bluetoothStateMonitorDelegate.isInitialized()) bluetoothStateMonitor.unregister()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (::appCore.isInitialized) {
            refreshAlarmLifecycleState()
            phoneFinderAlertActive = appCore.phoneFinderAlert.isActive
        }
        validateBleAvailabilityOnResume()
        // Re-evaluate the calendar day on every foreground return. This is a local
        // database refresh; it does not itself issue an additional BLE command.
        refreshDashboard()
        // Refresh only while the UI is foregrounded; no alarm, wake lock or background polling.
        if (bluetoothUnavailableReason == null) {
            syncCoordinator.scheduleForegroundRefresh(
                isConnected = { appCore.bleSessionRuntime.isConnected },
                onHistory = { requestStepHistory("app foreground", force = false) },
                onBattery = { requestBatteryA2(force = false) }
            )
        } else {
            syncCoordinator.cancelForegroundRefresh()
        }
    }

    override fun onDestroy() {
        if (isFinishing || isChangingConfigurations) {
            stopScan(if (isFinishing) "закрытие приложения" else "пересоздание Activity")
        }
        // A connected foreground service outlives the Activity/task. When no GATT
        // session remains, stop the started service; its onDestroy closes AppCore.
        if (isFinishing && ::appCore.isInitialized && !appCore.bleSessionRuntime.hasGatt) {
            stopService(Intent(this, Ft10cBleForegroundService::class.java))
        }
        if (serviceBound) {
            runCatching { unbindService(bleServiceConnection) }
            serviceBound = false
        }
        super.onDestroy()
    }

    private fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}
