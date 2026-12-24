package com.example.videoloader.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.videoloader.engine.CookieStore
import com.example.videoloader.engine.ErrorMapper
import com.example.videoloader.engine.SocialPlatform
import com.example.videoloader.engine.YtDlpEngine
import com.example.videoloader.media.CodecInspector
import com.example.videoloader.media.GalleryPublisher
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val processId = "dl_${id}"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString(KEY_URL) ?: return@withContext failure("Неверная ссылка")
        val isAudio = inputData.getBoolean(KEY_IS_AUDIO, false)
        val workDir = File(applicationContext.cacheDir, "dl_${UUID.randomUUID()}").apply { mkdirs() }

        setForeground(createForegroundInfo(0, "Подготовка..."))

        try {
            YtDlpEngine.ensureInitialized(applicationContext)

            val downloaded = try {
                runYtDlp(url, isAudio, workDir)
            } catch (firstErr: Throwable) {
                if (isStopped) throw firstErr
                val msg = firstErr.message.orEmpty().lowercase()
                if ("403" in msg || "unable to extract" in msg || "signature" in msg) {
                    reportProgress(5, "Обновление модуля загрузки...")
                    YtDlpEngine.tryUpdate(applicationContext, useNightly = true)
                    workDir.listFiles()?.forEach { it.deleteRecursively() }
                    runYtDlp(url, isAudio, workDir)
                } else {
                    throw firstErr
                }
            }

            var finalFile = downloaded
            if (!isAudio && !CodecInspector.isWhatsAppCompatibleMp4(downloaded.absolutePath)) {
                reportProgress(95, "Подготовка видео для WhatsApp и Telegram...")
                val converted = File(workDir, "compat_${downloaded.nameWithoutExtension}.mp4")
                val ffmpegBin = File(applicationContext.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath
                val proc = ProcessBuilder(
                    ffmpegBin, "-y", "-i", downloaded.absolutePath,
                    "-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p",
                    "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                    converted.absolutePath
                ).redirectErrorStream(true).start()

                if (proc.waitFor() == 0 && converted.exists() && converted.length() > 0) {
                    finalFile = converted
                }
            }

            reportProgress(99, "Сохранение в Галерею...")
            val uri = GalleryPublisher.publishFile(applicationContext, finalFile, isAudio)

            Result.success(
                workDataOf(
                    KEY_RESULT_URI to uri.toString(),
                    KEY_RESULT_NAME to finalFile.name
                )
            )
        } catch (t: Throwable) {
            if (isStopped) {
                failure("Загрузка отменена")
            } else {
                failure(ErrorMapper.toHumanMessage(t.message))
            }
        } finally {
            if (isStopped) {
                runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
            }
            workDir.deleteRecursively()
        }
    }

    private fun runYtDlp(url: String, isAudio: Boolean, workDir: File): File {
        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--restrict-filenames")
            addOption("-o", "${workDir.absolutePath}/%(title).80B.%(ext)s")

            YtDlpEngine.quickJsPath(applicationContext)?.let { qjs ->
                addOption("--js-runtimes", "quickjs:$qjs")
            }

            val lower = url.lowercase()
            val platform = when {
                "facebook.com" in lower || "fb.watch" in lower || "fb.com" in lower -> SocialPlatform.FACEBOOK
                "instagram.com" in lower || "instagr.am" in lower -> SocialPlatform.INSTAGRAM
                else -> null
            }
            if (platform != null && CookieStore.hasCookies(applicationContext, platform)) {
                addOption("--cookies", CookieStore.cookiesFile(applicationContext, platform).absolutePath)
                CookieStore.getUserAgent(applicationContext, platform)?.let { ua ->
                    addOption("--add-header", "User-Agent:$ua")
                }
            }

            if (isAudio) {
                addOption("-f", "ba/b")
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "2")
                addOption("--add-metadata")
            } else {
                addOption(
                    "-f",
                    "bv*[vcodec^=avc1][height<=1080]+ba[acodec^=mp4a]/" +
                            "bv*[vcodec^=h264][height<=1080]+ba[acodec^=aac]/" +
                            "b[ext=mp4][height<=1080]/bv*[height<=1080]+ba/b"
                )
                addOption("-S", "vcodec:h264,acodec:aac,res:1080,ext:mp4:m4a")
                addOption("--merge-output-format", "mp4")
                addOption("--remux-video", "mp4")
            }
        }

        var maxPercent = 0
        YoutubeDL.getInstance().execute(request, processId) { progress, _, _ ->
            if (isStopped) {
                YoutubeDL.getInstance().destroyProcessById(processId)
                return@execute
            }
            val p = progress.toInt().coerceIn(0, 94)
            if (p > maxPercent) {
                maxPercent = p
                setProgressAsync(workDataOf(KEY_PROGRESS to maxPercent, KEY_STAGE to "Скачивание... $maxPercent%"))
                setForegroundAsync(createForegroundInfo(maxPercent, "Скачивание: $maxPercent%"))
            }
        }

        val expectedExt = if (isAudio) "mp3" else "mp4"
        return workDir.listFiles()
            ?.filter { it.isFile && it.length() > 0 && it.extension.equals(expectedExt, ignoreCase = true) }
            ?.maxByOrNull { it.lastModified() }
            ?: workDir.listFiles()?.firstOrNull { it.isFile && it.length() > 0 }
            ?: error("Файл не найден после загрузки")
    }

    private suspend fun reportProgress(percent: Int, stage: String) {
        setProgress(workDataOf(KEY_PROGRESS to percent, KEY_STAGE to stage))
        setForeground(createForegroundInfo(percent, stage))
    }

    private fun failure(msg: String) = Result.failure(workDataOf(KEY_ERROR to msg))

    private fun createForegroundInfo(progress: Int, text: String): ForegroundInfo {
        val channelId = "downloads"
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(channelId) == null) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Загрузка видео", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(applicationContext, channelId)
            .setContentTitle("ВидеоЗагрузчик")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(101, notification)
        }
    }

    companion object {
        const val KEY_URL = "url"
        const val KEY_IS_AUDIO = "is_audio"
        const val KEY_PROGRESS = "progress"
        const val KEY_STAGE = "stage"
        const val KEY_ERROR = "error"
        const val KEY_RESULT_URI = "result_uri"
        const val KEY_RESULT_NAME = "result_name"
    }
}