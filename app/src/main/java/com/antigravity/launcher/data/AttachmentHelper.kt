package com.antigravity.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class PendingAttachment(
    val id: String = UUID.randomUUID().toString(),
    val filename: String,
    val mimeType: String,
    val contentBase64: String,
    val sizeBytes: Int,
    val isImage: Boolean
)

object AttachmentHelper {
    private const val MAX_FILE_BYTES = 20 * 1024 * 1024 // 20 MB
    private const val MAX_IMAGE_DIMENSION = 1280
    private const val JPEG_QUALITY = 80

    suspend fun loadFromUri(context: Context, uri: Uri): Result<PendingAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val displayName = resolveFilename(context, uri)
            val isImage = mime.startsWith("image/", ignoreCase = true)

            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("تعذّر قراءة الملف المختار")

            if (rawBytes.isEmpty()) {
                throw IllegalStateException("الملف المختار فارغ")
            }

            val finalBytes: ByteArray
            val finalName: String
            val finalMime: String

            if (isImage) {
                val compressed = compressImageForVision(rawBytes)
                if (compressed != null && compressed.size < rawBytes.size) {
                    finalBytes = compressed
                    finalMime = "image/jpeg"
                    finalName = if (displayName.contains('.')) {
                        displayName.substringBeforeLast('.') + ".jpg"
                    } else {
                        "$displayName.jpg"
                    }
                } else {
                    finalBytes = rawBytes
                    finalMime = mime
                    finalName = displayName
                }
            } else {
                finalBytes = rawBytes
                finalMime = mime
                finalName = displayName
            }

            if (finalBytes.size > MAX_FILE_BYTES) {
                throw IllegalStateException("حجم الملف يتجاوز الحد الأقصى المسموح (20 ميجابايت)")
            }

            PendingAttachment(
                filename = finalName,
                mimeType = finalMime,
                contentBase64 = Base64.encodeToString(finalBytes, Base64.NO_WRAP),
                sizeBytes = finalBytes.size,
                isImage = isImage
            )
        }
    }

    private fun compressImageForVision(rawBytes: ByteArray): ByteArray? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val origW = bounds.outWidth
            val origH = bounds.outHeight
            if (origW <= 0 || origH <= 0) return null

            var sampleSize = 1
            while (max(origW / sampleSize, origH / sampleSize) > MAX_IMAGE_DIMENSION * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null

            val maxSide = max(decoded.width, decoded.height)
            val scaled = if (maxSide > MAX_IMAGE_DIMENSION) {
                val ratio = MAX_IMAGE_DIMENSION.toFloat() / maxSide.toFloat()
                val newW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                val newH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, newW, newH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            scaled.recycle()
            out.toByteArray()
        }.getOrNull()
    }

    private fun resolveFilename(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "attachment.bin"
    }

    fun formatSize(bytes: Int): String = when {
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}
