package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private const val MEDIA_TAG = "FlowMediaStore"
private const val MEDIA_DIR = "flow_media"

class FlowMediaStore(private val context: Context) {
    private val appContext = context.applicationContext

    private fun dir(): File {
        val f = File(appContext.filesDir, MEDIA_DIR)
        if (!f.exists()) f.mkdirs()
        return f
    }

    fun resolveFile(relativePath: String): File? {
        if (relativePath.isBlank()) return null
        val file = File(dir(), File(relativePath).name)
        return if (file.exists()) file else null
    }

    suspend fun saveBitmap(bitmap: Bitmap, prefix: String = "frame"): String =
        withContext(Dispatchers.IO) {
            val fileName = "${prefix}_${UUID.randomUUID().toString().take(8)}.jpg"
            val target = File(dir(), fileName)
            FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            fileName
        }

    suspend fun copyFromUri(uri: Uri, prefix: String = "ingredient"): String? =
        withContext(Dispatchers.IO) {
            try {
                val fileName = "${prefix}_${UUID.randomUUID().toString().take(8)}.jpg"
                val target = File(dir(), fileName)
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    val decoded = BitmapFactory.decodeStream(input) ?: return@withContext null
                    val scaled = downscaleIfNeeded(decoded, maxEdge = 1280)
                    FileOutputStream(target).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                    if (scaled !== decoded) decoded.recycle()
                    fileName
                }
            } catch (e: Exception) {
                Log.e(MEDIA_TAG, "Failed to copy image from Photo Picker URI", e)
                null
            }
        }

    suspend fun loadBitmapFromUri(uri: Uri, maxEdge: Int = 1024): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

                var sampleSize = 1
                while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxEdge * 2) {
                    sampleSize *= 2
                }

                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                } ?: return@withContext null

                val scaled = downscaleIfNeeded(decoded, maxEdge = maxEdge)
                if (scaled !== decoded) decoded.recycle()
                scaled
            } catch (e: Exception) {
                Log.e(MEDIA_TAG, "Failed to decode bitmap from Photo Picker URI", e)
                null
            }
        }

    suspend fun loadBitmapForAi(localImagePath: String, sampleResKey: String): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                val file = resolveFile(localImagePath)
                if (file != null) {
                    val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext null
                    return@withContext downscaleIfNeeded(decoded, maxEdge = 1024)
                }
                val resId = drawableResForKey(sampleResKey)
                if (resId != 0) {
                    val decoded = BitmapFactory.decodeResource(appContext.resources, resId)
                        ?: return@withContext null
                    return@withContext downscaleIfNeeded(decoded, maxEdge = 1024)
                }
                null
            } catch (e: Exception) {
                Log.e(MEDIA_TAG, "Failed to decode reference bitmap", e)
                null
            }
        }

    private fun downscaleIfNeeded(src: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxEdge) return src
        val scale = maxEdge.toFloat() / largest.toFloat()
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    companion object {
        fun drawableResForKey(key: String): Int = when (key) {
            "hero" -> R.drawable.img_flow_hero
            "lighthouse" -> R.drawable.img_sample_lighthouse
            "product" -> R.drawable.img_sample_product
            "character" -> R.drawable.img_sample_character
            else -> 0
        }
    }
}
