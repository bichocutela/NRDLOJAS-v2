package com.example.util

import com.example.data.acp.systemDisplayText

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.MainActivity
import com.example.R
import com.example.data.RestrictedAccessRepository
import com.example.data.UserPreferences
import com.example.data.acp.AcpGatewayClient
import com.example.data.acp.AcpUnauthorized
import com.example.data.acp.MasterCampaign
import com.example.data.acp.MasterCampaignPeriod
import com.example.data.acp.MasterCampaignSnapshot
import com.example.data.acp.campaignAlertDecision
import com.example.data.acp.isCampaignAlertSnapshotUsable
import com.example.data.acp.natalCampaignDate
import com.example.data.acp.validCampaignAlertId
import com.example.data.acp.verifiedCampaignDate
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Identifies an exact in-app destination. Receiver still checks current role and server access. */
data class CampaignNotificationRequest(val ownerKey: String, val campaignId: String)

internal object CampaignNotifications {
    private const val work = "nrd_campaign_notices"
    private const val channel = "nrd_campaign_notices"
    private const val action = "com.example.OPEN_CAMPAIGN_NOTICE"
    private const val ownerExtra = "campaign_notice_owner"
    private const val campaignExtra = "campaign_notice_id"
    private const val generationInput = "generation"
    private const val tagPrefix = "nrd-campaign:"
    private val lock = Any()
    private val digest = Regex("[a-f0-9]{64}")

    private data class LocalState(
        val owner: String,
        val generation: String,
        val seen: List<String>? = null,
        val snapshotAt: String? = null
    )

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "campaign-notices-v1"))
    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    private fun owner(uid: String): String = hash("campaign-account:$uid")
    private fun currentUid() = FirebaseAuth.getInstance().currentUser?.uid

    private fun read(context: Context): LocalState? = runCatching {
        val json = JSONObject(file(context).readFully().toString(Charsets.UTF_8))
        val account = json.getString("owner").takeIf(digest::matches) ?: return@runCatching null
        val generation = json.getString("generation")
        val rows = json.optJSONArray("seen")
        val seen = rows?.let { list -> List(list.length()) { list.getString(it) }.filter(digest::matches) }
        LocalState(account, generation, seen, json.optString("snapshotAt").takeIf { it.isNotBlank() })
    }.getOrNull()

    private fun write(context: Context, state: LocalState) {
        val target = file(context)
        val content = JSONObject().put("owner", state.owner).put("generation", state.generation)
        state.seen?.let { content.put("seen", JSONArray(it)) }
        state.snapshotAt?.let { content.put("snapshotAt", it) }
        val stream = target.startWrite()
        try {
            stream.write(content.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(stream)
        } catch (e: Exception) {
            target.failWrite(stream)
            throw e
        }
    }

    fun enabled(context: Context, uid: String): Boolean = synchronized(lock) {
        currentUid() == uid && read(context)?.owner == owner(uid)
    }

    fun matchesCurrentAccount(context: Context, request: CampaignNotificationRequest): Boolean = synchronized(lock) {
        val uid = currentUid() ?: return@synchronized false
        request.ownerKey == owner(uid) && read(context)?.owner == request.ownerKey
    }

    /** For Firebase account changes, not network failures or unverified access flags. */
    fun reconcileIdentity(context: Context, uid: String?) = synchronized(lock) {
        val state = read(context)
        if (state != null && (uid == null || state.owner != owner(uid))) clear(context)
        if (state == null) cancelVisible(context)
    }

    fun revoke(context: Context, uid: String) = synchronized(lock) {
        if (read(context)?.owner == owner(uid)) clear(context)
    }

    private fun clear(context: Context) {
        file(context).delete()
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(work)
        cancelVisible(context)
    }

    private fun cancelVisible(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.activeNotifications.filter { it.tag?.startsWith(tagPrefix) == true }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    fun setEnabled(context: Context, uid: String, enabled: Boolean, snapshot: MasterCampaignSnapshot?) = synchronized(lock) {
        if (currentUid() != uid) throw AcpUnauthorized()
        if (!enabled) {
            revoke(context, uid)
            return@synchronized
        }
        createChannel(context)
        val account = owner(uid)
        val existing = read(context)?.takeIf { it.owner == account }
        var state = existing ?: LocalState(account, UUID.randomUUID().toString())
        if (existing == null && snapshot != null && isCampaignAlertSnapshotUsable(snapshot.checkedAt, snapshot.stale, null)) {
            val keys = currentCampaigns(snapshot).keys.toList()
            campaignAlertDecision(null, keys)?.let { state = state.copy(seen = it.seen, snapshotAt = snapshot.checkedAt) }
        }
        write(context, state)
        val request = PeriodicWorkRequestBuilder<CampaignNotificationWorker>(60, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(generationInput to state.generation))
            .build()
        // Preserving the generation avoids resetting an existing subscription; account changes cancel it.
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(work, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun currentCampaigns(snapshot: MasterCampaignSnapshot): Map<String, MasterCampaign> {
        val today = natalCampaignDate()
        return snapshot.campaigns
            .filter { validCampaignAlertId(it.id) && it.period(today) == MasterCampaignPeriod.CURRENT }
            .associateBy { hash("campaign:${it.id}") }
    }

    fun consumeOpenRequest(intent: Intent?): CampaignNotificationRequest? {
        if (intent?.action != action) return null
        val owner = intent.getStringExtra(ownerExtra)
        val id = intent.getStringExtra(campaignExtra)
        intent.action = null
        intent.data = null
        intent.removeExtra(ownerExtra)
        intent.removeExtra(campaignExtra)
        if (owner == null || !digest.matches(owner) || id == null || !validCampaignAlertId(id)) return null
        return CampaignNotificationRequest(owner, id)
    }

    suspend fun consumeSnapshot(
        context: Context,
        uid: String,
        snapshot: MasterCampaignSnapshot,
        generation: String? = null
    ) {
        if (!enabled(context, uid)) return
        val globalEnabled = UserPreferences(context).notificationsEnabled.first()
        synchronized(lock) {
            val state = read(context) ?: return@synchronized
            if (currentUid() != uid || state.owner != owner(uid) ||
                (generation != null && state.generation != generation)) return@synchronized
            if (!isCampaignAlertSnapshotUsable(snapshot.checkedAt, snapshot.stale, state.snapshotAt)) return@synchronized
            val current = currentCampaigns(snapshot)
            val plan = campaignAlertDecision(state.seen, current.keys.toList()) ?: return@synchronized
            val next = state.copy(seen = plan.seen, snapshotAt = snapshot.checkedAt)
            if (state != next) write(context, next)
            if (!globalEnabled || !systemEnabled(context)) {
                cancelVisible(context)
                return@synchronized
            }
            plan.newlyCurrent.forEach { key ->
                if (currentUid() == uid) current[key]?.let { post(context, state, key, it) }
            }
        }
    }

    fun workerGeneration(params: WorkerParameters): String? = params.inputData.getString(generationInput)

    suspend fun refresh(context: Context, generation: String): Boolean {
        val uid = currentUid()
        if (uid == null) {
            reconcileIdentity(context, null)
            return true
        }
        val active = synchronized(lock) { read(context) }
        if (active == null || active.owner != owner(uid) || active.generation != generation) return true
        val auth = FirebaseAuth.getInstance()
        val client = AcpGatewayClient(
            tokenProvider = {
                auth.currentUser?.takeIf { it.uid == uid }?.getIdToken(false)?.await()?.token
                    ?: throw AcpUnauthorized()
            },
            deviceTokenProvider = {
                if (currentUid() != uid) throw AcpUnauthorized()
                RestrictedAccessRepository.deviceSessionHeader()
            }
        )
        return try {
            val data = MasterCampaignSnapshot.parse(client.masterCampaignsSnapshot()) // Server checks the grant on every read.
            consumeSnapshot(context, uid, data, generation)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AcpUnauthorized) {
            synchronized(lock) { if (read(context)?.generation == generation) revoke(context, uid) }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(NotificationChannel(channel, "Campanhas", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisos quando uma campanha entra em vigor"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            })
        }
    }

    fun systemEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 26 ||
            context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, state: LocalState, key: String, campaign: MasterCampaign) {
        val id = campaign.id ?: return
        val start = verifiedCampaignDate(campaign.startDate)?.split("-")?.asReversed()?.joinToString("/") ?: return
        val end = verifiedCampaignDate(campaign.endDate)?.split("-")?.asReversed()?.joinToString("/") ?: return
        val tag = "$tagPrefix${state.owner}:$key"
        val intent = Intent(context, MainActivity::class.java).setAction(action)
            .setData(Uri.parse("nrd-notice://campaign/$key"))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ownerExtra, state.owner)
            .putExtra(campaignExtra, id)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val generic = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification_campaign)
            .setContentTitle("Aviso do NRD")
            .setContentText("Abra o aplicativo para conferir.")
            .build()
        val message = "Início: $start • Fim: $end"
        val campaignName = systemDisplayText(campaign.name, FirebaseAuth.getInstance().currentUser?.email?.trim()?.equals("mestre@nrdlojas.com", ignoreCase = true) == true)
        val notice = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification_campaign)
            .setContentTitle("Campanha vigente: ${campaignName}")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${campaignName}\nInício: $start\nFim: $end"))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(generic)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        if (systemEnabled(context)) NotificationManagerCompat.from(context).notify(tag, 0, notice)
    }
}

class CampaignNotificationWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    private val generation = CampaignNotifications.workerGeneration(params)

    override suspend fun doWork(): Result {
        val subscription = generation ?: return Result.success()
        return if (CampaignNotifications.refresh(applicationContext, subscription)) Result.success() else Result.retry()
    }
}
