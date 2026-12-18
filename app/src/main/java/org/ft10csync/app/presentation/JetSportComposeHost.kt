package org.ft10csync.app.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.LocalMinimumInteractiveComponentEnforcement
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Divider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import org.ft10csync.app.presentation.HistoryUiState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Checkbox
import org.ft10csync.app.alarm.Ft10cAlarm
import org.ft10csync.app.Ft10cDeviceSettings
import org.ft10csync.app.Ft10cScreenTimeoutScale
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextOverflow
import java.util.Locale
import kotlin.math.roundToInt

private data class TabSpec(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JetSportComposeHost(
    language: String,
    initialTab: Int,
    todayState: TodayScreenState?,
    historyState: HistoryUiState,
    historyExpanded: Boolean,
    deviceState: DeviceUiState,
    deviceSettings: Ft10cDeviceSettings,
    stepGoal: Int,
    onStepGoalChanged: (Int) -> Unit,
    onDeviceSettingsChanged: (Ft10cDeviceSettings) -> Unit,
    onHistoryRefresh: () -> Unit,
    onHistoryExpandedChanged: (Boolean) -> Unit,
    onSettingsProfile: () -> Unit,
    onDeviceScan: () -> Unit,
    onDeviceConnect: () -> Unit,
    onDeviceDisconnect: () -> Unit,
    onDeviceSelected: (String) -> Unit,
    onSettingsSyncModeChanged: (Boolean) -> Unit,
    onSettingsChooseDateTime: () -> Unit,
    onSettingsSyncTime: () -> Unit,
    phoneFinderSoundEnabled: Boolean,
    onPhoneFinderSoundChanged: (Boolean) -> Unit,
    phoneFinderVibrationEnabled: Boolean,
    onPhoneFinderVibrationChanged: (Boolean) -> Unit,
    phoneFinderAlertActive: Boolean,
    onStopPhoneFinder: () -> Unit,
    phoneFinderRingtoneLabel: String,
    onChoosePhoneFinderRingtone: () -> Unit,
    onSettingsExportLog: () -> Unit,
    onSettingsLanguageChanged: (String) -> Unit,
    darkTheme: Boolean,
    onDarkThemeChanged: (Boolean) -> Unit,
    dateFormat: String,
    onDateFormatChanged: (String) -> Unit,
    timeFormat: String,
    onTimeFormatChanged: (String) -> Unit,
    alarms: List<Ft10cAlarm>,
    onAlarmsChanged: (List<Ft10cAlarm>) -> List<Ft10cAlarm>,
    onAlarmLifecycleRefresh: () -> Unit,
    onChooseAlarmTime: (Int, Int, Int, (Int, Int) -> Unit) -> Unit,
    connectionWarning: String?,
    onTabSelected: (Int) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(ScreenLifecycleCoordinator.TODAY_TAB_INDEX, ScreenLifecycleCoordinator.LAST_TAB_INDEX)) }
    var alarmState by remember(alarms) { mutableStateOf(alarms) }
    var wallClockNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                wallClockNow = System.currentTimeMillis()
                onAlarmLifecycleRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(alarmState) {
        while (true) {
            val now = System.currentTimeMillis()
            val nextMidnight = java.util.Calendar.getInstance().apply {
                timeInMillis = now
                add(java.util.Calendar.DAY_OF_YEAR, 1)
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 1)
                set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
            val nextAlarm = alarmState.filter { it.enabled && it.isOneShot }
                .mapNotNull { org.ft10csync.app.alarm.Ft10cAlarmDates.scheduledAtMillis(it) }
                .filter { it > now }
                .minOrNull()
            val wakeAt = minOf(nextMidnight, nextAlarm ?: Long.MAX_VALUE)
            delay((wakeAt - now).coerceAtLeast(1L))
            wallClockNow = System.currentTimeMillis()
            onAlarmLifecycleRefresh()
        }
    }
    var settingsActiveSection by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = selectedTab == ScreenLifecycleCoordinator.SETTINGS_TAB_INDEX && settingsActiveSection != null) {
        settingsActiveSection = null
    }
    val tabs = if (language == "ru") listOf(
        TabSpec("Сегодня", Icons.Outlined.Home),
        TabSpec("Здоровье", Icons.Outlined.FavoriteBorder),
        TabSpec("История", Icons.Outlined.History),
        TabSpec("Настройки", Icons.Outlined.Settings)
    ) else listOf(
        TabSpec("Today", Icons.Outlined.Home),
        TabSpec("Health", Icons.Outlined.FavoriteBorder),
        TabSpec("History", Icons.Outlined.History),
        TabSpec("Settings", Icons.Outlined.Settings)
    )

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("JetSport Sync", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (language == "ru") "Здоровье и активность" else "Health and activity",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            NavigationBar(modifier = Modifier.height(56.dp), containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = {
                            // Selecting Settings always returns to its root menu, even
                            // when the user is already inside a Settings subsection.
                            if (index == ScreenLifecycleCoordinator.SETTINGS_TAB_INDEX ||
                                selectedTab == ScreenLifecycleCoordinator.SETTINGS_TAB_INDEX
                            ) {
                                settingsActiveSection = null
                            }
                            selectedTab = index
                            onTabSelected(index)
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, fontSize = 10.sp, lineHeight = 11.sp) },
                        alwaysShowLabel = true
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (connectionWarning != null) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        .clickable {
                            selectedTab = ScreenLifecycleCoordinator.SETTINGS_TAB_INDEX
                            settingsActiveSection = "device"
                            onTabSelected(ScreenLifecycleCoordinator.SETTINGS_TAB_INDEX)
                        },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        connectionWarning,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    0 -> TodayComposeScreen(state = todayState, language = language)
                    1 -> HealthComposeScreen(state = todayState, language = language, dateFormat = dateFormat, timeFormat = timeFormat)
                    2 -> HistoryComposeScreen(state = historyState, language = language, dateFormat = dateFormat, timeFormat = timeFormat, expanded = historyExpanded, onRefresh = onHistoryRefresh, onExpandedChanged = onHistoryExpandedChanged)
                    3 -> SettingsComposeScreen(state = deviceState, language = language, activeSection = settingsActiveSection, onActiveSectionChanged = { settingsActiveSection = it }, onDeviceScan = onDeviceScan, onDeviceConnect = onDeviceConnect, onDeviceDisconnect = onDeviceDisconnect, onDeviceSelected = onDeviceSelected, deviceSettings = deviceSettings, stepGoal = stepGoal, onStepGoalChanged = onStepGoalChanged, onDeviceSettingsChanged = onDeviceSettingsChanged, onProfile = onSettingsProfile, onSyncModeChanged = onSettingsSyncModeChanged, onChooseDateTime = onSettingsChooseDateTime, onSyncTime = onSettingsSyncTime, phoneFinderSoundEnabled = phoneFinderSoundEnabled, onPhoneFinderSoundChanged = onPhoneFinderSoundChanged, phoneFinderVibrationEnabled = phoneFinderVibrationEnabled, onPhoneFinderVibrationChanged = onPhoneFinderVibrationChanged, phoneFinderRingtoneLabel = phoneFinderRingtoneLabel, onChoosePhoneFinderRingtone = onChoosePhoneFinderRingtone, onExportLog = onSettingsExportLog, onLanguageChanged = onSettingsLanguageChanged, darkTheme = darkTheme, onDarkThemeChanged = onDarkThemeChanged, dateFormat = dateFormat, onDateFormatChanged = onDateFormatChanged, timeFormat = timeFormat, onTimeFormatChanged = onTimeFormatChanged, alarms = alarmState, onAlarmsChanged = { next -> onAlarmsChanged(next).also { alarmState = it } }, wallClockNow = wallClockNow, onChooseAlarmTime = onChooseAlarmTime)
                }
            }
        }
    }
    if (phoneFinderAlertActive) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text(if (language == "ru") "ПОИСК ТЕЛЕФОНА" else "PHONE FINDER") },
            text = { Text(if (language == "ru") "Браслет ищет телефон. Нажмите кнопку ниже, чтобы остановить звуковой сигнал и вибрацию." else "The bracelet is looking for your phone. Press the button below to stop the sound and vibration.") },
            confirmButton = {
                Button(onClick = onStopPhoneFinder, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(if (language == "ru") "ОСТАНОВИТЬ СИГНАЛ" else "STOP PHONE ALERT")
                }
            }
        )
    }
    }
}

@Composable
private fun DeviceComposeScreen(
    state: DeviceUiState,
    language: String,
    onScan: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSelect: (String) -> Unit,
    deviceSettings: Ft10cDeviceSettings,
    onDeviceSettingsChanged: (Ft10cDeviceSettings) -> Unit
) {
    val ru = language == "ru"
    val connectionStatus = if (state.connected) {
        if (ru) "Браслет подключён" else "Bracelet connected"
    } else {
        if (ru) "Выберите браслет и подключитесь" else "Select and connect a bracelet"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(connectionStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onScan, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !state.scanning) { Text(if (state.scanning) { if (ru) "Идёт поиск…" else "Scanning…" } else if (ru) "НАЙТИ БРАСЛЕТ" else "FIND BRACELET") }
        Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = state.canConnect) { Text(if (ru) "ПОДКЛЮЧИТЬСЯ" else "CONNECT") }
        Button(onClick = onDisconnect, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = state.connected) { Text(if (ru) "ОТКЛЮЧИТЬ БРАСЛЕТ" else "DISCONNECT BRACELET") }
        Text(if (ru) "Найденные устройства" else "Discovered devices", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.devices.isEmpty()) Text(if (ru) "Устройства пока не найдены" else "No devices found yet", style = MaterialTheme.typography.bodyMedium)
        state.devices.forEach { device ->
            OutlinedCard(
                modifier = Modifier.fillMaxWidth().clickable { onSelect(device.address) },
                colors = CardDefaults.outlinedCardColors(containerColor = if (device.connected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = device.selected, onClick = { onSelect(device.address) })
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(device.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${device.address}  RSSI ${device.rssi} dBm", style = MaterialTheme.typography.bodyMedium)
                        Text(if (device.connected) { if (ru) "● ПОДКЛЮЧЕНО" else "● CONNECTED" } else if (device.selected) { if (ru) "Выбрано для подключения" else "Selected" } else { if (ru) "Не подключено" else "Not connected" }, style = MaterialTheme.typography.labelMedium, color = if (device.connected) Color(0xFF28734A) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Divider()
        Text(if (ru) "НАСТРОЙКИ БРАСЛЕТА" else "BRACELET SETTINGS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(if (ru) "Параметры сохраняются в приложении, применяются при подключении и отправляются сразу при изменении во время соединения." else "Settings are saved locally, applied on connection, and sent immediately when changed while connected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var timeoutSlider by remember(deviceSettings.normalizedScreenTimeoutSeconds) {
            mutableStateOf(Ft10cScreenTimeoutScale.indexForSeconds(deviceSettings.normalizedScreenTimeoutSeconds).toFloat())
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ru) "Время работы экрана" else "Screen timeout", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                if (ru) "${Ft10cScreenTimeoutScale.secondsAt(timeoutSlider.roundToInt())} сек." else "${Ft10cScreenTimeoutScale.secondsAt(timeoutSlider.roundToInt())} sec",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = timeoutSlider,
            onValueChange = { timeoutSlider = it },
            valueRange = Ft10cScreenTimeoutScale.FIRST_INDEX.toFloat()..Ft10cScreenTimeoutScale.LAST_INDEX.toFloat(),
            steps = Ft10cScreenTimeoutScale.LAST_INDEX - 1,
            onValueChangeFinished = {
                val selectedSeconds = Ft10cScreenTimeoutScale.secondsAt(timeoutSlider.roundToInt())
                if (selectedSeconds != deviceSettings.normalizedScreenTimeoutSeconds) {
                    onDeviceSettingsChanged(deviceSettings.copy(screenTimeoutSeconds = selectedSeconds))
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("5 ${if (ru) "сек." else "sec"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("99 ${if (ru) "сек." else "sec"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ru) "Включать экран при поднятии руки" else "Raise to wake", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = deviceSettings.raiseToWake, onCheckedChange = { onDeviceSettingsChanged(deviceSettings.copy(raiseToWake = it)) })
        }
        Divider()
        Text(if (ru) "Формат времени браслета" else "Bracelet time format", style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(44.dp).selectable(deviceSettings.normalizedTimeFormat == "H24", role = Role.RadioButton) { onDeviceSettingsChanged(deviceSettings.copy(timeFormat = "H24")) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = deviceSettings.normalizedTimeFormat == "H24", onClick = { onDeviceSettingsChanged(deviceSettings.copy(timeFormat = "H24")) }); Text(if (ru) "24 часа" else "24-hour")
            }
            Row(Modifier.weight(1f).height(44.dp).selectable(deviceSettings.normalizedTimeFormat == "H12", role = Role.RadioButton) { onDeviceSettingsChanged(deviceSettings.copy(timeFormat = "H12")) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = deviceSettings.normalizedTimeFormat == "H12", onClick = { onDeviceSettingsChanged(deviceSettings.copy(timeFormat = "H12")) }); Text(if (ru) "12 часов" else "12-hour")
            }
        }
        Divider()
        Text(if (ru) "Единицы измерения браслета" else "Bracelet measurement units", style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(44.dp).selectable(deviceSettings.normalizedMeasurementSystem == "METRIC", role = Role.RadioButton) { onDeviceSettingsChanged(deviceSettings.copy(measurementSystem = "METRIC")) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = deviceSettings.normalizedMeasurementSystem == "METRIC", onClick = { onDeviceSettingsChanged(deviceSettings.copy(measurementSystem = "METRIC")) }); Text(if (ru) "Метрическая" else "Metric")
            }
            Row(Modifier.weight(1f).height(44.dp).selectable(deviceSettings.normalizedMeasurementSystem == "IMPERIAL", role = Role.RadioButton) { onDeviceSettingsChanged(deviceSettings.copy(measurementSystem = "IMPERIAL")) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = deviceSettings.normalizedMeasurementSystem == "IMPERIAL", onClick = { onDeviceSettingsChanged(deviceSettings.copy(measurementSystem = "IMPERIAL")) }); Text(if (ru) "Имперская" else "Imperial")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsComposeScreen(
    state: DeviceUiState,
    language: String,
    activeSection: String?,
    onActiveSectionChanged: (String?) -> Unit,
    onDeviceScan: () -> Unit,
    onDeviceConnect: () -> Unit,
    onDeviceDisconnect: () -> Unit,
    onDeviceSelected: (String) -> Unit,
    deviceSettings: Ft10cDeviceSettings,
    stepGoal: Int,
    onStepGoalChanged: (Int) -> Unit,
    onDeviceSettingsChanged: (Ft10cDeviceSettings) -> Unit,
    onProfile: () -> Unit,
    onSyncModeChanged: (Boolean) -> Unit,
    onChooseDateTime: () -> Unit,
    onSyncTime: () -> Unit,
    phoneFinderSoundEnabled: Boolean,
    onPhoneFinderSoundChanged: (Boolean) -> Unit,
    phoneFinderVibrationEnabled: Boolean,
    onPhoneFinderVibrationChanged: (Boolean) -> Unit,
    phoneFinderRingtoneLabel: String,
    onChoosePhoneFinderRingtone: () -> Unit,
    onExportLog: () -> Unit,
    onLanguageChanged: (String) -> Unit,
    darkTheme: Boolean,
    onDarkThemeChanged: (Boolean) -> Unit,
    dateFormat: String,
    onDateFormatChanged: (String) -> Unit,
    timeFormat: String,
    onTimeFormatChanged: (String) -> Unit,
    alarms: List<Ft10cAlarm>,
    onAlarmsChanged: (List<Ft10cAlarm>) -> List<Ft10cAlarm>,
    wallClockNow: Long,
    onChooseAlarmTime: (Int, Int, Int, (Int, Int) -> Unit) -> Unit
) {
    val ru = language == "ru"
    val sections = listOf(
        "language" to (if (ru) "Язык / Language" else "Language / Язык"),
        "device" to (if (ru) "Устройство" else "Device"),
        "profile" to (if (ru) "Профиль пользователя" else "User profile"),
        "appearance" to (if (ru) "Цветовая схема" else "Color scheme"),
        "datetime" to (if (ru) "Дата и время" else "Date and time"),
        "alarms" to (if (ru) "Будильники" else "Alarms"),
        "phone" to (if (ru) "Поиск телефона" else "Phone finder"),
        "diagnostics" to (if (ru) "Диагностика приложения" else "App diagnostics")
    )
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (activeSection == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (ru) "НАСТРОЙКИ" else "SETTINGS", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                sections.forEach { (key, title) ->
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onActiveSectionChanged(key) },
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val icon = when (key) {
                                "language" -> Icons.Outlined.Translate
                                "device" -> Icons.Outlined.Devices
                                "profile" -> Icons.Outlined.FavoriteBorder
                                "appearance" -> Icons.Outlined.Palette
                                "datetime" -> Icons.Outlined.CalendarMonth
                                "alarms" -> Icons.Outlined.Alarm
                                "phone" -> Icons.Outlined.PhoneAndroid
                                else -> Icons.Outlined.Settings
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(title, modifier = Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.titleMedium)
                            Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else {
            // Every Settings subpage shares one scroll container. The app bar and
            // bottom navigation live outside this composable and remain stationary.
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            Text(sections.first { it.first == activeSection }.second, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 2.dp))
            when (activeSection) {
                "language" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ru) "ЯЗЫК ИНТЕРФЕЙСА" else "INTERFACE LANGUAGE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(ru, role = Role.RadioButton) { onLanguageChanged("ru") }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = ru, onClick = { onLanguageChanged("ru") }); Text("Русский")
                    }
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(!ru, role = Role.RadioButton) { onLanguageChanged("en") }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !ru, onClick = { onLanguageChanged("en") }); Text("English")
                    }
                }
                "device" -> DeviceComposeScreen(state = state, language = language, onScan = onDeviceScan, onConnect = onDeviceConnect, onDisconnect = onDeviceDisconnect, onSelect = onDeviceSelected, deviceSettings = deviceSettings, onDeviceSettingsChanged = onDeviceSettingsChanged)
                "profile" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ru) "Параметры профиля используются для расчёта расстояния и калорий." else "Profile values are used to estimate distance and calories.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onProfile, modifier = Modifier.fillMaxWidth()) { Text(if (ru) "Рост, вес, возраст и пол" else "Height, weight, age and sex") }
                    Divider()
                    var goalSlider by remember(stepGoal) { mutableStateOf(((stepGoal - org.ft10csync.app.Ft10cStepGoalScale.MIN_STEPS) / org.ft10csync.app.Ft10cStepGoalScale.STEP).toFloat()) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (ru) "Цель шагомера" else "Step goal", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${org.ft10csync.app.Ft10cStepGoalScale.MIN_STEPS + goalSlider.roundToInt() * org.ft10csync.app.Ft10cStepGoalScale.STEP}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = goalSlider,
                        onValueChange = { goalSlider = it },
                        valueRange = 0f..((org.ft10csync.app.Ft10cStepGoalScale.MAX_STEPS - org.ft10csync.app.Ft10cStepGoalScale.MIN_STEPS) / org.ft10csync.app.Ft10cStepGoalScale.STEP).toFloat(),
                        steps = org.ft10csync.app.Ft10cStepGoalScale.SLIDER_STEPS,
                        onValueChangeFinished = {
                            val selectedGoal = org.ft10csync.app.Ft10cStepGoalScale.MIN_STEPS + goalSlider.roundToInt() * org.ft10csync.app.Ft10cStepGoalScale.STEP
                            if (selectedGoal != stepGoal) onStepGoalChanged(selectedGoal)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(if (ru) "От 2 000 до 30 000 шагов · шаг 1 000" else "2,000–30,000 steps · 1,000-step increments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                "appearance" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ru) "Цветовая схема оформления приложения" else "App appearance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(!darkTheme, role = Role.RadioButton) { onDarkThemeChanged(false) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !darkTheme, onClick = { onDarkThemeChanged(false) }); Text(if (ru) "Светлая" else "Light")
                    }
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(darkTheme, role = Role.RadioButton) { onDarkThemeChanged(true) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = darkTheme, onClick = { onDarkThemeChanged(true) }); Text(if (ru) "Тёмная" else "Dark")
                    }
                }
                "datetime" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ru) "СИНХРОНИЗАЦИЯ ВРЕМЕНИ" else "TIME SYNCHRONIZATION", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    val status = state.syncStatus.takeUnless { it.contains("Изменение часов браслета отдельно не подтверждено", true) || it.contains("Bracelet clock change is not separately confirmed", true) || it.contains("has not been independently confirmed", true) }.orEmpty()
                    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(state.automaticSync, role = Role.RadioButton) { onSyncModeChanged(true) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = state.automaticSync, onClick = { onSyncModeChanged(true) }); Text(if (ru) "При подключении" else "On connection")
                    }
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(!state.automaticSync, role = Role.RadioButton) { onSyncModeChanged(false) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !state.automaticSync, onClick = { onSyncModeChanged(false) }); Text(if (ru) "Вручную" else "Manually")
                    }
                    OutlinedButton(onClick = onChooseDateTime, enabled = state.canChooseDateTime, modifier = Modifier.fillMaxWidth()) { Text(state.selectedDateTime.ifBlank { if (ru) "ВЫБРАТЬ ДАТУ И ВРЕМЯ" else "CHOOSE DATE AND TIME" }) }
                    Button(onClick = onSyncTime, enabled = state.canSyncTime, modifier = Modifier.fillMaxWidth()) { Text(if (ru) "СИНХРОНИЗИРОВАТЬ ВРЕМЯ" else "SYNC TIME") }
                    Divider()
                    Text(if (ru) "ФОРМАТ ДАТЫ" else "DATE FORMAT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(dateFormat == "DMY", role = Role.RadioButton) { onDateFormatChanged("DMY") }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = dateFormat == "DMY", onClick = { onDateFormatChanged("DMY") }); Text(if (ru) "ДД.ММ.ГГГГ" else "DD.MM.YYYY")
                    }
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(dateFormat == "MDY", role = Role.RadioButton) { onDateFormatChanged("MDY") }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = dateFormat == "MDY", onClick = { onDateFormatChanged("MDY") }); Text(if (ru) "ММ.ДД.ГГГГ" else "MM.DD.YYYY")
                    }
                    Divider()
                    Text(if (ru) "ФОРМАТ ВРЕМЕНИ" else "TIME FORMAT", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(timeFormat == "H24", role = Role.RadioButton) { onTimeFormatChanged("H24") }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = timeFormat == "H24", onClick = { onTimeFormatChanged("H24") }); Text(if (ru) "24 часа (14:30)" else "24-hour (14:30)")
                    }
                    Row(Modifier.fillMaxWidth().height(44.dp).selectable(timeFormat == "H12", role = Role.RadioButton) { onTimeFormatChanged("H12") }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = timeFormat == "H12", onClick = { onTimeFormatChanged("H12") }); Text(if (ru) "12 часов (2:30 PM)" else "12-hour (2:30 PM)")
                    }
                }
                "alarms" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ru) "Три будильника: без выбранных дней — одноразовый, с выбранными днями — повторяющийся. Изменения сохраняются локально и передаются браслету при подключении." else "Three alarms: no weekdays means one-shot; selected weekdays means repeating. Changes are saved locally and restored to the bracelet on connection.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    alarms.sortedBy { it.slot }.forEach { alarm ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (ru) "Будильник ${alarm.slot}" else "Alarm ${alarm.slot}", style = MaterialTheme.typography.titleMedium)
                                    Switch(checked = alarm.enabled, onCheckedChange = { enabled -> onAlarmsChanged(alarms.map { if (it.slot == alarm.slot) it.copy(enabled = enabled) else it }) })
                                }
                                OutlinedButton(onClick = { onChooseAlarmTime(alarm.slot, alarm.hour, alarm.minute) { h, m -> onAlarmsChanged(alarms.map { if (it.slot == alarm.slot) it.copy(hour = h, minute = m) else it }) } }, modifier = Modifier.fillMaxWidth()) {
                                    Text((if (ru) "Время: " else "Time: ") + if (timeFormat == "H12") java.text.SimpleDateFormat("h:mm a", Locale.US).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, alarm.hour); set(java.util.Calendar.MINUTE, alarm.minute) }.time) else "%02d:%02d".format(alarm.hour, alarm.minute))
                                }
                                // UI order is Monday-first; stored weekday IDs remain Sunday=0 ... Saturday=6.
                                val weekdayOrder = listOf(1, 2, 3, 4, 5, 6, 0)
                                val dayLabels = if (ru) listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс") else listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
                                Row(Modifier.fillMaxWidth()) {
                                    dayLabels.forEachIndexed { index, label ->
                                        val day = weekdayOrder[index]
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(label, style = MaterialTheme.typography.labelSmall)
                                            Checkbox(
                                                checked = day in alarm.weekdays,
                                                onCheckedChange = { checked ->
                                                    onAlarmsChanged(alarms.map {
                                                        if (it.slot == alarm.slot) {
                                                            it.copy(weekdays = if (checked) it.weekdays + day else it.weekdays - day)
                                                        } else it
                                                    })
                                                }
                                            )
                                        }
                                    }
                                }
                                Text(
                                    when {
                                        alarm.weekdays.size == 7 -> if (ru) "Каждый день" else "Every day"
                                        alarm.weekdays.isEmpty() -> {
                                            val date = alarm.oneShotDate?.let { raw ->
                                                runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(raw) }.getOrNull()?.let { parsed ->
                                                    java.text.SimpleDateFormat(if (dateFormat == "MDY") "MM.dd.yyyy" else "dd.MM.yyyy", Locale.US).format(parsed)
                                                }
                                            }
                                            if (alarm.enabled) {
                                                val relative = when (org.ft10csync.app.alarm.Ft10cAlarmDates.relativeStatus(alarm, wallClockNow)) {
                                                    org.ft10csync.app.alarm.Ft10cAlarmDates.OneShotStatus.TODAY -> if (ru) "Один раз — сегодня" else "Once — today"
                                                    org.ft10csync.app.alarm.Ft10cAlarmDates.OneShotStatus.TOMORROW -> if (ru) "Один раз — завтра" else "Once — tomorrow"
                                                    org.ft10csync.app.alarm.Ft10cAlarmDates.OneShotStatus.OVERDUE -> if (ru) "Одноразовый · срок прошёл" else "One-shot · overdue"
                                                    else -> if (ru) "Одноразовый · дата будет назначена" else "One-shot · date pending"
                                                }
                                                if (date.isNullOrBlank()) relative else "$relative, $date"
                                            } else if (ru) "Одноразовый · не активен" else "One-shot · inactive"
                                        }
                                        else -> if (ru) "Выбранные дни" else "Selected days"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                "phone" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ru) "Действия при активации функции «Найти телефон»" else "Actions when “Find phone” is activated", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (ru) "Звуковой сигнал" else "Sound alert")
                        Switch(checked = phoneFinderSoundEnabled, onCheckedChange = onPhoneFinderSoundChanged)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (ru) "Вибрация" else "Vibration")
                        Switch(checked = phoneFinderVibrationEnabled, onCheckedChange = onPhoneFinderVibrationChanged)
                    }
                    Text(if (ru) "Мелодия: $phoneFinderRingtoneLabel" else "Ringtone: $phoneFinderRingtoneLabel", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onChoosePhoneFinderRingtone, modifier = Modifier.fillMaxWidth()) { Text(if (ru) "ВЫБРАТЬ МЕЛОДИЮ" else "CHOOSE RINGTONE") }
                }
                "diagnostics" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ru) "ТЕХНИЧЕСКИЙ ЖУРНАЛ" else "TECHNICAL LOG", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    OutlinedButton(onClick = onExportLog, modifier = Modifier.fillMaxWidth()) { Text(if (ru) "СОХРАНИТЬ ЖУРНАЛ В TXT" else "SAVE LOG AS TXT") }
                    val lines = remember(state.logText) { state.logText.lineSequence().filter { it.isNotBlank() }.toList() }
                    Card(Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 420.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        if (lines.isEmpty()) {
                            Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) { Text(if (ru) "Журнал пока пуст" else "The log is empty", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
                                items(lines) { line -> Text(line, style = MaterialTheme.typography.labelSmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun TodayComposeScreen(state: TodayScreenState?, language: String) {
    val ru = language == "ru"
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (ru) "СЕГОДНЯ" else "TODAY", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MetricCard(
            title = if (ru) "ШАГИ СЕГОДНЯ" else "TODAY'S STEPS",
            value = if (state?.hasTodayData == true) state.steps.toString() else "—",
            unit = if (ru) "шагов" else "steps",
            accent = Color(0xFF28734A),
            detail = state?.stepHistoryStatus ?: if (state?.hasTodayData == true) {
                if (ru) "Данные за сегодня" else "Today's data"
            } else if (ru) "Ожидание данных за сегодня" else "Waiting for today's data"
        )
        MetricCard(
            title = if (ru) "БАТАРЕЯ БРАСЛЕТА" else "BRACELET BATTERY",
            value = state?.batteryPercent?.toString() ?: "—",
            unit = "%",
            accent = if ((state?.batteryPercent ?: 100) <= 20) Color(0xFFB23A48) else Color(0xFF28734A),
            detail = if (ru) "Последний достоверный ответ браслета" else "Last valid bracelet response"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            MetricCard(
                modifier = Modifier.weight(1f),
                title = if (ru) "РАССТОЯНИЕ" else "DISTANCE",
                value = if (state?.hasTodayData == true) String.format(Locale.US, "%.2f", state.activity.distanceKm) else "—",
                unit = if (ru) "км" else "km",
                accent = Color(0xFF28734A),
                detail = if (ru) "По данным профиля" else "Profile-based estimate"
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                title = if (ru) "КАЛОРИИ" else "CALORIES",
                value = if (state?.hasTodayData == true) state.activity.caloriesKcal.toInt().toString() else "—",
                unit = if (ru) "ккал" else "kcal",
                accent = Color(0xFFB36B20),
                detail = if (ru) "Оценка активности" else "Activity estimate"
            )
        }
        Text(
            if (ru) "Новые измерения автоматически сохраняются в телефоне." else "New measurements are saved automatically on the phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun HistoryComposeScreen(
    state: HistoryUiState,
    language: String,
    dateFormat: String,
    timeFormat: String,
    expanded: Boolean,
    onRefresh: () -> Unit,
    onExpandedChanged: (Boolean) -> Unit
) {
    val ru = language == "ru"
    val snapshot = state.snapshot
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (ru) "ИСТОРИЯ ИЗМЕРЕНИЙ" else "MEASUREMENT HISTORY", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (snapshot == null) { if (ru) "История ещё загружается" else "History is loading" }
            else if (ru) "Сохранено измерений: ${snapshot.measurementCount} · Пульс: ${snapshot.heartRate.size} · Давление: ${snapshot.bloodPressure.size}"
            else "Saved measurements: ${snapshot.measurementCount} · Heart rate: ${snapshot.heartRate.size} · Blood pressure: ${snapshot.bloodPressure.size}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.isLoading && snapshot == null) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        state.errorMessage?.let { Text(if (ru) "Ошибка чтения истории: $it" else "History read error: $it", color = MaterialTheme.colorScheme.error) }
        // Repository already returns measurements in chronological order. Keep that
        // order so the x-axis represents time from oldest to newest.
        val hr = snapshot?.heartRate.orEmpty()
        HistoryChartCard(
            title = if (ru) "Пульс · последние 30 измерений" else "Heart rate · last 30 readings",
            values = listOf(hr.map { it.value1 }),
            timestamps = hr.map { it.timestamp },
            labels = listOf(if (ru) "Пульс" else "Heart rate"),
            colors = listOf(Color(0xFFB23A48)),
            unit = if (ru) "уд/мин" else "bpm",
            emptyText = if (ru) "Нет сохранённых измерений пульса" else "No saved heart-rate readings",
            dateFormat = dateFormat,
            timeFormat = timeFormat,
            language = language
        )
        val bp = snapshot?.bloodPressure.orEmpty()
        HistoryChartCard(
            title = if (ru) "Давление · верхнее и нижнее" else "Blood pressure · systolic and diastolic",
            values = listOf(bp.map { it.value1 }, bp.map { it.value2 }),
            timestamps = bp.map { it.timestamp },
            labels = if (ru) listOf("Верхнее", "Нижнее") else listOf("Systolic", "Diastolic"),
            colors = listOf(Color(0xFF245A86), Color(0xFF4D9B83)),
            unit = if (ru) "мм рт. ст." else "mmHg",
            emptyText = if (ru) "Нет сохранённых измерений давления" else "No saved blood-pressure readings",
            dateFormat = dateFormat,
            timeFormat = timeFormat,
            language = language
        )
        val steps = sortDailyStepsChronologically(snapshot?.dailySteps.orEmpty())
        HistoryStepsCard(steps, ru, dateFormat)
        OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) { Text(if (ru) "Запросить историю с браслета" else "Request history from bracelet") }
    }
}

@Composable
private fun HistoryChartCard(
    title: String,
    values: List<List<Float>>,
    timestamps: List<Long>,
    labels: List<String>,
    colors: List<Color>,
    unit: String,
    emptyText: String,
    dateFormat: String,
    timeFormat: String,
    language: String
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (values.all { it.isEmpty() }) {
                Text(emptyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val all = values.flatten()
                val rawMin = all.minOrNull() ?: 0f
                val rawMax = all.maxOrNull() ?: 1f
                val span = (rawMax - rawMin).coerceAtLeast(1f)
                val minValue = kotlin.math.floor((rawMin - span * 0.12f) / 10f) * 10f
                val maxValue = kotlin.math.ceil((rawMax + span * 0.12f) / 10f) * 10f
                val safeMax = if (maxValue <= minValue) minValue + 10f else maxValue
                val tickValues = (0..4).map { safeMax - (safeMax - minValue) * it / 4f }
                val chartTextColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
                val chartGridColor = MaterialTheme.colorScheme.outlineVariant
                var selectedPoint by remember(timestamps, values) { mutableIntStateOf(-1) }
                if (selectedPoint in timestamps.indices) {
                    val date = java.text.SimpleDateFormat(if (dateFormat == "MDY") "MM.dd.yyyy ${if (timeFormat == "H12") "h:mm:ss a" else "HH:mm:ss"}" else "dd.MM.yyyy ${if (timeFormat == "H12") "h:mm:ss a" else "HH:mm:ss"}", Locale.getDefault())
                        .format(java.util.Date(timestamps[selectedPoint]))
                    val reading = values.mapIndexedNotNull { index, series ->
                        series.getOrNull(selectedPoint)?.let { "${labels.getOrElse(index) { "Value" }}: ${it.toInt()}" }
                    }.joinToString(" · ")
                    Text("$date  ·  $reading $unit", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                } else {
                    Text(if (language == "ru") "Нажмите на точку для просмотра измерения" else "Tap a point to see its reading",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Canvas(Modifier.fillMaxWidth().height(208.dp).pointerInput(timestamps, values) {
                    detectTapGestures { tap ->
                        if (timestamps.isNotEmpty()) {
                            val left = 52.dp.toPx()
                            val right = size.width.toFloat() - 32.dp.toPx()
                            val fraction = ((tap.x - left) / (right - left).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            selectedPoint = (fraction * (timestamps.size - 1)).toInt().coerceIn(0, timestamps.lastIndex)
                        }
                    }
                }) {
                    val left = 52.dp.toPx()
                    val right = size.width - 32.dp.toPx()
                    val top = 14f
                    val bottom = size.height - 42f
                    val native = drawContext.canvas.nativeCanvas
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = chartTextColor
                        textSize = 10f * density
                        textAlign = android.graphics.Paint.Align.RIGHT
                    }
                    tickValues.forEachIndexed { index, tick ->
                        val y = top + (bottom - top) * index / 4f
                        drawLine(chartGridColor, Offset(left, y), Offset(right, y), 1f)
                        native.drawText(tick.toInt().toString(), left - 7f, y + 4f, paint)
                    }
                    val axisPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = chartTextColor
                        textSize = 9f * density
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    if (timestamps.isNotEmpty()) {
                        val formatter = java.text.SimpleDateFormat(if (dateFormat == "MDY") "MM.dd" else "dd.MM", Locale.getDefault())
                        native.drawText(formatter.format(java.util.Date(timestamps.first())), left, size.height - 8f, axisPaint)
                        if (timestamps.size > 1) native.drawText(
                            formatter.format(java.util.Date(timestamps.last())), right, size.height - 8f, axisPaint)
                    }
                    values.forEachIndexed { series, data ->
                        if (data.isNotEmpty()) {
                            val denom = (data.size - 1).coerceAtLeast(1)
                            val points = data.mapIndexed { i, value ->
                                Offset(left + (right - left) * i / denom, bottom - (value - minValue) / (safeMax - minValue) * (bottom - top))
                            }
                            points.zipWithNext().forEach { (a, b) -> drawLine(colors.getOrElse(series) { Color.Gray }, a, b, 2.5f, cap = StrokeCap.Round) }
                            points.forEachIndexed { index, point ->
                                drawCircle(colors.getOrElse(series) { Color.Gray }, if (index == selectedPoint) 10.dp.toPx() else 4.dp.toPx(), point)
                                if (index == selectedPoint) drawCircle(Color.White, 3.dp.toPx(), point)
                            }
                        }
                    }
                }
                Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    labels.forEachIndexed { i, label ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.width(9.dp).height(9.dp).background(colors.getOrElse(i) { Color.Gray }, RoundedCornerShape(5.dp)))
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryStepsCard(steps: List<Pair<String, Int>>, ru: Boolean, dateFormat: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (ru) "Шаги · история по дням" else "Steps · daily history", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (steps.isEmpty()) Text(if (ru) "Нет сохранённой истории шагов" else "No saved step history", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                val maxSteps = (steps.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
                steps.takeLast(14).forEach { (day, count) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val displayDate = runCatching {
                            val parsed = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(day)
                            if (parsed != null) java.text.SimpleDateFormat(if (dateFormat == "MDY") "MM.dd.yyyy" else "dd.MM.yyyy", java.util.Locale.getDefault()).format(parsed) else day
                        }.getOrElse { day }
                        Text(displayDate, modifier = Modifier.width(88.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        Box(Modifier.weight(1f).height(12.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))) {
                            Box(Modifier.fillMaxWidth(count.toFloat() / maxSteps).height(12.dp).background(Color(0xFF28734A), RoundedCornerShape(6.dp)))
                        }
                        Text(count.toString(), modifier = Modifier.width(58.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthComposeScreen(state: TodayScreenState?, language: String, dateFormat: String, timeFormat: String) {
    val ru = language == "ru"
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (ru) "ПОСЛЕДНИЕ ИЗМЕРЕНИЯ" else "LATEST MEASUREMENTS", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MetricCard(
            title = if (ru) "ПУЛЬС" else "HEART RATE",
            value = state?.heartRateBpm?.toString() ?: "—",
            unit = if (ru) "уд/мин" else "bpm",
            accent = Color(0xFFB23A48),
            detail = state?.heartRateTimestamp?.let { timestamp ->
                val stamp = java.text.SimpleDateFormat(if (dateFormat == "MDY") "MM.dd.yyyy ${if (timeFormat == "H12") "h:mm a" else "HH:mm"}" else "dd.MM.yyyy ${if (timeFormat == "H12") "h:mm a" else "HH:mm"}", (if (timeFormat == "H12") Locale.US else Locale.getDefault())).format(java.util.Date(timestamp))
                if (ru) "Последнее измерение: $stamp" else "Last measurement: $stamp"
            }
                ?: if (ru) "Ожидание измерения с браслета" else "Waiting for bracelet measurement"
        )
        MetricCard(
            title = if (ru) "АРТЕРИАЛЬНОЕ ДАВЛЕНИЕ" else "BLOOD PRESSURE",
            value = if (state?.systolic != null && state.diastolic != null) "${state.systolic} / ${state.diastolic}" else "— / —",
            unit = if (ru) "мм рт. ст." else "mmHg",
            accent = Color(0xFF245A86),
            detail = state?.pressureTimestamp?.let { timestamp ->
                val stamp = java.text.SimpleDateFormat(if (dateFormat == "MDY") "MM.dd.yyyy ${if (timeFormat == "H12") "h:mm a" else "HH:mm"}" else "dd.MM.yyyy ${if (timeFormat == "H12") "h:mm a" else "HH:mm"}", (if (timeFormat == "H12") Locale.US else Locale.getDefault())).format(java.util.Date(timestamp))
                if (ru) "Последнее измерение: $stamp" else "Last measurement: $stamp"
            }
                ?: if (ru) "Ожидание измерения с браслета" else "Waiting for bracelet measurement"
        )
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Text(
                if (ru) "Показаны последние значения, полученные от браслета. Новые измерения автоматически обновляют экран и сохраняются в телефоне. Показатели предназначены для наблюдения и не являются медицинским диагнозом."
                else "The latest values received from the bracelet are shown here. New measurements update this screen automatically and are saved on the phone. These readings are for tracking and are not a medical diagnosis.",
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    unit: String,
    accent: Color,
    detail: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(value, style = MaterialTheme.typography.headlineMedium, color = accent)
                Text(unit, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
