package com.bin624.reeds.ui.drama

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.bin624.reeds.ui.profile.AppThemePageBackground
import com.bin624.reeds.ui.profile.AppThemeDark

private const val DEFAULT_DRAMA_BASE = "https://duanjubaike.cn/drama/list"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ShortDramaScreen(modifier: Modifier = Modifier, isActive: Boolean = true) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("guangmu_resource_configs", android.content.Context.MODE_PRIVATE)
    }
    var baseUrl by remember(preferences) {
        mutableStateOf(preferences.getString("short_drama_base", DEFAULT_DRAMA_BASE).orEmpty().ifBlank { DEFAULT_DRAMA_BASE })
    }
    DisposableEffect(preferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "short_drama_base") {
                baseUrl = preferences.getString(key, DEFAULT_DRAMA_BASE).orEmpty().ifBlank { DEFAULT_DRAMA_BASE }
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    if (isActive) AndroidView(
        modifier = modifier.fillMaxSize().background(AppThemePageBackground),
        factory = { viewContext ->
            WebView(viewContext).apply {
                setBackgroundColor(AndroidColor.WHITE)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadsImagesAutomatically = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptCanOpenWindowsAutomatically = false
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                loadUrl(baseUrl)
            }
        },
        update = { webView ->
            if (Build.VERSION.SDK_INT >= 29) {
                webView.settings.forceDark = if (AppThemeDark.value) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
            }
            if (webView.url != baseUrl) webView.loadUrl(baseUrl)
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.destroy()
        }
    )
}
