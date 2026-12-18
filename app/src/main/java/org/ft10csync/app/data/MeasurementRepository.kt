package org.ft10csync.app.data

import android.content.Context
import org.ft10csync.app.MeasurementDatabase
import org.ft10csync.app.MeasurementEntry
import org.ft10csync.app.StepDayAggregate
import org.ft10csync.app.protocol.Ft10cStepRecord
import org.ft10csync.app.protocol.Ft10cHrHistoryRecord
import org.ft10csync.app.protocol.Ft10cBpHistoryRecord
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Serial data-access boundary. SQLite work never runs on the UI thread. */
class MeasurementRepository(
    context: Context,
    private val callbackExecutor: Executor,
    private val logger: (String) -> Unit = {}
) : AutoCloseable {
    private val database = MeasurementDatabase(context.applicationContext)
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "jetsport-database").apply { isDaemon = true }
    }

    data class DashboardSnapshot(
        val todaySteps: Int,
        val stepAggregate: StepDayAggregate,
        val hasTodayData: Boolean,
        val latestHeartRate: MeasurementEntry?,
        val latestBloodPressure: MeasurementEntry?
    )

    data class HistorySnapshot(
        val dailySteps: List<Pair<String, Int>>,
        val heartRate: List<MeasurementEntry>,
        val bloodPressure: List<MeasurementEntry>,
        val measurementCount: Int,
        val latestMeasurements: List<MeasurementEntry>
    )

    fun insertMeasurement(type: String, value1: Float, value2: Float, timestamp: Long, onComplete: (() -> Unit)? = null) =
        enqueue({ database.insert(type, value1, value2, timestamp) }, onComplete)

    fun upsertLiveStepHour(hourStart: Long, dayKey: String, steps: Int, liveUpdatedAtMs: Long, onComplete: (() -> Unit)? = null) =
        enqueue({ database.upsertStepHour(hourStart, dayKey, steps, liveUpdatedAtMs) }, onComplete)

    fun commitStepHistory(records: List<Ft10cStepRecord>, historyRequestStartedAtMs: Long, onComplete: (Result<Int>) -> Unit) {
        worker.execute {
            val result = runCatching { database.commitStepHistory(records, historyRequestStartedAtMs) }
            callbackExecutor.execute { onComplete(result) }
        }
    }

    fun commitVitalHistory(hrRecords: List<Ft10cHrHistoryRecord>, bpRecords: List<Ft10cBpHistoryRecord>, onComplete: (Result<Int>) -> Unit) {
        worker.execute {
            val result = runCatching { database.commitVitalHistory(hrRecords, bpRecords) }
            callbackExecutor.execute { onComplete(result) }
        }
    }

    fun loadDashboard(dayKey: String, onComplete: (Result<DashboardSnapshot>) -> Unit) {
        worker.execute {
            val result = runCatching {
                DashboardSnapshot(
                    todaySteps = database.stepsForDay(dayKey),
                    stepAggregate = database.stepAggregateForDay(dayKey),
                    hasTodayData = database.hasStepDataForDay(dayKey),
                    latestHeartRate = database.latest("HR", 1).firstOrNull(),
                    latestBloodPressure = database.latest("BP", 1).firstOrNull()
                )
            }
            callbackExecutor.execute { onComplete(result) }
        }
    }

    /** Loads only History-tab data; independent from the Today dashboard query. */
    fun loadHistory(onComplete: (Result<HistorySnapshot>) -> Unit) {
        worker.execute {
            val result = runCatching {
                HistorySnapshot(
                    dailySteps = database.dailySteps(14),
                    heartRate = database.latest("HR", 30).reversed(),
                    bloodPressure = database.latest("BP", 30).reversed(),
                    measurementCount = database.count(),
                    latestMeasurements = database.latestAll(20)
                )
            }
            callbackExecutor.execute { onComplete(result) }
        }
    }

    private fun enqueue(operation: () -> Unit, onComplete: (() -> Unit)?) {
        worker.execute {
            val result = runCatching { operation() }
            result.onFailure { error ->
                logger("DATABASE write failed: ${error.javaClass.simpleName}: ${error.message}")
            }
            if (result.isSuccess && onComplete != null) callbackExecutor.execute(onComplete)
        }
    }

    override fun close() {
        worker.execute { database.close() }
        worker.shutdown()
    }
}
