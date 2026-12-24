package com.example.videoloader.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.videoloader.engine.CookieStore
import com.example.videoloader.engine.SocialPlatform
import com.example.videoloader.engine.UrlExtractor
import com.example.videoloader.media.GalleryPublisher
import com.example.videoloader.media.SavedMediaItem
import com.example.videoloader.updater.AppReleaseInfo
import com.example.videoloader.updater.AppUpdater
import com.example.videoloader.updater.UpdateCheckResult
import com.example.videoloader.worker.DownloadWorker
import com.example.videoloader.worker.QueueItem
import com.example.videoloader.worker.QueueStatus
import com.example.videoloader.worker.QueueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val urlInput: String = "",
    val parsedUrls: List<String> = emptyList(),
    val isAudioMode: Boolean = false,
    val queue: List<QueueItem> = emptyList(),
    val isDownloading: Boolean = false,
    val infoBanner: String? = null,
    val errorBanner: String? = null,
    val isFacebookLoggedIn: Boolean = false,
    val isInstagramLoggedIn: Boolean = false,
    val availableUpdate: AppReleaseInfo? = null,
    val updateProgress: Int? = null,
    val savedFiles: List<SavedMediaItem> = emptyList(),
    val savedFilesLoaded: Boolean = false
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val workManager = WorkManager.getInstance(app)
    private val _state = MutableStateFlow(
        UiState(
            isFacebookLoggedIn = CookieStore.hasCookies(app, SocialPlatform.FACEBOOK),
            isInstagramLoggedIn = CookieStore.hasCookies(app, SocialPlatform.INSTAGRAM)
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        reloadQueue()
        observeDownloads()
        checkApkUpdate(manual = false)
    }

    fun onUrlChanged(raw: String) {
        val urls = UrlExtractor.extractAllCleanUrls(raw)
        _state.update {
            it.copy(urlInput = raw, parsedUrls = urls, errorBanner = null)
        }
    }

    fun onPasteOrShare(rawText: String?, appendToInput: Boolean = false) {
        val newUrls = UrlExtractor.extractAllCleanUrls(rawText)
        if (newUrls.isEmpty()) {
            _state.update {
                it.copy(
                    errorBanner = "В памяти телефона не нашлось ссылки на видео. Сначала откройте YouTube, TikTok, Instagram или Facebook, нажмите «Поделиться» → «Копировать ссылку», а потом вернитесь сюда.",
                    infoBanner = null
                )
            }
            return
        }

        val combined = if (appendToInput && _state.value.parsedUrls.isNotEmpty()) {
            (_state.value.parsedUrls + newUrls).distinct()
        } else {
            newUrls
        }

        val msg = if (combined.size == 1) {
            "Ссылка вставлена! Теперь проверьте шаг 2 (Видео или Звук) и нажмите большую кнопку «СКАЧАТЬ» ниже."
        } else {
            "Найдено ссылок: ${combined.size}. Теперь проверьте шаг 2 (Видео или Звук) и нажмите «СКАЧАТЬ (${combined.size} шт.)»."
        }

        _state.update {
            it.copy(
                urlInput = combined.joinToString("\n"),
                parsedUrls = combined,
                errorBanner = null,
                infoBanner = msg
            )
        }
    }

    fun setAudioMode(audio: Boolean) {
        _state.update { it.copy(isAudioMode = audio, errorBanner = null) }
    }

    fun startDownload() {
        val urls = UrlExtractor.extractAllCleanUrls(_state.value.urlInput)
        if (urls.isEmpty()) {
            _state.update {
                it.copy(
                    errorBanner = "Сначала вставьте хотя бы одну ссылку на видео в поле «Шаг 1» выше."
                )
            }
            return
        }

        val ctx = getApplication<Application>()
        val isAudio = _state.value.isAudioMode
        val alreadyRunning = _state.value.isDownloading

        viewModelScope.launch(Dispatchers.IO) {
            val updated = QueueStore.enqueueUrls(
                context = ctx,
                urls = urls,
                isAudio = isAudio,
                replaceFinished = !alreadyRunning
            )
            _state.update {
                it.copy(
                    urlInput = "",
                    parsedUrls = emptyList(),
                    queue = updated,
                    isDownloading = true,
                    errorBanner = null,
                    infoBanner = if (alreadyRunning) {
                        "Добавил в очередь ещё ссылок: ${urls.size}. Они скачаются сразу после текущих."
                    } else {
                        "Сейчас начнётся загрузка (${urls.size} шт.). Телефон можно не трогать — полоска покажет ход работы. Когда всё скачается, появятся кнопки «Открыть» и «Отправить»."
                    }
                )
            }
            enqueueWorker(ExistingWorkPolicy.KEEP)
        }
    }

    fun retryItem(id: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            QueueStore.retryItem(ctx, id)
            _state.update {
                it.copy(
                    queue = QueueStore.load(ctx),
                    isDownloading = true,
                    infoBanner = "Пробую скачать ещё раз..."
                )
            }
            enqueueWorker(ExistingWorkPolicy.KEEP)
        }
    }

    fun retryAllFailed() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            QueueStore.retryAllFailed(ctx)
            _state.update {
                it.copy(
                    queue = QueueStore.load(ctx),
                    isDownloading = true,
                    infoBanner = "Повторяю загрузку неудавшихся ссылок..."
                )
            }
            enqueueWorker(ExistingWorkPolicy.KEEP)
        }
    }

    fun cancelDownload() {
        val ctx = getApplication<Application>()
        workManager.cancelUniqueWork(DownloadWorker.UNIQUE_WORK_NAME)
        viewModelScope.launch(Dispatchers.IO) {
            QueueStore.cancelPendingAndRunning(ctx)
            _state.update {
                it.copy(
                    queue = QueueStore.load(ctx),
                    isDownloading = false,
                    infoBanner = "Загрузка остановлена. То, что уже успело скачаться, осталось ниже."
                )
            }
        }
    }

    fun clearQueue() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            QueueStore.clearAll(ctx)
            _state.update { it.copy(queue = emptyList(), infoBanner = null, errorBanner = null) }
        }
    }

    fun refreshSavedFiles() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val files = GalleryPublisher.listSavedFiles(ctx)
            _state.update { it.copy(savedFiles = files, savedFilesLoaded = true) }
        }
    }

    fun refreshCookieStatus() {
        val ctx = getApplication<Application>()
        _state.update {
            it.copy(
                isFacebookLoggedIn = CookieStore.hasCookies(ctx, SocialPlatform.FACEBOOK),
                isInstagramLoggedIn = CookieStore.hasCookies(ctx, SocialPlatform.INSTAGRAM)
            )
        }
    }

    fun clearCookies(platform: SocialPlatform) {
        viewModelScope.launch(Dispatchers.IO) {
            CookieStore.clearCookies(getApplication(), platform)
            refreshCookieStatus()
        }
    }

    fun checkApkUpdate(manual: Boolean) {
        viewModelScope.launch {
            if (manual) {
                _state.update { it.copy(infoBanner = "Проверяю, есть ли новая версия программы...", errorBanner = null) }
            }
            when (val res = AppUpdater.checkForUpdate(getApplication())) {
                is UpdateCheckResult.Available -> {
                    _state.update {
                        it.copy(
                            availableUpdate = res.release,
                            infoBanner = if (manual) "Нашлась новая версия ${res.release.versionName}! Нажмите синюю кнопку «Обновить приложение» выше." else it.infoBanner
                        )
                    }
                }
                UpdateCheckResult.UpToDate -> {
                    if (manual) {
                        _state.update { it.copy(infoBanner = "У вас уже установлена самая новая версия программы.") }
                    }
                }
                UpdateCheckResult.Failed -> {
                    if (manual) {
                        _state.update {
                            it.copy(errorBanner = "Не удалось проверить обновления. Проверьте интернет и попробуйте позже.", infoBanner = null)
                        }
                    }
                }
            }
        }
    }

    fun installAvailableUpdate() {
        val release = _state.value.availableUpdate ?: return
        val ctx = getApplication<Application>()
        if (!AppUpdater.canInstallPackages(ctx)) {
            _state.update {
                it.copy(infoBanner = "Сейчас откроются настройки: включите переключатель «Разрешить из этого источника», затем вернитесь и снова нажмите «Обновить».")
            }
            AppUpdater.openInstallPermissionSettings(ctx)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(updateProgress = 0, infoBanner = "Скачиваю обновление программы...") }
            val res = AppUpdater.downloadAndInstall(ctx, release.apkUrl) { p ->
                _state.update { it.copy(updateProgress = p) }
            }
            _state.update {
                it.copy(
                    updateProgress = null,
                    errorBanner = res.exceptionOrNull()?.let {
                        "Не удалось скачать обновление. Проверьте интернет и свободное место."
                    }
                )
            }
        }
    }

    private fun enqueueWorker(policy: ExistingWorkPolicy) {
        val req = OneTimeWorkRequestBuilder<DownloadWorker>().build()
        workManager.enqueueUniqueWork(DownloadWorker.UNIQUE_WORK_NAME, policy, req)
    }

    private fun reloadQueue() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val list = QueueStore.load(ctx)
            val active = list.any { it.status == QueueStatus.QUEUED || it.status == QueueStatus.RUNNING }
            _state.update { it.copy(queue = list, isDownloading = active) }
        }
    }

    private fun observeDownloads() {
        viewModelScope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(DownloadWorker.UNIQUE_WORK_NAME).collect { list ->
                val info = list.firstOrNull() ?: return@collect
                val ctx = getApplication<Application>()
                val queue = withContext(Dispatchers.IO) { QueueStore.load(ctx) }
                val hasActive = info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING

                val finishedBanner = when (info.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        val done = queue.count { it.status == QueueStatus.DONE }
                        val failed = queue.count { it.status == QueueStatus.FAILED }
                        when {
                            done > 0 && failed == 0 -> "Всё готово! Скачано файлов: $done. Смотрите карточки ниже — там кнопки «Открыть», «WhatsApp / Telegram» и «Отправить на почту»."
                            done > 0 && failed > 0 -> "Готово! Скачано: $done, не получилось: $failed. Для неудавшихся можно нажать «Повторить»."
                            else -> null
                        }
                    }
                    else -> null
                }

                _state.update { prev ->
                    prev.copy(
                        queue = queue,
                        isDownloading = hasActive,
                        infoBanner = finishedBanner ?: prev.infoBanner
                    )
                }
            }
        }
    }
}