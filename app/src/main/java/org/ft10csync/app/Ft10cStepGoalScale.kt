package org.ft10csync.app

/** Linear 1,000-step slider scale supported by DayDayBand and verified on FT-10C. */
object Ft10cStepGoalScale {
    const val MIN_STEPS = 2_000
    const val MAX_STEPS = 30_000
    const val STEP = 1_000
    const val DEFAULT_STEPS = 10_000
    const val SLIDER_STEPS = (MAX_STEPS - MIN_STEPS) / STEP - 1

    fun normalize(value: Int): Int {
        val clamped = value.coerceIn(MIN_STEPS, MAX_STEPS)
        return MIN_STEPS + (((clamped - MIN_STEPS + STEP / 2) / STEP) * STEP)
    }
}
