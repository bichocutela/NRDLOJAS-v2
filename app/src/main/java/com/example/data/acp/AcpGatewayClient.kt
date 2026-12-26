package com.example.data.acp

import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Only Firebase identity travels to the gateway; no ACP password, cookie or access token. */
internal class AcpGatewayClient(
    private val baseUrl: String = BuildConfig.SUPABASE_URL,
    private val apiKey: String = BuildConfig.SUPABASE_ANON_KEY,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(75, TimeUnit.SECONDS).build(),
    private val tokenProvider: suspend () -> String? = {
        FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
    },
    private val deviceTokenProvider: suspend () -> String? = { com.example.data.RestrictedAccessRepository.deviceSessionHeader() },
    private val promotionsOnly: Boolean = false
) {
    suspend fun checkAccess() { execute(JSONObject().put("operation", "access")) }

    suspend fun providerStatus(): JSONObject = execute(JSONObject().put("operation", "provider_status"))

    suspend fun read(path: String, parameters: List<Pair<String, String>>): JSONObject = execute(
        JSONObject().put("path", path).put("parameters", JSONArray().apply {
            parameters.forEach { (key, value) -> put(JSONArray().put(key).put(value)) }
        })
    )

    suspend fun masterCampaignsSnapshot(): JSONObject =
        execute(JSONObject().put("operation", "master_campaigns_snapshot"))

    suspend fun newProducts(kind: ProductEventKind, days: Int, page: Int): JSONObject =
        execute(JSONObject().put("operation","master_new_products").put("kind",kind.wire).put("days",days).put("page",page))

    suspend fun newProductSummary(since: Long, kinds: Set<ProductEventKind>): JSONObject =
        execute(JSONObject().put("operation","master_new_products_summary").put("since",since).put("kinds",JSONArray(kinds.map { it.wire })))

    suspend fun promotionStatus(): JSONObject = execute(JSONObject().put("operation", "promotion_status"))

    suspend fun promotionSync(revision: String, manifest: JSONArray): JSONObject = execute(
        JSONObject().put("operation", "promotion_sync").put("revision", revision).put("manifest", manifest)
    )

    suspend fun promotionRefresh(revision: String, manifest: JSONArray): JSONObject = execute(
        JSONObject().put("operation", "promotion_refresh").put("revision", revision).put("manifest", manifest)
    )

    private suspend fun execute(payload: JSONObject): JSONObject {
        val masterCampaigns = payload.optString("operation") == "master_campaigns_snapshot"
        val newProducts = payload.optString("operation").startsWith("master_new_products")
        val deviceToken = deviceTokenProvider()
        val token = tokenProvider()
        return withContext(Dispatchers.IO) {
            if (!baseUrl.startsWith("https://")) throw AcpFailure("Serviço de consulta indisponível nesta versão.")
            val request = Request.Builder().url(baseUrl.trimEnd('/') + "/functions/v1/nrd-price-gateway")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Accept", "application/json")
                .apply {
                    if (newProducts) header("x-nrd-scope", "new-products")
                    else if (masterCampaigns) header("x-nrd-scope", "campaigns")
                    else if (promotionsOnly) header("x-nrd-scope", "promotions")
                    if (apiKey.isNotBlank()) header("apikey", apiKey)
                    if (!deviceToken.isNullOrBlank()) header("x-device-session", deviceToken)
                    if (!token.isNullOrBlank()) header("x-firebase-token", token)
                }.build()
            val requestClient = if (promotionsOnly && payload.optString("operation").startsWith("promotion_"))
                client.newBuilder().readTimeout(120, TimeUnit.SECONDS).callTimeout(150, TimeUnit.SECONDS).build()
            else client
            requestJson(requestClient, request, masterCampaigns || newProducts, newProducts)
        }
    }

    /** Release AcpApi's session queue as soon as a superseded search is cancelled. */
    private suspend fun requestJson(requestClient: OkHttpClient, request: Request, masterCampaigns: Boolean, newProducts: Boolean): JSONObject =
        suspendCancellableCoroutine { continuation ->
            val call = requestClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, failure: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(failure)
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = parseResponse(response, masterCampaigns, newProducts)
                        if (continuation.isActive) continuation.resume(result)
                    } catch (failure: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(failure)
                    }
                }
            })
        }

    private fun parseResponse(response: Response, masterCampaigns: Boolean, newProducts: Boolean): JSONObject = response.use {
        when (response.code) {
            401 -> throw AcpUnauthorized()
            403 -> if (masterCampaigns) throw AcpUnauthorized() else throw AcpFailure(if (promotionsOnly) "Peça ao Mestre para liberar seu acesso às promoções." else "Peça ao Mestre para liberar seu acesso à consulta de preços.")
            409 -> if (newProducts) throw NewProductsBaselineExpired()
            429 -> throw AcpFailure("O serviço atingiu o limite temporário de consultas. Tente novamente mais tarde.")
            503 -> throw AcpFailure("O serviço de consulta está temporariamente indisponível. Tente novamente mais tarde.")
        }
        if (!response.isSuccessful) throw AcpFailure("Não foi possível consultar os produtos. Tente novamente.")
        val raw = response.body?.string().orEmpty()
        try { JSONObject(raw) } catch (_: Exception) {
            throw AcpFailure("O serviço retornou uma resposta incompatível. Tente novamente.")
        }
    }
}
