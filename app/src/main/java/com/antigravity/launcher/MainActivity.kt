package com.antigravity.launcher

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

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.settings.keepScreenOn) {
                if (uiState.settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            AntigravityTheme {
                AntigravityApp(
                    viewModel = viewModel,
                    onLaunchWebFallback = { url, preferredBrowser ->
                        customTabLauncher.launchUrl(url, preferredBrowser)
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        customTabLauncher.unbind()
    }
}
