package com.example.videoloader.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import java.util.Locale

object ShareHelper {
    const val EMAIL_WARN_BYTES = 18L * 1024L * 1024L

    fun formatSizeMb(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f МБ", mb).replace('.', ',')
    }

    fun openMedia(context: Context, uri: Uri, mimeType: String, isAudio: Boolean) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("media", uri)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, if (isAudio) "Открыть аудио" else "Открыть видео"))
        }.onFailure {
            Toast.makeText(
                context,
                if (isAudio) "Не нашлось приложение для музыки. Откройте «Файлы» или «Проводник»."
                else "Не нашлось приложение для видео. Откройте «Галерею».",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun shareToMessengers(context: Context, uri: Uri, mimeType: String, displayName: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, displayName.substringBeforeLast('.'))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(displayName, uri)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Куда отправить файл?"))
        }.onFailure {
            Toast.makeText(context, "Не удалось открыть меню отправки.", Toast.LENGTH_LONG).show()
        }
    }

    fun shareToEmail(context: Context, uri: Uri, mimeType: String, displayName: String) {
        val subject = displayName.substringBeforeLast('.')
        val body = "Отправляю файл: $subject"
        val emailSelector = Intent(Intent.ACTION_SENDTO, "mailto:".toUri())
        val emailIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(subject, uri)
            selector = emailSelector
        }

        val started = runCatching {
            context.startActivity(Intent.createChooser(emailIntent, "Выберите почту"))
        }.isSuccess

        if (!started) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri(subject, uri)
            }
            runCatching {
                context.startActivity(Intent.createChooser(fallback, "Выберите почтовое приложение"))
            }.onFailure {
                Toast.makeText(
                    context,
                    "На телефоне не найдено почтовое приложение (например, Gmail или Mail.ru).",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun copyText(context: Context, label: String, text: String, toastMessage: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }
}