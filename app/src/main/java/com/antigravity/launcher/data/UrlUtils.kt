package com.antigravity.launcher.data

import java.net.URI

object UrlUtils {
    private val URL_REGEX = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    /**
     * Normalizes user-entered URLs by trimming whitespace and prepending https:// when missing.
     * Returns null if the input is blank or clearly invalid.
     */
    fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val withScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.contains("://") -> return null // Disallow non-http(s) schemes like javascript: or file:
            else -> "https://$trimmed"
        }

        return try {
            val uri = URI(withScheme)
            val host = uri.host
            if (host.isNullOrBlank() || (!host.contains('.') && host != "localhost")) {
                null
            } else {
                withScheme
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts the first HTTP/HTTPS URL from arbitrary shared or clipboard text.
     */
    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text.trim())?.value
            ?.trimEnd('.', ',', ')', ']', ';', '!')
        if (match != null) {
            return normalizeUrl(match)
        }
        return normalizeUrl(text.trim())
    }

    /**
     * Produces a short display host/path label for compact UI cards.
     */
    fun displayLabel(url: String): String {
        return try {
            val uri = URI(url)
            val host = uri.host ?: return url
            val path = uri.path?.takeIf { it.isNotBlank() && it != "/" }.orEmpty()
            "$host$path"
        } catch (_: Exception) {
            url.removePrefix("https://").removePrefix("http://")
        }
    }
}
