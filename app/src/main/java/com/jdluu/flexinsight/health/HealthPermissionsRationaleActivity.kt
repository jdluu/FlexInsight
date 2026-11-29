package com.jdluu.flexinsight.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jdluu.flexinsight.data.preferences.UserPreferencesManager
import com.jdluu.flexinsight.ui.screens.settings.parts.HealthConnectPermissionsDialog
import com.jdluu.flexinsight.ui.theme.FlexInsightTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Explains what FlexInsight reads from and writes to Health Connect, and why.
 *
 * Health Connect refuses to show its permission sheet unless the app declares this screen:
 * `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE` on Android 13 and lower, and the
 * `VIEW_PERMISSION_USAGE` activity-alias on Android 14 and higher (see AndroidManifest.xml).
 * Without it the request finishes immediately with nothing granted.
 */
@AndroidEntryPoint
class HealthPermissionsRationaleActivity : ComponentActivity() {

    @Inject
    lateinit var userPreferencesManager: UserPreferencesManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themePreference by userPreferencesManager.themeFlow
                .collectAsStateWithLifecycle(initialValue = "System")
            val darkTheme = when (themePreference) {
                "Dark" -> true
                "Light" -> false
                else -> isSystemInDarkTheme()
            }
            FlexInsightTheme(darkTheme = darkTheme) {
                HealthConnectPermissionsDialog(onDismiss = ::finish)
            }
        }
    }
}
