package com.example.videoloader.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.videoloader.engine.SocialPlatform

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    var showGuide by remember { mutableStateOf(false) }
    var loginPlatform by remember { mutableStateOf<SocialPlatform?>(null) }
    var showSettingsMenu by remember { mutableStateOf(false) }

    if (showGuide) {
        GuideDialog(onDismiss = { showGuide = false })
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
                                text = {
                                    Text(if (state.isFacebookLoggedIn) "Выйти из Facebook" else "Войти в Facebook")
                                },
                                onClick = {
                                    showSettingsMenu = false
                                    if (state.isFacebookLoggedIn) {
                                        viewModel.clearCookies(SocialPlatform.FACEBOOK)
                                    } else {
                                        loginPlatform = SocialPlatform.FACEBOOK
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (state.isInstagramLoggedIn) "Выйти из Instagram" else "Войти в Instagram")
                                },
                                onClick = {
                                    showSettingsMenu = false
                                    if (state.isInstagramLoggedIn) {
                                        viewModel.clearCookies(SocialPlatform.INSTAGRAM)
                                    } else {
                                        loginPlatform = SocialPlatform.INSTAGRAM
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Проверить обновление программы") },
                                onClick = {
                                    showSettingsMenu = false
                                    viewModel.checkApkUpdate()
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
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            state.availableUpdate?.let { update ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Доступна новая версия ${update.versionName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        if (state.updateProgress != null) {
                            LinearProgressIndicator(
                                progress = { (state.updateProgress ?: 0) / 100f },
                                modifier = Modifier.fillMaxWidth().height(8.dp)
                            )
                            Text("Загрузка обновления: ${state.updateProgress}%")
                        } else {
                            Button(
                                onClick = { viewModel.installAvailableUpdate() },
                                modifier = Modifier.fillMaxWidth().height(50.dp)
                            ) {
                                Text("ОБНОВИТЬ ПРИЛОЖЕНИЕ", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = { showGuide = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text("Как скачать? (Видеоинструкция)", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = { viewModel.onUrlChanged(it) },
                    label = { Text("Ссылка на видео", fontSize = 16.sp) },
                    placeholder = { Text("Нажмите кнопку «Вставить» ниже") },
                    singleLine = true,
                    enabled = !state.isDownloading,
                    trailingIcon = {
                        if (state.urlInput.isNotEmpty() && !state.isDownloading) {
                            IconButton(onClick = { viewModel.onUrlChanged("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Очистить")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                        viewModel.onPasteOrShare(text)
                    },
                    enabled = !state.isDownloading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Вставить скопированную ссылку", fontSize = 17.sp, fontWeight = FontWeight.Medium)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FormatCard(
                    title = "Видео\n(MP4)",
                    icon = Icons.Default.Videocam,
                    selected = !state.isAudioMode,
                    enabled = !state.isDownloading,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setAudioMode(false) }
                )
                FormatCard(
                    title = "Только звук\n(MP3)",
                    icon = Icons.Default.MusicNote,
                    selected = state.isAudioMode,
                    enabled = !state.isDownloading,
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setAudioMode(true) }
                )
            }

            if (!state.isDownloading) {
                Button(
                    onClick = { viewModel.startDownload() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("СКАЧАТЬ", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(
                        progress = { state.progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                    )
                    Text(
                        text = state.statusText.ifBlank { "Загрузка: ${state.progress}%" },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { viewModel.cancelDownload() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD32F2F)),
                        border = BorderStroke(2.dp, Color(0xFFD32F2F)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("ОТМЕНИТЬ", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            state.errorText?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = err,
                        color = Color(0xFFB71C1C),
                        fontSize = 17.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            state.successName?.let {
                val savedAudio = state.successIsAudio ?: false
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (savedAudio) {
                                "Готово! Аудио сохранено в папку Музыка\n(Память телефона -> Music -> ВидеоЗагрузчик)"
                            } else {
                                "Готово! Видео сохранено в Галерею\n(Память телефона -> Movies -> ВидеоЗагрузчик)"
                            },
                            color = Color(0xFF1B5E20),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )

                        state.successUri?.let { uri ->
                            val mime = if (savedAudio) "audio/mpeg" else "video/mp4"

                            FilledTonalButton(
                                onClick = {
                                    val open = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(uri, mime)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(open) }.onFailure {
                                        Toast.makeText(
                                            context,
                                            if (savedAudio) "Откройте приложение «Музыка» или «Файлы»"
                                            else "Откройте стандартную «Галерею»",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(54.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (savedAudio) "Открыть / Прослушать аудио" else "Открыть видео в Галерее",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Button(
                                onClick = {
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = mime
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Отправить файл"))
                                },
                                modifier = Modifier.fillMaxWidth().height(54.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Отправить в WhatsApp / Telegram", fontSize = 16.sp)
                            }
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
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val border = if (selected) BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
    else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)

    Surface(
        onClick = onClick,
        enabled = enabled,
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