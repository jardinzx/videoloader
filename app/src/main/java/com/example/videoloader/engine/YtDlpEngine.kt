package com.example.videoloader.engine

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

object YtDlpEngine {
    private val initMutex = Mutex()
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

    suspend fun tryUpdate(context: Context, useNightly: Boolean = false): Boolean {
        ensureInitialized(context)
        val channel = if (useNightly) {
            YoutubeDL.UpdateChannel.NIGHTLY
        } else {
            YoutubeDL.UpdateChannel.STABLE
        }
        return withTimeoutOrNull(10_000L) {
            withContext(Dispatchers.IO) {
                runCatching {
                    YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, channel)
                    true
                }.getOrDefault(false)
            }
        } ?: false
    }

    fun quickJsPath(context: Context): String? {
        val lib = File(context.applicationInfo.nativeLibraryDir, "libqjs.so")
        return if (lib.exists()) lib.absolutePath else null
    }
}