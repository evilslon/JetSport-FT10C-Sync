package org.ft10csync.app.presentation

import org.ft10csync.app.StepProfile
import org.ft10csync.app.data.ActiveDayRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Immutable latest HR/BP values presented by the Today dashboard. */
data class MeasurementState(
    val heartRateBpm: Int? = null,
    val heartRateTime: String? = null,
    val heartRateTimestamp: Long? = null,
    val systolic: Int? = null,
    val diastolic: Int? = null,
    val pressureTime: String? = null,
    val pressureTimestamp: Long? = null
) {
    fun withHeartRate(bpm: Int, timeLabel: String, timestamp: Long = System.currentTimeMillis()): MeasurementState {
        require(bpm > 0) { "Heart rate must be positive" }
        return copy(heartRateBpm = bpm, heartRateTime = timeLabel, heartRateTimestamp = timestamp)
    }

    fun withBloodPressure(top: Int, bottom: Int, timeLabel: String, timestamp: Long = System.currentTimeMillis()): MeasurementState {
        require(top > 0 && bottom > 0) { "Blood pressure values must be positive" }
        return copy(systolic = top, diastolic = bottom, pressureTime = timeLabel, pressureTimestamp = timestamp)
    }
}

/**
 * Coordinates the Today dashboard presentation without owning Android views.
 * The Activity forwards lifecycle and BLE events; this controller resolves the active
 * current calendar day, requests persisted data, and sends immutable UI state to the renderer.
 */
class DashboardScreenController(
    activeDayRepository: ActiveDayRepository,
    private val viewModel: DashboardViewModel,
    private val profileProvider: () -> StepProfile,
    private val languageProvider: () -> String,
    private val timeFormatProvider: () -> String = { "H24" },
    private val logger: (String) -> Unit,
    initialBatteryPercent: Int? = null
) {
    private val activeDayState = ActiveDayState(activeDayRepository.lastBraceletDayKey) { dayKey ->
        activeDayRepository.lastBraceletDayKey = dayKey
        logger("ACTIVE DAY: saved bracelet day=$dayKey")
    }

    private var todayStateListener: ((TodayScreenState) -> Unit)? = null
    private var latestActivity: org.ft10csync.app.StepMetrics? = null
    private var latestSteps: Int = 0
    private var latestHasTodayData: Boolean = false
    private var requestedDayKey: String? = null
    private var measurementState = MeasurementState()
    private var latestHeartRateTimestamp: Long = 0L
    private var latestBloodPressureTimestamp: Long = 0L
    private var batteryPercent: Int? = initialBatteryPercent?.coerceIn(0, 100)
    private var stepHistoryStatusKey: String? = null
    private var stepHistoryStatusCount: Int = 0

    /** Publishes the same immutable dashboard snapshot to the Compose presentation layer. */
    fun bindTodayStateListener(listener: (TodayScreenState) -> Unit) {
        todayStateListener = listener
        renderToday()
    }

    fun updateHeartRate(bpm: Int, timeLabel: String) {
        val timestamp = System.currentTimeMillis()
        measurementState = measurementState.withHeartRate(bpm, formatMeasurementTime(timestamp), timestamp)
        latestHeartRateTimestamp = timestamp
        renderToday()
    }

    fun updateBloodPressure(top: Int, bottom: Int, timeLabel: String) {
        val timestamp = System.currentTimeMillis()
        measurementState = measurementState.withBloodPressure(top, bottom, formatMeasurementTime(timestamp), timestamp)
        latestBloodPressureTimestamp = timestamp
        renderToday()
    }

    fun updateTimeFormat() {
        measurementState = measurementState.copy(
            heartRateTime = measurementState.heartRateTimestamp?.let(::formatMeasurementTime),
            pressureTime = measurementState.pressureTimestamp?.let(::formatMeasurementTime)
        )
        renderToday()
    }

    fun updateBattery(percent: Int) {
        batteryPercent = percent.coerceIn(0, 100)
        renderToday()
    }

    fun updateStepHistoryStatus(statusKey: String, count: Int = 0) {
        stepHistoryStatusKey = statusKey
        stepHistoryStatusCount = count
        renderToday()
    }

    fun onLivePacket(dayKey: String) {
        activeDayState.onLivePacket(dayKey)
    }

    fun onDisconnected() {
        activeDayState.onDisconnected()
    }

    fun refresh() {
        // The phone calendar is the cold-start/offline fallback. After a live B1
        // packet arrives in this connection session, the bracelet-reported day
        // defines Today (including an intentional manual date change). B2 history
        // records never participate in active-day selection.
        val phoneDay = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val dayKey = activeDayState.resolveDayKey(phoneDay)
        if (requestedDayKey != dayKey) {
            requestedDayKey = dayKey
            latestSteps = 0
            latestHasTodayData = false
            latestActivity = org.ft10csync.app.StepMetrics(0.0, 0.0, 0, 0)
            renderToday()
            logger("TODAY DASHBOARD: date changed to $dayKey; stale daily metrics cleared")
        }
        viewModel.refresh(dayKey, profileProvider())
    }

    fun render(state: DashboardUiState) {
        val snapshot = state.snapshot
        val activity = state.activity
        if (snapshot == null || activity == null) {
            state.errorMessage?.let { logger("DATABASE READ ERROR: $it") }
            return
        }

        latestSteps = snapshot.todaySteps
        latestHasTodayData = snapshot.hasTodayData
        latestActivity = activity
        restorePersistedMeasurements(snapshot)
        renderToday()
    }

    private fun restorePersistedMeasurements(snapshot: org.ft10csync.app.data.MeasurementRepository.DashboardSnapshot) {
        snapshot.latestHeartRate?.let { entry ->
            if (entry.timestamp > latestHeartRateTimestamp && entry.value1 > 0f) {
                measurementState = measurementState.withHeartRate(
                    entry.value1.toInt(), formatMeasurementTime(entry.timestamp), entry.timestamp
                )
                latestHeartRateTimestamp = entry.timestamp
            }
        }
        snapshot.latestBloodPressure?.let { entry ->
            if (entry.timestamp > latestBloodPressureTimestamp && entry.value1 > 0f && entry.value2 > 0f) {
                measurementState = measurementState.withBloodPressure(
                    entry.value1.toInt(), entry.value2.toInt(), formatMeasurementTime(entry.timestamp), entry.timestamp
                )
                latestBloodPressureTimestamp = entry.timestamp
            }
        }
    }

    private fun formatMeasurementTime(timestamp: Long): String =
        SimpleDateFormat(if (timeFormatProvider() == "H12") "h:mm:ss a" else "HH:mm:ss", if (timeFormatProvider() == "H12") Locale.US else Locale.getDefault()).format(Date(timestamp))

    private fun renderToday() {
        val activity = latestActivity ?: return
        val measurements = measurementState
        val state = TodayScreenState(
            steps = latestSteps,
            activity = activity,
            hasTodayData = latestHasTodayData,
            heartRateBpm = measurements.heartRateBpm,
            heartRateTime = measurements.heartRateTime,
            heartRateTimestamp = measurements.heartRateTimestamp,
            systolic = measurements.systolic,
            diastolic = measurements.diastolic,
            pressureTime = measurements.pressureTime,
            pressureTimestamp = measurements.pressureTimestamp,
            batteryPercent = batteryPercent,
            stepHistoryStatus = when (stepHistoryStatusKey) {
                "last_hour" -> if (languageProvider() == "ru") "Последний час: $stepHistoryStatusCount шагов" else "Last hour: $stepHistoryStatusCount steps"
                "receiving" -> if (languageProvider() == "ru") "Получено записей: $stepHistoryStatusCount (ожидание завершения)" else "Received records: $stepHistoryStatusCount (waiting for completion)"
                "synced" -> if (languageProvider() == "ru") "История синхронизирована: $stepHistoryStatusCount записей" else "History synchronized: $stepHistoryStatusCount records"
                else -> null
            }
        )
        todayStateListener?.invoke(state)
    }
}
