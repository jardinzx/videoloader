package com.example.videoloader.worker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class QueueStatus { QUEUED, RUNNING, DONE, FAILED }

data class QueueItem(
    val id: String,
    val url: String,
    val isAudio: Boolean,
    val status: QueueStatus = QueueStatus.QUEUED,
    val progress: Int = 0,
    val stage: String = "Ожидает своей очереди...",
    val displayName: String? = null,
    val resultUri: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long = 0L,
    val errorHuman: String? = null,
    val errorTechnical: String? = null
)

object QueueStore {
    private val lock = Any()
    private const val FILE_NAME = "download_queue.json"

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    fun load(context: Context): List<QueueItem> = synchronized(lock) {
        val f = file(context)
        if (!f.exists()) return emptyList()
        runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        QueueItem(
                            id = o.getString("id"),
                            url = o.getString("url"),
                            isAudio = o.optBoolean("isAudio", false),
                            status = runCatching { QueueStatus.valueOf(o.optString("status", "QUEUED")) }
                                .getOrDefault(QueueStatus.QUEUED),
                            progress = o.optInt("progress", 0),
                            stage = o.optString("stage", ""),
                            displayName = o.optStringOrNull("displayName"),
                            resultUri = o.optStringOrNull("resultUri"),
                            mimeType = o.optStringOrNull("mimeType"),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            errorHuman = o.optStringOrNull("errorHuman"),
                            errorTechnical = o.optStringOrNull("errorTechnical")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLocked(context: Context, items: List<QueueItem>) {
        val arr = JSONArray()
        for (it in items) {
            val o = JSONObject().apply {
                put("id", it.id)
                put("url", it.url)
                put("isAudio", it.isAudio)
                put("status", it.status.name)
                put("progress", it.progress)
                put("stage", it.stage)
                put("displayName", it.displayName ?: JSONObject.NULL)
                put("resultUri", it.resultUri ?: JSONObject.NULL)
                put("mimeType", it.mimeType ?: JSONObject.NULL)
                put("sizeBytes", it.sizeBytes)
                put("errorHuman", it.errorHuman ?: JSONObject.NULL)
                put("errorTechnical", it.errorTechnical ?: JSONObject.NULL)
            }
            arr.put(o)
        }
        val target = file(context)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(arr.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun enqueueUrls(context: Context, urls: List<String>, isAudio: Boolean, replaceFinished: Boolean): List<QueueItem> =
        synchronized(lock) {
            val current = load(context).let { list ->
                if (replaceFinished) list.filter { it.status == QueueStatus.RUNNING || it.status == QueueStatus.QUEUED }
                else list
            }.toMutableList()

            val activeUrls = current
                .filter { it.status == QueueStatus.QUEUED || it.status == QueueStatus.RUNNING }
                .map { it.url }
                .toSet()

            for (url in urls) {
                if (url !in activeUrls) {
                    current += QueueItem(
                        id = UUID.randomUUID().toString(),
                        url = url,
                        isAudio = isAudio,
                        stage = "Ожидает своей очереди..."
                    )
                }
            }
            saveLocked(context, current)
            current
        }

    fun claimNextQueued(context: Context): QueueItem? = synchronized(lock) {
        val list = load(context).toMutableList()
        val idx = list.indexOfFirst { it.status == QueueStatus.QUEUED }
        if (idx < 0) return null
        val updated = list[idx].copy(
            status = QueueStatus.RUNNING,
            progress = 0,
            stage = "Сейчас начнётся загрузка..."
        )
        list[idx] = updated
        saveLocked(context, list)
        updated
    }

    fun recoverStuckRunning(context: Context) = synchronized(lock) {
        val list = load(context).map {
            if (it.status == QueueStatus.RUNNING) {
                it.copy(status = QueueStatus.QUEUED, progress = 0, stage = "Ожидает повторного запуска...")
            } else it
        }
        saveLocked(context, list)
    }

    fun updateItem(context: Context, id: String, transform: (QueueItem) -> QueueItem) = synchronized(lock) {
        val list = load(context).map { if (it.id == id) transform(it) else it }
        saveLocked(context, list)
    }

    fun retryItem(context: Context, id: String) = synchronized(lock) {
        val list = load(context).map {
            if (it.id == id && it.status == QueueStatus.FAILED) {
                it.copy(
                    status = QueueStatus.QUEUED,
                    progress = 0,
                    stage = "Ожидает повторной попытки...",
                    errorHuman = null,
                    errorTechnical = null
                )
            } else it
        }
        saveLocked(context, list)
    }

    fun retryAllFailed(context: Context) = synchronized(lock) {
        val list = load(context).map {
            if (it.status == QueueStatus.FAILED) {
                it.copy(
                    status = QueueStatus.QUEUED,
                    progress = 0,
                    stage = "Ожидает повторной попытки...",
                    errorHuman = null,
                    errorTechnical = null
                )
            } else it
        }
        saveLocked(context, list)
    }

    fun cancelPendingAndRunning(context: Context) = synchronized(lock) {
        val list = load(context).map {
            if (it.status == QueueStatus.QUEUED || it.status == QueueStatus.RUNNING) {
                it.copy(
                    status = QueueStatus.FAILED,
                    stage = "Остановлено",
                    errorHuman = "Вы остановили загрузку."
                )
            } else it
        }
        saveLocked(context, list)
    }

    fun clearAll(context: Context) = synchronized(lock) {
        file(context).delete()
    }

    fun removeItem(context: Context, id: String) = synchronized(lock) {
        val list = load(context).filterNot { it.id == id }
        saveLocked(context, list)
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotEmpty() }
    }
}