package com.example.videoloader.engine

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object YtDlpEngine {
    private val initMutex = Mutex()
    val engineMutex = Mutex()

    @Volatile
    private var initialized = false

    suspend fun ensureInitialized(context: Context) {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(context.applicationContext)
                FFmpeg.getInstance().init(context.applicationContext)
                initialized = true
            }
        }
    }

    suspend fun tryBackgroundUpdate(context: Context): Boolean {
        if (!engineMutex.tryLock()) return false
        return try {
            updateLocked(context, YoutubeDL.UpdateChannel.STABLE)
        } finally {
            engineMutex.unlock()
        }
    }

    suspend fun updateBlocking(context: Context, useNightly: Boolean = false): Boolean {
        return engineMutex.withLock {
            val channel = if (useNightly) {
                YoutubeDL.UpdateChannel.NIGHTLY
            } else {
                YoutubeDL.UpdateChannel.STABLE
            }
            updateLocked(context, channel)
        }
    }

    private suspend fun updateLocked(
        context: Context,
        channel: YoutubeDL.UpdateChannel
    ): Boolean = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        runCatching {
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, channel)
            status == YoutubeDL.UpdateStatus.DONE || status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE
        }.getOrDefault(false)
    }

    fun quickJsPath(context: Context): String? {
        val lib = File(context.applicationInfo.nativeLibraryDir, "libqjs.so")
        return if (lib.exists()) lib.absolutePath else null
    }
}