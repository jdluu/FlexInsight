package com.jdluu.flexinsight.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.jdluu.flexinsight.ui.FakeTestAiClient
import com.jdluu.flexinsight.ui.FakeTestApiKeyRepository
import com.jdluu.flexinsight.ui.FakeTestHealthConnectDataSource
import com.jdluu.flexinsight.ui.FakeTestHevySyncSource
import com.jdluu.flexinsight.ui.FakeTestSyncCompleteListener
import com.jdluu.flexinsight.ui.FakeTestUserPreferencesRepository
import com.jdluu.flexinsight.ui.FakeTestWorkoutQueryRepository
import com.jdluu.flexinsight.ui.ScaledFlexTestTheme
import com.jdluu.flexinsight.ui.screens.OnboardingScreen
import com.jdluu.flexinsight.ui.screens.settings.parts.ApiKeyDialog
import com.jdluu.flexinsight.ui.screens.settings.parts.ApiKeySection
import com.jdluu.flexinsight.ui.viewmodel.OnboardingViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AuthInputSecurityUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun apiKeyDialogStartsEmptyMasksInputAndMeetsTouchTargets() {
        var savedKey: String? = null
        var dismissed = false

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = false, fontScale = 1.3f) {
                ApiKeyDialog(
                    onDismiss = { dismissed = true },
                    onSave = { savedKey = it },
                    error = null
                )
            }
        }

        val passwordInput = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        passwordInput.assertIsDisplayed()
        passwordInput.assert(
            SemanticsMatcher("Empty editable text") { node ->
                node.config.getOrElse(SemanticsProperties.EditableText) { AnnotatedString("") }.text.isEmpty()
            }
        )

        val saveButton = composeRule.onNodeWithText("Save")
        val cancelButton = composeRule.onNodeWithText("Cancel")
        saveButton.assertIsDisplayed()
        saveButton.assertIsNotEnabled()
        saveButton.assertHeightIsAtLeast(48.dp)
        cancelButton.assertIsDisplayed()
        cancelButton.assertHeightIsAtLeast(48.dp)

        passwordInput.performTextInput("  secret-hevy-key-123  ")
        saveButton.assertIsEnabled()
        saveButton.performClick()
        assertEquals("secret-hevy-key-123", savedKey)

        cancelButton.performClick()
        assertEquals(true, dismissed)
    }

    @Test
    fun apiKeySectionShowsConfiguredAndUnconfiguredWithoutRawKeyExposure() {
        val rawSecret = "hevy_live_secret_token_987654"
        var clickCount = 0

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = true, fontScale = 1.3f) {
                Column {
                    ApiKeySection(
                        hasApiKey = true,
                        onApiKeyClick = { clickCount++ }
                    )
                    ApiKeySection(
                        hasApiKey = false,
                        onApiKeyClick = { clickCount++ }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Connected").assertIsDisplayed()
        composeRule.onNodeWithText("Not configured").assertIsDisplayed()
        composeRule.onNodeWithText(rawSecret, substring = true).assertDoesNotExist()

        composeRule.onNodeWithText("Connected").performClick()
        assertEquals(1, clickCount)
    }

    @Test
    fun onboardingApiKeyStepLightThemeMasksInputAndEnforcesTouchTargets() {
        assertOnboardingApiKeyStep(darkTheme = false)
    }

    @Test
    fun onboardingApiKeyStepDarkThemeMasksInputAndEnforcesTouchTargets() {
        assertOnboardingApiKeyStep(darkTheme = true)
    }

    private fun assertOnboardingApiKeyStep(darkTheme: Boolean) {
        val viewModel = OnboardingViewModel(
            userPreferences = FakeTestUserPreferencesRepository(),
            apiKeyRepository = FakeTestApiKeyRepository(initialKey = null),
            hevySyncSource = FakeTestHevySyncSource(),
            syncCompleteListener = FakeTestSyncCompleteListener(),
            workoutQueryRepository = FakeTestWorkoutQueryRepository(),
            healthConnect = FakeTestHealthConnectDataSource(),
            aiClient = FakeTestAiClient()
        )

        composeRule.setContent {
            ScaledFlexTestTheme(darkTheme = darkTheme, fontScale = 1.3f) {
                OnboardingScreen(
                    onComplete = {},
                    viewModel = viewModel
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Connect Hevy").assertIsDisplayed()

        val passwordField = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        passwordField.assertIsDisplayed()
        passwordField.assert(
            SemanticsMatcher("Empty onboarding API key input") { node ->
                node.config.getOrElse(SemanticsProperties.EditableText) { AnnotatedString("") }.text.isEmpty()
            }
        )

        val getStartedButton = composeRule.onNodeWithText("Get Started")
        getStartedButton.assertIsDisplayed()
        getStartedButton.assertIsNotEnabled()
        getStartedButton.assertHeightIsAtLeast(48.dp)

        passwordField.performTextInput("valid-hevy-api-key-01")
        getStartedButton.assertIsEnabled()
    }
}
