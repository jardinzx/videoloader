package com.example.videoloader.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
    var loadProgress by remember { mutableIntStateOf(0) }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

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
                                Toast.makeText(context, "Готово! Вход в ${platform.title} сохранён.", Toast.LENGTH_SHORT).show()
                                onSuccess()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Вход ещё не завершён. Сначала введите логин и пароль ниже, дождитесь ленты, а потом нажмите «Я вошёл».",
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
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                Text(
                    text = "Введите свой логин и пароль ниже. Когда увидите ленту или свой профиль — нажмите синюю кнопку «Я вошёл» вверху справа.",
                    fontSize = 14.sp,
                    color = Color(0xFF0D47A1),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFE3F2FD))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                    )
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                    return scheme != "http" && scheme != "https"
                                }
                            }
                            loadUrl(platform.loginUrl)
                            webViewRef = this
                        }
                    }
                )
            }
        }
    }
}