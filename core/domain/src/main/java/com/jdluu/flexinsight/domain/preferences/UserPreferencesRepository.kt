package com.jdluu.flexinsight.domain.preferences

import kotlinx.coroutines.flow.Flow

/** The user's on-device settings. Every flow emits its default until a value is stored. */
interface UserPreferencesRepository {
    val weeklyGoalFlow: Flow<Int>
    suspend fun getWeeklyGoal(): Int
    suspend fun setWeeklyGoal(goal: Int)

    /** "System", "Light" or "Dark". */
    val themeFlow: Flow<String>
    suspend fun getTheme(): String
    suspend fun setTheme(theme: String)

    /** "Metric" or "Imperial". */
    val unitsFlow: Flow<String>
    suspend fun getUnits(): String
    suspend fun setUnits(units: String)

    /** When true, FlexInsight writes nothing to Hevy. */
    val viewOnlyModeFlow: Flow<Boolean>
    suspend fun getViewOnlyMode(): Boolean
    suspend fun setViewOnlyMode(enabled: Boolean)

    val displayNameFlow: Flow<String?>
    suspend fun getDisplayName(): String?
    suspend fun setDisplayName(name: String)

    /** Debug builds only: show the AI screens on a phone without Gemini Nano. */
    val forceAiEnableFlow: Flow<Boolean>
    suspend fun getForceAiEnable(): Boolean
    suspend fun setForceAiEnable(enabled: Boolean)

    val notificationsEnabledFlow: Flow<Boolean>
    suspend fun getNotificationsEnabled(): Boolean
    suspend fun setNotificationsEnabled(enabled: Boolean)

    val healthConnectEnabledFlow: Flow<Boolean>
    suspend fun getHealthConnectEnabled(): Boolean
    suspend fun setHealthConnectEnabled(enabled: Boolean)
    suspend fun getHealthConnectWriteEnabled(): Boolean
    suspend fun setHealthConnectWriteEnabled(enabled: Boolean)

    val onboardingCompleteFlow: Flow<Boolean>
    suspend fun getOnboardingStep(): Int
    suspend fun setOnboardingStep(step: Int)
    suspend fun setOnboardingComplete(complete: Boolean)

    /** Self-reported readiness, 0 to 10. */
    val recoveryMoodFlow: Flow<Float>
    suspend fun setRecoveryMood(value: Float)
    val recoveryNotesFlow: Flow<String>
    suspend fun setRecoveryNotes(notes: String)

    companion object Defaults {
        const val WEEKLY_GOAL = 5
        const val THEME = "System"
        const val UNITS = "Imperial"
        const val VIEW_ONLY_MODE = true
        const val NOTIFICATIONS_ENABLED = true
        const val RECOVERY_MOOD = 7.5f
        const val MAX_RECOVERY_MOOD = 10f
    }
}
