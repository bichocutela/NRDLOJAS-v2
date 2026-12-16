package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import java.io.File

data class RestrictedAccess(val loading: Boolean = false, val enabled: Boolean = false, val profile: Boolean = false, val promotions: Boolean = false, val flyers: Boolean = false, val prices: Boolean = false, val stores: Boolean = false, val publicAccess: Boolean = false, val publicLoading: Boolean = true, val avariaOwnerUid: String? = null, val campaignsOwnerUid: String? = null)

data class AccessAccount(val uid: String, val login: String, val enabled: Boolean, val profile: Boolean, val promotions: Boolean, val flyers: Boolean, val prices: Boolean, val stores: Boolean, val avaria: Boolean = false, val campaigns: Boolean = false)
data class TabAudience(val profile: String = "vip", val promotions: String = "vip", val flyers: String = "all", val prices: String = "vip", val stores: String = "all")
data class AccessHistory(val loading: Boolean = true, val accounts: List<AccessAccount> = emptyList(), val error: String? = null, val adminCampaigns: Boolean = false)

object RestrictedAccessRepository {
    private val accountClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).build()

    private val sessionMutex = Mutex()
    @Volatile private var verifiedSessionUid: String? = null

    private fun deviceToken(): String {
        val directory = FirebaseApp.getInstance().applicationContext.noBackupFilesDir
        val file = File(directory, "restricted-device-session")
        if (file.exists()) return file.readText().also { check(it.matches(Regex("[a-f0-9]{64}"))) }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val value = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        file.writeText(value)
        return value
    }

    suspend fun claimDeviceSession() = sessionMutex.withLock {
        val user = FirebaseAuth.getInstance().currentUser ?: error("Entre novamente.")
        if (user.email?.endsWith("@usuarios.nrdlojas.com") != true) return@withLock
        if (verifiedSessionUid == user.uid) return@withLock
        sessionRequest("claim")
        if (FirebaseAuth.getInstance().currentUser?.uid == user.uid) verifiedSessionUid = user.uid
    }

    suspend fun deviceSessionHeader(): String? {
        if (runCatching { FirebaseAuth.getInstance().currentUser?.email?.endsWith("@usuarios.nrdlojas.com") == true }.getOrDefault(false)) {
            claimDeviceSession()
            return withContext(Dispatchers.IO) { deviceToken() }
        }
        return null
    }

    suspend fun abandonLogin() = sessionMutex.withLock {
        val user = FirebaseAuth.getInstance().currentUser
        if (user != null && verifiedSessionUid == user.uid) sessionRequest("release")
        verifiedSessionUid = null
        FirebaseAuth.getInstance().signOut()
    }

    suspend fun logout() = sessionMutex.withLock {
        val user = FirebaseAuth.getInstance().currentUser
        if (user?.email?.endsWith("@usuarios.nrdlojas.com") == true) sessionRequest("release")
        verifiedSessionUid = null
        FirebaseAuth.getInstance().signOut()
    }

    private suspend fun sessionRequest(action: String) {
        val user = FirebaseAuth.getInstance().currentUser ?: error("Entre novamente.")
        val token = user.getIdToken(true).await().token ?: error("Entre novamente.")
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("action", action).put("deviceToken", deviceToken())
            val request = Request.Builder().url(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/nrd-account-admin/session")
                .header("x-firebase-token", token).header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            accountClient.newCall(request).execute().use { response ->
                val result = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                check(response.isSuccessful && result?.optBoolean(if (action == "claim") "claimed" else "released") == true) {
                    when {
                        result?.optString("error") == "SESSION_RELEASED" -> "O vínculo deste aparelho foi liberado. Entre novamente com sua senha."
                        result?.optString("error") == "DEVICE_IN_USE" -> "Esta conta ainda está vinculada a uma instalação anterior. Se você reinstalou o NRD ou trocou de aparelho, peça ao Mestre para liberar o aparelho."
                        action == "release" -> "Não foi possível sair da conta. Conecte-se à internet e tente novamente para liberar o outro aparelho."
                        else -> "Não foi possível verificar o aparelho. Verifique a conexão e tente novamente."
                    }
                }
            }
        }
    }

    fun observeAccounts() = flow {
        while (true) {
            try {
                val result = PromotionControlClient.request(JSONObject().put("operation", "list"))
                val items = result.getJSONArray("items")
                emit(AccessHistory(loading = false, accounts = (0 until items.length()).map { index ->
                    val item = items.getJSONObject(index)
                    AccessAccount(item.getString("uid"), item.optString("login"), item.optBoolean("enabled"), item.optBoolean("profile"), item.optBoolean("promotions"), item.optBoolean("flyers"), item.optBoolean("prices"), item.optBoolean("stores"), item.opt("avaria") == true, item.opt("campaigns") == true)
                }.sortedBy { it.login }, adminCampaigns = result.optJSONObject("adminFeatures")?.opt("campaigns") == true))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { emit(AccessHistory(loading = false, error = "Não foi possível carregar os cadastros. Verifique a conexão.")) }
            delay(30_000)
        }
    }

    suspend fun updatePermissions(uid: String, profile: Boolean, promotions: Boolean, flyers: Boolean, prices: Boolean, stores: Boolean, avaria: Boolean = false, campaigns: Boolean = false) {
        check(FirebaseAuth.getInstance().currentUser?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        PromotionControlClient.write("restricted_access/$uid", mapOf("enabled" to (profile || promotions || flyers || prices || stores || avaria || campaigns), "profile" to profile, "promotions" to promotions, "flyers" to flyers, "prices" to prices, "stores" to stores, "avaria" to avaria, "campaigns" to campaigns), merge = true)
    }

    suspend fun updateAdminCampaigns(enabled: Boolean) {
        check(FirebaseAuth.getInstance().currentUser?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        PromotionControlClient.write("config/admin_feature_access", mapOf("campaigns" to enabled), merge = true)
    }

    suspend fun updateAccount(uid: String, login: String, password: String) {
        val email = loginEmail(login)
        require(!email.endsWith("@nrdlojas.com")) { "Esse login está reservado." }
        require(password.isEmpty() || password.length in 8..128) { "A nova senha deve ter de 8 a 128 caracteres." }
        val user = FirebaseAuth.getInstance().currentUser
        check(user?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        val token = user!!.getIdToken(true).await().token ?: error("Entre novamente como Mestre.")
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("action", "update").put("uid", uid).put("login", email.substringBefore('@'))
            if (password.isNotEmpty()) body.put("password", password)
            val request = Request.Builder().url(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/nrd-account-admin")
                .header("x-firebase-token", token).header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            accountClient.newCall(request).execute().use { response ->
                val result = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                check(response.isSuccessful && result?.optBoolean("updated") == true) {
                    when (result?.optString("error")) {
                        "LOGIN_EXISTS" -> "Esse login já está em uso. Escolha outro."
                        "UPDATE_INCOMPLETE" -> "Os dados de acesso foram alterados, mas o histórico não foi atualizado. Salve novamente com o mesmo login."
                        "ACCOUNT_NOT_FOUND" -> "Cadastro não encontrado. Atualize a lista."
                        else -> "Não foi possível alterar os dados. Verifique a conexão e tente novamente."
                    }
                }
            }
        }
    }

    suspend fun releaseAccountDevice(uid: String) {
        val user = FirebaseAuth.getInstance().currentUser
        check(user?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        val token = user!!.getIdToken(true).await().token ?: error("Entre novamente como Mestre.")
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("action", "release_device").put("uid", uid)
            val request = Request.Builder().url(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/nrd-account-admin")
                .header("x-firebase-token", token).header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            accountClient.newCall(request).execute().use { response ->
                val result = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                check(response.isSuccessful && result?.optBoolean("released") == true) {
                    if (result?.optString("error") == "ACCOUNT_NOT_FOUND") "Cadastro não encontrado. Atualize a lista."
                    else "Não foi possível liberar o aparelho. Tente novamente."
                }
            }
        }
    }

    suspend fun deleteAccount(uid: String) {
        val user = FirebaseAuth.getInstance().currentUser
        check(user?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        val token = user!!.getIdToken(true).await().token ?: error("Entre novamente como Mestre.")
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/nrd-account-admin")
                .header("x-firebase-token", token).header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                .post(JSONObject().put("uid", uid).toString().toRequestBody("application/json".toMediaType())).build()
            accountClient.newCall(request).execute().use { response ->
                val result = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                check(response.isSuccessful && result?.optBoolean("deleted") == true) {
                    if (result?.optString("error") == "DELETE_INCOMPLETE") "O acesso foi bloqueado, mas a exclusão não terminou. Tente excluir novamente."
                    else "Não foi possível excluir o login. Verifique a conexão e tente novamente."
                }
            }
        }
    }

    fun loginEmail(login: String): String {
        val value = login.trim().lowercase(Locale.ROOT)
        require(value.matches(Regex("[a-z0-9._-]{3,64}"))) { "Use um login de 3 a 64 letras, números, ponto, traço ou sublinhado." }
        return if (value == "admin" || value == "mestre") "$value@nrdlojas.com" else "$value@usuarios.nrdlojas.com"
    }
    fun observe() = callbackFlow {
        val auth = FirebaseAuth.getInstance()
        var job: kotlinx.coroutines.Job? = null
        val listener = FirebaseAuth.AuthStateListener {
            if (it.currentUser == null) verifiedSessionUid = null
            job?.cancel()
            job = launch {
                if (isManagementAccount(auth.currentUser?.email)) trySend(managementAccess())
                while (true) {
                    trySend(current())
                    delay(30_000)
                }
            }
        }
        auth.addAuthStateListener(listener)
        awaitClose { job?.cancel(); auth.removeAuthStateListener(listener) }
    }
    suspend fun setPublicAccess(enabled: Boolean) {
        check(FirebaseAuth.getInstance().currentUser?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        PromotionControlClient.write("config/restricted_access", mapOf("publicAccess" to enabled))
    }
    suspend fun setTabAudience(audience: TabAudience) {
        check(FirebaseAuth.getInstance().currentUser?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        val values = listOf(audience.profile, audience.promotions, audience.flyers, audience.prices, audience.stores)
        require(values.all { it == "all" || it == "vip" })
        PromotionControlClient.write("config/restricted_access", mapOf("publicAccess" to false, "tabAudience" to mapOf(
            "profile" to audience.profile, "promotions" to audience.promotions,
            "flyers" to audience.flyers, "prices" to audience.prices, "stores" to audience.stores
        )), merge = true)
    }
    suspend fun tabAudience(): TabAudience {
        val data = PromotionControlClient.request(JSONObject().put("operation", "read").put("path", "config/restricted_access")).optJSONObject("data") ?: JSONObject()
        if (data.optBoolean("publicAccess")) return TabAudience("all", "all", "all", "all", "all")
        val tabs = data.optJSONObject("tabAudience") ?: JSONObject()
        fun value(key: String) = if (tabs.has(key)) if (tabs.optString(key) == "all") "all" else "vip" else if (key == "flyers") "all" else "vip"
        return TabAudience(value("profile"), value("promotions"), value("flyers"), value("prices"), if (tabs.has("stores")) value("stores") else "all")
    }
    private fun managementAccess() = RestrictedAccess(
        enabled = true, profile = true, promotions = true, flyers = true, prices = true, stores = true
    )

    suspend fun current(): RestrictedAccess {
        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser
        val roleEmail = user?.email?.trim()?.lowercase(Locale.ROOT)
        val admin = roleEmail == "admin@nrdlojas.com"
        if (isManagementAccount(roleEmail) && !admin) return managementAccess()
        return try {
            val data = PromotionControlClient.request(JSONObject().put("operation", "access"))
            fun owner(field: String): String? = data.optString("${field}OwnerUid", "").takeIf {
                data.opt(field) == true && it.isNotBlank() && user?.uid == it && auth.currentUser?.uid == it
            }
            if (admin) managementAccess().copy(campaignsOwnerUid = owner("campaigns"))
            else RestrictedAccess(enabled = data.optBoolean("enabled"), profile = data.optBoolean("profile"), promotions = data.optBoolean("promotions"), flyers = data.optBoolean("flyers"), prices = data.optBoolean("prices"), stores = data.optBoolean("stores"), publicAccess = data.optBoolean("publicAccess"), publicLoading = false,
                avariaOwnerUid = owner("avaria"), campaignsOwnerUid = owner("campaigns"))
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { if (admin) managementAccess() else RestrictedAccess(publicLoading = false) }
    }
    suspend fun create(login: String, password: String, profile: Boolean, promotions: Boolean, flyers: Boolean, prices: Boolean, stores: Boolean, avaria: Boolean = false, campaigns: Boolean = false) {
        check(FirebaseAuth.getInstance().currentUser?.email == "mestre@nrdlojas.com") { "Acesso exclusivo do Mestre." }
        val email = loginEmail(login)
        require(!email.endsWith("@nrdlojas.com")) { "Esse login está reservado." }
        require(password.length >= 8) { "A senha deve ter pelo menos 8 caracteres." }
        require(profile || promotions || flyers || prices || stores || avaria || campaigns) { "Selecione pelo menos uma aba." }
        val base = FirebaseApp.getInstance()
        val secondary = FirebaseApp.initializeApp(base.applicationContext, base.options, "account-${UUID.randomUUID()}")
        val auth = FirebaseAuth.getInstance(secondary)
        try {
            val user = auth.createUserWithEmailAndPassword(email, password).await().user ?: error("Não foi possível criar o login.")
            try {
                PromotionControlClient.write("restricted_access/${user.uid}", mapOf(
                    "login" to login.trim().lowercase(Locale.ROOT), "enabled" to true,
                    "profile" to profile, "promotions" to promotions, "flyers" to flyers, "prices" to prices, "stores" to stores, "avaria" to avaria, "campaigns" to campaigns
                ))
            } catch (error: Exception) { runCatching { user.delete().await() }; throw error }
        } finally { auth.signOut(); secondary.delete() }
    }
}
