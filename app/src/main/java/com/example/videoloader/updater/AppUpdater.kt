package com.example.videoloader.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val versionName: String,
    val apkUrl: String
)

sealed class UpdateCheckResult {
    data class Available(val release: AppReleaseInfo) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data object Failed : UpdateCheckResult()
}

object AppUpdater {
    private const val GITHUB_LATEST_RELEASE_API =
        "https://api.github.com/repos/jardinzx/videoloader/releases/latest"

    suspend fun checkForUpdate(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val currentVersion = getLocalVersionName(context)
            val connection = (URL(GITHUB_LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "VideoLoader-Android")
            }
            conn = connection
            if (connection.responseCode !in 200..299) return@withContext UpdateCheckResult.Failed

            val json = JSONObject(connection.inputStream.bufferedReader().readText())
            val remoteTag = json.optString("tag_name").removePrefix("v").trim()
            if (!isNewerVersion(remoteTag, currentVersion)) return@withContext UpdateCheckResult.UpToDate

            val assets = json.optJSONArray("assets") ?: return@withContext UpdateCheckResult.UpToDate
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    return@withContext UpdateCheckResult.Available(
                        AppReleaseInfo(
                            versionName = remoteTag,
                            apkUrl = asset.getString("browser_download_url")
                        )
                    )
                }
            }
            UpdateCheckResult.UpToDate
        } catch (_: Exception) {
            UpdateCheckResult.Failed
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "update.apk")
            if (apkFile.exists()) apkFile.delete()

            val connection = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VideoLoader-Android")
            }
            conn = connection
            if (connection.responseCode !in 200..299) {
                error("HTTP ${connection.responseCode}")
            }

            val total = connection.contentLengthLong
            var downloaded = 0L

            connection.inputStream.use { input ->
                apkFile.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            onProgress(((downloaded * 100) / total).toInt().coerceIn(0, 100))
                        } else {
                            onProgress(-1)
                        }
                    }
                }
            }

            withContext(Dispatchers.Main) {
                launchInstaller(context, apkFile)
            }
        }.also {
            conn?.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri()
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun launchInstaller(context: Context, apkFile: File) {
        if (!canInstallPackages(context)) {
            openInstallPermissionSettings(context)
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    private fun getLocalVersionName(context: Context): String {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        return info.versionName ?: "1.0.0"
    }

    private fun isNewerVersion(remote: String, local: String): Boolean {
        val numRegex = Regex("""\d+""")
        val r = numRegex.findAll(remote.substringBefore('-')).map { it.value.toInt() }.toList()
        val l = numRegex.findAll(local.substringBefore('-')).map { it.value.toInt() }.toList()
        val maxLen = maxOf(r.size, l.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }
}