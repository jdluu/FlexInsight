package com.jdluu.flexinsight.domain.calc

/** Estimated one-rep max from a working set, using the Epley formula `w × (1 + reps / 30)`. */
object OneRepMaxCalculator {

    /** Sets above this many reps say little about a single maximal effort. */
    const val MAX_REPS_FOR_ESTIMATE = 12

    /** Returns null for a set that cannot estimate a max: no load, no reps, or too many reps. */
    fun epleyKg(weightKg: Double?, reps: Int?): Double? {
        if (weightKg == null || weightKg <= 0.0 || reps == null || reps < 1) return null
        if (reps > MAX_REPS_FOR_ESTIMATE) return null
        return if (reps == 1) weightKg else weightKg * (1 + reps / 30.0)
    }
}
