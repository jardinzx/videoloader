package com.example.videoloader.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.videoloader.engine.YtDlpEngine

class EngineUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        YtDlpEngine.tryUpdate(applicationContext, useNightly = false)
        return Result.success()
    }
}