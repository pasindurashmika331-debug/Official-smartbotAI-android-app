package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object ImageUtils {
    private const val MAX_DIMENSION = 1280
    private const val JPEG_QUALITY = 85

    suspend fun copyUriToLocalAttachment(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = decodeScaledBitmapFromUri(context, uri) ?: return@withContext null
                val dir = File(context.filesDir, "attachments").apply { mkdirs() }
                val file = File(dir, "img_${UUID.randomUUID()}.jpg")
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                file.absolutePath
            }.getOrNull()
        }

    suspend fun loadBitmapFromPath(path: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext null
        runCatching {
            val file = File(path)
            if (!file.exists()) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val options = BitmapFactory.Options().apply {
                inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
            }
            BitmapFactory.decodeFile(path, options)
        }.getOrNull()
    }

    private fun decodeScaledBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        } ?: return null

        val maxSide = maxOf(decoded.width, decoded.height)
        if (maxSide <= MAX_DIMENSION) return decoded
        val scale = MAX_DIMENSION.toFloat() / maxSide.toFloat()
        val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
    }

    private fun calculateSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val maxSide = maxOf(width, height)
        while (maxSide / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    fun deleteAllAttachments(context: Context) {
        runCatching {
            File(context.filesDir, "attachments").deleteRecursively()
        }
    }
}
