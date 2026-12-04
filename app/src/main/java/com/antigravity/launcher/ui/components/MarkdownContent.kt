package com.antigravity.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.ui.theme.CosmicColors

internal sealed interface MarkdownSegment {
    data class TextBlock(val text: String) : MarkdownSegment
    data class CodeBlock(val language: String, val code: String) : MarkdownSegment
}

internal object MarkdownParser {
    private val FENCE_START = Regex("^```([a-zA-Z0-9_+.#-]*)\\s*$")

    fun parseSegments(input: String): List<MarkdownSegment> {
        val segments = mutableListOf<MarkdownSegment>()
        val textBuffer = StringBuilder()
        val codeBuffer = StringBuilder()
        var inCode = false
        var codeLang = ""

        fun flushText() {
            val content = textBuffer.toString().trimEnd()
            if (content.isNotBlank()) {
                segments.add(MarkdownSegment.TextBlock(content))
            }
            textBuffer.clear()
        }

        fun flushCode() {
            val content = codeBuffer.toString().trimEnd('\n')
            segments.add(MarkdownSegment.CodeBlock(codeLang, content))
            codeBuffer.clear()
            codeLang = ""
        }

        val lines = input.replace("\r\n", "\n").split("\n")
        for (line in lines) {
            val trimmed = line.trim()
            if (!inCode) {
                val match = FENCE_START.matchEntire(trimmed)
                if (match != null) {
                    flushText()
                    inCode = true
                    codeLang = match.groupValues[1].trim()
                } else {
                    if (textBuffer.isNotEmpty()) textBuffer.append('\n')
                    textBuffer.append(line)
                }
            } else {
                if (trimmed == "```") {
                    flushCode()
                    inCode = false
                } else {
                    if (codeBuffer.isNotEmpty()) codeBuffer.append('\n')
                    codeBuffer.append(line)
                }
            }
        }

        if (inCode) {
            // Streaming code block not closed yet — render live as code block
            flushCode()
        } else {
            flushText()
        }
        return segments
    }
}

@Composable
fun MarkdownContent(
    text: String,
    onCopyCode: (String) -> Unit,
    fontScale: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val segments = remember(text) { MarkdownParser.parseSegments(text) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        segments.forEach { segment ->
            when (segment) {
                is MarkdownSegment.CodeBlock -> {
                    CodeBlockCard(
                        language = segment.language,
                        code = segment.code,
                        fontScale = fontScale,
                        onCopy = { onCopyCode(segment.code) }
                    )
                }

                is MarkdownSegment.TextBlock -> {
                    SelectionContainer {
                        RichTextBlock(rawText = segment.text, fontScale = fontScale)
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    fontScale: Float = 1.0f,
    onCopy: () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CosmicColors.Background,
            border = BorderStroke(1.dp, CosmicColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CosmicColors.SurfaceElevated.copy(alpha = 0.7f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = CosmicColors.Secondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = language.ifBlank { "code" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CosmicColors.TextSecondary
                        )
                    }

                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "نسخ الكود",
                            tint = CosmicColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                SelectionContainer {
                    Text(
                        text = code,
                        fontFamily = FontFamily.Monospace,
                        fontSize = (12.5f * fontScale).sp,
                        lineHeight = (19f * fontScale).sp,
                        color = CosmicColors.TextPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RichTextBlock(rawText: String, fontScale: Float = 1.0f) {
    val lines = remember(rawText) { rawText.split("\n") }
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = (14f * fontScale).sp,
        lineHeight = (22f * fontScale).sp
    )

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { rawLine ->
            val trimmed = rawLine.trimStart()
            when {
                trimmed.isEmpty() -> {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                trimmed.startsWith("### ") -> {
                    Text(
                        text = formatInlineMarkdown(trimmed.removePrefix("### "), fontScale),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = (15f * fontScale).sp
                        ),
                        color = CosmicColors.Secondary
                    )
                }
                trimmed.startsWith("## ") -> {
                    Text(
                        text = formatInlineMarkdown(trimmed.removePrefix("## "), fontScale),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = (16.5f * fontScale).sp
                        ),
                        color = CosmicColors.TextPrimary
                    )
                }
                trimmed.startsWith("# ") -> {
                    Text(
                        text = formatInlineMarkdown(trimmed.removePrefix("# "), fontScale),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = (19f * fontScale).sp
                        ),
                        color = CosmicColors.TextPrimary
                    )
                }
                trimmed.startsWith("> ") -> {
                    Surface(
                        color = CosmicColors.SurfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CosmicColors.Primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = formatInlineMarkdown(trimmed.removePrefix("> "), fontScale),
                            style = bodyStyle,
                            color = CosmicColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = bodyStyle,
                            color = CosmicColors.Secondary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = formatInlineMarkdown(trimmed.drop(2), fontScale),
                            style = bodyStyle,
                            color = CosmicColors.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> {
                    Text(
                        text = formatInlineMarkdown(rawLine, fontScale),
                        style = bodyStyle,
                        color = CosmicColors.TextPrimary
                    )
                }
            }
        }
    }
}

private val INLINE_TOKEN_REGEX = Regex("(`[^`]+`|\\*\\*[^*]+\\*\\*|\\*[^*\\s][^*]*\\*)")

private fun formatInlineMarkdown(line: String, fontScale: Float = 1.0f): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(line)) {
            if (match.range.first > cursor) {
                append(line.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = (12.5f * fontScale).sp,
                            color = CosmicColors.Secondary,
                            background = CosmicColors.Background
                        )
                    ) {
                        append("\u200E${token.substring(1, token.length - 1)}\u200E")
                    }
                }
                token.startsWith("**") && token.endsWith("**") && token.length >= 4 -> {
                    val inner = token.substring(2, token.length - 2)
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                        append(inner.replace("`", ""))
                    }
                }
                token.startsWith("*") && token.endsWith("*") && token.length >= 2 -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(token.substring(1, token.length - 1))
                    }
                }
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < line.length) {
            append(line.substring(cursor))
        }
    }
}
