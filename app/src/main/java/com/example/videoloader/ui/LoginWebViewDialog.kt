package com.example.videoloader.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.videoloader.engine.CookieStore
import com.example.videoloader.engine.SocialPlatform

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginWebViewDialog(
    platform: SocialPlatform,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Вход в ${platform.title}", fontSize = 18.sp) },
                    navigationIcon = {
                        TextButton(onClick = onDismiss) { Text("Отмена") }
                    },
                    actions = {
                        Button(onClick = {
                            val ua = webViewRef?.settings?.userAgentString.orEmpty()
                            val ok = CookieStore.saveCookiesFromWebView(context, platform, ua)
                            if (ok) {
                                Toast.makeText(context, "Вход в ${platform.title} сохранен!", Toast.LENGTH_SHORT).show()
                                onSuccess()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Сначала войдите в свой аккаунт на странице ниже",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }) {
                            Text("Я вошёл", fontSize = 16.sp)
                        }
                    }
                )
            }
        ) { padding ->
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl(platform.loginUrl)
                        webViewRef = this
                    }
                }
            )
        }
    }
}