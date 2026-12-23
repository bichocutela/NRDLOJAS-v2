package com.example.data

import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object DaysOffWalletClient {
    private const val MASTER = "mestre@nrdlojas.com"
    private val allowedLink = Regex("""https://pay\.google\.com/gp/v/save/[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(18, TimeUnit.SECONDS).build()

    private fun registered(user: com.google.firebase.auth.FirebaseUser?) =
        user != null && !user.isAnonymous && user.email?.let {
            it == MASTER || it == "admin@nrdlojas.com" || it.endsWith("@usuarios.nrdlojas.com")
        } == true

    internal data class SaveResult(val link: String? = null, val alreadySaved: Boolean = false)
    private fun endpointFor(email: String?) = if (email == MASTER) "nrd-wallet-days-off" else "nrd-wallet-days-off-users"

    suspend fun available(uid: String): Boolean = request("status", uid)?.optBoolean("enabled") == true

    suspend fun refreshSavedCard(uid: String): String = when (request("sync-saved", uid)?.optString("result")) {
        "updated" -> "As datas do cartão foram atualizadas no servidor."
        "current" -> "O cartão já está em dia."
        "not-enrolled" -> "Adicione o cartão primeiro na Carteira."
        else -> error("Não foi possível confirmar a atualização do cartão.")
    }

    suspend fun createSaveLink(uid: String): SaveResult {
        val output = request("add", uid) ?: error("Carteira indisponível no momento. Tente novamente.")
        if (output.optBoolean("alreadySaved")) return SaveResult(alreadySaved = true)
        if (!output.optBoolean("hasUpcoming")) return SaveResult()
        val url = output.optString("saveUrl")
        check(url.length <= 1900 && allowedLink.matches(url)) { "Não foi possível abrir a Carteira do Google." }
        return SaveResult(link = url)
    }

    suspend fun syncAfterSave(uid: String): Boolean {
        if (FirebaseAuth.getInstance().currentUser?.uid != uid) return true
        val result = request("sync-saved", uid)?.optString("result")
        return result in setOf("updated", "current", "not-enrolled")
    }

    private suspend fun request(action: String, expectedUid: String? = null): JSONObject? {
        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser?.takeIf(::registered) ?: return null
        if (expectedUid != null && expectedUid != user.uid) return null
        val token = user.getIdToken(false).await().token ?: return null
        if (auth.currentUser?.uid != user.uid || !registered(auth.currentUser)) return null
        val device = RestrictedAccessRepository.deviceSessionHeader()
        if (auth.currentUser?.uid != user.uid) return null
        val endpoint = BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/" + endpointFor(user.email) + "?action=" + action
        val payload = withContext(Dispatchers.IO) {
            val request = Request.Builder().url(endpoint)
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .header("Authorization", "Bearer ${BuildConfig.SUPABASE_ANON_KEY}")
                .header("x-firebase-token", token)
                .apply { if (device != null) header("x-device-session", device) }
                .post("{}".toRequestBody("application/json".toMediaType())).build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.peekBody(4096L).string()
                JSONObject(body)
            }
        }
        return payload.takeIf { auth.currentUser?.uid == user.uid && registered(auth.currentUser) }
    }
}
