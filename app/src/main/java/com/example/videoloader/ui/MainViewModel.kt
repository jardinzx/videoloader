package com.example.videoloader.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.videoloader.engine.CookieStore
import com.example.videoloader.engine.SocialPlatform
import com.example.videoloader.engine.UrlExtractor
import com.example.videoloader.updater.AppReleaseInfo
import com.example.videoloader.updater.AppUpdater
import com.example.videoloader.worker.DownloadWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val urlInput: String = "",
    val isAudioMode: Boolean = false,
    val isDownloading: Boolean = false,
    val progress: Int = 0,
    val statusText: String = "",
    val errorText: String? = null,
    val successName: String? = null,
    val successUri: Uri? = null,
    val successIsAudio: Boolean? = null,
    val isFacebookLoggedIn: Boolean = false,
    val isInstagramLoggedIn: Boolean = false,
    val availableUpdate: AppReleaseInfo? = null,
    val updateProgress: Int? = null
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
        observeDownloads()
        checkApkUpdate()
    }

    fun onUrlChanged(raw: String) {
        _state.update {
            it.copy(
                urlInput = raw,
                errorText = null,
                successName = null,
                successUri = null,
                successIsAudio = null
            )
        }
    }

    fun onPasteOrShare(rawText: String?) {
        val clean = UrlExtractor.extractCleanUrl(rawText)
        if (clean != null) {
            _state.update {
                it.copy(
                    urlInput = clean,
                    errorText = null,
                    successName = null,
                    successUri = null,
                    successIsAudio = null
                )
            }
        } else {
            _state.update { it.copy(errorText = "В буфере обмена нет ссылки на видео.") }
        }
    }

    fun setAudioMode(audio: Boolean) {
        // Сбрасываем старое сообщение об успехе при смене формата, чтобы оно не вводило в заблуждение
        _state.update {
            it.copy(
                isAudioMode = audio,
                successName = null,
                successUri = null,
                successIsAudio = null
            )
        }
    }

    fun startDownload() {
        val cleanUrl = UrlExtractor.extractCleanUrl(_state.value.urlInput)
        if (cleanUrl == null) {
            _state.update { it.copy(errorText = "Вставьте ссылку на видео.") }
            return
        }
        _state.update {
            it.copy(
                urlInput = cleanUrl,
                isDownloading = true,
                progress = 0,
                statusText = "Подготовка...",
                errorText = null,
                successName = null,
                successUri = null,
                successIsAudio = null
            )
        }

        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_URL to cleanUrl,
                    DownloadWorker.KEY_IS_AUDIO to _state.value.isAudioMode
                )
            )
            .build()

        workManager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, req)
    }

    fun cancelDownload() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        _state.update {
            it.copy(isDownloading = false, progress = 0, statusText = "", errorText = "Загрузка отменена")
        }
    }

    fun refreshCookieStatus() {
        _state.update {
            it.copy(
                isFacebookLoggedIn = CookieStore.hasCookies(getApplication(), SocialPlatform.FACEBOOK),
                isInstagramLoggedIn = CookieStore.hasCookies(getApplication(), SocialPlatform.INSTAGRAM)
            )
        }
    }

    fun clearCookies(platform: SocialPlatform) {
        CookieStore.clearCookies(getApplication(), platform)
        refreshCookieStatus()
    }

    fun checkApkUpdate() {
        viewModelScope.launch {
            val info = AppUpdater.checkForUpdate(getApplication())
            _state.update { it.copy(availableUpdate = info) }
        }
    }

    fun installAvailableUpdate() {
        val release = _state.value.availableUpdate ?: return
        val ctx = getApplication<Application>()
        if (!AppUpdater.canInstallPackages(ctx)) {
            AppUpdater.openInstallPermissionSettings(ctx)
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(updateProgress = 0) }
            val res = AppUpdater.downloadAndInstall(ctx, release.apkUrl) { p ->
                _state.update { it.copy(updateProgress = p) }
            }
            _state.update {
                it.copy(
                    updateProgress = null,
                    errorText = res.exceptionOrNull()?.let { "Не удалось скачать обновление приложения." }
                )
            }
        }
    }

    private fun observeDownloads() {
        viewModelScope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME).collect { list ->
                val info = list.firstOrNull() ?: return@collect
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> {
                        val p = info.progress.getInt(DownloadWorker.KEY_PROGRESS, 0)
                        val stage = info.progress.getString(DownloadWorker.KEY_STAGE) ?: "Скачивание..."
                        _state.update {
                            it.copy(isDownloading = true, progress = p, statusText = stage, errorText = null)
                        }
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        val name = info.outputData.getString(DownloadWorker.KEY_RESULT_NAME) ?: "Готово"
                        val uriStr = info.outputData.getString(DownloadWorker.KEY_RESULT_URI)
                        val downloadedAsAudio = info.outputData.getBoolean(DownloadWorker.KEY_IS_AUDIO, false)
                        _state.update {
                            it.copy(
                                isDownloading = false,
                                progress = 100,
                                statusText = "",
                                successName = name,
                                successUri = uriStr?.let(Uri::parse),
                                successIsAudio = downloadedAsAudio
                            )
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val err = info.outputData.getString(DownloadWorker.KEY_ERROR) ?: "Ошибка загрузки"
                        _state.update {
                            it.copy(isDownloading = false, progress = 0, statusText = "", errorText = err)
                        }
                    }
                    WorkInfo.State.CANCELLED -> {
                        _state.update {
                            it.copy(isDownloading = false, progress = 0, statusText = "")
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "active_media_download"
    }
}