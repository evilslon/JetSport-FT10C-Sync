package org.ft10csync.app.domain

import org.ft10csync.app.StepMetrics
import org.ft10csync.app.StepMetricsCalculator
import org.ft10csync.app.StepProfile
import org.ft10csync.app.data.MeasurementRepository

/** Domain operation: convert the stored daily activity aggregate into user metrics. */
class CalculateDailyActivity {
    fun execute(snapshot: MeasurementRepository.DashboardSnapshot, profile: StepProfile): StepMetrics {
        val aggregate = snapshot.stepAggregate
        return StepMetricsCalculator.calculate(
            aggregate.totalSteps,
            aggregate.runSteps,
            aggregate.walkSteps,
            profile
        )
    }
}
