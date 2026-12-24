package com.example.videoloader.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.videoloader.media.SavedMediaItem
import com.example.videoloader.util.ShareHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedFilesDialog(
    items: List<SavedMediaItem>,
    loaded: Boolean,
    onRefresh: () -> Unit,
    onRequestEmail: (SavedMediaItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { onRefresh() }

    val filtered = remember(items, selectedTab) {
        when (selectedTab) {
            1 -> items.filter { !it.isAudio }
            2 -> items.filter { it.isAudio }
            else -> items
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Мои скачанные файлы", fontWeight = FontWeight.Bold, fontSize = 19.sp) },
                    actions = {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "Обновить список")
                        }
                        TextButton(onClick = onDismiss) {
                            Text("ЗАКРЫТЬ", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Все (${items.size})", fontSize = 15.sp) })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Видео (${items.count { !it.isAudio }})", fontSize = 15.sp) })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Звук (${items.count { it.isAudio }})", fontSize = 15.sp) })
                }

                if (!loaded) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(10.dp))
                            Text("Ищу ваши файлы...", fontSize = 16.sp)
                        }
                    }
                } else if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Здесь пока пусто. Когда вы скачаете видео или звук, они появятся прямо в этом списке.",
                            fontSize = 17.sp,
                            color = Color(0xFF424242)
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filtered, key = { it.uri.toString() }) { media ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (media.isAudio) Icons.Default.MusicNote else Icons.Default.Videocam,
                                            contentDescription = null,
                                            tint = if (media.isAudio) Color(0xFFEF6C00) else Color(0xFF1976D2),
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                media.displayName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val typeText = if (media.isAudio) "Звук (аудио)" else "Видео"
                                            val sizeText = ShareHelper.formatSizeMb(media.sizeBytes)
                                            Text(
                                                listOf(typeText, sizeText).filter { it.isNotEmpty() }.joinToString(" • "),
                                                fontSize = 14.sp,
                                                color = Color(0xFF616161)
                                            )
                                        }
                                    }

                                    FilledTonalButton(
                                        onClick = { ShareHelper.openMedia(context, media.uri, media.mimeType, media.isAudio) },
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (media.isAudio) "Слушать" else "Смотреть", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { ShareHelper.shareToMessengers(context, media.uri, media.mimeType, media.displayName) },
                                            modifier = Modifier.weight(1f).height(48.dp),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("В чат", fontSize = 15.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { onRequestEmail(media) },
                                            modifier = Modifier.weight(1f).height(48.dp),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("На почту", fontSize = 15.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}