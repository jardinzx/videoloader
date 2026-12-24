package com.example.videoloader.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

data class PublishedMedia(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class SavedMediaItem(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val isAudio: Boolean
)

object FileNameSanitizer {
    private val forbidden = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val multiSpace = Regex("""\s+""")

    fun sanitize(raw: String, fallback: String): String {
        return raw
            .removePrefix("compat_")
            .replace(forbidden, " ")
            .replace(multiSpace, " ")
            .trim(' ', '.', '_')
            .take(80)
            .ifBlank { fallback }
    }
}

object GalleryPublisher {
    const val SUB_FOLDER = "ВидеоЗагрузчик"

    fun publishFile(
        context: Context,
        sourceFile: File,
        isAudio: Boolean,
        titleHint: String? = null
    ): PublishedMedia {
        val actualExt = sourceFile.extension.lowercase()
        val (ext, mimeType) = when {
            isAudio && actualExt == "m4a" -> "m4a" to "audio/mp4"
            isAudio && actualExt in setOf("opus", "ogg") -> actualExt to "audio/ogg"
            isAudio -> "mp3" to "audio/mpeg"
            else -> "mp4" to "video/mp4"
        }

        val folder = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val cleanTitle = FileNameSanitizer.sanitize(
            titleHint ?: sourceFile.nameWithoutExtension,
            fallback = if (isAudio) "Аудиозапись" else "Видеоролик"
        )
        val displayName = "$cleanTitle.$ext"
        val nowSec = System.currentTimeMillis() / 1000L

        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (isAudio) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/$SUB_FOLDER")
                put(MediaStore.MediaColumns.TITLE, cleanTitle)
                put(MediaStore.MediaColumns.DATE_ADDED, nowSec)
                put(MediaStore.MediaColumns.DATE_MODIFIED, nowSec)
                if (isAudio) {
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                }
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val inserted = resolver.insert(collection, values)
                ?: error("Не удалось сохранить файл в память")

            try {
                resolver.openOutputStream(inserted)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out, 64 * 1024) }
                } ?: error("Ошибка записи файла")

                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(inserted, values, null, null)

                runCatching {
                    resolver.query(inserted, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                        ?.use { c ->
                            if (c.moveToFirst()) {
                                val path = c.getString(0)
                                if (!path.isNullOrBlank()) {
                                    MediaScannerConnection.scanFile(
                                        context,
                                        arrayOf(path),
                                        arrayOf(mimeType),
                                        null
                                    )
                                }
                            }
                        }
                }
                inserted
            } catch (e: Exception) {
                resolver.delete(inserted, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(folder), SUB_FOLDER).apply { mkdirs() }
            var dest = File(dir, displayName)
            var counter = 1
            while (dest.exists()) {
                dest = File(dir, "$cleanTitle ($counter).$ext")
                counter++
            }
            sourceFile.copyTo(dest, overwrite = false)
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mimeType), null)
            Uri.fromFile(dest)
        }

        val finalName = queryDisplayName(context, uri) ?: displayName
        return PublishedMedia(
            uri = uri,
            displayName = finalName,
            mimeType = mimeType,
            sizeBytes = sourceFile.length()
        )
    }

    fun listSavedFiles(context: Context): List<SavedMediaItem> {
        val result = mutableListOf<SavedMediaItem>()
        result += queryCollection(context, isAudio = false)
        result += queryCollection(context, isAudio = true)
        return result.sortedByDescending { it.dateAddedSec }
    }

    private fun queryCollection(context: Context, isAudio: Boolean): List<SavedMediaItem> {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (isAudio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED
        )
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.MediaColumns.DATA} LIKE ?"
        }
        val selectionArgs = arrayOf("%/$SUB_FOLDER%")
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        val items = mutableListOf<SavedMediaItem>()
        runCatching {
            context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)

                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(collection, id)
                    val mime = c.getString(mimeCol) ?: if (isAudio) "audio/mpeg" else "video/mp4"
                    items += SavedMediaItem(
                        uri = contentUri,
                        displayName = c.getString(nameCol) ?: if (isAudio) "Аудиозапись" else "Видеоролик",
                        mimeType = mime,
                        sizeBytes = c.getLong(sizeCol),
                        dateAddedSec = c.getLong(dateCol),
                        isAudio = isAudio
                    )
                }
            }
        }
        return items
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme != "content") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}