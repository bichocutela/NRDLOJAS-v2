package com.example.util

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Reconciles the icon from cached preferences; no per-run Firestore polling. */
class LauncherIconCalendarWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        AppIconManager.applyLastKnownRemoteIcon(applicationContext)
        Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return
            val request = PeriodicWorkRequestBuilder<LauncherIconCalendarWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "nrd_launcher_icon_calendar", ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
