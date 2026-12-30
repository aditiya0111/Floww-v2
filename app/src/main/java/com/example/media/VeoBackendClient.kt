package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

private const val TAG = "VeoBackendClient"
private const val POLL_INTERVAL_MS = 5_000L
private const val MAX_POLL_ATTEMPTS = 36 // 3 minutes max

data class VeoRenderResult(
    val file: File,
    val model: String,
    val durationSec: Int,
)

/**
 * Connects to the user-deployed Firebase Cloud Functions Veo backend (functions/).
 * Never embeds any Gemini/Veo API key in the APK. Uses Firebase Auth ID token for access control.
 */
object VeoBackendClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun configuredBaseUrl(): String {
        val raw = BuildConfig.VEO_BACKEND_URL.trim().trimEnd('/')
        return if (raw.startsWith("https://", ignoreCase = true)) raw else ""
    }

    fun isConfigured(): Boolean = configuredBaseUrl().isNotEmpty()

    suspend fun generateProductVideo(
        context: Context,
        prompt: String,
        referenceBitmap: Bitmap?,
        aspectRatio: String = "9:16",
        durationSeconds: Int = 6,
        onStatus: (progress: Float, label: String) -> Unit,
    ): VeoRenderResult = withContext(Dispatchers.IO) {
        val baseUrl = configuredBaseUrl()
        if (baseUrl.isEmpty()) {
            throw IllegalStateException(
                "Backend Veo belum dihubungkan. Deploy folder functions/ lalu set VEO_BACKEND_URL (https://...) pada build GitHub Actions."
            )
        }

        if (FirebaseApp.getApps(context).isEmpty()) {
            throw IllegalStateException("Firebase belum terkonfigurasi pada build ini.")
        }
        val user = Firebase.auth.currentUser
            ?: throw IllegalStateException("Login Google diperlukan untuk render video AI Veo (paket berbayar / Admin).")

        onStatus(0.08f, "Memverifikasi akun Google...")
        val idToken = fetchIdToken(user)
            ?: throw IllegalStateException("Gagal mengambil token login Google. Coba keluar dan login ulang.")

        onStatus(0.16f, "Mengirim foto & prompt ke Veo...")
        val payload = JSONObject().apply {
            put("prompt", prompt.trim().take(900))
            put("aspectRatio", if (aspectRatio == "16:9") "16:9" else "9:16")
            put("durationSeconds", durationSeconds.coerceIn(4, 8))
            if (referenceBitmap != null && !referenceBitmap.isRecycled) {
                val jpegBytes = compressBitmapForUpload(referenceBitmap)
                put("imageBase64", Base64.encodeToString(jpegBytes, Base64.NO_WRAP))
                put("imageMimeType", "image/jpeg")
            }
        }

        val startRequest = Request.Builder()
            .url("$baseUrl/generateVeoVideo")
            .addHeader("Authorization", "Bearer $idToken")
            .addHeader("Accept", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val (jobId, modelName) = httpClient.newCall(startRequest).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = extractErrorMessage(bodyStr, resp.code)
                throw IllegalStateException(msg)
            }
            val json = JSONObject(bodyStr)
            val id = json.optString("jobId").trim()
            if (id.isEmpty()) {
                throw IllegalStateException("Backend Veo tidak mengembalikan jobId.")
            }
            id to json.optString("model", "veo-3.1-fast")
        }

        // Poll until Veo completes
        var videoUrl = ""
        for (attempt in 1..MAX_POLL_ATTEMPTS) {
            currentCoroutineContext().ensureActive()
            val progress = 0.22f + (attempt.toFloat() / MAX_POLL_ATTEMPTS.toFloat()) * 0.62f
            onStatus(progress.coerceAtMost(0.84f), "Veo sedang merender video (${attempt * 5} dtk)...")
            delay(POLL_INTERVAL_MS)

            val freshToken = fetchIdToken(user) ?: idToken
            val encodedId = URLEncoder.encode(jobId, "UTF-8")
            val pollRequest = Request.Builder()
                .url("$baseUrl/veoJobStatus?jobId=$encodedId")
                .addHeader("Authorization", "Bearer $freshToken")
                .addHeader("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(pollRequest).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(extractErrorMessage(bodyStr, resp.code))
                }
                val json = JSONObject(bodyStr)
                when (json.optString("status")) {
                    "DONE" -> {
                        videoUrl = json.optString("videoUrl").trim()
                    }
                    "FAILED" -> {
                        val err = json.optString("error", "Render Veo gagal di server.")
                        throw IllegalStateException(err)
                    }
                    else -> Unit
                }
            }

            if (videoUrl.isNotEmpty()) break
        }

        if (videoUrl.isEmpty() || !videoUrl.startsWith("https://", ignoreCase = true)) {
            throw IllegalStateException(
                "Render Veo melewati batas waktu atau URL video tidak valid. Coba lagi."
            )
        }

        onStatus(0.92f, "Mengunduh video hasil Veo...")
        val cacheDir = DemoVideoStorage.getVideoCacheDir(context)
        val outputFile = File(cacheDir, "veo_${System.currentTimeMillis()}.mp4")
        val downloadRequest = Request.Builder()
            .url(videoUrl)
            .get()
            .build()

        try {
            httpClient.newCall(downloadRequest).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Gagal mengunduh video Veo (HTTP ${resp.code}).")
                }
                val stream = resp.body?.byteStream()
                    ?: throw IllegalStateException("Respons video Veo kosong.")
                FileOutputStream(outputFile).use { out ->
                    stream.copyTo(out)
                }
            }
            if (!outputFile.exists() || outputFile.length() == 0L) {
                throw IllegalStateException("File video Veo kosong.")
            }
            onStatus(1f, "Video Veo siap!")
            VeoRenderResult(
                file = outputFile,
                model = modelName,
                durationSec = durationSeconds.coerceIn(4, 8),
            )
        } catch (e: CancellationException) {
            outputFile.delete()
            throw e
        } catch (e: Exception) {
            outputFile.delete()
            Log.e(TAG, "Veo video download failed", e)
            throw e
        }
    }

    private suspend fun fetchIdToken(user: com.google.firebase.auth.FirebaseUser): String? =
        suspendCancellableCoroutine { cont ->
            user.getIdToken(false)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.token)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }

    private fun compressBitmapForUpload(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return out.toByteArray()
    }

    private fun extractErrorMessage(body: String, httpCode: Int): String {
        val parsed = runCatching {
            JSONObject(body).optString("error").trim()
        }.getOrDefault("")
        if (parsed.isNotEmpty()) return parsed
        return when (httpCode) {
            401 -> "Sesi login Google tidak valid. Silakan login ulang."
            403 -> "Akses Veo ditolak. Diperlukan paket berbayar (HARIAN / MINGGUAN / BULANAN PRO / PREMIUM Veo) atau Admin."
            404 -> "Endpoint Veo tidak ditemukan (404). Pastikan Cloud Functions sudah di-deploy."
            429 -> "Kuota Veo untuk paket Anda sudah habis."
            else -> "Server Veo mengembalikan error (HTTP $httpCode)."
        }
    }
}
