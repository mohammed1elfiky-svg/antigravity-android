package com.antigravity.launcher.data

import com.antigravity.launcher.network.BridgeFormatting
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object UrlUtils {
    private val json = Json { ignoreUnknownKeys = true }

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
            trimmed.contains("://") -> return null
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
     * Parses a quick-pair QR / deep-link payload in either format:
     * 1) `antigravity://connect?host=100.x.x.x&port=8765&token=...`
     * 2) JSON object `{"host":"100.x.x.x","port":8765,"token":"..."}`
     */
    fun parsePairingPayload(raw: String?): PairingConfig? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        if (text.startsWith("antigravity://", ignoreCase = true)) {
            return runCatching {
                val uri = URI(text)
                val query = uri.rawQuery ?: return null
                val params = mutableMapOf<String, String>()
                for (pair in query.split("&")) {
                    val idx = pair.indexOf('=')
                    if (idx <= 0) continue
                    val k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
                    val v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                    params[k.lowercase()] = v.trim()
                }
                val host = BridgeFormatting.normalizeHost(params["host"].orEmpty())
                val port = (params["port"]?.toIntOrNull()) ?: 8765
                val token = params["token"].orEmpty().trim()
                validatePairing(host, port, token)
            }.getOrNull()
        }

        if (text.startsWith("{")) {
            return runCatching {
                val obj = json.decodeFromString<JsonObject>(text)
                val host = BridgeFormatting.normalizeHost(
                    obj["host"]?.jsonPrimitive?.contentOrNull
                        ?: obj["tailscale_host"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                )
                val port = obj["port"]?.jsonPrimitive?.intOrNull
                    ?: obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: 8765
                val token = (
                    obj["token"]?.jsonPrimitive?.contentOrNull
                        ?: obj["auth_token"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                    ).trim()
                validatePairing(host, port, token)
            }.getOrNull()
        }

        return null
    }

    private fun validatePairing(host: String, port: Int, token: String): PairingConfig? {
        if (host.isBlank() || host == "0.0.0.0") return null
        if (port !in 1..65535) return null
        if (token.length < 16) return null
        return PairingConfig(host = host, port = port, token = token)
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
