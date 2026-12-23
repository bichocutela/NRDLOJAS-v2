package com.example.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

internal object DaysOffWalletSync {
    fun afterCloudSave(context: Context, uid: String) {
        if (!uid.matches(Regex("[A-Za-z0-9_-]{1,128}"))) return
        val request = OneTimeWorkRequestBuilder<DaysOffWalletWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf("owner" to uid)).build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork("wallet-days-off-$uid", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

class DaysOffWalletWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val uid = inputData.getString("owner") ?: return Result.failure()
        val user = FirebaseAuth.getInstance().currentUser ?: return Result.success()
        if (user.isAnonymous || user.uid != uid) return Result.success()
        return try {
            if (DaysOffWalletClient.syncAfterSave(uid)) Result.success()
            else if (runAttemptCount < 3) Result.retry() else Result.failure()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
    }
}
