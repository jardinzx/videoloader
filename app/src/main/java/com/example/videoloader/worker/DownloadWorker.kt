package com.example.videoloader.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.StatFs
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
import com.example.videoloader.media.Mp4Compatibility
import com.example.videoloader.ui.MainActivity
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val retry403Regex = Regex("""\bhttp error 403\b|\b403\b|unable to extract|signature""")
    private val ignoredExtensions = setOf(
        "part", "ytdl", "tmp", "temp", "jpg", "jpeg", "png", "webp", "json", "description", "srt", "vtt"
    )
    private val audioExtensions = setOf("mp3", "m4a", "opus", "ogg", "aac")

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        ensureNotificationChannel()
        QueueStore.recoverStuckRunning(applicationContext)

        try {
            setForeground(createForegroundInfo(0, "Сейчас начнётся загрузка..."))
        } catch (_: Exception) {
            // Продолжаем без краша при редком ограничении фонового запуска на Android 12–15
        }

        var doneCount = 0
        var failCount = 0
        var updatedEngineOnce = false

        while (!isStopped) {
            val item = QueueStore.claimNextQueued(applicationContext) ?: break
            val snapshot = QueueStore.load(applicationContext)
            val total = snapshot.size
            val position = (snapshot.indexOfFirst { it.id == item.id } + 1).coerceAtLeast(1)
            val prefix = if (total > 1) "Файл $position из $total: " else ""

            val processId = "dl_${item.id}"
            val workDir = File(applicationContext.cacheDir, "dl_${UUID.randomUUID()}").apply { mkdirs() }

            try {
                checkFreeSpace()
                emitStage(item.id, 2, "${prefix}Шаг 1 из 3: подключаюсь к сайту...")
                YtDlpEngine.ensureInitialized(applicationContext)

                val downloaded = try {
                    YtDlpEngine.engineMutex.withLock {
                        runYtDlp(item, processId, workDir, prefix)
                    }
                } catch (firstErr: Throwable) {
                    if (isStopped) throw firstErr
                    val msg = firstErr.message.orEmpty().lowercase()
                    if (!updatedEngineOnce && retry403Regex.containsMatchIn(msg)) {
                        updatedEngineOnce = true
                        emitStage(item.id, 5, "${prefix}Обновляю загрузчик и пробую ещё раз...")
                        YtDlpEngine.updateBlocking(applicationContext, useNightly = false)
                        workDir.listFiles()?.forEach { it.deleteRecursively() }
                        YtDlpEngine.engineMutex.withLock {
                            runYtDlp(item, processId, workDir, prefix)
                        }
                    } else {
                        throw firstErr
                    }
                }

                val originalTitle = downloaded.nameWithoutExtension
                var finalFile = downloaded

                if (!item.isAudio) {
                    when (CodecInspector.inspectForWhatsApp(downloaded.absolutePath)) {
                        Mp4Compatibility.COMPATIBLE -> Unit
                        Mp4Compatibility.REMUX_AUDIO_ONLY -> {
                            emitStage(item.id, 95, "${prefix}Шаг 2 из 3: настраиваю звук для WhatsApp...")
                            val outDir = File(workDir, "compat").apply { mkdirs() }
                            val converted = File(outDir, "$originalTitle.mp4")
                            val ok = runFfmpegWithCancel(
                                listOf(
                                    ffmpegBinary(), "-y", "-i", downloaded.absolutePath,
                                    "-c:v", "copy", "-c:a", "aac", "-b:a", "128k",
                                    "-movflags", "+faststart", converted.absolutePath
                                )
                            )
                            if (ok && converted.exists() && converted.length() > 0) {
                                finalFile = converted
                            }
                        }
                        Mp4Compatibility.FULL_REENCODE -> {
                            emitStage(item.id, 95, "${prefix}Шаг 2 из 3: готовлю видео для WhatsApp и Telegram (может занять 1–2 минуты)...")
                            val outDir = File(workDir, "compat").apply { mkdirs() }
                            val converted = File(outDir, "$originalTitle.mp4")
                            val ok = runFfmpegWithCancel(
                                listOf(
                                    ffmpegBinary(), "-y", "-i", downloaded.absolutePath,
                                    "-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-pix_fmt", "yuv420p",
                                    "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                                    converted.absolutePath
                                )
                            )
                            if (ok && converted.exists() && converted.length() > 0) {
                                finalFile = converted
                            }
                        }
                    }
                }

                emitStage(item.id, 99, "${prefix}Шаг 3 из 3: сохраняю в память телефона...")
                val published = GalleryPublisher.publishFile(
                    context = applicationContext,
                    sourceFile = finalFile,
                    isAudio = item.isAudio,
                    titleHint = originalTitle
                )

                doneCount++
                QueueStore.updateItem(applicationContext, item.id) {
                    it.copy(
                        status = QueueStatus.DONE,
                        progress = 100,
                        stage = "Готово!",
                        displayName = published.displayName,
                        resultUri = published.uri.toString(),
                        mimeType = published.mimeType,
                        sizeBytes = published.sizeBytes,
                        errorHuman = null,
                        errorTechnical = null
                    )
                }
                tickUi("${prefix}Готово: ${published.displayName}", 100)
            } catch (t: Throwable) {
                if (isStopped || t is CancellationException) {
                    QueueStore.updateItem(applicationContext, item.id) {
                        it.copy(
                            status = QueueStatus.FAILED,
                            progress = 0,
                            stage = "Остановлено",
                            errorHuman = "Вы остановили загрузку."
                        )
                    }
                    break
                } else {
                    failCount++
                    val raw = t.message.orEmpty().take(500)
                    QueueStore.updateItem(applicationContext, item.id) {
                        it.copy(
                            status = QueueStatus.FAILED,
                            progress = 0,
                            stage = "Не удалось скачать",
                            errorHuman = ErrorMapper.toHumanMessage(raw),
                            errorTechnical = raw.ifBlank { t.javaClass.simpleName }
                        )
                    }
                    tickUi("${prefix}Ошибка, перехожу к следующей ссылке...", 0)
                }
            } finally {
                if (isStopped) {
                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                }
                workDir.deleteRecursively()
            }
        }

        if (doneCount > 0 || failCount > 0) {
            showFinishedNotification(doneCount, failCount)
        }

        Result.success(
            workDataOf(
                KEY_TICK to System.currentTimeMillis(),
                KEY_DONE_COUNT to doneCount,
                KEY_FAIL_COUNT to failCount
            )
        )
    }

    private fun checkFreeSpace() {
        val freeBytes = StatFs(applicationContext.filesDir.absolutePath).availableBytes
        if (freeBytes < 150L * 1024L * 1024L) {
            error("LOW_SPACE: free=${freeBytes / (1024 * 1024)}MB")
        }
    }

    private fun ffmpegBinary(): String =
        File(applicationContext.applicationInfo.nativeLibraryDir, "libffmpeg.so").absolutePath

    private fun runYtDlp(item: QueueItem, processId: String, workDir: File, prefix: String): File {
        val request = YoutubeDLRequest(item.url).apply {
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--windows-filenames")
            addOption("-o", "${workDir.absolutePath}/%(title).120s.%(ext)s")

            YtDlpEngine.quickJsPath(applicationContext)?.let { qjs ->
                addOption("--js-runtimes", "quickjs:$qjs")
            }

            val lower = item.url.lowercase()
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

            if (item.isAudio) {
                addOption("-f", "ba/b")
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "2")
                addOption("--add-metadata")
                addOption("--parse-metadata", "uploader:%(artist)s")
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

        val cancelSent = AtomicBoolean(false)
        var maxPercent = 0
        var lastEmitMs = 0L

        YoutubeDL.getInstance().execute(request, processId) { progress, _, line ->
            if (isStopped) {
                if (cancelSent.compareAndSet(false, true)) {
                    YoutubeDL.getInstance().destroyProcessById(processId)
                }
                return@execute
            }

            val now = System.currentTimeMillis()
            val stageOverride = when {
                line.contains("[ExtractAudio]") -> "${prefix}Делаю звуковой файл (MP3)..."
                line.contains("[Merger]") -> "${prefix}Соединяю видео и звук..."
                line.contains("[VideoRemuxer]") -> "${prefix}Упаковываю видео в MP4..."
                else -> null
            }

            val p = progress.toInt().coerceIn(0, 94)
            if (p > maxPercent) maxPercent = p

            if (stageOverride != null || now - lastEmitMs > 400L) {
                lastEmitMs = now
                val label = stageOverride ?: "${prefix}Скачиваю... $maxPercent%"
                QueueStore.updateItem(applicationContext, item.id) {
                    it.copy(progress = maxPercent, stage = label)
                }
                tickUi(label, maxPercent)
            }
        }

        val validFiles = workDir.listFiles()
            ?.filter { it.isFile && it.length() > 0 && it.extension.lowercase() !in ignoredExtensions }
            .orEmpty()

        return if (item.isAudio) {
            validFiles.firstOrNull { it.extension.equals("mp3", ignoreCase = true) }
                ?: validFiles.firstOrNull { it.extension.lowercase() in audioExtensions }
                ?: error("AUDIO_CONVERT_FAILED")
        } else {
            validFiles.filter { it.extension.equals("mp4", ignoreCase = true) }
                .maxByOrNull { it.lastModified() }
                ?: validFiles.maxByOrNull { it.lastModified() }
                ?: error("Файл не найден после загрузки")
        }
    }

    private suspend fun runFfmpegWithCancel(command: List<String>): Boolean = coroutineScope {
        val pb = ProcessBuilder(command).redirectErrorStream(true)
        val nativeDir = applicationContext.applicationInfo.nativeLibraryDir
        val currentLd = pb.environment()["LD_LIBRARY_PATH"]
        pb.environment()["LD_LIBRARY_PATH"] = listOfNotNull(currentLd, nativeDir).joinToString(":")

        val proc = pb.start()
        val drainJob = launch(Dispatchers.IO) {
            runCatching {
                proc.inputStream.bufferedReader().use { reader ->
                    while (reader.readLine() != null) {
                        // Вычитываем поток, чтобы буфер не переполнился и FFmpeg не завис
                    }
                }
            }
        }
        try {
            while (!proc.waitFor(250, TimeUnit.MILLISECONDS)) {
                if (isStopped) {
                    proc.destroyForcibly()
                    runCatching { proc.inputStream.close() }
                    throw CancellationException("Cancelled")
                }
            }
            proc.exitValue() == 0
        } finally {
            runCatching { proc.inputStream.close() }
            drainJob.cancel()
        }
    }

    private fun emitStage(itemId: String, percent: Int, stage: String) {
        QueueStore.updateItem(applicationContext, itemId) {
            it.copy(progress = percent, stage = stage)
        }
        tickUi(stage, percent)
    }

    private fun tickUi(text: String, progress: Int) {
        setProgressAsync(
            workDataOf(
                KEY_TICK to System.currentTimeMillis(),
                KEY_PROGRESS to progress,
                KEY_STAGE to text
            )
        )
        runCatching { setForegroundAsync(createForegroundInfo(progress, text)) }
    }

    private fun ensureNotificationChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Загрузка видео", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun createForegroundInfo(progress: Int, text: String): ForegroundInfo {
        val openIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("ВидеоЗагрузчик")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentIntent(openIntent)
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(101, notification)
        }
    }

    private fun showFinishedNotification(done: Int, failed: Int) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            applicationContext,
            1,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = when {
            done > 0 && failed == 0 -> "Готово! Скачано файлов: $done"
            done > 0 && failed > 0 -> "Скачано: $done, ошибок: $failed"
            else -> "Не удалось скачать файлы ($failed)"
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText("Нажмите, чтобы открыть или отправить файл")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(102, n) }
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        const val UNIQUE_WORK_NAME = "active_media_download"
        const val KEY_TICK = "tick"
        const val KEY_PROGRESS = "progress"
        const val KEY_STAGE = "stage"
        const val KEY_DONE_COUNT = "done_count"
        const val KEY_FAIL_COUNT = "fail_count"
    }
}