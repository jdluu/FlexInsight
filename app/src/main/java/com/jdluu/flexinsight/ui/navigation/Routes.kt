package com.jdluu.flexinsight.ui.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe navigation destinations. Arguments are constructor properties; view models read
 * them from `SavedStateHandle` by the same property names.
 */
sealed interface Route {
    @Serializable data object Dashboard : Route
    @Serializable data object Recovery : Route
    @Serializable data object History : Route
    @Serializable data object HistoryAnalysis : Route
    @Serializable data object AITrainer : Route
    @Serializable data object Planner : Route
    @Serializable data object Settings : Route
    @Serializable data object PRList : Route
    @Serializable data object Onboarding : Route

    @Serializable data class WorkoutDetail(val workoutId: String) : Route

    /** [weight] is in [unit] ("KG" or "LB"); both are optional and prefill the calculator. */
    @Serializable data class PlateRack(val weight: String? = null, val unit: String? = null) : Route {
        companion object {
            fun prefilled(weight: Double?, unit: String?) = PlateRack(
                weight = weight?.takeIf { it > 0.0 }?.toString(),
                unit = unit?.takeIf { it.isNotBlank() }
            )
        }
    }
}

/** The four tabs in the bottom bar, in order. */
val TopLevelRoutes: List<Route> = listOf(Route.Dashboard, Route.History, Route.Planner, Route.AITrainer)
