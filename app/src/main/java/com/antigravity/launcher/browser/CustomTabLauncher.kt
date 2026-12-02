package com.antigravity.launcher.browser

import android.content.ComponentName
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
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession
import com.antigravity.launcher.data.BrowserOption

/**
 * Manages Chrome Custom Tabs discovery, warmup/prefetching, and dark-themed launching.
 * Using Custom Tabs ensures Google Sign-In works seamlessly with the user's real browser session.
 */
class CustomTabLauncher(private val context: Context) {

    private var client: CustomTabsClient? = null
    private var session: CustomTabsSession? = null
    private var boundPackage: String? = null
    private var serviceConnection: CustomTabsServiceConnection? = null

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

    fun discoverCustomTabBrowsers(): List<BrowserOption> {
        val pm = context.packageManager
        val activityIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://antigravity.google"))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        val resolvedHandlers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pm.queryIntentActivities(activityIntent, PackageManager.MATCH_ALL)
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(activityIntent, 0)
        }

        val options = mutableListOf<BrowserOption>()
        val seen = mutableSetOf<String>()

        for (info in resolvedHandlers) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (!seen.add(pkg)) continue

            val serviceIntent = Intent(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION).apply {
                setPackage(pkg)
            }
            val serviceInfo = pm.resolveService(serviceIntent, 0)
            if (serviceInfo != null) {
                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                options.add(BrowserOption(packageName = pkg, label = label))
            }
        }

        return options.sortedWith(
            compareBy<BrowserOption> { opt ->
                val idx = preferredOrder.indexOf(opt.packageName)
                if (idx == -1) Int.MAX_VALUE else idx
            }.thenBy { it.label.lowercase() }
        )
    }

    fun resolveBestPackage(preferredPackage: String): String? {
        val available = discoverCustomTabBrowsers().map { it.packageName }
        if (preferredPackage.isNotBlank() && preferredPackage in available) {
            return preferredPackage
        }
        return CustomTabsClient.getPackageName(context, preferredOrder, false)
            ?: available.firstOrNull()
    }

    fun bindAndWarmup(preferredPackage: String, urlToPrefetch: String?) {
        val targetPackage = resolveBestPackage(preferredPackage) ?: return
        if (boundPackage == targetPackage && client != null) {
            prefetchUrl(urlToPrefetch)
            return
        }

        unbind()

        val connection = object : CustomTabsServiceConnection() {
            override fun onCustomTabsServiceConnected(name: ComponentName, customTabsClient: CustomTabsClient) {
                client = customTabsClient
                boundPackage = targetPackage
                customTabsClient.warmup(0L)
                session = customTabsClient.newSession(null)
                prefetchUrl(urlToPrefetch)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                client = null
                session = null
                boundPackage = null
            }
        }

        val bound = runCatching {
            CustomTabsClient.bindCustomTabsService(context, targetPackage, connection)
        }.getOrDefault(false)

        if (bound) {
            serviceConnection = connection
        }
    }

    fun prefetchUrl(url: String?) {
        if (url.isNullOrBlank()) return
        runCatching {
            session?.mayLaunchUrl(Uri.parse(url), null, null)
        }
    }

    fun unbind() {
        val conn = serviceConnection ?: return
        runCatching { context.unbindService(conn) }
        serviceConnection = null
        client = null
        session = null
        boundPackage = null
    }

    /**
     * Launches the URL inside a dark-themed Chrome Custom Tab with URL bar auto-hide on scroll.
     * Falls back cleanly to a normal browser intent if no Custom Tabs provider is installed.
     */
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

                val builder = if (boundPackage == targetPackage && session != null) {
                    CustomTabsIntent.Builder(session)
                } else {
                    CustomTabsIntent.Builder()
                }

                val customTabsIntent = builder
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
