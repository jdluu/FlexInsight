package com.jdluu.flexinsight.health

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.jdluu.flexinsight.TestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Health Connect refuses to show its permission sheet ("App should support rationale intent,
 * finishing!") unless the app resolves both of these intents to a rationale screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApplication::class)
class HealthPermissionsRationaleManifestTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `android 13 rationale action resolves to the rationale screen`() {
        val intent = Intent("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE")
            .setPackage(context.packageName)

        assertResolvesToRationale(intent)
    }

    @Test
    fun `android 14 view permission usage resolves to the rationale screen`() {
        val intent = Intent("android.intent.action.VIEW_PERMISSION_USAGE")
            .addCategory("android.intent.category.HEALTH_PERMISSIONS")
            .setPackage(context.packageName)

        assertResolvesToRationale(intent)
    }

    private fun assertResolvesToRationale(intent: Intent) {
        val matches = context.packageManager.queryIntentActivities(intent, 0)
        assertEquals(1, matches.size)
        val target = matches.single().activityInfo.let { it.targetActivity ?: it.name }
        assertEquals(HealthPermissionsRationaleActivity::class.java.name, target)
    }
}
