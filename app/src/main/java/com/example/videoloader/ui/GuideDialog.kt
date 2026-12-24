package com.example.videoloader.ui

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.videoloader.R

private enum class GuideItem(
    val title: String,
    @RawRes val rawRes: Int,
    val color: Color,
    val icon: ImageVector
) {
    YOUTUBE("Как скачать с YouTube", R.raw.guide_youtube, Color(0xFFD32F2F), Icons.Default.PlayCircle),
    TIKTOK("Как скачать с TikTok", R.raw.guide_tiktok, Color(0xFF212121), Icons.Default.PlayCircle),
    INSTAGRAM("Как скачать с Instagram", R.raw.guide_instagram, Color(0xFFC2185B), Icons.Default.PlayCircle),
    FACEBOOK("Как скачать с Facebook", R.raw.guide_facebook, Color(0xFF1976D2), Icons.Default.PlayCircle),
    WHERE_VIDEO("Где находится видео", R.raw.guide_where_video, Color(0xFF2E7D32), Icons.Default.Folder),
    WHERE_AUDIO("Где находится аудио", R.raw.guide_where_audio, Color(0xFFEF6C00), Icons.Default.MusicNote)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideDialog(onDismiss: () -> Unit) {
    var selectedGuide by remember { mutableStateOf<GuideItem?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(selectedGuide?.title ?: "Видеоинструкции", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    },
                    navigationIcon = {
                        if (selectedGuide != null) {
                            IconButton(onClick = { selectedGuide = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                            }
                        }
                    },
                    actions = {
                        TextButton(onClick = onDismiss) {
                            Text("ЗАКРЫТЬ", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }
        ) { padding ->
            val current = selectedGuide
            if (current == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFFF57F17), modifier = Modifier.size(26.dp))
                            Text(
                                text = "Внешний вид кнопок в YouTube, TikTok, Instagram и Facebook со временем немного меняется, но сам порядок действий остаётся таким же.",
                                fontSize = 15.sp,
                                color = Color(0xFF4E342E),
                                lineHeight = 20.sp
                            )
                        }
                    }

                    GuideItem.entries.forEach { item ->
                        Button(
                            onClick = { selectedGuide = item },
                            colors = ButtonDefaults.buttonColors(containerColor = item.color),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().height(64.dp)
                        ) {
                            Icon(item.icon, contentDescription = null, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(item.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Если на Xiaomi не видно скачанный звук в приложении «Музыка»", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF1B5E20))
                            Text(
                                "1. Проще всего нажать кнопку «Мои скачанные файлы» на главном экране этой программы — там всегда всё видно.\n" +
                                        "2. Если хочется видеть файлы в самой «Музыке» на Xiaomi: откройте «Музыка» → Настройки → Расширенные настройки → Фильтр аудиофайлов → выключите фильтр «По размеру» и «По длительности».",
                                fontSize = 14.sp,
                                color = Color(0xFF2E7D32),
                                lineHeight = 20.sp
                            )
                        }
                    }
                }
            } else {
                GuideVideoPlayer(
                    rawRes = current.rawRes,
                    modifier = Modifier.fillMaxSize().padding(padding)
                )
            }
        }
    }
}

@Composable
private fun GuideVideoPlayer(@RawRes rawRes: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val player = remember(rawRes) {
        ExoPlayer.Builder(context).build().apply {
            val uri = "android.resource://${context.packageName}/$rawRes".toUri()
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx -> PlayerView(ctx).apply { this.player = player } }
    )
}