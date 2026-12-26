package com.example.util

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
import com.example.data.UserPreferences
import com.example.data.acp.AcpGatewayClient
import com.example.data.acp.AcpUnauthorized
import com.example.data.acp.NewProductsBaselineExpired
import com.example.data.acp.ProductEventKind
import com.example.data.acp.exactMasterCampaignUid
import com.example.data.acp.positiveTime
import com.example.data.acp.summaryProductLine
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

data class NewProductNoticeRequest(val owner: String,val kind: ProductEventKind)
internal object NewProductNotifications {
    private const val work="nrd_new_product_notices"
    private const val channel="nrd_new_product_notices"
    private const val action="com.example.OPEN_NEW_PRODUCT_NOTICE"
    private const val prefix="nrd-new-products:"
    private val lock=Any()
    private data class State(val owner:String,val generation:String,val kinds:Set<ProductEventKind>,val checkedAt:Long)
    private fun file(context:Context)=AtomicFile(File(context.noBackupFilesDir,"new-product-notices-v1"))
    private fun owner(uid:String)=MessageDigest.getInstance("SHA-256").digest(("nrd-new-products:"+uid).toByteArray()).joinToString(""){"%02x".format(it)}
    private fun currentUid()=FirebaseAuth.getInstance().currentUser?.let { exactMasterCampaignUid(it.email,it.uid) }
    private fun read(context:Context):State?=runCatching {
        val j=JSONObject(file(context).readFully().toString(Charsets.UTF_8))
        val a=j.getJSONArray("kinds")
        State(j.getString("owner"),j.getString("generation"),List(a.length()){ProductEventKind.fromWire(a.getString(it))}.filterNotNull().toSet(),j.getLong("checkedAt"))
    }.getOrNull()
    private fun write(context:Context,state:State) {
        val f=file(context);val stream=f.startWrite()
        try {
            stream.write(JSONObject().put("owner",state.owner).put("generation",state.generation).put("kinds",JSONArray(state.kinds.map{it.wire})).put("checkedAt",state.checkedAt).toString().toByteArray(Charsets.UTF_8))
            f.finishWrite(stream)
        }catch(e:Exception){f.failWrite(stream);throw e}
    }
    fun selected(context:Context,uid:String):Set<ProductEventKind> = synchronized(lock) {
        if(currentUid()==uid) read(context)?.takeIf{it.owner==owner(uid)}?.kinds.orEmpty() else emptySet()
    }
    private fun clear(context:Context) {
        file(context).delete();WorkManager.getInstance(context).cancelUniqueWork(work)
        cancelVisible(context)
    }
    private fun cancelVisible(context:Context) {
        val manager=context.getSystemService(NotificationManager::class.java)?:return
        manager.activeNotifications.filter{it.tag?.startsWith(prefix)==true}.forEach{manager.cancel(it.tag,it.id)}
    }
    fun reconcileIdentity(context:Context) = synchronized(lock) {
        val uid=currentUid();val state=read(context)
        if(state!=null&&(uid==null||state.owner!=owner(uid)))clear(context)
        else if(state==null)cancelVisible(context)
    }
    fun setSelected(context:Context,uid:String,kinds:Set<ProductEventKind>)=synchronized(lock) {
        if(currentUid()!=uid)throw AcpUnauthorized()
        if(kinds.isEmpty()){clear(context);return@synchronized}
        createChannel(context)
        val prior=read(context)?.takeIf{it.owner==owner(uid)}
        if(prior?.kinds==kinds)return@synchronized
        // Changing subscriptions starts a new baseline; no old-event burst.
        val state=State(owner(uid),UUID.randomUUID().toString(),kinds,0)
        write(context,state);cancelVisible(context)
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(work,ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<NewProductNotificationWorker>(24,TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("generation" to state.generation)).build())
    }
    fun consumeOpenRequest(intent:Intent?):NewProductNoticeRequest? {
        if(intent?.action!=action)return null
        val key=intent.getStringExtra("owner");val kind=ProductEventKind.fromWire(intent.getStringExtra("kind"))
        intent.action=null;intent.data=null;intent.removeExtra("owner");intent.removeExtra("kind")
        return if(key!=null&&kind!=null&&key.matches(Regex("[a-f0-9]{64}")))NewProductNoticeRequest(key,kind)else null
    }
    fun matches(context:Context,request:NewProductNoticeRequest):Boolean=synchronized(lock) {
        val uid=currentUid()?:return@synchronized false
        val state=read(context)?:return@synchronized false
        request.owner==owner(uid)&&state.owner==request.owner&&request.kind in state.kinds
    }
    fun systemEnabled(context:Context):Boolean {
        if(Build.VERSION.SDK_INT>=33&&ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false
        if(!NotificationManagerCompat.from(context).areNotificationsEnabled())return false
        return Build.VERSION.SDK_INT<26||context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(channel)?.importance!=NotificationManager.IMPORTANCE_NONE
    }
    private fun createChannel(context:Context) {
        if(Build.VERSION.SDK_INT>=26)context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(channel,"Produtos Novos",NotificationManager.IMPORTANCE_DEFAULT).apply {
                description="Resumo de novos cadastros, atualizações e exclusões";lockscreenVisibility=NotificationCompat.VISIBILITY_PRIVATE
            })
    }
    suspend fun refresh(context:Context,generation:String):Boolean {
        val uid=currentUid()?:run{reconcileIdentity(context);return true}
        val before=synchronized(lock){read(context)?.takeIf{it.owner==owner(uid)&&it.generation==generation}}?:return true
        val auth=FirebaseAuth.getInstance()
        val client=AcpGatewayClient(tokenProvider={
            auth.currentUser?.takeIf{exactMasterCampaignUid(it.email,it.uid)==uid}?.getIdToken(false)?.await()?.token?:throw AcpUnauthorized()
        },deviceTokenProvider={null})
        return try {
            var baseline=before.checkedAt
            val response=try{client.newProductSummary(baseline,before.kinds)}catch(_:NewProductsBaselineExpired){baseline=0;client.newProductSummary(0,before.kinds)}
            val checkedAt=response.positiveTime("checkedAt")?:return false
            if(checkedAt<baseline)return false
            val events=response.optJSONObject("events")?:return false
            val enabled=UserPreferences(context).notificationsEnabled.first()&&systemEnabled(context)
            synchronized(lock){
                if(currentUid()!=uid||read(context)!=before)return@synchronized true
                // Refuse an incomplete summary. Updating the checkpoint would hide events.
                if(baseline!=0L && before.kinds.any{kind->
                    val event=events.optJSONObject(kind.wire)
                    event==null||event.optInt("totalCount",-1)<0||event.optJSONArray("items")==null
                })return@synchronized false
                write(context,before.copy(checkedAt=checkedAt))
                if(!enabled){cancelVisible(context);return@synchronized true}
                if(baseline!=0L)before.kinds.forEach{kind->
                    val event=events.optJSONObject(kind.wire)
                    if(event!=null&&event.optInt("totalCount")>0&&currentUid()==uid)post(context,before,kind,event)
                }
                true
            }
        }catch(cancelled:CancellationException){throw cancelled}
        catch(_:AcpUnauthorized){synchronized(lock){cancelVisible(context)};reconcileIdentity(context);true}
        catch(_:Exception){false}
    }
    @SuppressLint("MissingPermission")
    private fun post(context:Context,state:State,kind:ProductEventKind,event:JSONObject) {
        val count=event.optInt("totalCount");val raw=event.optJSONArray("items")?:return
        val lines=List(minOf(raw.length(),6)){summaryProductLine(raw.getJSONObject(it))}
        val body=buildString{append("$count no catálogo ACPtech");lines.forEach{append("\n• ").append(it)};if(count>lines.size)append("\n+ ${count-lines.size} no aplicativo.")}
        val intent=Intent(context,MainActivity::class.java).setAction(action).setData(Uri.parse("nrd-notice://products/${kind.wire}"))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("owner",state.owner).putExtra("kind",kind.wire)
        val open=PendingIntent.getActivity(context,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val generic=NotificationCompat.Builder(context,channel).setSmallIcon(R.drawable.ic_notification_product_added).setContentTitle("Aviso do NRD").setContentText("Abra o aplicativo para conferir.").build()
        val notice=NotificationCompat.Builder(context,channel).setSmallIcon(R.drawable.ic_notification_product_added)
            .setContentTitle("${kind.notice}: $count").setContentText(lines.firstOrNull()?:body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(generic).setAutoCancel(true).build()
        if(systemEnabled(context))NotificationManagerCompat.from(context).notify(prefix+state.owner+":"+kind.wire,0,notice)
    }
}
class NewProductNotificationWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        val generation=inputData.getString("generation")?:return Result.success()
        // No aggressive retries: the following daily run retains the last good checkpoint.
        NewProductNotifications.refresh(applicationContext,generation)
        return Result.success()
    }
}
