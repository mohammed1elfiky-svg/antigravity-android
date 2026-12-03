package com.antigravity.launcher.ui

import com.antigravity.launcher.data.ChatMessage
import com.antigravity.launcher.data.ChatRole
import com.antigravity.launcher.data.LiveActivityItem
import com.antigravity.launcher.data.SessionSummaryDto
import com.antigravity.launcher.network.BridgeFormatting
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

internal data class RebuiltHistory(
    val messages: List<ChatMessage>,
    val activities: List<LiveActivityItem>
)

internal object WsEventParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseSessionsArray(arr: JsonArray?): List<SessionSummaryDto> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { elem ->
            runCatching { json.decodeFromString<SessionSummaryDto>(elem.toString()) }.getOrNull()
        }
    }

    fun parseActivity(obj: JsonObject): LiveActivityItem? {
        val label = obj["label"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (label.isEmpty()) return null
        val kind = obj["kind"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "tool" }
        val detail = obj["detail"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val state = obj["state"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "active" }
        return LiveActivityItem(kind = kind, label = label, detail = detail, state = state)
    }

    fun appendActivity(
        current: List<LiveActivityItem>,
        incoming: LiveActivityItem
    ): List<LiveActivityItem> {
        val last = current.lastOrNull()
        val updated = if (last != null && last.kind == incoming.kind && last.label == incoming.label) {
            current.dropLast(1) + last.copy(
                detail = incoming.detail.ifBlank { last.detail },
                state = incoming.state
            )
        } else {
            current + incoming
        }
        return updated.takeLast(30)
    }

    fun appendChunk(
        current: List<ChatMessage>,
        rawText: String,
        stream: String
    ): List<ChatMessage> {
        val cleanText = BridgeFormatting.stripAnsi(rawText)
        if (cleanText.isEmpty()) return current

        val isStderr = stream.equals("stderr", ignoreCase = true)
        val normalizedStream = if (isStderr) "stderr" else "stdout"
        val msgs = current.toMutableList()
        val last = msgs.lastOrNull()
        if (last != null && last.role == ChatRole.AGENT && last.stream == normalizedStream && last.isError == isStderr) {
            msgs[msgs.lastIndex] = last.copy(text = last.text + cleanText)
        } else {
            msgs.add(
                ChatMessage(
                    role = ChatRole.AGENT,
                    text = cleanText,
                    stream = normalizedStream,
                    isError = isStderr
                )
            )
        }
        return msgs
    }

    fun rebuildHistory(history: JsonArray?): RebuiltHistory {
        if (history == null) return RebuiltHistory(emptyList(), emptyList())
        var messages: List<ChatMessage> = emptyList()
        var activities: List<LiveActivityItem> = emptyList()

        for (elem in history) {
            val obj = elem as? JsonObject ?: continue
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "user_message" -> {
                    val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (text.isNotBlank()) {
                        messages = messages + ChatMessage(role = ChatRole.USER, text = text)
                    }
                }
                "chunk" -> {
                    val raw = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val stream = obj["stream"]?.jsonPrimitive?.contentOrNull ?: "stdout"
                    messages = appendChunk(messages, raw, stream)
                }
                "activity" -> {
                    parseActivity(obj)?.let { item ->
                        activities = appendActivity(activities, item)
                    }
                }
                "cancelled" -> {
                    messages = messages + ChatMessage(role = ChatRole.SYSTEM, text = "تم إيقاف المهمة")
                }
                "error" -> {
                    val msg = obj["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (msg.isNotBlank()) {
                        messages = messages + ChatMessage(role = ChatRole.SYSTEM, text = msg, isError = true)
                    }
                }
            }
        }
        return RebuiltHistory(messages = messages, activities = activities)
    }
}
