package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private const val UPDATE_TAG = "AppUpdateChecker"
private const val GITHUB_REPO = "aditiya0111/Floww-v2"
private const val PREFS_NAME = "flow_update_prefs"
private const val KEY_DISMISSED_ID = "dismissed_release_key"
const val FLOW_DOWNLOAD_WEB_URL = "https://aditiya0111.github.io/Floww-v2/"

data class AppReleaseInfo(
    val releaseKey: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val assetName: String,
    val assetSizeBytes: Long,
    val downloadUrl: String,
    val releasePageUrl: String,
    val publishedAtIso: String,
    val publishedAtMs: Long,
    val isNewerThanInstalled: Boolean,
)

sealed interface UpdateCheckResult {
    data class Available(val info: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val info: AppReleaseInfo?) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object AppUpdateChecker {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun isSafeGithubUrl(url: String): Boolean =
        url.startsWith("https://github.com/") || url.startsWith("https://aditiya0111.github.io/")

    fun isReleaseDismissed(context: Context, releaseKey: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_DISMISSED_ID, null) == releaseKey
    }

    fun dismissRelease(context: Context, releaseKey: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_DISMISSED_ID, releaseKey).apply()
    }

    private fun getInstalledUpdateTimeMs(context: Context): Long = try {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        pkgInfo.lastUpdateTime
    } catch (_: Exception) {
        0L
    }

    private fun parseIsoUtcMs(iso: String): Long {
        if (iso.isBlank()) return 0L
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            sdf.parse(iso)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    suspend fun checkForUpdate(
        context: Context,
        ignoreDismissed: Boolean = false,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val endpoints = listOf(
            "https://api.github.com/repos/$GITHUB_REPO/releases/tags/latest-apk",
            "https://api.github.com/repos/$GITHUB_REPO/releases/latest",
        )

        var lastStatus = 0
        var releaseJson: JSONObject? = null

        for (url in endpoints) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "FlowStudio-Android")
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val body = res.body?.string().orEmpty()
                        if (body.isNotBlank()) {
                            releaseJson = JSONObject(body)
                        }
                    } else {
                        lastStatus = res.code
                        Log.w(UPDATE_TAG, "HTTP ${res.code} checking update URL: $url")
                    }
                }
                if (releaseJson != null) break
            } catch (e: Exception) {
                Log.w(UPDATE_TAG, "Network error checking update URL: $url (${e.message})")
            }
        }

        val json = releaseJson ?: return@withContext when (lastStatus) {
            404 -> UpdateCheckResult.Error("Release APK belum tersedia di GitHub (404).")
            401, 403 -> UpdateCheckResult.Error("Repositori bersifat Private atau batas akses API tercapai.")
            else -> UpdateCheckResult.Error("Tidak dapat menghubungi GitHub untuk memeriksa pembaruan.")
        }

        val assets = json.optJSONArray("assets")
        var apkAsset: JSONObject? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val item = assets.optJSONObject(i) ?: continue
                val name = item.optString("name", "")
                if (name.equals("app-debug.apk", ignoreCase = true)) {
                    apkAsset = item
                    break
                }
                if (apkAsset == null && name.endsWith(".apk", ignoreCase = true)) {
                    apkAsset = item
                }
            }
        }

        val tagName = json.optString("tag_name", "latest-apk")
        val assetUpdatedIso = apkAsset?.optString("updated_at").orEmpty()
        val publishedIso = assetUpdatedIso.ifBlank { json.optString("published_at", "") }
        val publishedMs = parseIsoUtcMs(publishedIso)
        val installedMs = getInstalledUpdateTimeMs(context)
        val rawDownload = apkAsset?.optString("browser_download_url").orEmpty()
        val downloadUrl = if (isSafeGithubUrl(rawDownload)) rawDownload else FLOW_DOWNLOAD_WEB_URL
        val rawHtml = json.optString("html_url", FLOW_DOWNLOAD_WEB_URL)
        val htmlUrl = if (isSafeGithubUrl(rawHtml)) rawHtml else FLOW_DOWNLOAD_WEB_URL
        val releaseKey = "${tagName}_${publishedIso}_${apkAsset?.optLong("size") ?: 0L}"

        // 2-minute buffer avoids false-positive prompt immediately after installing the latest build
        val isNewer = publishedMs > 0L && installedMs > 0L && (publishedMs - installedMs) > 120_000L

        val info = AppReleaseInfo(
            releaseKey = releaseKey,
            tagName = tagName,
            title = json.optString("name", "Flow Studio APK Terbaru").ifBlank { "Flow Studio APK Terbaru" },
            notes = json.optString("body", "Pembaruan APK terbaru tersedia di GitHub Releases.").trim(),
            assetName = apkAsset?.optString("name", "app-debug.apk") ?: "app-debug.apk",
            assetSizeBytes = apkAsset?.optLong("size", 0L) ?: 0L,
            downloadUrl = downloadUrl,
            releasePageUrl = htmlUrl,
            publishedAtIso = publishedIso,
            publishedAtMs = publishedMs,
            isNewerThanInstalled = isNewer,
        )

        if (isNewer && (ignoreDismissed || !isReleaseDismissed(context, releaseKey))) {
            UpdateCheckResult.Available(info)
        } else {
            UpdateCheckResult.UpToDate(info)
        }
    }
}
