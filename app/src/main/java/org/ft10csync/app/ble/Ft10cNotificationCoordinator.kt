package org.ft10csync.app.ble

import android.os.Handler
import org.ft10csync.app.data.MeasurementRepository
import org.ft10csync.app.protocol.Ft10cNotificationDecoder
import org.ft10csync.app.protocol.Ft10cNotificationEvent
import org.ft10csync.app.sync.Ft10cBatteryCoordinator
import org.ft10csync.app.sync.Ft10cHistoryCoordinator
import org.ft10csync.app.sync.Ft10cVitalHistoryCoordinator
import org.ft10csync.app.protocol.Ft10cHrHistoryRecord
import org.ft10csync.app.protocol.Ft10cBpHistoryRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Application-layer notification workflow. It translates decoded FT-10C notifications
 * into persistence and presentation events without owning an Activity or a GATT object.
 * Android BLE callbacks should forward immutable notification values to [handle].
 */
internal class Ft10cNotificationCoordinator(
    private val historyCoordinator: Ft10cHistoryCoordinator,
    private val vitalHistoryCoordinator: Ft10cVitalHistoryCoordinator,
    private val batteryCoordinator: Ft10cBatteryCoordinator,
    private val measurementRepository: MeasurementRepository,
    private val eventDispatcher: BleUiEventDispatcher,
    private val mainHandler: Handler,
    private val saveBatteryPercent: (Int) -> Unit,
    private val onLog: (String) -> Unit
) {
    private var historyRequestStartedAtMs: Long = 0L
    private var vitalRequestHandler: ((Ft10cVitalHistoryCoordinator.Stream) -> Unit)? = null
    private var vitalTimeout: Runnable? = null

    /** Runtime supplies the outbound-command handler after its command channel is composed. */
    fun setVitalHistoryRequestHandler(handler: ((Ft10cVitalHistoryCoordinator.Stream) -> Unit)?) {
        vitalRequestHandler = handler
    }

    fun onVitalRequestAccepted(stream: Ft10cVitalHistoryCoordinator.Stream) {
        if (!vitalHistoryCoordinator.begin(stream)) {
            onLog("VITAL HISTORY: unable to begin $stream stream (${vitalHistoryCoordinator.requestDecision()})")
            return
        }
        vitalTimeout?.let(mainHandler::removeCallbacks)
        val timeout = Runnable {
            val result = vitalHistoryCoordinator.onTimeout()
            if (result != null) onLog("VITAL HISTORY $stream: timeout; discarded ${result.stagedCount} staged records; RX blocked until reconnect")
        }
        vitalTimeout = timeout
        mainHandler.postDelayed(timeout, Ft10cVitalHistoryCoordinator.DEFAULT_TIMEOUT_MS)
        onLog("VITAL HISTORY $stream: session started")
    }

    fun cancelVitalTimeoutForLifecycle() { cancelVitalTimeout() }

    private fun cancelVitalTimeout() {
        vitalTimeout?.let(mainHandler::removeCallbacks)
        vitalTimeout = null
    }
    private val historyTimeout = Runnable {
        historyRequestStartedAtMs = 0L
        historyCoordinator.onTimeout()?.let { timeout ->
            onLog("STEP HISTORY: timeout waiting for B2 FD; discarded incomplete session (${timeout.discardedRecordCount} staged records); B2 RX blocked until reconnect because protocol has no request ID; previous saved history retained")
        }
    }

    fun onHistoryRequestAccepted() {
        historyRequestStartedAtMs = System.currentTimeMillis()
        mainHandler.removeCallbacks(historyTimeout)
        mainHandler.postDelayed(historyTimeout, Ft10cHistoryCoordinator.DEFAULT_TIMEOUT_MS)
    }

    fun cancelHistoryTimeout() {
        mainHandler.removeCallbacks(historyTimeout)
        historyRequestStartedAtMs = 0L
    }
    fun handle(uuid: UUID, value: ByteArray) {
        onLog("NOTIFY $uuid: ${value.toHex()}")
        when (val event = Ft10cNotificationDecoder.decode(uuid, value)) {
            is Ft10cNotificationEvent.AuxiliaryChannel -> {
                onLog("FF00 CHANNEL RX FF02 len=${event.payload.size} HEX=${event.payload.toHex()}")
            }
            is Ft10cNotificationEvent.LiveSteps -> {
                val dayKey = "%04d-%02d-%02d".format(Locale.US, event.year, event.month, event.day)
                val hourKey = "$dayKey %02d:00".format(Locale.US, event.hour)
                eventDispatcher.dispatch(BleUiEvent.LiveDayChanged(dayKey))
                val calendar = java.util.Calendar.getInstance().apply {
                    set(event.year, event.month - 1, event.day, event.hour, 0, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                measurementRepository.upsertLiveStepHour(calendar.timeInMillis, dayKey, event.count, System.currentTimeMillis())
                eventDispatcher.dispatch(BleUiEvent.LiveStepsChanged(event.count))
                onLog("STEP B1: $hourKey = ${event.count} steps")
            }
            is Ft10cNotificationEvent.HistoryPacket -> handleHistoryPacket(event.payload)
            is Ft10cNotificationEvent.VitalHistoryPacket -> handleVitalHistoryPacket(event.stream, event.payload)
            is Ft10cNotificationEvent.Battery -> {
                val percent = event.percent
                // The Activity may be absent while the foreground BLE service is alive.
                // Persist the value so a newly created dashboard can render it immediately.
                saveBatteryPercent(percent)
                eventDispatcher.dispatch(BleUiEvent.BatteryReceived(percent))
                batteryCoordinator.onResponse()
                onLog("BATTERY A2: byte1=$percent -> $percent%; successful response timestamp saved (raw=${value.toHex()})")
            }
            is Ft10cNotificationEvent.HeartRate -> {
                measurementRepository.insertMeasurement("HR", event.bpm.toFloat(), 0f, System.currentTimeMillis())
                eventDispatcher.dispatch(BleUiEvent.HeartRateReceived(event.bpm, nowTime()))
                onLog("Heart-rate measurement recognized: ${event.bpm} bpm; saved locally")
            }
            is Ft10cNotificationEvent.BloodPressure -> {
                measurementRepository.insertMeasurement("BP", event.systolic.toFloat(), event.diastolic.toFloat(), System.currentTimeMillis())
                eventDispatcher.dispatch(BleUiEvent.BloodPressureReceived(event.systolic, event.diastolic, nowTime()))
                onLog("Blood-pressure measurement recognized: ${event.systolic}/${event.diastolic}; saved locally")
            }
            Ft10cNotificationEvent.PhoneFinderActivated -> {
                onLog("PHONE FINDER: confirmed D1 0A notification received from FT-10C; starting phone alert")
                eventDispatcher.dispatch(BleUiEvent.PhoneFinderActivated)
            }
            Ft10cNotificationEvent.MeasurementIntermediate ->
                onLog("Measurement control/intermediate message received")
            null -> Unit
        }
    }

    private fun handleHistoryPacket(payload: ByteArray) {
        when (val result = historyCoordinator.onPacket(payload)) {
            is Ft10cHistoryCoordinator.PacketResult.Ignored ->
                onLog("STEP HISTORY RX ignored: ${result.reason}; raw=${payload.toHex()}")
            is Ft10cHistoryCoordinator.PacketResult.RecordAccepted -> {
                val record = result.record
                val key = "%04d-%02d-%02d %02d:00".format(record.year, record.month, record.day, record.hour)
                onLog("STEP HISTORY RX: $key total=${record.totalSteps}, run=${record.runSteps}/${record.runDurationMinutes}m, walk=${record.walkSteps}/${record.walkDurationMinutes}m, uncategorized=${record.uncategorizedSteps}")
                eventDispatcher.dispatch(BleUiEvent.HistoryProgress(result.recordCount))
            }
            is Ft10cHistoryCoordinator.PacketResult.Completed -> {
                val requestStartedAtMs = historyRequestStartedAtMs
                cancelHistoryTimeout()
                if (result.valid) {
                    val records = result.records
                    measurementRepository.commitStepHistory(records, requestStartedAtMs) { commit ->
                        commit.onSuccess { preservedLiveTotals ->
                            onLog("STEP HISTORY COMPLETE: ${records.size} records committed; preserved newer B1 totals=$preservedLiveTotals; B2 FD trailing=${result.trailingByte?.let { "%02X".format(it) } ?: "none"}")
                            eventDispatcher.dispatch(BleUiEvent.HistoryCommitted(records.size))
                        }.onFailure { error ->
                            onLog("STEP HISTORY DATABASE ERROR: ${error.javaClass.simpleName}: ${error.message}; previous saved history retained")
                        }
                        vitalRequestHandler?.invoke(Ft10cVitalHistoryCoordinator.Stream.HR)
                    }
                } else {
                    onLog("STEP HISTORY ABORTED: malformed record seen; retained previous saved history")
                }
            }
            is Ft10cHistoryCoordinator.PacketResult.Invalid ->
                onLog("STEP HISTORY INVALID: ${result.reason}; raw=${payload.toHex()}")
        }
    }


    private fun handleVitalHistoryPacket(
        stream: Ft10cNotificationEvent.VitalHistoryPacket.Stream,
        payload: ByteArray
    ) {
        val expected = when (stream) {
            Ft10cNotificationEvent.VitalHistoryPacket.Stream.HR -> Ft10cVitalHistoryCoordinator.Stream.HR
            Ft10cNotificationEvent.VitalHistoryPacket.Stream.BP -> Ft10cVitalHistoryCoordinator.Stream.BP
        }
        if (vitalHistoryCoordinator.activeStream != expected) {
            onLog("VITAL HISTORY RX ignored: $stream packet outside matching active stream; raw=${payload.toHex()}")
            return
        }
        when (val result = vitalHistoryCoordinator.accept(payload)) {
            is Ft10cVitalHistoryCoordinator.PacketResult.Ignored -> onLog("VITAL HISTORY RX ignored: ${result.reason}; raw=${payload.toHex()}")
            is Ft10cVitalHistoryCoordinator.PacketResult.Invalid -> onLog("VITAL HISTORY $stream invalid: ${result.reason}; raw=${payload.toHex()}")
            is Ft10cVitalHistoryCoordinator.PacketResult.Record -> onLog("VITAL HISTORY $stream RX record #${result.count}: ${result.value}")
            is Ft10cVitalHistoryCoordinator.PacketResult.Completed -> {
                cancelVitalTimeout()
                if (!result.valid) {
                    onLog("VITAL HISTORY $stream aborted: malformed packet; prior DB data retained")
                    if (expected == Ft10cVitalHistoryCoordinator.Stream.HR) vitalRequestHandler?.invoke(Ft10cVitalHistoryCoordinator.Stream.BP)
                    return
                }
                val hr = result.records.filterIsInstance<Ft10cHrHistoryRecord>()
                val bp = result.records.filterIsInstance<Ft10cBpHistoryRecord>()
                measurementRepository.commitVitalHistory(hr, bp) { commit ->
                    commit.onSuccess { count ->
                        onLog("VITAL HISTORY $stream complete: ${result.records.size} staged, $count inserted; terminator trailing=${result.trailingByte?.let { "%02X".format(it) } ?: "none"}")
                        eventDispatcher.dispatch(BleUiEvent.VitalHistoryCommitted(count))
                    }.onFailure { error ->
                        onLog("VITAL HISTORY $stream DB ERROR: ${error.javaClass.simpleName}: ${error.message}; previous saved data retained")
                    }
                    if (expected == Ft10cVitalHistoryCoordinator.Stream.HR) vitalRequestHandler?.invoke(Ft10cVitalHistoryCoordinator.Stream.BP)
                    else onLog("VITAL HISTORY sequence complete (HR then BP)")
                }
            }
        }
    }

    private fun nowTime(): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
    private fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}
