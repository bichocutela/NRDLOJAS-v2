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

    private fun isMaster(user: com.google.firebase.auth.FirebaseUser?) =
        user != null && !user.isAnonymous && user.email?.equals(MASTER, ignoreCase = true) == true

    suspend fun available(): Boolean = request("status")?.optBoolean("enabled") == true

    suspend fun verifyPilotConnection(): Boolean = request("check-credential")?.optBoolean("connected") == true

    suspend fun refreshSavedCard(): String = when (request("sync-saved")?.optString("result")) {
        "updated" -> "As datas do cartão foram atualizadas."
        "current" -> "O cartão já está em dia."
        "not-enrolled" -> "Adicione o cartão primeiro na Carteira."
        else -> error("Não foi possível confirmar a atualização do cartão.")
    }

    suspend fun createSaveLink(): String? {
        val output = request("add") ?: error("Carteira indisponível no momento. Tente novamente.")
        if (!output.optBoolean("hasUpcoming")) return null
        val url = output.optString("saveUrl")
        check(url.length <= 1900 && allowedLink.matches(url)) { "Não foi possível abrir a Carteira do Google." }
        return url
    }

    private suspend fun request(action: String): JSONObject? {
        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser?.takeIf(::isMaster) ?: return null
        val token = user.getIdToken(false).await().token ?: return null
        if (auth.currentUser?.uid != user.uid || !isMaster(auth.currentUser)) return null
        val endpoint = BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/nrd-wallet-days-off?action=" + action
        val payload = withContext(Dispatchers.IO) {
            val request = Request.Builder().url(endpoint)
                .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .header("Authorization", "Bearer ${BuildConfig.SUPABASE_ANON_KEY}")
                .header("x-firebase-token", token)
                .post("{}".toRequestBody("application/json".toMediaType())).build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.peekBody(4096L).string()
                JSONObject(body)
            }
        }
        return payload.takeIf { auth.currentUser?.uid == user.uid && isMaster(auth.currentUser) }
    }
}
