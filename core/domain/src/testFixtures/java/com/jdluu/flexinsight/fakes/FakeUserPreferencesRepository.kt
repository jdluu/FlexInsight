package com.jdluu.flexinsight.fakes

import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository.Defaults
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [UserPreferencesRepository] starting from the production defaults. */
class FakeUserPreferencesRepository : UserPreferencesRepository {
    override val weeklyGoalFlow = MutableStateFlow(Defaults.WEEKLY_GOAL)
    override val themeFlow = MutableStateFlow(Defaults.THEME)
    override val unitsFlow = MutableStateFlow(Defaults.UNITS)
    override val viewOnlyModeFlow = MutableStateFlow(Defaults.VIEW_ONLY_MODE)
    override val displayNameFlow = MutableStateFlow<String?>(null)
    override val forceAiEnableFlow = MutableStateFlow(false)
    override val notificationsEnabledFlow = MutableStateFlow(Defaults.NOTIFICATIONS_ENABLED)
    override val healthConnectEnabledFlow = MutableStateFlow(false)
    val healthConnectWriteEnabled = MutableStateFlow(false)
    override val onboardingCompleteFlow = MutableStateFlow(false)
    val onboardingStep = MutableStateFlow(0)
    override val recoveryMoodFlow = MutableStateFlow(Defaults.RECOVERY_MOOD)
    override val recoveryNotesFlow = MutableStateFlow("")

    override suspend fun getWeeklyGoal() = weeklyGoalFlow.value
    override suspend fun setWeeklyGoal(goal: Int) { weeklyGoalFlow.value = goal }
    override suspend fun getTheme() = themeFlow.value
    override suspend fun setTheme(theme: String) { themeFlow.value = theme }
    override suspend fun getUnits() = unitsFlow.value
    override suspend fun setUnits(units: String) { unitsFlow.value = units }
    override suspend fun getViewOnlyMode() = viewOnlyModeFlow.value
    override suspend fun setViewOnlyMode(enabled: Boolean) { viewOnlyModeFlow.value = enabled }
    override suspend fun getDisplayName() = displayNameFlow.value
    override suspend fun setDisplayName(name: String) { displayNameFlow.value = name }
    override suspend fun getForceAiEnable() = forceAiEnableFlow.value
    override suspend fun setForceAiEnable(enabled: Boolean) { forceAiEnableFlow.value = enabled }
    override suspend fun getNotificationsEnabled() = notificationsEnabledFlow.value
    override suspend fun setNotificationsEnabled(enabled: Boolean) { notificationsEnabledFlow.value = enabled }
    override suspend fun getHealthConnectEnabled() = healthConnectEnabledFlow.value
    override suspend fun setHealthConnectEnabled(enabled: Boolean) { healthConnectEnabledFlow.value = enabled }
    override suspend fun getHealthConnectWriteEnabled() = healthConnectWriteEnabled.value
    override suspend fun setHealthConnectWriteEnabled(enabled: Boolean) { healthConnectWriteEnabled.value = enabled }
    override suspend fun getOnboardingStep() = onboardingStep.value
    override suspend fun setOnboardingStep(step: Int) { onboardingStep.value = step }
    override suspend fun setOnboardingComplete(complete: Boolean) { onboardingCompleteFlow.value = complete }
    override suspend fun setRecoveryMood(value: Float) {
        recoveryMoodFlow.value = value.coerceIn(0f, Defaults.MAX_RECOVERY_MOOD)
    }
    override suspend fun setRecoveryNotes(notes: String) { recoveryNotesFlow.value = notes }
}
