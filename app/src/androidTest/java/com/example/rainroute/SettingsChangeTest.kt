package com.example.rainroute

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// The login and the search are only kept in memory (Compose state in RainRouteApp). If
// Android made the Activity again when a setting changes, they would be lost, as happened
// when switching to dark mode. MainActivity therefore handles these changes itself.
class SettingsChangeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun darkModeFontSizeAndTheOtherUsualChangesDoNotRestartTheScreen() {
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            PackageManager.ComponentInfoFlags.of(0)
        )
        val handled = mapOf(
            "rotation" to (ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE),
            "dark mode" to ActivityInfo.CONFIG_UI_MODE,
            "font size" to ActivityInfo.CONFIG_FONT_SCALE,
            "bold text" to ActivityInfo.CONFIG_FONT_WEIGHT_ADJUSTMENT,
            "display size" to ActivityInfo.CONFIG_DENSITY,
            "language" to (ActivityInfo.CONFIG_LOCALE or ActivityInfo.CONFIG_LAYOUT_DIRECTION)
        )
        for ((change, flags) in handled) {
            assertEquals("MainActivity should handle $change itself", flags, info.configChanges and flags)
        }
    }

    @Test
    fun theRepositoryBelongsToTheAppNotToTheScreen() {
        // The manifest names RainRouteApplication, which keeps the one repository (and its
        // database helper) for the whole process.
        assertTrue(context.applicationContext is RainRouteApplication)
    }
}
