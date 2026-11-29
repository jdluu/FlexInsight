package com.jdluu.flexinsight.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository
import com.jdluu.flexinsight.domain.preferences.UserPreferencesRepository.Defaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

class UserPreferencesManager(private val context: Context) : UserPreferencesRepository {
    companion object {
        private val WEEKLY_GOAL = intPreferencesKey("weekly_goal")
        private val THEME = stringPreferencesKey("theme")
        private val UNITS = stringPreferencesKey("units")
        private val VIEW_ONLY_MODE = booleanPreferencesKey("view_only_mode")
        private val HEALTH_CONNECT_ENABLED = booleanPreferencesKey("health_connect_enabled")
        private val HEALTH_CONNECT_WRITE = booleanPreferencesKey("health_connect_write_enabled")
        private val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        private val ONBOARDING_STEP = intPreferencesKey("onboarding_step")
        private val RECOVERY_MOOD = floatPreferencesKey("recovery_mood")
        private val RECOVERY_NOTES = stringPreferencesKey("recovery_notes")
    }

    /**
     * Get weekly goal preference
     */
    override val weeklyGoalFlow: Flow<Int> = context.userPreferencesDataStore.data.map { preferences ->
        preferences[WEEKLY_GOAL] ?: Defaults.WEEKLY_GOAL
    }

    override suspend fun getWeeklyGoal(): Int {
        return weeklyGoalFlow.first()
    }

    override suspend fun setWeeklyGoal(goal: Int) {
        context.userPreferencesDataStore.edit { preferences ->
            preferences[WEEKLY_GOAL] = goal
        }
    }

    /**
     * Get theme preference
     */
    override val themeFlow: Flow<String> = context.userPreferencesDataStore.data.map { preferences ->
        preferences[THEME] ?: Defaults.THEME
    }

    override suspend fun getTheme(): String {
        return themeFlow.first()
    }

    override suspend fun setTheme(theme: String) {
        context.userPreferencesDataStore.edit { preferences ->
            preferences[THEME] = theme
        }
    }

    /**
     * Get units preference
     */
    override val unitsFlow: Flow<String> = context.userPreferencesDataStore.data.map { preferences ->
        preferences[UNITS] ?: Defaults.UNITS
    }

    override suspend fun getUnits(): String {
        return unitsFlow.first()
    }

    override suspend fun setUnits(units: String) {
        context.userPreferencesDataStore.edit { preferences ->
            preferences[UNITS] = units
        }
    }

    /**
     * View-only mode: when true (default), FlexInsight does not write to Hevy (complete, reschedule, save routine).
     * Users should edit in the Hevy app unless they explicitly disable this setting.
     */
    override val viewOnlyModeFlow: Flow<Boolean> = context.userPreferencesDataStore.data.map { preferences ->
        preferences[VIEW_ONLY_MODE] ?: Defaults.VIEW_ONLY_MODE
    }

    override suspend fun getViewOnlyMode(): Boolean {
        return viewOnlyModeFlow.first()
    }

    override suspend fun setViewOnlyMode(enabled: Boolean) {
        context.userPreferencesDataStore.edit { preferences ->
            preferences[VIEW_ONLY_MODE] = enabled
        }
    }

    /**
     * Get display name preference
     */
    private val DISPLAY_NAME = stringPreferencesKey("display_name")

    override val displayNameFlow: Flow<String?> = context.userPreferencesDataStore.data.map { preferences ->
        preferences[DISPLAY_NAME]
    }

    override suspend fun getDisplayName(): String? {
        return displayNameFlow.first()
    }

    override suspend fun setDisplayName(name: String) {
        context.userPreferencesDataStore.edit { preferences ->
            preferences[DISPLAY_NAME] = name
        }
    }

    /**
     * Get force AI enable preference (Developer Option)
     */
    private val FORCE_AI_ENABLE = booleanPreferencesKey("force_ai_enable")

    override val forceAiEnableFlow: Flow<Boolean> = context.userPreferencesDataStore.data.map { preferences ->
        preferences[FORCE_AI_ENABLE] ?: false
    }

    override suspend fun getForceAiEnable(): Boolean {
        return forceAiEnableFlow.first()
    }

    override suspend fun setForceAiEnable(enabled: Boolean) {
        context.userPreferencesDataStore.edit { preferences ->
            preferences[FORCE_AI_ENABLE] = enabled
        }
    }

    /**
     * Get notifications enable preference
     */
    private val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")

    override val notificationsEnabledFlow: Flow<Boolean> = context.userPreferencesDataStore.data.map { preferences ->
        preferences[NOTIFICATIONS_ENABLED] ?: Defaults.NOTIFICATIONS_ENABLED
    }

    override suspend fun getNotificationsEnabled(): Boolean {
        return notificationsEnabledFlow.first()
    }

    override suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { preferences ->
            preferences[NOTIFICATIONS_ENABLED] = enabled
        }
    }

    override val healthConnectEnabledFlow: Flow<Boolean> = context.userPreferencesDataStore.data.map {
        it[HEALTH_CONNECT_ENABLED] ?: false
    }

    override suspend fun getHealthConnectEnabled(): Boolean = healthConnectEnabledFlow.first()

    override suspend fun setHealthConnectEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { it[HEALTH_CONNECT_ENABLED] = enabled }
    }

    override suspend fun getHealthConnectWriteEnabled(): Boolean =
        context.userPreferencesDataStore.data.first()[HEALTH_CONNECT_WRITE] ?: false

    override suspend fun setHealthConnectWriteEnabled(enabled: Boolean) {
        context.userPreferencesDataStore.edit { it[HEALTH_CONNECT_WRITE] = enabled }
    }

    override val onboardingCompleteFlow: Flow<Boolean> = context.userPreferencesDataStore.data.map {
        it[ONBOARDING_COMPLETE] ?: false
    }

    override suspend fun getOnboardingStep(): Int =
        context.userPreferencesDataStore.data.first()[ONBOARDING_STEP] ?: 0

    override suspend fun setOnboardingStep(step: Int) {
        context.userPreferencesDataStore.edit { it[ONBOARDING_STEP] = step }
    }

    override suspend fun setOnboardingComplete(complete: Boolean) {
        context.userPreferencesDataStore.edit { it[ONBOARDING_COMPLETE] = complete }
    }

    override val recoveryMoodFlow: Flow<Float> = context.userPreferencesDataStore.data.map {
        it[RECOVERY_MOOD] ?: Defaults.RECOVERY_MOOD
    }

    override val recoveryNotesFlow: Flow<String> = context.userPreferencesDataStore.data.map {
        it[RECOVERY_NOTES] ?: ""
    }

    override suspend fun setRecoveryMood(value: Float) {
        context.userPreferencesDataStore.edit {
            it[RECOVERY_MOOD] = value.coerceIn(0f, Defaults.MAX_RECOVERY_MOOD)
        }
    }

    override suspend fun setRecoveryNotes(notes: String) {
        context.userPreferencesDataStore.edit { it[RECOVERY_NOTES] = notes }
    }
}

