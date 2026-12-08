package com.bin624.reeds

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.bin624.reeds.ui.profile.AppThemeDark
import com.bin624.reeds.ui.profile.AppThemeProgress
import com.bin624.reeds.ui.profile.AppThemeAccent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashStartedAt = android.os.SystemClock.elapsedRealtime()
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition {
            android.os.SystemClock.elapsedRealtime() - splashStartedAt < 250L
        }
        super.onCreate(savedInstanceState)

        val appearance = getSharedPreferences("guangmu_appearance", MODE_PRIVATE)
        val themeMode = appearance.getString("theme_mode", "system") ?: "system"
        val systemNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        AppThemeDark.value = when (themeMode) { "dark" -> true; "light" -> false; else -> systemNight }
        AppThemeProgress.value = if (AppThemeDark.value) 1f else 0f
        val accentHex = appearance.getString("theme_accent", "347FD1") ?: "347FD1"
        AppThemeAccent.value = runCatching {
            androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor("#$accentHex"))
        }.getOrDefault(androidx.compose.ui.graphics.Color(0xFF347FD1))

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.navigationBars())
        }

        setContent {
            ReedsApp()
        }

        // Wait until the first screen is visible before asking for notification access.
        window.decorView.postDelayed({
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 5102)
            }
        }, 1200L)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val prefs = getSharedPreferences("guangmu_appearance", MODE_PRIVATE)
        val mode = prefs.getString("theme_mode", "system") ?: "system"
        val systemNight = (newConfig.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        AppThemeDark.value = when (mode) {
            "dark" -> true
            "light" -> false
            else -> systemNight
        }
        AppThemeProgress.value = if (AppThemeDark.value) 1f else 0f
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.navigationBars())
            }
        }
    }
}
