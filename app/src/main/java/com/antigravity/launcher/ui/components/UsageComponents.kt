package com.antigravity.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.launcher.data.QuotaBucketDto
import com.antigravity.launcher.ui.theme.CosmicColors
import kotlin.math.roundToInt

fun quotaColor(remainingPercent: Double): Color = when {
    remainingPercent >= 50.0 -> CosmicColors.Success
    remainingPercent >= 20.0 -> CosmicColors.Warning
    else -> CosmicColors.Danger
}

@Composable
fun QuotaBucketRow(title: String, bucket: QuotaBucketDto) {
    val color = quotaColor(bucket.remainingPercent)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, style = MaterialTheme.typography.bodySmall, color = CosmicColors.TextPrimary)
            Text(
                text = "${bucket.remainingPercent.roundToInt()}%",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = color
            )
        }
        LinearProgressIndicator(
            progress = { bucket.remainingFraction.toFloat().coerceIn(0f, 1f) },
            color = color,
            trackColor = CosmicColors.Background,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )
        if (!bucket.resetTime.isNullOrBlank()) {
            Text(
                text = "التجديد: ${bucket.resetTime.replace("T", " ").removeSuffix("Z")} UTC",
                fontSize = 11.sp,
                color = CosmicColors.TextSecondary
            )
        }
    }
}
