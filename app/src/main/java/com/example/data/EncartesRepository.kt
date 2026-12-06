package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object EncartesRepository {
    private val client = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false).build()

    suspend fun load(): List<StoreEncarte> = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder().url(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/nrd-encartes")
            .header("Authorization", "Bearer ${BuildConfig.SUPABASE_ANON_KEY}")
            .header("apikey", BuildConfig.SUPABASE_ANON_KEY).header("Accept", "application/json").build()
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw IOException("Encartes indisponíveis")
                        decode(it.body?.string().orEmpty())
                    }
                }
                if (continuation.isActive) result.fold({ continuation.resume(it) }, { continuation.resumeWithException(it) })
            }
        })
    }
    internal fun decode(raw: String, now: Long = System.currentTimeMillis()): List<StoreEncarte> {
        val array = JSONObject(raw).getJSONArray("tabloids")
        return (0 until array.length()).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val leaflet = StoreEncarte(
                item.getLong("id"), item.getString("name"),
                item.getString("startDate"), item.getString("endDate"),
                item.getString("uri"), item.getString("image"),
            )
            leaflet.takeIf {
                it.id > 0 && it.isActive(now) && safeAsset(it.pdf, setOf(".pdf")) &&
                    safeAsset(it.image, IMAGE_SUFFIXES)
            }
        }.distinctBy { it.id }
            .sortedWith(compareByDescending<StoreEncarte> { it.startDate }.thenBy { it.id })
    }

    private val IMAGE_SUFFIXES = setOf(".png", ".jpg", ".jpeg", ".webp")

    private fun safeAsset(raw: String, suffixes: Set<String>): Boolean = runCatching {
        val uri = java.net.URI(raw)
        uri.scheme == "https" && uri.host == "datalakeidever.blob.core.windows.net" &&
            uri.userInfo == null && uri.port == -1 && suffixes.any { uri.path.lowercase(Locale.ROOT).endsWith(it) }
    }.getOrDefault(false)
}
