package com.example.entrypoints

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.util.AtomicFile
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.data.EncartesCache
import com.example.data.EncartesRepository
import com.example.data.StoreEncarte
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class NrdLeafletWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        manager.updateAppWidget(widgetIds, NrdLeafletWidgets.views(context))
        NrdLeafletWidgets.startMonitoring(context)
        NrdLeafletWidgets.refresh(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        NrdLeafletWidgets.refresh(context, cachedOnly = true)
    }

    override fun onDisabled(context: Context) {
        NrdLeafletWidgets.stop(context)
    }
}

internal object NrdLeafletWidgets {
    private const val PERIODIC = "nrd-public-leaflet-widget-periodic"
    private const val REFRESH = "nrd-public-leaflet-widget-refresh"
    private const val EXPIRY = "nrd-public-leaflet-widget-expiry"
    internal const val CACHED_ONLY = "cachedOnly"
    private val guard = Any()
    private var generation = 0L
    private var publicNow = false
    private var monitor: com.google.firebase.firestore.ListenerRegistration? = null
    private var authMonitor: FirebaseAuth.AuthStateListener? = null
    private var catalogGeneration = 0L
    private var lastCatalog: List<StoreEncarte>? = null
    private var displayedThrough: Long? = null

    private fun manager(context: Context) = AppWidgetManager.getInstance(context)

    private fun component(context: Context) = ComponentName(context, NrdLeafletWidget::class.java)

    internal fun hasWidgets(context: Context) = manager(context).getAppWidgetIds(component(context)).isNotEmpty()

    internal fun policyDocument(): DocumentReference =
        FirebaseFirestore.getInstance().collection("config").document("restricted_access")

    fun pin(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            manager(context).let { it.isRequestPinAppWidgetSupported && it.requestPinAppWidget(component(context), null, null) }
        }.getOrDefault(false)
    }

    /** Register only with an installed widget. Update immediately when this process sees revocation/logout. */
    fun startMonitoring(context: Context) {
        if (!hasWidgets(context)) return
        val app = context.applicationContext
        runCatching {
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<NrdLeafletWidgetWorker>(1, TimeUnit.HOURS).build(),
            )
        }
        synchronized(guard) {
            if (monitor != null) return
            runCatching {
                monitor = policyDocument().addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                    val allowed = NrdLeafletWidgetPolicy.mayShowCover(
                        error == null && snap != null && !snap.metadata.isFromCache && !snap.metadata.hasPendingWrites(),
                        snap?.data,
                    )
                    if (allowed) {
                        val opened = synchronized(guard) {
                            (!publicNow).also { publicNow = true }
                        }
                        if (opened) refresh(app)
                    } else updatePermission(app, false)
                }
            }
            if (authMonitor == null) runCatching {
                val auth = FirebaseAuth.getInstance()
                var uid = auth.currentUser?.uid
                authMonitor = FirebaseAuth.AuthStateListener { source ->
                    val newUid = source.currentUser?.uid
                    if (uid != newUid) {
                        uid = newUid
                        updatePermission(app, false)
                        // A new login can only restore the explicitly public cover.
                        if (newUid != null) refresh(app)
                    }
                }.also(auth::addAuthStateListener)
            }
        }
    }

    fun stop(context: Context) {
        synchronized(guard) {
            monitor?.remove()
            monitor = null
            authMonitor?.let { listener -> runCatching { FirebaseAuth.getInstance().removeAuthStateListener(listener) } }
            authMonitor = null
            generation++
            publicNow = false
            lastCatalog = null
            catalogGeneration++
            displayedThrough = null
        }
        runCatching {
            WorkManager.getInstance(context).also {
                it.cancelUniqueWork(PERIODIC)
                it.cancelUniqueWork(REFRESH)
                it.cancelUniqueWork(EXPIRY)
            }
        }
    }

    fun refresh(context: Context, cachedOnly: Boolean = false, supersede: Boolean = false) {
        if (!hasWidgets(context)) return
        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                REFRESH, if (supersede) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<NrdLeafletWidgetWorker>()
                    .setInputData(workDataOf(CACHED_ONLY to cachedOnly)).build(),
            )
        }
    }

    /** Foreground resume promptly hides an expired preview and rechecks public visibility. */
    fun onAppResumed(context: Context) {
        if (!hasWidgets(context)) return
        clearExpired(context)
        startMonitoring(context)
        refresh(context, cachedOnly = true)
    }

    internal fun clearExpired(context: Context) = synchronized(guard) {
        if (displayedThrough?.let { System.currentTimeMillis() > it } == true) {
            displayedThrough = null
            manager(context).updateAppWidget(component(context), views(context))
        }
    }

    /** Existing screen fetch feeds the widget without a second periodic request per minute. */
    fun onCatalogChanged(context: Context, catalog: List<StoreEncarte>) {
        if (!hasWidgets(context)) return
        val changed = synchronized(guard) {
            if (lastCatalog == catalog) false else {
                lastCatalog = catalog
                catalogGeneration++
                // Never leave a deleted edition displayed while its replacement is calculated.
                displayedThrough = null
                manager(context).updateAppWidget(component(context), views(context))
                EncartesCache.writeForWidget(context.cacheDir, catalog)
                true
            }
        }
        if (changed) refresh(context, cachedOnly = true, supersede = true)
    }

    internal fun catalogVersion(): Long = synchronized(guard) { catalogGeneration }

    internal fun saveFetchedCatalog(context: Context, startVersion: Long, catalog: List<StoreEncarte>): Long? =
        synchronized(guard) {
            if (startVersion != catalogGeneration || !publicNow) return@synchronized null
            catalogGeneration++
            EncartesCache.writeForWidget(context.cacheDir, catalog)
            catalogGeneration
        }

    internal fun updatePermission(context: Context, allowed: Boolean): Long = synchronized(guard) {
        if (!allowed) {
            generation++
            publicNow = false
            displayedThrough = null
            manager(context).updateAppWidget(component(context), views(context))
        } else publicNow = true
        generation
    }

    internal fun publish(
        context: Context,
        permissionGeneration: Long,
        catalogVersion: Long,
        edition: NrdLeafletWidgetPolicy.Edition?,
        bitmap: Bitmap?,
        stale: Boolean,
    ): Unit = synchronized(guard) {
        if (permissionGeneration != generation || catalogVersion != catalogGeneration ||
            !publicNow || !hasWidgets(context)) return@synchronized
        val now = System.currentTimeMillis()
        val current = edition?.takeIf { it.cover.isActive(now) }
        manager(context).updateAppWidget(component(context), views(context, current, bitmap, stale, true))
        displayedThrough = current?.cover?.expiresAt()
        current?.cover?.expiresAt()?.let { expiration ->
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    EXPIRY, ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<NrdLeafletWidgetWorker>()
                        .setInitialDelay((expiration - now + 1).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                        .setInputData(workDataOf(CACHED_ONLY to true)).build(),
                )
            }
        }
    }

    internal fun views(
        context: Context,
        edition: NrdLeafletWidgetPolicy.Edition? = null,
        bitmap: Bitmap? = null,
        stale: Boolean = false,
        publicAccess: Boolean = false,
    ) = RemoteViews(context.packageName, R.layout.nrd_leaflet_widget).apply {
        setOnClickPendingIntent(R.id.nrd_leaflet_widget_root, NrdQuickAction.FLYERS.pendingIntent(context))
        setViewVisibility(R.id.nrd_leaflet_widget_cover, if (bitmap != null && edition != null) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.nrd_leaflet_widget_name, if (edition != null) View.VISIBLE else View.GONE)
        if (edition != null) {
            if (bitmap != null) setImageViewBitmap(R.id.nrd_leaflet_widget_cover, bitmap)
            setTextViewText(R.id.nrd_leaflet_widget_name, edition.cover.name)
            setTextViewText(R.id.nrd_leaflet_widget_details, buildList {
                add(context.getString(R.string.nrd_leaflet_widget_validity, edition.cover.validity))
                if (edition.additionalCount > 0) add(context.resources.getQuantityString(
                    R.plurals.nrd_leaflet_widget_more, edition.additionalCount, edition.additionalCount,
                ))
                if (stale) add(context.getString(R.string.nrd_leaflet_widget_saved))
            }.joinToString(" · "))
        } else {
            setTextViewText(R.id.nrd_leaflet_widget_details,
                context.getString(if (publicAccess && !stale) R.string.nrd_leaflet_widget_empty else R.string.nrd_leaflet_widget_open))
        }
    }
}

class NrdLeafletWidgetWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        if (!NrdLeafletWidgets.hasWidgets(context)) return@withContext Result.success()
        NrdLeafletWidgets.clearExpired(context)
        val publicAccess = verifyPublicPermission()
        if (!publicAccess) {
            NrdLeafletWidgets.updatePermission(context, false)
            return@withContext Result.success()
        }
        val epoch = NrdLeafletWidgets.updatePermission(context, true)
        val startVersion = NrdLeafletWidgets.catalogVersion()
        val cachedOnly = inputData.getBoolean(NrdLeafletWidgets.CACHED_ONLY, false)
        val fresh = if (cachedOnly) null else try {
            withTimeoutOrNull(18_000) { EncartesRepository.load() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        val freshVersion = fresh?.let { NrdLeafletWidgets.saveFetchedCatalog(context, startVersion, it) }
        val shownVersion = freshVersion ?: NrdLeafletWidgets.catalogVersion()
        val entries = if (freshVersion != null) fresh.orEmpty() else EncartesCache.readForWidget(context.cacheDir)
        val edition = NrdLeafletWidgetPolicy.select(entries, System.currentTimeMillis())
        val bitmap = edition?.let { WidgetCoverCache.load(context.cacheDir, it.cover.image) }
        // Permission may be revoked during the catalog/cover requests.
        if (verifyPublicPermission()) {
            NrdLeafletWidgets.publish(context, epoch, shownVersion, edition, bitmap, stale = freshVersion == null)
        } else NrdLeafletWidgets.updatePermission(context, false)
        Result.success()
    }

    private suspend fun verifyPublicPermission(): Boolean = try {
        withTimeoutOrNull(8_000) {
            val snapshot = NrdLeafletWidgets.policyDocument().get(Source.SERVER).await()
            NrdLeafletWidgetPolicy.mayShowCover(
                !snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites(), snapshot.data,
            )
        } == true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) { false }
}

/** A single downsampled, bounded image. Never send full retail art through Binder. */
private object WidgetCoverCache {
    private const val MAX_BYTES = 5L * 1024 * 1024
    private const val MAX_EDGE = 420
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(10, TimeUnit.SECONDS).build()

    @Synchronized
    fun load(directory: File, rawUrl: String): Bitmap? = runCatching {
        val url = NrdLeafletWidgetPolicy.coverUrl(rawUrl) ?: return@runCatching null
        val file = AtomicFile(File(directory, "nrd-widget-cover.bin"))
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val cached = runCatching {
            file.openRead().use { input ->
                val header = ByteArray(digest.size)
                java.io.DataInputStream(input).readFully(header)
                if (header.contentEquals(digest)) BitmapFactory.decodeStream(input) else null
            }
        }.getOrNull()
        if (cached != null) return@runCatching cached
        val bytes = http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val body = response.body ?: return@runCatching null
            if (!response.isSuccessful || body.contentLength() > MAX_BYTES) return@runCatching null
            val source = body.source()
            if (source.request(MAX_BYTES + 1L)) return@runCatching null
            source.readByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..8192 || bounds.outHeight !in 1..8192 ||
            bounds.outWidth.toLong() * bounds.outHeight > 24_000_000L) return@runCatching null
        var sample = 1
        while ((maxOf(bounds.outWidth, bounds.outHeight) + sample - 1) / sample > MAX_EDGE) sample *= 2
        val thumbnail = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }) ?: return@runCatching null
        var stream: FileOutputStream? = null
        runCatching {
            stream = file.startWrite()
            val output = checkNotNull(stream)
            output.write(digest)
            check(thumbnail.compress(Bitmap.CompressFormat.JPEG, 85, output))
            file.finishWrite(output)
        }.onFailure { stream?.let(file::failWrite) }
        thumbnail
    }.getOrNull()
}
