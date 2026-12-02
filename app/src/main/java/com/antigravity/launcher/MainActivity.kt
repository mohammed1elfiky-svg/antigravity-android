package com.antigravity.launcher

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.launcher.browser.CustomTabLauncher
import com.antigravity.launcher.ui.AntigravityApp
import com.antigravity.launcher.ui.MainViewModel
import com.antigravity.launcher.ui.theme.AntigravityTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var customTabLauncher: CustomTabLauncher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        customTabLauncher = CustomTabLauncher(this)
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val hasHandledAutoLaunch by viewModel.hasHandledAutoLaunch.collectAsStateWithLifecycle()

            // Keep screen on while using the companion dashboard if enabled
            LaunchedEffect(uiState.settings.keepScreenOn) {
                if (uiState.settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            // Warm up Custom Tabs & prefetch default URL for near-instant opening
            LaunchedEffect(
                uiState.isLoaded,
                uiState.settings.preferredBrowserPackage,
                uiState.settings.defaultUrl
            ) {
                if (uiState.isLoaded) {
                    customTabLauncher.bindAndWarmup(
                        preferredPackage = uiState.settings.preferredBrowserPackage,
                        urlToPrefetch = uiState.settings.defaultUrl
                    )
                }
            }

            // Optional direct auto-launch on cold start (skipped when sharing a URL into the app)
            LaunchedEffect(uiState.isLoaded, hasHandledAutoLaunch, uiState.pendingSharedUrl) {
                if (uiState.isLoaded && !hasHandledAutoLaunch) {
                    viewModel.markAutoLaunchHandled()
                    if (uiState.settings.autoLaunchOnStart && uiState.pendingSharedUrl == null) {
                        customTabLauncher.launchUrl(
                            url = uiState.settings.defaultUrl,
                            preferredPackage = uiState.settings.preferredBrowserPackage
                        )
                    }
                }
            }

            AntigravityTheme {
                AntigravityApp(
                    viewModel = viewModel,
                    onLaunchUrl = { url, preferredBrowser ->
                        customTabLauncher.launchUrl(url, preferredBrowser)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        customTabLauncher.unbind()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            viewModel.setPendingSharedUrl(sharedText)
        }
    }
}
