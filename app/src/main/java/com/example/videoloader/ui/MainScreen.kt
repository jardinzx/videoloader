package com.example.videoloader.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.example.videoloader.engine.SocialPlatform
import com.example.videoloader.engine.UrlExtractor
import com.example.videoloader.util.ShareHelper
import com.example.videoloader.worker.QueueItem
import com.example.videoloader.worker.QueueStatus

private data class PendingEmail(
    val uri: Uri,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    var showGuide by remember { mutableStateOf(false) }
    var showSavedFiles by remember { mutableStateOf(false) }
    var loginPlatform by remember { mutableStateOf<SocialPlatform?>(null) }
    var showSettingsMenu by remember { mutableStateOf(false) }
    var pendingBigEmail by remember { mutableStateOf<PendingEmail?>(null) }

    fun handleEmailClick(uri: Uri, mimeType: String, displayName: String, sizeBytes: Long) {
        if (sizeBytes > ShareHelper.EMAIL_WARN_BYTES) {
            pendingBigEmail = PendingEmail(uri, mimeType, displayName, sizeBytes)
        } else {
            ShareHelper.shareToEmail(context, uri, mimeType, displayName)
        }
    }

    pendingBigEmail?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingBigEmail = null },
            title = { Text("Файл большой для почты", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Этот файл весит ${ShareHelper.formatSizeMb(pending.sizeBytes)}.\n\n" +
                            "Обычная почта (Gmail, Mail.ru, Яндекс) часто не принимает файлы больше 20–25 МБ — письмо может не отправиться.\n\n" +
                            "Лучше отправить его в WhatsApp или Telegram (там нет такого строгого ограничения).",
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingBigEmail = null
                    ShareHelper.shareToMessengers(context, pending.uri, pending.mimeType, pending.displayName)
                }) {
                    Text("В WhatsApp / Telegram")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        pendingBigEmail = null
                        ShareHelper.shareToEmail(context, pending.uri, pending.mimeType, pending.displayName)
                    }) {
                        Text("Всё равно почта")
                    }
                    TextButton(onClick = { pendingBigEmail = null }) {
                        Text("Отмена")
                    }
                }
            }
        )
    }

    if (showGuide) {
        GuideDialog(onDismiss = { showGuide = false })
    }

    if (showSavedFiles) {
        SavedFilesDialog(
            items = state.savedFiles,
            loaded = state.savedFilesLoaded,
            onRefresh = { viewModel.refreshSavedFiles() },
            onRequestEmail = { media ->
                handleEmailClick(media.uri, media.mimeType, media.displayName, media.sizeBytes)
            },
            onDismiss = { showSavedFiles = false }
        )
    }

    loginPlatform?.let { platform ->
        LoginWebViewDialog(
            platform = platform,
            onSuccess = {
                loginPlatform = null
                viewModel.refreshCookieStatus()
            },
            onDismiss = { loginPlatform = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ВидеоЗагрузчик", fontWeight = FontWeight.Bold, fontSize = 22.sp) },
                actions = {
                    Box {
                        IconButton(onClick = { showSettingsMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Настройки")
                        }
                        DropdownMenu(
                            expanded = showSettingsMenu,
                            onDismissRequest = { showSettingsMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (state.isFacebookLoggedIn) "Выйти из Facebook" else "Войти в Facebook (для закрытых видео)") },
                                onClick = {
                                    showSettingsMenu = false
                                    if (state.isFacebookLoggedIn) viewModel.clearCookies(SocialPlatform.FACEBOOK)
                                    else loginPlatform = SocialPlatform.FACEBOOK
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.isInstagramLoggedIn) "Выйти из Instagram" else "Войти в Instagram (для закрытых видео)") },
                                onClick = {
                                    showSettingsMenu = false
                                    if (state.isInstagramLoggedIn) viewModel.clearCookies(SocialPlatform.INSTAGRAM)
                                    else loginPlatform = SocialPlatform.INSTAGRAM
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Проверить обновление программы") },
                                onClick = {
                                    showSettingsMenu = false
                                    viewModel.checkApkUpdate(manual = true)
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            state.availableUpdate?.let { update ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Доступна новая версия ${update.versionName}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Нажмите кнопку ниже — новая версия скачается и попросит подтвердить установку.", fontSize = 15.sp)
                        val p = state.updateProgress
                        if (p != null) {
                            if (p >= 0) {
                                LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp))
                                Text("Скачиваю обновление: $p%", fontSize = 15.sp)
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(8.dp))
                                Text("Скачиваю обновление...", fontSize = 15.sp)
                            }
                        } else {
                            Button(
                                onClick = { viewModel.installAvailableUpdate() },
                                modifier = Modifier.fillMaxWidth().height(52.dp)
                            ) {
                                Text("ОБНОВИТЬ ПРИЛОЖЕНИЕ", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { showGuide = true },
                    modifier = Modifier.weight(1f).height(62.dp),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Как скачать?\n(Видео)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 16.sp)
                }
                FilledTonalButton(
                    onClick = { showSavedFiles = true },
                    modifier = Modifier.weight(1f).height(62.dp),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Мои скачанные\nфайлы", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 16.sp)
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF7F7FB)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Шаг 1. Вставьте ссылку (можно сразу несколько)",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Скопируйте ссылку на видео и нажмите кнопку «Вставить» ниже. Можно вставить сразу несколько ссылок — каждую с новой строки.",
                        fontSize = 14.sp,
                        color = Color(0xFF555555),
                        lineHeight = 19.sp
                    )
                    OutlinedTextField(
                        value = state.urlInput,
                        onValueChange = { viewModel.onUrlChanged(it) },
                        label = { Text("Ссылка или несколько ссылок", fontSize = 15.sp) },
                        placeholder = { Text("Например: https://youtu.be/...") },
                        minLines = 2,
                        maxLines = 5,
                        trailingIcon = {
                            if (state.urlInput.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onUrlChanged("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Очистить поле")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )

                    if (state.parsedUrls.isNotEmpty()) {
                        val sites = state.parsedUrls.map { UrlExtractor.detectPlatformLabel(it) }.distinct().joinToString(", ")
                        Text(
                            text = "Найдено ссылок: ${state.parsedUrls.size} ($sites)",
                            color = Color(0xFF1B5E20),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val text = cm.primaryClip
                                    ?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(context)
                                    ?.toString()
                                viewModel.onPasteOrShare(text, appendToInput = false)
                            },
                            modifier = Modifier.weight(1f).height(56.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Вставить ссылку", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }

                        if (state.parsedUrls.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val text = cm.primaryClip
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)
                                        ?.coerceToText(context)
                                        ?.toString()
                                    viewModel.onPasteOrShare(text, appendToInput = true)
                                },
                                modifier = Modifier.height(56.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Добавить ещё ссылку")
                                Text("Ещё", fontSize = 15.sp)
                            }
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF7F7FB)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Шаг 2. Выберите, что скачать (для всех ссылок сразу)",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FormatCard(
                            title = "Видео\n(MP4)",
                            icon = Icons.Default.Videocam,
                            selected = !state.isAudioMode,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.setAudioMode(false) }
                        )
                        FormatCard(
                            title = "Только звук\n(MP3)",
                            icon = Icons.Default.MusicNote,
                            selected = state.isAudioMode,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.setAudioMode(true) }
                        )
                    }
                    Text(
                        text = if (state.isAudioMode) {
                            "Скачается только звук. Найти его можно прямо здесь по кнопке «Мои скачанные файлы» или в папке Music → ВидеоЗагрузчик."
                        } else {
                            "Скачается видео со звуком. Оно появится в Галерее (папка Movies → ВидеоЗагрузчик) и в «Моих скачанных файлах»."
                        },
                        fontSize = 14.sp,
                        color = Color(0xFF555555),
                        lineHeight = 19.sp
                    )
                }
            }

            val count = state.parsedUrls.size
            val buttonLabel = when {
                state.isDownloading && count > 0 -> "ДОБАВИТЬ В ОЧЕРЕДЬ ($count шт.)"
                count > 1 -> "СКАЧАТЬ ($count шт.)"
                else -> "СКАЧАТЬ"
            }
            Button(
                onClick = { viewModel.startDownload() },
                modifier = Modifier.fillMaxWidth().height(68.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(buttonLabel, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                text = if (state.isDownloading) {
                    "Сейчас идёт загрузка — телефон можно свернуть или положить рядом, она продолжится вверху экрана."
                } else {
                    "После нажатия «СКАЧАТЬ» сразу начнётся загрузка. Если ссылок несколько — они скачаются по очереди."
                },
                fontSize = 14.sp,
                color = Color(0xFF555555),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            if (state.isDownloading) {
                OutlinedButton(
                    onClick = { viewModel.cancelDownload() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD32F2F)),
                    border = BorderStroke(2.dp, Color(0xFFD32F2F)),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("ОСТАНОВИТЬ ЗАГРУЗКУ", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }

            state.infoBanner?.let { msg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFF1565C0))
                        Text(msg, color = Color(0xFF0D47A1), fontSize = 16.sp, lineHeight = 21.sp)
                    }
                }
            }

            state.errorBanner?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = err,
                        color = Color(0xFFB71C1C),
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (state.queue.isNotEmpty()) {
                val doneCount = state.queue.count { it.status == QueueStatus.DONE }
                val failCount = state.queue.count { it.status == QueueStatus.FAILED }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Загрузки ($doneCount из ${state.queue.size} готово)",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!state.isDownloading) {
                        TextButton(onClick = { viewModel.clearQueue() }) {
                            Text("Очистить список", fontSize = 14.sp)
                        }
                    }
                }

                if (!state.isDownloading && failCount > 1) {
                    OutlinedButton(
                        onClick = { viewModel.retryAllFailed() },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Повторить все неудавшиеся ($failCount шт.)", fontSize = 15.sp)
                    }
                }

                state.queue.forEachIndexed { index, item ->
                    QueueItemCard(
                        index = index + 1,
                        total = state.queue.size,
                        item = item,
                        onRetry = { viewModel.retryItem(item.id) },
                        onRequestEmail = { uri, mime, name, size ->
                            handleEmailClick(uri, mime, name, size)
                        }
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun QueueItemCard(
    index: Int,
    total: Int,
    item: QueueItem,
    onRetry: () -> Unit,
    onRequestEmail: (Uri, String, String, Long) -> Unit
) {
    val context = LocalContext.current
    val site = UrlExtractor.detectPlatformLabel(item.url)
    val kind = if (item.isAudio) "Звук (MP3)" else "Видео (MP4)"

    when (item.status) {
        QueueStatus.QUEUED -> {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("$index из $total • $site • $kind", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Ожидает своей очереди...", color = Color(0xFF616161), fontSize = 15.sp)
                    Text(item.url, color = Color(0xFF757575), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        QueueStatus.RUNNING -> {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$index из $total • $site • $kind", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF0D47A1))
                    if (item.progress > 0) {
                        LinearProgressIndicator(progress = { item.progress / 100f }, modifier = Modifier.fillMaxWidth().height(12.dp))
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(12.dp))
                    }
                    Text(item.stage.ifBlank { "Загрузка: ${item.progress}%" }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1565C0))
                }
            }
        }

        QueueStatus.DONE -> {
            val name = item.displayName ?: if (item.isAudio) "Аудиозапись.mp3" else "Видеоролик.mp4"
            val mime = item.mimeType ?: if (item.isAudio) "audio/mpeg" else "video/mp4"
            val uri = item.resultUri?.toUri()
            val sizeText = ShareHelper.formatSizeMb(item.sizeBytes)

            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (item.isAudio) "Готово! Звук сохранён" else "Готово! Видео сохранено",
                        color = Color(0xFF1B5E20),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$name${if (sizeText.isNotEmpty()) " ($sizeText)" else ""}",
                        color = Color(0xFF2E7D32),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (item.isAudio) {
                            "Папка: Music → ВидеоЗагрузчик.\nЕсли на Xiaomi не видно в приложении «Музыка» — нажмите кнопку «Слушать» ниже или откройте «Мои скачанные файлы» вверху экрана."
                        } else {
                            "Папка: Галерея → Movies → ВидеоЗагрузчик."
                        },
                        color = Color(0xFF33691E),
                        fontSize = 14.sp,
                        lineHeight = 19.sp
                    )

                    if (uri != null) {
                        FilledTonalButton(
                            onClick = { ShareHelper.openMedia(context, uri, mime, item.isAudio) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (item.isAudio) "Открыть / Слушать аудио" else "Открыть видео в Галерее",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = { ShareHelper.shareToMessengers(context, uri, mime, name) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Отправить в WhatsApp / Telegram", fontSize = 16.sp)
                        }

                        OutlinedButton(
                            onClick = { onRequestEmail(uri, mime, name, item.sizeBytes) },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Email, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Отправить на почту", fontSize = 16.sp)
                        }
                    }
                }
            }
        }

        QueueStatus.FAILED -> {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$index из $total • $site • Ошибка", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFFB71C1C))
                    Text(
                        item.errorHuman ?: "Не удалось скачать этот ролик.",
                        color = Color(0xFFB71C1C),
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    )
                    Text(item.url, color = Color(0xFF8D6E63), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Попробовать скачать ещё раз", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }

                    if (!item.errorTechnical.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                ShareHelper.copyText(
                                    context,
                                    "error_details",
                                    "URL: ${item.url}\nMode: ${if (item.isAudio) "MP3" else "MP4"}\nError: ${item.errorTechnical}",
                                    "Текст ошибки скопирован — отправьте его в WhatsApp/Telegram"
                                )
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Скопировать детали ошибки (для помощи)", fontSize = 13.sp, color = Color(0xFF795548))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatCard(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val border = if (selected) BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
    else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)

    Surface(
        onClick = onClick,
        modifier = modifier.height(92.dp),
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = border
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
        }
    }
}