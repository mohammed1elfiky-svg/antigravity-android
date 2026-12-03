package com.antigravity.launcher.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsService

/**
 * Launches optional web fallback URLs inside a dark-themed Chrome Custom Tab.
 */
class CustomTabLauncher(private val context: Context) {

    private val preferredOrder = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.brave.browser",
        "com.microsoft.emmx",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox",
        "com.vivaldi.browser"
    )

    private fun resolveBestPackage(preferredPackage: String): String? {
        val pm = context.packageManager
        val activityIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://antigravity.google"))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        val resolvedHandlers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pm.queryIntentActivities(activityIntent, PackageManager.MATCH_ALL)
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(activityIntent, 0)
        }

        val available = resolvedHandlers.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val serviceIntent = Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION).apply {
                setPackage(pkg)
            }
            if (pm.resolveService(serviceIntent, 0) != null) pkg else null
        }.distinct()

        if (preferredPackage.isNotBlank() && preferredPackage in available) {
            return preferredPackage
        }
        return CustomTabsClient.getPackageName(context, preferredOrder, false)
            ?: available.firstOrNull()
    }

    fun launchUrl(url: String, preferredPackage: String): Result<Unit> {
        return runCatching {
            val uri = Uri.parse(url)
            val targetPackage = resolveBestPackage(preferredPackage)

            if (targetPackage != null) {
                val darkColorParams = CustomTabColorSchemeParams.Builder()
                    .setToolbarColor(Color.parseColor("#0B0F1A"))
                    .setSecondaryToolbarColor(Color.parseColor("#111827"))
                    .setNavigationBarColor(Color.parseColor("#0B0F1A"))
                    .build()

                val customTabsIntent = CustomTabsIntent.Builder()
                    .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
                    .setDefaultColorSchemeParams(darkColorParams)
                    .setColorSchemeParams(CustomTabsIntent.COLOR_SCHEME_DARK, darkColorParams)
                    .setShowTitle(true)
                    .setUrlBarHidingEnabled(true)
                    .setShareState(CustomTabsIntent.SHARE_STATE_ON)
                    .setInstantAppsEnabled(false)
                    .build()

                customTabsIntent.intent.setPackage(targetPackage)
                customTabsIntent.launchUrl(context, uri)
            } else {
                val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }
}
