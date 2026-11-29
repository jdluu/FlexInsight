package com.jdluu.flexinsight.widget

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pushes dashboard metrics into the Glance home widget state.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val statsQueryRepository: StatsQueryRepository
) {
    suspend fun updateFromDashboard(
        weekSessions: Int,
        recoveryScore: Int,
        nextWorkoutLabel: String?
    ) {
        val manager = GlanceAppWidgetManager(context)
        val glanceIds = manager.getGlanceIds(FlexHomeWidget::class.java)
        glanceIds.forEach { glanceId ->
            updateAppWidgetState(context, glanceId) { prefs: MutablePreferences ->
                prefs[WidgetKeys.WEEK_SESSIONS] = weekSessions
                prefs[WidgetKeys.RECOVERY] = recoveryScore
                if (nextWorkoutLabel != null) {
                    prefs[WidgetKeys.NEXT_WORKOUT] = nextWorkoutLabel
                } else {
                    prefs.remove(WidgetKeys.NEXT_WORKOUT)
                }
                prefs[WidgetKeys.LAST_UPDATED] = System.currentTimeMillis()
            }
        }
        glanceIds.forEach { glanceId ->
            FlexHomeWidget().update(context, glanceId)
        }
    }

    suspend fun updateFromRepository() {
        val stats = runCatching { statsQueryRepository.calculateStats() }.getOrNull() ?: return
        val recovery = runCatching {
            statsQueryRepository.getMuscleRecoveryStatus().values.average()
        }.getOrNull()?.let { (it * 100).toInt() } ?: 0
        val next = runCatching {
            statsQueryRepository.getPlannedWorkoutsForDay(System.currentTimeMillis())
                .firstOrNull { !it.isCompleted }?.name
        }.getOrNull()
        updateFromDashboard(
            weekSessions = runCatching {
                statsQueryRepository.getWeeklyProgress(weeks = 1).firstOrNull()?.workoutCount
            }.getOrNull() ?: 0,
            recoveryScore = recovery,
            nextWorkoutLabel = next
        )
    }
}
