package com.example.data
import okhttp3.MediaType.Companion.toMediaType

import android.net.Uri
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.example.BuildConfig
import java.util.UUID
import java.util.concurrent.TimeUnit
import android.webkit.MimeTypeMap
import okhttp3.RequestBody.Companion.asRequestBody

import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import android.util.Log

object FirebaseService {
    private const val APPEARANCE_MANIFEST_PATH = "config/appearance-settings.json"
    var lastError: String? = null
    private var appContext: android.content.Context? = null

    suspend fun fetchWorkSchedules(): List<WorkSchedule> {
        if (!isFirebaseConfigured()) return emptyList()
        return runCatching {
            FirebaseFirestore.getInstance().collection("work_schedules").get().await().documents.mapNotNull documentMap@{ doc ->
                val year = (doc.getLong("year") ?: return@documentMap null).toInt()
                val month = (doc.getLong("month") ?: return@documentMap null).toInt()
                val employees = (doc.get("employees") as? List<*>)?.mapNotNull employeeMap@{ raw ->
                    val row = raw as? Map<*, *> ?: return@employeeMap null
                    val reg = row["registration"] as? String ?: return@employeeMap null
                    val name = row["name"] as? String ?: return@employeeMap null
                    WorkScheduleEmployee(
                        registration = reg,
                        name = name,
                        shift = row["shift"] as? String ?: "",
                        daysOff = (row["daysOff"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }.orEmpty(),
                        vacationDays = (row["vacationDays"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }.orEmpty(),
                        verified = row["verified"] as? Boolean ?: false,
                        rosterPhotoUrl = row["rosterPhotoUrl"] as? String ?: ""
                    )
                }.orEmpty()
                WorkSchedule(doc.id, year, month, employees, doc.getLong("updatedAt") ?: 0L, (doc.getLong("revision") ?: 1L).toInt())
            }.sortedByDescending { it.monthKey }
        }.getOrElse { error ->
            lastError = error.message
            Log.e("FirebaseService", "Erro ao carregar escalas", error)
            emptyList()
        }
    }

    suspend fun publishWorkSchedule(schedule: WorkSchedule): Boolean {
        if (!prepareManagementWrite("publicar escala")) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val ref = firestore.collection("work_schedules").document(schedule.monthKey)
            val existing = ref.get().await()
            val revision = (existing.getLong("revision") ?: 0L).toInt() + 1
            val now = System.currentTimeMillis()
            val existingPhotos = (existing.get("employees") as? List<*>)?.mapNotNull { it as? Map<*, *> }
                ?.associate { (it["registration"] as? String).orEmpty().filter(Char::isDigit) to (it["rosterPhotoUrl"] as? String).orEmpty() }
                .orEmpty()
            ref.set(mapOf(
                "year" to schedule.year,
                "month" to schedule.month,
                "employees" to schedule.employees.map { row -> mapOf(
                    "registration" to row.registration.filter(Char::isDigit),
                    "name" to row.name,
                    "shift" to row.shift,
                    "daysOff" to row.daysOff.distinct().sorted(),
                    "vacationDays" to row.vacationDays.distinct().sorted(),
                    "verified" to row.verified,
                    "rosterPhotoUrl" to row.rosterPhotoUrl.ifBlank { existingPhotos[row.registration.filter(Char::isDigit)].orEmpty() }
                ) },
                "updatedAt" to now,
                "revision" to revision
            )).await()
            runCatching {
                val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
                val supabaseKey = BuildConfig.SUPABASE_ANON_KEY.trim()
                val firebaseToken = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                if (supabaseUrl.isNotBlank() && supabaseKey.isNotBlank() && !firebaseToken.isNullOrBlank()) {
                    val monthName = java.util.Calendar.getInstance().apply { set(java.util.Calendar.MONTH, schedule.month - 1) }
                        .getDisplayName(java.util.Calendar.MONTH, java.util.Calendar.LONG, java.util.Locale("pt", "BR")) ?: "${schedule.month}"
                    val title = if (existing.exists()) "Escala alterada" else "Escala inserida"
                    val payload = org.json.JSONObject().put("action", "PUBLISH_WORK_SCHEDULE")
                        .put("title", title)
                        .put("body", "Escala de ${monthName.replaceFirstChar { it.uppercase() }}/${schedule.year} ${if (existing.exists()) "alterada" else "inserida"}.")
                    val request = okhttp3.Request.Builder().url("$supabaseUrl/functions/v1/send-fcm")
                        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .addHeader("Authorization", "Bearer $supabaseKey").addHeader("apikey", supabaseKey)
                        .addHeader("x-firebase-token", firebaseToken).build()
                    withContext(Dispatchers.IO) {
                        okHttpClient.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) Log.w("FirebaseService", "Escala publicada, mas aviso push falhou: HTTP ${response.code}")
                        }
                    }
                }
            }.onFailure { Log.w("FirebaseService", "Escala publicada, mas não foi possível notificar o tópico", it) }
            lastError = null
            true
        } catch (error: Exception) {
            lastError = error.message
            Log.e("FirebaseService", "Erro ao publicar escala", error)
            false
        }
    }

    /** Saves one API-confirmed employee while preserving every other row in the month. */
    suspend fun publishVerifiedWorkScheduleEmployee(year: Int, month: Int, row: WorkScheduleEmployee): Boolean {
        if (!row.verified || row.registration.isBlank() || month !in 1..12 || year !in 2000..2100) {
            lastError = "Confirme a matrícula na Área Restrita e informe mês/ano válidos."
            return false
        }
        if (!prepareManagementWrite("publicar folgas do funcionário")) return false
        return try {
            val monthKey = "%04d-%02d".format(year, month)
            val ref = FirebaseFirestore.getInstance().collection("work_schedules").document(monthKey)
            FirebaseFirestore.getInstance().runTransaction { transaction ->
                val existing = transaction.get(ref)
                val registration = row.registration.filter(Char::isDigit)
                val others = (existing.get("employees") as? List<*>)?.mapNotNull { it as? Map<*, *> }
                    ?.filterNot { (it["registration"] as? String)?.filter(Char::isDigit) == registration }
                    ?.map { it.entries.associate { entry -> entry.key.toString() to entry.value } }.orEmpty()
                val previousPhoto = (existing.get("employees") as? List<*>)?.mapNotNull { it as? Map<*, *> }
                    ?.firstOrNull { (it["registration"] as? String)?.filter(Char::isDigit) == registration }
                    ?.get("rosterPhotoUrl") as? String
                val preservedPhoto = previousPhoto?.takeIf { it.isNotBlank() } ?: row.rosterPhotoUrl
                val employee = mapOf(
                    "registration" to registration,
                    "name" to row.name,
                    "shift" to row.shift,
                    "daysOff" to row.daysOff.distinct().sorted(),
                    "vacationDays" to row.vacationDays.distinct().sorted(),
                    "verified" to true,
                    "rosterPhotoUrl" to preservedPhoto
                )
                transaction.set(ref, mapOf(
                    "year" to year, "month" to month,
                    "employees" to (others + employee),
                    "updatedAt" to System.currentTimeMillis(),
                    "revision" to ((existing.getLong("revision") ?: 0L) + 1L)
                ))
            }.await()
            lastError = null
            true
        } catch (error: Exception) {
            lastError = error.message
            Log.e("FirebaseService", "Erro ao publicar folgas do funcionário", error)
            false
        }
    }

    suspend fun registerGlobalProductView(productCode: String): Boolean {
        if (!isFirebaseConfigured() || productCode.isBlank()) return false
        return try {
            FirebaseFirestore.getInstance()
                .collection("products")
                .document(productCode)
                .update(
                    mapOf(
                        "searchCount" to FieldValue.increment(1L),
                        "lastViewedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            true
        } catch (error: Exception) {
            Log.e("ProductUsage", "Erro ao registrar consulta global: $productCode", error)
            false
        }
    }

    suspend fun publishProductEvent(type: String, productName: String, oldName: String? = null, productCode: String) {
        if (!isFirebaseConfigured()) {
            Log.w("FirebaseService", "Evento FCM ignorado: Firebase não configurado; type=$type")
            return
        }
        try {
            Log.d("FirebaseService", "Iniciando publicação do evento FCM: type=$type, productCode=$productCode")
            val supabaseUrl = BuildConfig.SUPABASE_URL
            val supabaseKey = BuildConfig.SUPABASE_ANON_KEY
            if (supabaseUrl.isEmpty() || supabaseKey.isEmpty()) {
                Log.e("FirebaseService", "Supabase not configured, cannot send FCM")
                return
            }

            
            if (type != "NEW_PRODUCT" && type != "CODE_CHANGED" && type != "INFO_CHANGED") {
                Log.d("FirebaseService", "Evento FCM ignorado: tipo não suportado ($type)")
                return
            }

            val title = when (type) { "NEW_PRODUCT" -> "Produto adicionado"; "CODE_CHANGED" -> "Código alterado"; else -> "Produto alterado" }
            val text = productName

            val json = org.json.JSONObject()

            json.put("title", title)
            json.put("body", text)
            json.put("topic", "products")
            json.put("productCode", productCode)
            json.put("barcode", productCode)

            val requestBody = okhttp3.RequestBody.create("application/json".toMediaType(), json.toString())
            val firebaseToken = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            if (firebaseToken.isNullOrBlank()) {
                Log.w("FirebaseService", "FCM não enviado: usuário Firebase não autenticado ou Firebase ID Token indisponível")
                return
            }

            Log.d("FirebaseService", "Firebase ID Token obtido para enviar FCM")
            val request = okhttp3.Request.Builder()
                .url("$supabaseUrl/functions/v1/send-fcm")
                .post(requestBody)
                .addHeader("Authorization", "Bearer $supabaseKey")
                .addHeader("x-firebase-token", firebaseToken)
                .build()

            Log.d("FirebaseService", "Chamada send-fcm iniciada: type=$type")
            withContext(Dispatchers.IO) {
                okHttpClient.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    Log.d("FirebaseService", "send-fcm HTTP status: ${response.code}; type=$type")
                    if (!response.isSuccessful) {
                        Log.e("FirebaseService", "send-fcm falhou: HTTP ${response.code} ${response.message}; corpo: $responseBody")
                    } else {
                        Log.d("FirebaseService", "FCM enviado com sucesso: type=$type")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("FirebaseService", "Erro ao publicar evento FCM: type=$type", e)
        }
    }

    private suspend fun publishSuggestionFixedEvent(topic: String, suggestionText: String) {
        if (topic.isBlank() || !isFirebaseConfigured()) return
        try {
            val supabaseUrl = BuildConfig.SUPABASE_URL
            val supabaseKey = BuildConfig.SUPABASE_ANON_KEY
            val firebaseToken = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                ?.getIdToken(false)?.await()?.token
            if (supabaseUrl.isBlank() || supabaseKey.isBlank() || firebaseToken.isNullOrBlank()) {
                Log.w("FirebaseService", "Push de sugestão não enviado: configuração ou token ausente")
                return
            }
            val payload = org.json.JSONObject().apply {
                put("title", "Sugestão corrigida")
                put("body", "Sua sugestão foi corrigida: $suggestionText")
                put("topic", topic)
            }
            val request = okhttp3.Request.Builder()
                .url("$supabaseUrl/functions/v1/send-fcm")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .addHeader("Authorization", "Bearer $supabaseKey")
                .addHeader("x-firebase-token", firebaseToken)
                .build()
            withContext(Dispatchers.IO) {
                okHttpClient.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        Log.e("FirebaseService", "Push de sugestão falhou: HTTP ${response.code}; corpo=$responseBody")
                    } else {
                        Log.d("FirebaseService", "Push de sugestão corrigida enviado ao tópico privado")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("FirebaseService", "Erro ao enviar push de sugestão corrigida", e)
        }
    }

    suspend fun productExists(code: String): Boolean {
        if (!isFirebaseConfigured()) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val doc = firestore.collection("products").document(code).get().await()
            doc.exists()
        } catch (e: Exception) {
            Log.e("ProductSync", "Erro ao verificar existência do produto: $code", e)
            false
        }
    }

        private suspend fun ensureAuthenticated() {
        try {
            val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
            val user = auth.currentUser
            if (user != null) {
                val email = user.email
                if (email == "admin@nrdlojas.com" || email == "mestre@nrdlojas.com") {
                    return
                }
            }
            Log.w("FirebaseService", "Usuário não autenticado para operação restrita")
        } catch (e: Exception) {
            Log.e("FirebaseService", "Auth falhou", e)
        }
    }

    suspend fun saveProduct(product: com.example.data.Product): Boolean {
        ensureAuthenticated()
        if (!isFirebaseConfigured()) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            firestore.collection("products").document(product.code)
                .set(
                    mapOf(
                        "code" to product.code,
                        "name" to product.name,
                        "searchName" to product.searchName,
                        "category" to product.category,
                        "unit" to product.unit,
                        "imageUrl" to product.imageUrl,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    com.google.firebase.firestore.SetOptions.merge()
                )
                .await()
            Log.d("ProductSync", "Produto salvo no Firestore: ${product.code}")
            true
        } catch (e: Exception) {
            Log.e("ProductSync", "Erro ao salvar no Firestore: ${product.code}", e)
            false
        }
    }
        
    suspend fun deleteProduct(code: String): Boolean {
        ensureAuthenticated()
        if (!isFirebaseConfigured()) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            firestore.collection("products").document(code).delete().await()
            Log.d("ProductSync", "Produto excluído do Firestore: $code")
            true
        } catch (e: Exception) {
            Log.e("ProductSync", "Erro ao excluir do Firestore: $code", e)
            false
        }
    }


    suspend fun syncAllProducts(products: List<com.example.data.Product>) {
        ensureAuthenticated()
        if (!isFirebaseConfigured()) return
        try {
            val firestore = FirebaseFirestore.getInstance()
            products.chunked(500).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { product ->
                    val docRef = firestore.collection("products").document(product.code)
                    batch.set(docRef, mapOf(
                        "code" to product.code,
                        "name" to product.name,
                        "searchName" to product.searchName,
                        "category" to product.category,
                        "unit" to product.unit,
                        "imageUrl" to product.imageUrl,
                        "searchCount" to product.searchCount,
                        "timestamp" to System.currentTimeMillis()
                    ))
                }
                batch.commit().await()
            }
            
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error in syncAllProducts", e)
        }
    }
    suspend fun getAllProducts(): List<com.example.data.Product> {
        if (!isFirebaseConfigured()) return emptyList()
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val snapshot = firestore.collection("products").get().await()
            snapshot.documents.mapNotNull { doc ->
                val code = doc.getString("code") ?: return@mapNotNull null
                val name = doc.getString("name") ?: ""
                val searchName = doc.getString("searchName") ?: ""
                val category = doc.getString("category") ?: ""
                val unit = doc.getString("unit") ?: "un"
                val imageUrl = doc.getString("imageUrl")
                val searchCount = doc.getLong("searchCount")?.toInt() ?: 0
                com.example.data.Product(
                    code = code,
                    name = name,
                    searchName = searchName,
                    category = category,
                    unit = unit,
                    imageUrl = imageUrl,
                    categoryMemberships = remoteCategoryMemberships(category, doc.get("categories")),
                    searchCount = searchCount
                )
            }
        } catch (e: Exception) {
            Log.e("FirebaseService", "Error fetching products", e)
            emptyList()
        }
    }

    suspend fun getMaintenanceSummary(
        localProductCount: Int,
        localCategoryCounts: List<CategoryCount>
    ): MaintenanceSummary {
        if (!isFirebaseConfigured()) {
            return MaintenanceSummary(
                localProductCount = localProductCount,
                localCategoryCounts = localCategoryCounts,
                checkedAt = System.currentTimeMillis(),
                remoteAvailable = false
            )
        }
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val productSnapshot = firestore.collection("products").get().await()
            val categoryCounts = productSnapshot.documents
                .map { it.getString("category").orEmpty().ifBlank { "Sem categoria" } }
                .groupingBy { it }
                .eachCount()
                .map { CategoryCount(it.key, it.value) }
                .sortedByDescending { it.count }
            val dynamicTabCount = firestore.collection("dynamic_tabs").get().await().size()
            val pendingSuggestionCount = firestore.collection("suggestions")
                .whereEqualTo("status", ProductSuggestion.STATUS_PENDING)
                .get()
                .await()
                .size()
            MaintenanceSummary(
                localProductCount = localProductCount,
                remoteProductCount = productSnapshot.size(),
                localCategoryCounts = localCategoryCounts,
                remoteCategoryCounts = categoryCounts,
                dynamicTabCount = dynamicTabCount,
                pendingSuggestionCount = pendingSuggestionCount,
                lastRemoteProductUpdate = productSnapshot.documents
                    .mapNotNull { it.getLong("timestamp") }
                    .maxOrNull(),
                checkedAt = System.currentTimeMillis(),
                remoteAvailable = true
            )
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao gerar diagnóstico de manutenção", e)
            MaintenanceSummary(
                localProductCount = localProductCount,
                localCategoryCounts = localCategoryCounts,
                checkedAt = System.currentTimeMillis(),
                remoteAvailable = false
            )
        }
    }

    suspend fun createCatalogSnapshot(reason: String = "manual"): CatalogSnapshot? {
        if (!isFirebaseConfigured() || !hasManagementAccess()) return null
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val productSnapshot = firestore.collection("products").get().await()
            val products = productSnapshot.documents.mapNotNull { productFromDocument(it) }
            if (products.size != productSnapshot.documents.size) {
                lastError = "O catálogo remoto contém documentos inválidos."
                return null
            }
            createCatalogSnapshotFromProducts(firestore, products, reason)?.also {
                runCatching { pruneCatalogHistory(firestore) }
                    .onFailure { Log.w("FirebaseService", "Não foi possível podar snapshots antigos", it) }
            }
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao criar snapshot do catálogo", e)
            null
        }
    }

    suspend fun getCatalogSnapshots(): List<CatalogSnapshot> {
        if (!isFirebaseConfigured() || !hasManagementAccess()) return emptyList()
        return try {
            FirebaseFirestore.getInstance()
                .collection("catalog_history")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(MAX_CATALOG_HISTORY_ITEMS.toLong())
                .get()
                .await()
                .documents
                .mapNotNull { document ->
                    val createdAt = document.getLong("createdAt") ?: return@mapNotNull null
                    CatalogSnapshot(
                        id = document.id,
                        createdAt = createdAt,
                        productCount = document.getLong("productCount")?.toInt() ?: 0,
                        createdBy = document.getString("createdBy") ?: "desconhecido",
                        reason = document.getString("reason") ?: "manual",
                        restoredAt = document.getLong("restoredAt")
                    )
                }
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao listar histórico do catálogo", e)
            emptyList()
        }
    }

    suspend fun restoreCatalogSnapshot(snapshotId: String): CatalogRestoreResult {
        if (!isFirebaseConfigured() || !hasManagementAccess()) {
            return CatalogRestoreResult(false, message = "A restauração exige acesso de Mestre ou Admin.")
        }
        if (snapshotId.isBlank()) {
            return CatalogRestoreResult(false, message = "Snapshot inválido.")
        }
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val snapshotRef = firestore.collection("catalog_history").document(snapshotId)
            val metadata = snapshotRef.get().await()
            if (!metadata.exists()) {
                return CatalogRestoreResult(false, message = "Histórico não encontrado.")
            }
            val expectedCount = metadata.getLong("productCount")?.toInt() ?: -1
            if (expectedCount !in 0..MAX_CATALOG_HISTORY_PRODUCTS) {
                return CatalogRestoreResult(false, message = "Histórico fora do limite seguro de restauração.")
            }
            val targetProducts = snapshotRef.collection("products").get().await()
                .documents.mapNotNull { productFromDocument(it) }
            if (targetProducts.size != expectedCount || targetProducts.map { it.code }.toSet().size != targetProducts.size) {
                return CatalogRestoreResult(false, message = "Histórico incompleto ou com códigos duplicados. Nenhuma alteração foi feita.")
            }

            val currentSnapshot = firestore.collection("products").get().await()
            val currentProducts = currentSnapshot.documents.mapNotNull { productFromDocument(it) }
            if (currentProducts.size != currentSnapshot.documents.size ||
                currentProducts.size > MAX_CATALOG_HISTORY_PRODUCTS ||
                currentProducts.map { it.code }.toSet().size != currentProducts.size
            ) {
                return CatalogRestoreResult(false, message = "O catálogo atual contém dados fora do limite seguro. Nenhuma alteração foi feita.")
            }

            val safetySnapshot = createCatalogSnapshotFromProducts(firestore, currentProducts, "pre_restoration")
            if (safetySnapshot == null) {
                return CatalogRestoreResult(false, message = "Não foi possível criar um backup de segurança. Nenhuma alteração foi feita.")
            }

            val targetCodes = targetProducts.map { it.code }.toSet()
            currentSnapshot.documents
                .filter { document -> document.getString("code") !in targetCodes }
                .chunked(400)
                .forEach { chunk ->
                    val batch = firestore.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            targetProducts.chunked(400).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { product ->
                    batch.set(
                        firestore.collection("products").document(product.code),
                        productToMap(product)
                    )
                }
                batch.commit().await()
            }
            val restoredAt = System.currentTimeMillis()
            snapshotRef.update(
                mapOf(
                    "restoredAt" to restoredAt,
                    "restoredBy" to com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email.orEmpty()
                )
            ).await()
            runCatching { pruneCatalogHistory(firestore, setOf(snapshotRef.id, safetySnapshot.id)) }
                .onFailure { Log.w("FirebaseService", "Não foi possível podar snapshots antigos após restauração", it) }
            CatalogRestoreResult(
                success = true,
                restoredProductCount = targetProducts.size,
                message = "Catálogo restaurado com ${targetProducts.size} produto(s). Backup de segurança criado.",
                restoredProducts = targetProducts
            )
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao restaurar snapshot do catálogo", e)
            CatalogRestoreResult(false, message = "Falha na restauração. Os dados podem exigir nova sincronização.")
        }
    }

    private suspend fun createCatalogSnapshotFromProducts(
        firestore: FirebaseFirestore,
        products: List<Product>,
        reason: String
    ): CatalogSnapshot? {
        if (products.size > MAX_CATALOG_HISTORY_PRODUCTS) {
            lastError = "O catálogo excede o limite seguro de $MAX_CATALOG_HISTORY_PRODUCTS produtos."
            return null
        }
        val createdAt = System.currentTimeMillis()
        val snapshotRef = firestore.collection("catalog_history").document(UUID.randomUUID().toString())
        val createdBy = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email.orEmpty()
        return try {
            snapshotRef.set(
                mapOf(
                    "createdAt" to createdAt,
                    "productCount" to products.size,
                    "createdBy" to createdBy,
                    "reason" to reason
                )
            ).await()
            products.chunked(400).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { product ->
                    batch.set(snapshotRef.collection("products").document(), productToMap(product))
                }
                batch.commit().await()
            }
            CatalogSnapshot(
                id = snapshotRef.id,
                createdAt = createdAt,
                productCount = products.size,
                createdBy = createdBy,
                reason = reason
            )
        } catch (e: Exception) {
            runCatching { snapshotRef.delete().await() }
            throw e
        }
    }

    private suspend fun pruneCatalogHistory(
        firestore: FirebaseFirestore,
        protectedIds: Set<String> = emptySet()
    ) {
        val documents = firestore.collection("catalog_history")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.ASCENDING)
            .get()
            .await()
            .documents
        val excessCount = (documents.size - MAX_CATALOG_HISTORY_ITEMS).coerceAtLeast(0)
        documents.filterNot { it.id in protectedIds }.take(excessCount).forEach { document ->
            document.reference.collection("products").get().await().documents
                .chunked(400)
                .forEach { chunk ->
                    val batch = firestore.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            document.reference.delete().await()
        }
    }

    private fun productFromDocument(document: com.google.firebase.firestore.DocumentSnapshot): Product? {
        val code = document.getString("code")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val name = document.getString("name") ?: return null
        return Product(
            code = code,
            name = name,
            searchName = document.getString("searchName") ?: name,
            category = document.getString("category") ?: "",
            unit = document.getString("unit") ?: "un",
            imageUrl = document.getString("imageUrl"),
            searchCount = document.getLong("searchCount")?.toInt() ?: 0
        )
    }

    private fun productToMap(product: Product): Map<String, Any?> = mapOf(
        "code" to product.code,
        "name" to product.name,
        "searchName" to product.searchName,
        "category" to product.category,
        "unit" to product.unit,
        "imageUrl" to product.imageUrl,
        "searchCount" to product.searchCount,
        "timestamp" to System.currentTimeMillis()
    )

    private val catalogScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val productUsageUpdates by lazy {
        createProductUsageFlow().shareIn(
            catalogScope,
            SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0),
            replay = 1
        )
    }

    fun observeProductCatalog(): Flow<ProductCatalogSnapshot> = productUsageUpdates

    fun observeProductUsage(): Flow<List<GlobalProductUsage>> =
        observeProductCatalog().map { it.usage }

    private fun createProductUsageFlow(): Flow<ProductCatalogSnapshot> = callbackFlow {
        if (!isFirebaseConfigured()) {
            close()
            return@callbackFlow
        }

        val firestore = FirebaseFirestore.getInstance()
        var registration: com.google.firebase.firestore.ListenerRegistration? = null

        fun startProductsListener() {
            registration?.remove()
            registration = firestore.collection("products")
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        Log.e("FirebaseService", "Error in observeProducts", error)
                        return@addSnapshotListener
                    }
                    if (snapshot != null) {
                        val products = snapshot.documents.mapNotNull { doc ->
                            val code = doc.getString("code") ?: return@mapNotNull null
                            val name = doc.getString("name") ?: ""
                            val searchName = doc.getString("searchName") ?: ""
                            val category = doc.getString("category") ?: ""
                            val unit = doc.getString("unit") ?: "un"
                            val imageUrl = doc.getString("imageUrl")
                            val searchCount = doc.getLong("searchCount")?.toInt() ?: 0
                            GlobalProductUsage(
                                product = com.example.data.Product(
                                    code = code,
                                    name = name,
                                    searchName = searchName,
                                    category = category,
                                    unit = unit,
                                    imageUrl = imageUrl,
                                    categoryMemberships = remoteCategoryMemberships(category, doc.get("categories")),
                                    searchCount = searchCount
                                ),
                                lastViewedAt = when (val viewedAt = doc.get("lastViewedAt")) {
                                    is com.google.firebase.Timestamp -> viewedAt.toDate().time
                                    is Number -> viewedAt.toLong()
                                    else -> null
                                },
                                createdAt = when (val addedAt = doc.get("createdAt") ?: doc.get("timestamp")) {
                                    is com.google.firebase.Timestamp -> addedAt.toDate().time
                                    is Number -> addedAt.toLong()
                                    else -> null
                                }
                            )
                        }
                        trySend(ProductCatalogSnapshot(products, snapshot.metadata.isFromCache))
                    }
                }
        }

        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        var observedUid = auth.currentUser?.uid
        startProductsListener()
        val authListener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { state ->
            val newUid = state.currentUser?.uid
            if (newUid != observedUid) {
                observedUid = newUid
                Log.d("FirebaseService", "Sessão Firebase mudou; reiniciando listener do catálogo")
                startProductsListener()
            }
        }
        auth.addAuthStateListener(authListener)

        awaitClose {
            registration?.remove()
            auth.removeAuthStateListener(authListener)
        }
    }

    fun observeProducts(): Flow<List<com.example.data.Product>> =
        observeProductUsage().map { usage -> usage.map { it.product } }

    fun observeLatestProduct(): Flow<Map<String, Any>?> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val firestore = FirebaseFirestore.getInstance()
        val registration = firestore.collection("latest_product").document("latest")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Error in observeProducts", error)
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    trySend(snapshot.data)
                } else {
                    trySend(null)
                }
            }
        awaitClose { registration.remove() }
    }
    
    fun isFirebaseConfigured(): Boolean {
        return try {
            FirebaseApp.getInstance()
            true
        } catch (e: Exception) {
            false
        }
    }
    
    fun initialize(context: android.content.Context) {
        appContext = context.applicationContext
    }

    private val okHttpClient = OkHttpClient()
    private val appearanceHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(110, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun getMimeType(context: android.content.Context, uri: android.net.Uri): String {
        val extension = MimeTypeMap.getFileExtensionFromUrl(uri.toString())
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: context.contentResolver.getType(uri) ?: "image/jpeg"
    }

    suspend fun uploadImageToStorage(uri: android.net.Uri, path: String): String? = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val supabaseKey = BuildConfig.SUPABASE_ANON_KEY
        
        if (supabaseUrl.isEmpty() || supabaseKey.isEmpty()) {
            lastError = "Supabase não configurado"
            return@withContext null
        }
        
        val firebaseToken = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token ?: ""

        try {
            val ctx = appContext ?: return@withContext null
            val contentResolver = ctx.contentResolver
            val mimeType = getMimeType(ctx, uri)
            
            // Limit check (50MB)
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                if (pfd.statSize > 50 * 1024 * 1024) {
                    lastError = "Imagem muito grande (máx 50MB)"
                    return@withContext null
                }
            }
            
            val inputStream = contentResolver.openInputStream(uri) ?: return@withContext null
            val bytes = inputStream.readBytes()
            inputStream.close()
            val upload = StorageImageOptimizer.optimize(bytes, mimeType)
            
            val requestBody = okhttp3.MultipartBody.Builder()
                .setType(okhttp3.MultipartBody.FORM)
                .addFormDataPart("path", path)
                .addFormDataPart("file", "image.jpg", upload.bytes.toRequestBody(upload.mime.toMediaType()))
                .build()
            
            val url = "$supabaseUrl/functions/v1/upload-image"
            
            val request = Request.Builder()
                .url(url)
                .post(requestBody) 
                .addHeader("Authorization", "Bearer $supabaseKey")
                .addHeader("x-firebase-token", firebaseToken)
                .build()
                
            val response = okHttpClient.newCall(request).execute()
            if (response.isSuccessful) {
                val responseStr = response.body?.string()
                var parsedUrl: String? = null
                try {
                    if (!responseStr.isNullOrBlank()) {
                        val json = org.json.JSONObject(responseStr)
                        if (json.has("url")) {
                            parsedUrl = json.getString("url")
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SupabaseStorage", "Error parsing response", e)
                }
                
                if (parsedUrl.isNullOrBlank() || (!parsedUrl.startsWith("http://") && !parsedUrl.startsWith("https://")) || parsedUrl.contains("null", ignoreCase = true)) {
                    lastError = "Resposta inválida do servidor de upload."
                    return@withContext null
                }
                
                return@withContext parsedUrl
            } else {
                Log.e("SupabaseStorage", "Error uploading: ${response.code} ${response.message} ${response.body?.string()}")
                lastError = "Falha no upload da imagem."
                return@withContext null
            }
        } catch (e: Exception) {
            Log.e("SupabaseStorage", "Exception uploading", e)
            lastError = e.message
            return@withContext null
        }
    }

    /** Deletes only a custom Glass particle owned by the administrative upload flow. */
    suspend fun deleteGlassParticleImage(publicUrl: String): Boolean = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val supabaseKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) {
            lastError = "Supabase não configurado"
            return@withContext false
        }
        val pathSegments = android.net.Uri.parse(publicUrl).pathSegments
        val bucketIndex = pathSegments.indexOf("nrdlojas-images")
        val objectPath = pathSegments.drop(bucketIndex + 1).joinToString("/")
        if (bucketIndex < 0 || !objectPath.startsWith("glass_particles/") || objectPath.contains("..")) {
            lastError = "O endereço não corresponde a uma partícula personalizada válida."
            return@withContext false
        }
        try {
            val firebaseToken = com.google.firebase.auth.FirebaseAuth.getInstance()
                .currentUser?.getIdToken(false)?.await()?.token.orEmpty()
            if (firebaseToken.isBlank()) {
                lastError = "Faça login como Mestre para excluir esta imagem."
                return@withContext false
            }
            val body = org.json.JSONObject()
                .put("action", "delete")
                .put("path", objectPath)
                .toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url("$supabaseUrl/functions/v1/upload-image")
                .post(body)
                .addHeader("Authorization", "Bearer $supabaseKey")
                .addHeader("x-firebase-token", firebaseToken)
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) return@withContext true
                lastError = try {
                    org.json.JSONObject(response.body?.string().orEmpty()).optString("error")
                        .ifBlank { "Falha ao excluir a imagem do armazenamento." }
                } catch (_: Exception) {
                    "Falha ao excluir a imagem do armazenamento."
                }
                false
            }
        } catch (error: Exception) {
            lastError = error.message ?: "Falha ao excluir a imagem do armazenamento."
            false
        }
    }

    suspend fun uploadBanner(uri: android.net.Uri): String? {
        return try {
            val ctx = appContext ?: return null
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(getMimeType(ctx, uri)) ?: "jpg"
            val path = "banners/hero_banner_${System.currentTimeMillis()}.$extension"
            val downloadUrl = uploadImageToStorage(uri, path)
            if (downloadUrl != null) {
                if (isFirebaseConfigured()) {
                    val firestore = FirebaseFirestore.getInstance()
                    firestore.collection("config").document("appSettings")
                        .set(mapOf("bannerUrl" to downloadUrl)).await()
                }
            }
            downloadUrl
        } catch (e: Exception) {
            lastError = e.message
            Log.e("SupabaseStorage", "Error uploading banner", e)
            null
        }
    }

    suspend fun setBannerUrlDirectly(url: String): String? {
        if (!isFirebaseConfigured()) {
            lastError = "Firebase not configured"
            return url
        }
        return try {
            val firestore = FirebaseFirestore.getInstance()
            firestore.collection("config").document("appSettings")
                .set(mapOf("bannerUrl" to url)).await()
            url
        } catch (e: Exception) {
            lastError = e.message
            url
        }
    }
    suspend fun getBannerUrl(): String? {
        if (!isFirebaseConfigured()) return null
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val snapshot = firestore.collection("config").document("appSettings").get().await()
            snapshot.getString("bannerUrl")
        } catch (e: Exception) {
            null
        }
    }
    fun observeBannerUrl(): Flow<String?> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        
        val firestore = FirebaseFirestore.getInstance()
        val registration = firestore.collection("config").document("appSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Error in observeProducts", error)
                    return@addSnapshotListener
                }
                
                if (snapshot != null && snapshot.exists()) {
                    val url = snapshot.getString("bannerUrl")
                    trySend(url)
                } else {
                    trySend(null)
                }
            }
            
        awaitClose { registration.remove() }
    }

    fun observeHomeSettings(): Flow<RemoteHomeSettings> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(RemoteHomeSettings())
            close()
            return@callbackFlow
        }

        val firestore = FirebaseFirestore.getInstance()
        val registration = firestore.collection("config").document("appSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Erro ao observar configurações da Home", error)
                    return@addSnapshotListener
                }
                trySend(
                    RemoteHomeSettings(
                        showCategories = snapshot?.getBoolean("homeShowCategories"),
                        showMostUsed = snapshot?.getBoolean("homeShowMostUsed"),
                        showHistory = snapshot?.getBoolean("homeShowHistory"),
                        showFavorites = snapshot?.getBoolean("homeShowFavorites"),
                        showDrawerIcon = snapshot?.getBoolean("homeShowDrawerIcon"),
                        showNotificationIcon = snapshot?.getBoolean("homeShowNotificationIcon"),
                        mostUsedLimit = snapshot?.getLong("homeMostUsedLimit")?.toInt(),
                        carouselIntervalSeconds = snapshot?.getLong("homeCarouselIntervalSeconds")?.toInt(),
                        noveltyText = snapshot?.getString("noveltyText"),
                        noveltyEnabled = snapshot?.getBoolean("noveltyEnabled"),
                        noveltyTarget = snapshot?.getString("noveltyTarget"),
                        noveltyVersion = snapshot?.getString("noveltyVersion"),
                        noveltyModel = snapshot?.getString("noveltyModel"),
                        noveltyColor = snapshot?.getString("noveltyColor"),
                        noveltySize = snapshot?.getString("noveltySize"),
                        noveltyLocation = snapshot?.getString("noveltyLocation"),
                        noveltyStartDate = snapshot?.getString("noveltyStartDate"),
                        noveltyEndDate = snapshot?.getString("noveltyEndDate")
                    )
                )
            }

        awaitClose { registration.remove() }
    }

    private fun decodeLauncherIconSettings(snapshot: com.google.firebase.firestore.DocumentSnapshot?): RemoteLauncherIconSettings? {
        val manualRevision = snapshot?.getLong("launcherIconRevision") ?: 0L
        val calendarRevision = snapshot?.getLong("launcherIconCalendarRevision") ?: 0L
        val fitRevision = (snapshot?.get("launcherIconFitRevision") as? Long) ?: 0L
        val calendarFlag = snapshot?.get("launcherIconCalendarEnabled") as? Boolean
        val raw = snapshot?.get("launcherIconCalendar")
        val supportsCalendar = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
        val periods = if (supportsCalendar) LauncherIconCalendar.read(raw) else null
        if (supportsCalendar && raw != null && periods == null) return null
        return RemoteLauncherIconSettings(
            theme = snapshot?.getString("launcherIconTheme")?.trim()?.lowercase() ?: "multicolor",
            startDate = snapshot?.getString("launcherIconStartDate")?.trim()?.takeIf { it.isNotBlank() },
            endDate = snapshot?.getString("launcherIconEndDate")?.trim()?.takeIf { it.isNotBlank() },
            revision = maxOf(manualRevision, calendarRevision, fitRevision),
            calendarEnabled = calendarFlag?.let { it && calendarRevision >= manualRevision },
            calendarPeriods = periods,
            fits = LauncherIconFitting.read(snapshot?.get("launcherIconFits"))
        )
    }

    fun observeLauncherIconSettings(): Flow<RemoteLauncherIconSettings> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(RemoteLauncherIconSettings())
            close()
            return@callbackFlow
        }
        val registration = FirebaseFirestore.getInstance()
            .collection("config").document("appSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("FirebaseService", "Ícone remoto indisponível; mantendo último estado local", error)
                    return@addSnapshotListener
                }
                decodeLauncherIconSettings(snapshot)?.let { trySend(it) }
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchLauncherIconSettings(): RemoteLauncherIconSettings? = withContext(Dispatchers.IO) {
        if (!isFirebaseConfigured()) return@withContext null
        runCatching {
            val reference = FirebaseFirestore.getInstance().collection("config").document("appSettings")
            val snapshot = try {
                reference.get(com.google.firebase.firestore.Source.SERVER).await()
            } catch (serverError: Exception) {
                if (serverError is kotlinx.coroutines.CancellationException) throw serverError
                Log.w("FirebaseService", "Leitura do ícone no servidor falhou; usando cache local", serverError)
                reference.get(com.google.firebase.firestore.Source.CACHE).await()
            }
            decodeLauncherIconSettings(snapshot)
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Log.w("FirebaseService", "Não foi possível ler o ícone remoto no startup", it)
        }.getOrNull()
    }

    /** Agenda automática sem apagar a seleção manual usada também pelas versões anteriores. */
    suspend fun saveLauncherIconCalendar(periods: List<LauncherIconPeriod>?): Boolean {
        lastError = null
        if (periods != null && !LauncherIconCalendar.isValid(periods)) {
            lastError = "Preencha início e fim válidos para cada tema, no formato AAAA-MM-DD."
            return false
        }
        if (!isFirebaseConfigured() || !hasManagementAccess()) {
            lastError = "Usuário sem permissão para publicar a agenda dos ícones."
            return false
        }
        return runCatching {
            FirebaseFirestore.getInstance().collection("config").document("appSettings")
                .set(mapOf(
                    "launcherIconCalendarEnabled" to true,
                    "launcherIconCalendarRevision" to System.currentTimeMillis(),
                    "launcherIconCalendar" to periods?.map {
                        mapOf("theme" to it.theme, "startDate" to it.startDate, "endDate" to it.endDate)
                    }
                ), com.google.firebase.firestore.SetOptions.merge()).await()
            true
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            lastError = error.message ?: "Não foi possível publicar a agenda dos ícones."
            false
        }
    }

    /** Atualiza apenas o tamanho do tema, sem tocar na agenda ou na seleção manual. */
    suspend fun saveLauncherIconFit(theme: String, fit: LauncherIconFit): Result<Unit> {
        if (!LauncherIconFitting.supports(theme) || !isFirebaseConfigured() || !hasManagementAccess()) {
            return Result.failure(IllegalStateException("Sem permissão ou tema incompatível com o ajuste."))
        }
        return runCatching {
            FirebaseFirestore.getInstance().collection("config").document("appSettings")
                .set(
                    mapOf(
                        "launcherIconFits" to mapOf(theme to fit.wire),
                        "launcherIconFitRevision" to System.currentTimeMillis()
                    ),
                    com.google.firebase.firestore.SetOptions.merge()
                ).await()
            Unit
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /** Publica o ícone sazonal selecionado e seu período para todos os aparelhos. */
    suspend fun saveLauncherIconSettings(settings: RemoteLauncherIconSettings): Boolean {
        lastError = null
        val theme = settings.theme.trim().lowercase()
        if (theme !in setOf("multicolor", "multicolor_glass", "christmas", "new_year", "summer", "carnival", "fathers_day", "mothers_day", "easter", "sao_joao")) {
            lastError = "Selecione um ícone válido."
            return false
        }
        val start = settings.startDate?.trim()?.takeIf { it.isNotBlank() }
        val end = settings.endDate?.trim()?.takeIf { it.isNotBlank() }
        val parsedStart = start?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        val parsedEnd = end?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        if ((start != null && parsedStart == null) || (end != null && parsedEnd == null) ||
            (parsedStart != null && parsedEnd != null && parsedEnd.isBefore(parsedStart))) {
            lastError = "Use datas ISO válidas (AAAA-MM-DD) e um fim igual ou posterior ao início."
            return false
        }
        if (!isFirebaseConfigured() || !hasManagementAccess()) {
            lastError = "Usuário sem permissão para publicar os ícones."
            return false
        }
        return runCatching {
            FirebaseFirestore.getInstance().collection("config").document("appSettings")
                .set(mapOf(
                    "launcherIconTheme" to theme,
                    "launcherIconStartDate" to start,
                    "launcherIconEndDate" to end,
                    "launcherIconCalendarEnabled" to false,
                    "launcherIconRevision" to System.currentTimeMillis()
                ), com.google.firebase.firestore.SetOptions.merge()).await()
            true
        }.getOrElse { error ->
            lastError = error.message ?: "Não foi possível publicar o ícone."
            Log.e("FirebaseService", "Erro ao publicar agendamento do ícone", error)
            false
        }
    }

    fun observeNovelties(): Flow<List<RemoteNovelty>> = callbackFlow {
        if (!isFirebaseConfigured()) { trySend(emptyList()); close(); return@callbackFlow }
        val registration = FirebaseFirestore.getInstance().collection("app_novelties")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) { Log.e("FirebaseService", "Erro ao observar novidades", error); return@addSnapshotListener }
                trySend(snapshot?.documents.orEmpty().map { doc ->
                    RemoteNovelty(
                        id = doc.id,
                        text = doc.getString("text").orEmpty(),
                        enabled = doc.getBoolean("enabled") ?: false,
                        target = doc.getString("target").orEmpty(),
                        version = doc.getString("version").orEmpty(),
                        createdAt = doc.getLong("createdAt") ?: 0L,
                        model = doc.getString("model") ?: "ribbon",
                        color = doc.getString("color") ?: "red",
                        size = doc.getString("size") ?: "medium",
                        location = doc.getString("location") ?: "menu",
                        startDate = doc.getString("startDate").orEmpty(),
                        endDate = doc.getString("endDate").orEmpty()
                    )
                })
            }
        awaitClose { registration.remove() }
    }

    suspend fun saveNoveltySettings(
        text: String,
        enabled: Boolean,
        target: String,
        version: String,
        model: String = "ribbon",
        color: String = "red",
        size: String = "medium",
        location: String = "menu",
        startDate: String = "",
        endDate: String = "",
        documentId: String? = null
    ): Boolean {
        if (!prepareManagementWrite(if (documentId == null) "publicar a novidade" else "editar a novidade")) return false
        if (text.isBlank()) {
            lastError = "Digite o texto da novidade."
            return false
        }
        if (target !in setOf("all", "new", "previous")) {
            lastError = "Escolha um público válido para o aviso."
            return false
        }
        if (target != "all" && version.isBlank()) {
            lastError = "Informe a versão de referência do aviso."
            return false
        }
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val now = System.currentTimeMillis()
            val record = mapOf(
                "text" to text.trim(),
                "enabled" to enabled,
                "target" to target,
                "version" to version.trim(),
                "model" to model,
                "color" to color,
                "size" to size,
                "location" to location,
                "startDate" to startDate.trim(),
                "endDate" to endDate.trim(),
                "updatedAt" to now
            )
            val history = firestore.collection("app_novelties")
            val historyDocument = if (documentId.isNullOrBlank()) history.document() else history.document(documentId)
            val batch = firestore.batch()
            val completeRecord = if (documentId.isNullOrBlank()) {
                record + ("createdAt" to now)
            } else {
                record
            }
            batch.set(historyDocument, completeRecord, com.google.firebase.firestore.SetOptions.merge())
            batch.set(
                firestore.collection("config").document("appSettings"),
                mapOf(
                    "noveltyText" to text.trim(),
                    "noveltyEnabled" to enabled,
                    "noveltyTarget" to target,
                    "noveltyVersion" to version.trim(),
                    "noveltyModel" to model,
                    "noveltyColor" to color,
                    "noveltySize" to size,
                    "noveltyLocation" to location,
                    "noveltyStartDate" to startDate.trim(),
                    "noveltyEndDate" to endDate.trim()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            )
            batch.commit().await()
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao salvar novidade", e)
            false
        }
    }

    suspend fun saveHomeSettings(settings: HomeSettings): Boolean {
        if (!prepareManagementWrite("publicar as configurações da Home")) return false
        return try {
            FirebaseFirestore.getInstance()
                .collection("config")
                .document("appSettings")
                .set(
                    mapOf(
                        "homeShowCategories" to settings.showCategories,
                        "homeShowMostUsed" to settings.showMostUsed,
                        "homeShowHistory" to settings.showHistory,
                        "homeShowFavorites" to settings.showFavorites,
                        "homeShowDrawerIcon" to settings.showDrawerIcon,
                        "homeShowNotificationIcon" to settings.showNotificationIcon,
                        "homeMostUsedLimit" to settings.mostUsedLimit.coerceIn(1, 50),
                        "homeCarouselIntervalSeconds" to settings.carouselIntervalSeconds.coerceIn(3, 30)
                    ),
                    com.google.firebase.firestore.SetOptions.merge()
                )
                .await()
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao salvar configurações da Home", e)
            false
        }
    }

    private fun hasManagementAccess(): Boolean {
        val email = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email?.lowercase()
        return email == "admin@nrdlojas.com" || email == "mestre@nrdlojas.com"
    }

    private fun prepareManagementWrite(action: String): Boolean {
        lastError = null
        if (!isFirebaseConfigured()) {
            lastError = "Firebase não configurado para $action."
            return false
        }
        if (!hasManagementAccess()) {
            lastError = "A sessão atual não tem permissão para $action."
            return false
        }
        return true
    }

    private fun parseThemeBackgrounds(raw: Any?): Map<String, List<ThemeBackground>> {
        val rawMap = raw as? Map<*, *> ?: return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val items = (rawMap[themeKey] as? List<*>)
                ?.mapNotNull { item ->
                    val map = item as? Map<*, *> ?: return@mapNotNull null
                    val id = map["id"] as? String ?: return@mapNotNull null
                    val url = (map["url"] as? String)
                        ?.trim()
                        ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                        ?: return@mapNotNull null
                    ThemeBackground(
                        id = id,
                        label = (map["label"] as? String)?.trim().orEmpty().ifBlank { "Fundo personalizado" },
                        url = url,
                        isActive = map["isActive"] as? Boolean ?: false,
                        startDate = normalizePersistedThemeBackgroundDate(map["startDate"] as? String),
                        endDate = normalizePersistedThemeBackgroundDate(map["endDate"] as? String),
                        imageScale = ((map["imageScale"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 3f),
                        imageOffsetX = ((map["imageOffsetX"] as? Number)?.toFloat() ?: 0f).coerceIn(-1f, 1f),
                        imageOffsetY = ((map["imageOffsetY"] as? Number)?.toFloat() ?: 0f).coerceIn(-1f, 1f),
                        imageStretchX = ((map["imageStretchX"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 2.5f),
                        imageStretchY = ((map["imageStretchY"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 2.5f)
                    )
                }
                .orEmpty()
            if (items.isNullOrEmpty()) null else themeKey to items
        }.toMap()
    }

    private fun parseDefaultThemeBackgrounds(raw: Any?): Map<String, ThemeBackground> {
        val rawMap = raw as? Map<*, *> ?: return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val map = rawMap[themeKey] as? Map<*, *> ?: return@mapNotNull null
            val url = (map["url"] as? String)?.trim().orEmpty()
            if (url.isNotBlank() && !url.startsWith("https://") && !url.startsWith("http://")) {
                return@mapNotNull null
            }
            themeKey to ThemeBackground(
                id = "default-$themeKey",
                label = (map["label"] as? String)?.trim().orEmpty().ifBlank { "Banner padrão" },
                url = url,
                imageScale = ((map["imageScale"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 3f),
                imageOffsetX = ((map["imageOffsetX"] as? Number)?.toFloat() ?: 0f).coerceIn(-1f, 1f),
                imageOffsetY = ((map["imageOffsetY"] as? Number)?.toFloat() ?: 0f).coerceIn(-1f, 1f),
                imageStretchX = ((map["imageStretchX"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 2.5f),
                imageStretchY = ((map["imageStretchY"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 2.5f)
            )
        }.toMap()
    }

    private fun parseConsultationBackgrounds(raw: Any?): List<ThemeBackground> {
        return (raw as? List<*>)
            ?.mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                val id = map["id"] as? String ?: return@mapNotNull null
                val url = (map["url"] as? String)
                    ?.trim()
                    ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                    ?: return@mapNotNull null
                ThemeBackground(
                    id = id,
                    label = (map["label"] as? String)?.trim().orEmpty().ifBlank { "Fundo personalizado" },
                    url = url,
                    isActive = map["isActive"] as? Boolean ?: false,
                    startDate = normalizePersistedThemeBackgroundDate(map["startDate"] as? String),
                    endDate = normalizePersistedThemeBackgroundDate(map["endDate"] as? String),
                    imageScale = ((map["imageScale"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 3f),
                    imageOffsetX = ((map["imageOffsetX"] as? Number)?.toFloat() ?: 0f).coerceIn(-1f, 1f),
                    imageOffsetY = ((map["imageOffsetY"] as? Number)?.toFloat() ?: 0f).coerceIn(-1f, 1f),
                    imageStretchX = ((map["imageStretchX"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 2.5f),
                    imageStretchY = ((map["imageStretchY"] as? Number)?.toFloat() ?: 1f).coerceIn(0.5f, 2.5f)
                )
            }
            .orEmpty()
    }

    private fun parseOfferBanners(raw: Any?): Map<String, List<ThemeBackground>> {
        val rawMap = raw as? Map<*, *> ?: return emptyMap()
        return SupportedOfferBannerKeys.mapNotNull { offerKey ->
            val items = parseConsultationBackgrounds(rawMap[offerKey])
            if (items.isEmpty()) null else offerKey to items
        }.toMap()
    }

    private fun normalizePersistedThemeBackgroundDate(value: String?): String? {
        val trimmed = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return ThemeBackground.normalizeDate(trimmed) ?: trimmed
    }

    fun observeAppearanceSettings(): Flow<AppearanceSettings> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(AppearanceSettings())
            close()
            return@callbackFlow
        }

        val appearanceStateLock = Any()
        var publicManifestSettings: AppearanceSettings? = null
        var firestoreSettings: AppearanceSettings? = null

        fun emitMostRecentSettings() {
            val settings = synchronized(appearanceStateLock) {
                mostRecentAppearanceSettings(publicManifestSettings, firestoreSettings)
            }
            settings?.let { trySend(it) }
        }

        // O manifesto público é a fonte canônica. O Firestore mantém o tempo real
        // e a revisão impede que uma cópia antiga substitua uma publicação nova.
        val publicManifestJob = launch {
            fetchPublicAppearanceSettings()?.let { settings ->
                synchronized(appearanceStateLock) {
                    publicManifestSettings = settings
                }
                emitMostRecentSettings()
            }
        }

        val registration = FirebaseFirestore.getInstance()
            .collection("config")
            .document("appSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Erro ao observar aparência", error)
                    return@addSnapshotListener
                }
                synchronized(appearanceStateLock) {
                    firestoreSettings = AppearanceSettings(
                        overrideLocalTheme = snapshot?.getBoolean("appearanceOverrideLocalTheme") ?: false,
                        theme = snapshot?.getString("appearanceTheme")
                            ?.takeIf { it in SupportedThemeKeys }
                            ?: "multicolor",
                        appearanceMode = snapshot?.getString("appearanceMode")
                            ?.takeIf { it in setOf("system", "light", "dark") }
                            ?: "system",
                        defaultThemeBackgrounds = parseDefaultThemeBackgrounds(snapshot?.get("appearanceDefaultThemeBackgrounds")),
                        themeBackgrounds = parseThemeBackgrounds(snapshot?.get("appearanceThemeBackgrounds")),
                        consultationBackgrounds = parseConsultationBackgrounds(snapshot?.get("appearanceConsultationBackgrounds")),
                        offerBanners = parseOfferBanners(snapshot?.get("appearanceOfferBanners")),
                        benefitCardEnabled = snapshot?.getBoolean("appearanceBenefitCardEnabled") ?: true,
                        cardBackgrounds = parseCardBackgrounds(snapshot?.get("appearanceCardBackgrounds")),
                        cardBackgroundSchedules = parseCardBackgroundSchedules(snapshot?.get("appearanceCardBackgroundSchedules")),
                        bubbleSpeed = (snapshot?.getDouble("appearanceBubbleSpeed") ?: 1.0).toFloat().coerceIn(0.25f, 2.5f),
                        bubbleMotion = snapshot?.getString("appearanceBubbleMotion")
                            ?.takeIf { it in setOf("random", "circular", "rise", "drift") } ?: "random",
                        bubbleSize = (snapshot?.getDouble("appearanceBubbleSize") ?: 1.0).toFloat().coerceIn(0.65f, 1.8f),
                        bubbleExtraCount = (snapshot?.getLong("appearanceBubbleExtraCount") ?: 0L).toInt().coerceIn(0, 18),
                        bubbleBrightness = (snapshot?.getDouble("appearanceBubbleBrightness") ?: 1.0).toFloat().coerceIn(0.25f, 2f),
                        bubbleOutline = snapshot?.getBoolean("appearanceBubbleOutline") ?: true,
                        bubbleShape = snapshot?.getString("appearanceBubbleShape")?.takeIf { it in supportedBubbleShapes } ?: "classic",
                        bubbleImageUrl = snapshot?.getString("appearanceBubbleImageUrl").orEmpty().take(2048),
                        bubbleAlphaMin = (snapshot?.getDouble("appearanceBubbleAlphaMin") ?: 0.12).toFloat().coerceIn(0.05f, 0.9f),
                        bubbleAlphaMax = (snapshot?.getDouble("appearanceBubbleAlphaMax") ?: 0.52).toFloat().coerceIn(0.1f, 1f),
                        bubbleSway = (snapshot?.getDouble("appearanceBubbleSway") ?: 0.55).toFloat().coerceIn(0f, 2f),
                        bubbleSpawnRate = (snapshot?.getDouble("appearanceBubbleSpawnRate") ?: 1.0).toFloat().coerceIn(0.25f, 2f),
                        bubbleScalePulse = (snapshot?.getDouble("appearanceBubbleScalePulse") ?: 0.08).toFloat().coerceIn(0f, 0.5f),
                        bubbleRotation = (snapshot?.getDouble("appearanceBubbleRotation") ?: 0.12).toFloat().coerceIn(0f, 1f),
                        bubbleFade = (snapshot?.getDouble("appearanceBubbleFade") ?: 0.45).toFloat().coerceIn(0f, 1f),
                        revision = snapshot?.getLong("appearanceRevision") ?: 0L
                    )
                }
                emitMostRecentSettings()
            }
        awaitClose {
            publicManifestJob.cancel()
            registration.remove()
        }
    }

    suspend fun saveAppearanceSettings(settings: AppearanceSettings, allowDriveFallback: Boolean = false): Boolean {
        lastError = null
        if (!isFirebaseConfigured()) {
            lastError = "Firebase não configurado."
            return false
        }
        if (!hasManagementAccess()) {
            lastError = "Usuário sem permissão para publicar a aparência."
            return false
        }
        val safeTheme = settings.theme.takeIf { it in SupportedThemeKeys } ?: "multicolor"
        val safeMode = settings.appearanceMode.takeIf {
            it in setOf("system", "light", "dark")
        } ?: "system"
        val revision = System.currentTimeMillis()
        val hasInvalidDateWindow = (settings.themeBackgrounds.values.flatten() +
            settings.consultationBackgrounds + settings.offerBanners.values.flatten()).any { background ->
            val startInput = background.startDate?.trim()?.takeIf { it.isNotBlank() }
            val endInput = background.endDate?.trim()?.takeIf { it.isNotBlank() }
            val startDate = ThemeBackground.normalizeDate(startInput)
            val endDate = ThemeBackground.normalizeDate(endInput)
            (startInput != null && startDate == null) ||
                (endInput != null && endDate == null) ||
                (startDate != null && endDate != null && endDate < startDate)
        }
        if (hasInvalidDateWindow) {
            lastError = "Revise o período do fundo: use datas válidas e não informe fim anterior ao início."
            return false
        }
        val safeDefaultBackgrounds = SupportedThemeKeys.mapNotNull { themeKey ->
            settings.defaultThemeBackgrounds[themeKey]?.let { background ->
                val url = background.url.trim()
                if (url.isNotBlank() && !url.startsWith("https://") && !url.startsWith("http://")) {
                    null
                } else {
                    themeKey to linkedMapOf<String, Any>(
                        "id" to "default-$themeKey",
                        "label" to background.label.trim().take(80).ifBlank { "Banner padrão" },
                        "url" to url,
                        "imageScale" to background.imageScale.coerceIn(0.5f, 3f),
                        "imageOffsetX" to background.imageOffsetX.coerceIn(-1f, 1f),
                        "imageOffsetY" to background.imageOffsetY.coerceIn(-1f, 1f),
                        "imageStretchX" to background.imageStretchX.coerceIn(0.5f, 2.5f),
                        "imageStretchY" to background.imageStretchY.coerceIn(0.5f, 2.5f)
                    )
                }
            }
        }.toMap()
        val safeBackgrounds = SupportedThemeKeys.associateWith { themeKey ->
            settings.themeBackgrounds[themeKey]
                .orEmpty()
                .filter { background ->
                    val url = background.url.trim()
                    url.startsWith("https://") || url.startsWith("http://")
                }
                .map { background ->
                    val startDate = ThemeBackground.normalizeDate(background.startDate)
                    val endDate = ThemeBackground.normalizeDate(background.endDate)
                    linkedMapOf<String, Any>(
                        "id" to background.id.ifBlank { UUID.randomUUID().toString() },
                        "label" to background.label.trim().take(80).ifBlank { "Fundo personalizado" },
                        "url" to background.url.trim(),
                        "isActive" to (background.isActive && startDate != null),
                        "imageScale" to background.imageScale.coerceIn(0.5f, 3f),
                        "imageOffsetX" to background.imageOffsetX.coerceIn(-1f, 1f),
                        "imageOffsetY" to background.imageOffsetY.coerceIn(-1f, 1f),
                        "imageStretchX" to background.imageStretchX.coerceIn(0.5f, 2.5f),
                        "imageStretchY" to background.imageStretchY.coerceIn(0.5f, 2.5f)
                    ).apply {
                        if (startDate != null) put("startDate", startDate)
                        if (endDate != null) put("endDate", endDate)
                    }
                }
        }

        val safeConsultationBackgrounds = settings.consultationBackgrounds
            .filter { background ->
                val url = background.url.trim()
                url.startsWith("https://") || url.startsWith("http://")
            }
            .map { background ->
                val startDate = ThemeBackground.normalizeDate(background.startDate)
                val endDate = ThemeBackground.normalizeDate(background.endDate)
                linkedMapOf<String, Any>(
                    "id" to background.id.ifBlank { UUID.randomUUID().toString() },
                    "label" to background.label.trim().take(80).ifBlank { "Fundo personalizado" },
                    "url" to background.url.trim(),
                    "isActive" to (background.isActive && startDate != null),
                    "imageScale" to background.imageScale.coerceIn(0.5f, 3f),
                    "imageOffsetX" to background.imageOffsetX.coerceIn(-1f, 1f),
                    "imageOffsetY" to background.imageOffsetY.coerceIn(-1f, 1f),
                    "imageStretchX" to background.imageStretchX.coerceIn(0.5f, 2.5f),
                    "imageStretchY" to background.imageStretchY.coerceIn(0.5f, 2.5f)
                ).apply {
                    if (startDate != null) put("startDate", startDate)
                    if (endDate != null) put("endDate", endDate)
                }
            }

        val safeCardBackgroundSchedules = SupportedThemeKeys.mapNotNull { themeKey ->
            val background = settings.cardBackgroundSchedules[themeKey] ?: return@mapNotNull null
            val url = background.url.trim().take(2048)
            val startDate = ThemeBackground.normalizeDate(background.startDate)
            val endDate = ThemeBackground.normalizeDate(background.endDate)
            if (!url.startsWith("https://") || startDate == null || (endDate != null && endDate < startDate)) {
                null
            } else {
                themeKey to linkedMapOf<String, Any>(
                    "id" to "card-$themeKey",
                    "label" to background.label.trim().take(80).ifBlank { "Fundo do cartão" },
                    "url" to url,
                    "isActive" to true,
                    "startDate" to startDate
                ).apply { if (endDate != null) put("endDate", endDate) }
            }
        }.toMap()

        // Agendadas ficam fora do campo legado para versões antigas não as exibirem antes da data.
        val safeCardBackgrounds = SupportedThemeKeys.mapNotNull { themeKey ->
            if (themeKey in safeCardBackgroundSchedules) return@mapNotNull null
            val url = settings.cardBackgrounds[themeKey]?.trim()?.take(2048)
            if (url?.startsWith("https://") == true) themeKey to url else null
        }.toMap()
        val safeOfferBanners = SupportedOfferBannerKeys.associateWith { offerKey ->
            settings.offerBanners[offerKey].orEmpty()
                .filter { background ->
                    val url = background.url.trim()
                    url.startsWith("https://") || url.startsWith("http://")
                }
                .map { background ->
                    val startDate = ThemeBackground.normalizeDate(background.startDate)
                    val endDate = ThemeBackground.normalizeDate(background.endDate)
                    linkedMapOf<String, Any>(
                        "id" to background.id.ifBlank { UUID.randomUUID().toString() },
                        "label" to background.label.trim().take(80).ifBlank { "Banner de oferta" },
                        "url" to background.url.trim(),
                        "isActive" to (background.isActive && startDate != null),
                        "imageScale" to background.imageScale.coerceIn(0.5f, 3f),
                        "imageOffsetX" to background.imageOffsetX.coerceIn(-1f, 1f),
                        "imageOffsetY" to background.imageOffsetY.coerceIn(-1f, 1f),
                        "imageStretchX" to background.imageStretchX.coerceIn(0.5f, 2.5f),
                        "imageStretchY" to background.imageStretchY.coerceIn(0.5f, 2.5f)
                    ).apply {
                        if (startDate != null) put("startDate", startDate)
                        if (endDate != null) put("endDate", endDate)
                    }
                }
        }

        val manifest = buildAppearanceManifest(
            overrideLocalTheme = settings.overrideLocalTheme,
            theme = safeTheme,
            appearanceMode = safeMode,
            defaultThemeBackgrounds = safeDefaultBackgrounds,
            themeBackgrounds = safeBackgrounds,
            consultationBackgrounds = safeConsultationBackgrounds,
            offerBanners = safeOfferBanners,
            benefitCardEnabled = settings.benefitCardEnabled,
            cardBackgrounds = safeCardBackgrounds,
            cardBackgroundSchedules = safeCardBackgroundSchedules,
            bubbleSpeed = settings.bubbleSpeed.coerceIn(0.25f, 2.5f),
            bubbleMotion = settings.bubbleMotion.takeIf { it in setOf("random", "circular", "rise", "drift") } ?: "random",
            bubbleSize = settings.bubbleSize.coerceIn(0.65f, 1.8f),
            bubbleExtraCount = settings.bubbleExtraCount.coerceIn(0, 18),
            bubbleBrightness = settings.bubbleBrightness.coerceIn(0.25f, 2f),
            bubbleOutline = settings.bubbleOutline,
            bubbleShape = settings.bubbleShape.takeIf { it in supportedBubbleShapes } ?: "classic",
            bubbleImageUrl = settings.bubbleImageUrl.take(2048),
            bubbleAlphaMin = settings.bubbleAlphaMin.coerceIn(0.05f, 0.9f),
            bubbleAlphaMax = settings.bubbleAlphaMax.coerceIn(settings.bubbleAlphaMin.coerceIn(0.05f, 0.9f), 1f),
            bubbleSway = settings.bubbleSway.coerceIn(0f, 2f),
            bubbleSpawnRate = settings.bubbleSpawnRate.coerceIn(0.25f, 2f),
            bubbleScalePulse = settings.bubbleScalePulse.coerceIn(0f, 0.5f),
            bubbleRotation = settings.bubbleRotation.coerceIn(0f, 1f),
            bubbleFade = settings.bubbleFade.coerceIn(0f, 1f),
            revision = revision
        )
        val publicManifestSaved = runCatching {
            uploadPublicAppearanceManifest(manifest)
        }.onFailure { error ->
            lastError = error.message
            Log.e("FirebaseService", "Erro ao publicar manifesto público de aparência", error)
        }.getOrDefault(false)

        if (!publicManifestSaved && !allowDriveFallback) {
            if (lastError.isNullOrBlank()) {
                lastError = "Não foi possível publicar a aparência para os usuários."
            }
            return false
        }

        try {
            FirebaseFirestore.getInstance()
                .collection("config")
                .document("appSettings")
                .set(
                    mapOf(
                        "appearanceOverrideLocalTheme" to settings.overrideLocalTheme,
                        "appearanceTheme" to safeTheme,
                        "appearanceMode" to safeMode,
                        "appearanceDefaultThemeBackgrounds" to safeDefaultBackgrounds,
                        "appearanceThemeBackgrounds" to safeBackgrounds,
                        "appearanceConsultationBackgrounds" to safeConsultationBackgrounds,
                        "appearanceOfferBanners" to safeOfferBanners,
                        "appearanceBenefitCardEnabled" to settings.benefitCardEnabled,
                        "appearanceCardBackgrounds" to safeCardBackgrounds,
                        "appearanceCardBackgroundSchedules" to safeCardBackgroundSchedules,
                        "appearanceBubbleSpeed" to settings.bubbleSpeed.coerceIn(0.25f, 2.5f).toDouble(),
                        "appearanceBubbleMotion" to (settings.bubbleMotion.takeIf { it in setOf("random", "circular", "rise", "drift") } ?: "random"),
                        "appearanceBubbleSize" to settings.bubbleSize.coerceIn(0.65f, 1.8f).toDouble(),
                        "appearanceBubbleExtraCount" to settings.bubbleExtraCount.coerceIn(0, 18).toLong(),
                        "appearanceBubbleBrightness" to settings.bubbleBrightness.coerceIn(0.25f, 2f).toDouble(),
                        "appearanceBubbleOutline" to settings.bubbleOutline,
                        "appearanceBubbleShape" to (settings.bubbleShape.takeIf { it in supportedBubbleShapes } ?: "classic"),
                        "appearanceBubbleImageUrl" to settings.bubbleImageUrl.take(2048),
                        "appearanceBubbleAlphaMin" to settings.bubbleAlphaMin.coerceIn(0.05f, 0.9f).toDouble(),
                        "appearanceBubbleAlphaMax" to settings.bubbleAlphaMax.coerceIn(settings.bubbleAlphaMin.coerceIn(0.05f, 0.9f), 1f).toDouble(),
                        "appearanceBubbleSway" to settings.bubbleSway.coerceIn(0f, 2f).toDouble(),
                        "appearanceBubbleSpawnRate" to settings.bubbleSpawnRate.coerceIn(0.25f, 2f).toDouble(),
                        "appearanceBubbleScalePulse" to settings.bubbleScalePulse.coerceIn(0f, 0.5f).toDouble(),
                        "appearanceBubbleRotation" to settings.bubbleRotation.coerceIn(0f, 1f).toDouble(),
                        "appearanceBubbleFade" to settings.bubbleFade.coerceIn(0f, 1f).toDouble(),
                        "appearanceRevision" to revision
                    ),
                    com.google.firebase.firestore.SetOptions.merge()
                )
                .await()
        } catch (e: Exception) {
            lastError = if (publicManifestSaved) "O manifesto foi enviado, mas a atualização em tempo real falhou. Tente novamente." else "Não foi possível publicar os fundos. Verifique a conexão e tente novamente."
            Log.e("FirebaseService", "Falha ao publicar aparência no Firestore", e)
            return false
        }

        lastError = null
        return true
    }

    private fun buildAppearanceManifest(
        overrideLocalTheme: Boolean,
        theme: String,
        appearanceMode: String,
        defaultThemeBackgrounds: Map<String, Map<String, Any>>,
        themeBackgrounds: Map<String, List<Map<String, Any>>>,
        consultationBackgrounds: List<Map<String, Any>>,
        offerBanners: Map<String, List<Map<String, Any>>>,
        benefitCardEnabled: Boolean,
        cardBackgrounds: Map<String, String>,
        cardBackgroundSchedules: Map<String, Map<String, Any>>,
        bubbleSpeed: Float,
        bubbleMotion: String,
        bubbleSize: Float,
        bubbleExtraCount: Int,
        bubbleBrightness: Float,
        bubbleOutline: Boolean,
        bubbleShape: String,
        bubbleImageUrl: String,
        bubbleAlphaMin: Float,
        bubbleAlphaMax: Float,
        bubbleSway: Float,
        bubbleSpawnRate: Float,
        bubbleScalePulse: Float,
        bubbleRotation: Float,
        bubbleFade: Float,
        revision: Long
    ): String {
        val defaultsJson = org.json.JSONObject()
        defaultThemeBackgrounds.forEach { (themeKey, background) ->
            defaultsJson.put(themeKey, org.json.JSONObject(background))
        }
        val backgroundsJson = org.json.JSONObject()
        themeBackgrounds.forEach { (themeKey, backgrounds) ->
            val itemsJson = org.json.JSONArray()
            backgrounds.forEach { background ->
                itemsJson.put(org.json.JSONObject(background))
            }
            backgroundsJson.put(themeKey, itemsJson)
        }
        val consultationJson = org.json.JSONArray()
        consultationBackgrounds.forEach { background ->
            consultationJson.put(org.json.JSONObject(background))
        }
        val offerBannersJson = org.json.JSONObject()
        offerBanners.forEach { (offerKey, banners) ->
            val itemsJson = org.json.JSONArray()
            banners.forEach { banner -> itemsJson.put(org.json.JSONObject(banner)) }
            offerBannersJson.put(offerKey, itemsJson)
        }
        return org.json.JSONObject()
            .put("appearanceOverrideLocalTheme", overrideLocalTheme)
            .put("appearanceTheme", theme)
            .put("appearanceMode", appearanceMode)
            .put("appearanceDefaultThemeBackgrounds", defaultsJson)
            .put("appearanceThemeBackgrounds", backgroundsJson)
            .put("appearanceConsultationBackgrounds", consultationJson)
            .put("appearanceOfferBanners", offerBannersJson)
            .put("appearanceBenefitCardEnabled", benefitCardEnabled)
            .put("appearanceCardBackgrounds", org.json.JSONObject().apply {
                cardBackgrounds.forEach { (themeKey, url) -> put(themeKey, url) }
            })
            .put("appearanceCardBackgroundSchedules", org.json.JSONObject().apply {
                cardBackgroundSchedules.forEach { (themeKey, schedule) -> put(themeKey, org.json.JSONObject(schedule)) }
            })
            .put("appearanceBubbleSpeed", bubbleSpeed.toDouble())
            .put("appearanceBubbleMotion", bubbleMotion)
            .put("appearanceBubbleSize", bubbleSize.toDouble())
            .put("appearanceBubbleExtraCount", bubbleExtraCount)
            .put("appearanceBubbleBrightness", bubbleBrightness.toDouble())
            .put("appearanceBubbleOutline", bubbleOutline)
            .put("appearanceBubbleShape", bubbleShape)
            .put("appearanceBubbleImageUrl", bubbleImageUrl)
            .put("appearanceBubbleAlphaMin", bubbleAlphaMin.toDouble())
            .put("appearanceBubbleAlphaMax", bubbleAlphaMax.toDouble())
            .put("appearanceBubbleSway", bubbleSway.toDouble())
            .put("appearanceBubbleSpawnRate", bubbleSpawnRate.toDouble())
            .put("appearanceBubbleScalePulse", bubbleScalePulse.toDouble())
            .put("appearanceBubbleRotation", bubbleRotation.toDouble())
            .put("appearanceBubbleFade", bubbleFade.toDouble())
            .put("appearanceRevision", revision)
            .toString()
    }

    private suspend fun uploadPublicAppearanceManifest(manifest: String): Boolean = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
        val supabaseKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || supabaseKey.isBlank()) {
            lastError = "Supabase não configurado."
            return@withContext false
        }
        val firebaseToken = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            ?.getIdToken(false)?.await()?.token
        if (firebaseToken.isNullOrBlank()) {
            lastError = "Sessão Firebase indisponível para publicar a aparência."
            return@withContext false
        }

        val requestBody = okhttp3.MultipartBody.Builder()
            .setType(okhttp3.MultipartBody.FORM)
            .addFormDataPart("path", APPEARANCE_MANIFEST_PATH)
            .addFormDataPart(
                "file",
                "appearance-settings.json",
                manifest.toRequestBody("application/json".toMediaType())
            )
            .build()
        val request = Request.Builder()
            .url("$supabaseUrl/functions/v1/upload-image")
            .post(requestBody)
            .addHeader("Authorization", "Bearer $supabaseKey")
            .addHeader("x-firebase-token", firebaseToken)
            .build()

        appearanceHttpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                lastError = "Falha ao publicar a configuração remota da aparência."
                Log.e("SupabaseStorage", "Falha no manifesto de aparência: HTTP ${response.code}; corpo=$body")
                return@withContext false
            }
            val publicUrl = runCatching { org.json.JSONObject(body).optString("url") }.getOrNull()
            if (publicUrl.isNullOrBlank()) {
                lastError = "Resposta inválida do servidor de aparência."
                return@withContext false
            }
            true
        }
    }

    private val publicAppearanceReader by lazy {
        RevalidatingJsonReader(appearanceHttpClient, ::parsePublicAppearanceManifest)
    }

    private suspend fun fetchPublicAppearanceSettings(): AppearanceSettings? = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
        if (baseUrl.isBlank()) return@withContext null
        val request = Request.Builder()
            .url("$baseUrl/storage/v1/object/public/nrdlojas-images/$APPEARANCE_MANIFEST_PATH")
            .get().build()
        runCatching { publicAppearanceReader.read(request, 60_000L) }
            .onFailure { Log.w("FirebaseService", "Manifesto público de aparência indisponível", it) }
            .getOrNull()
    }

    private fun parsePublicAppearanceManifest(raw: String): AppearanceSettings? = runCatching {
        val root = org.json.JSONObject(raw)
        AppearanceSettings(
            overrideLocalTheme = root.optBoolean("appearanceOverrideLocalTheme", false),
            theme = root.optString("appearanceTheme").takeIf { it in SupportedThemeKeys } ?: "multicolor",
            appearanceMode = root.optString("appearanceMode")
                .takeIf { it in setOf("system", "light", "dark") }
                ?: "system",
            defaultThemeBackgrounds = parseDefaultThemeBackgroundsJson(root.optJSONObject("appearanceDefaultThemeBackgrounds")),
            themeBackgrounds = parseThemeBackgroundsJson(root.optJSONObject("appearanceThemeBackgrounds")),
            consultationBackgrounds = parseConsultationBackgroundsJson(root.optJSONArray("appearanceConsultationBackgrounds")),
            offerBanners = parseOfferBannersJson(root.optJSONObject("appearanceOfferBanners")),
            benefitCardEnabled = root.optBoolean("appearanceBenefitCardEnabled", true),
            cardBackgrounds = parseCardBackgroundsJson(root.optJSONObject("appearanceCardBackgrounds")),
            cardBackgroundSchedules = parseCardBackgroundSchedulesJson(root.optJSONObject("appearanceCardBackgroundSchedules")),
            bubbleSpeed = root.optDouble("appearanceBubbleSpeed", 1.0).toFloat().coerceIn(0.25f, 2.5f),
            bubbleMotion = root.optString("appearanceBubbleMotion").takeIf { it in setOf("random", "circular", "rise", "drift") } ?: "random",
            bubbleSize = root.optDouble("appearanceBubbleSize", 1.0).toFloat().coerceIn(0.65f, 1.8f),
            bubbleExtraCount = root.optInt("appearanceBubbleExtraCount", 0).coerceIn(0, 18),
            bubbleBrightness = root.optDouble("appearanceBubbleBrightness", 1.0).toFloat().coerceIn(0.25f, 2f),
            bubbleOutline = root.optBoolean("appearanceBubbleOutline", true),
            bubbleShape = root.optString("appearanceBubbleShape").takeIf { it in supportedBubbleShapes } ?: "classic",
            bubbleImageUrl = root.optString("appearanceBubbleImageUrl").take(2048),
            bubbleAlphaMin = root.optDouble("appearanceBubbleAlphaMin", 0.12).toFloat().coerceIn(0.05f, 0.9f),
            bubbleAlphaMax = root.optDouble("appearanceBubbleAlphaMax", 0.52).toFloat().coerceIn(0.1f, 1f),
            bubbleSway = root.optDouble("appearanceBubbleSway", 0.55).toFloat().coerceIn(0f, 2f),
            bubbleSpawnRate = root.optDouble("appearanceBubbleSpawnRate", 1.0).toFloat().coerceIn(0.25f, 2f),
            bubbleScalePulse = root.optDouble("appearanceBubbleScalePulse", 0.08).toFloat().coerceIn(0f, 0.5f),
            bubbleRotation = root.optDouble("appearanceBubbleRotation", 0.12).toFloat().coerceIn(0f, 1f),
            bubbleFade = root.optDouble("appearanceBubbleFade", 0.45).toFloat().coerceIn(0f, 1f),
            revision = root.optLong("appearanceRevision", 0L)
        )
    }.getOrNull()

    private val supportedBubbleShapes = setOf(
        "classic", "organic", "drop", "metaball", "ring", "crystal", "cluster",
        "sparkle", "neon", "capsule", "condensation", "soap", "lens"
    )

    private fun parseDefaultThemeBackgroundsJson(raw: org.json.JSONObject?): Map<String, ThemeBackground> {
        if (raw == null) return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val item = raw.optJSONObject(themeKey) ?: return@mapNotNull null
            val url = item.optString("url").trim()
            if (url.isNotBlank() && !url.startsWith("https://") && !url.startsWith("http://")) {
                return@mapNotNull null
            }
            themeKey to ThemeBackground(
                id = "default-$themeKey",
                label = item.optString("label").trim().ifBlank { "Banner padrão" },
                url = url,
                imageScale = item.optDouble("imageScale", 1.0).toFloat().coerceIn(0.5f, 3f),
                imageOffsetX = item.optDouble("imageOffsetX", 0.0).toFloat().coerceIn(-1f, 1f),
                imageOffsetY = item.optDouble("imageOffsetY", 0.0).toFloat().coerceIn(-1f, 1f),
                imageStretchX = item.optDouble("imageStretchX", 1.0).toFloat().coerceIn(0.5f, 2.5f),
                imageStretchY = item.optDouble("imageStretchY", 1.0).toFloat().coerceIn(0.5f, 2.5f)
            )
        }.toMap()
    }

    private fun parseConsultationBackgroundsJson(raw: org.json.JSONArray?): List<ThemeBackground> {
        if (raw == null) return emptyList()
        return (0 until raw.length()).mapNotNull { index ->
            val item = raw.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").trim().takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val url = item.optString("url").trim().takeIf {
                it.startsWith("https://") || it.startsWith("http://")
            } ?: return@mapNotNull null
            ThemeBackground(
                id = id,
                label = item.optString("label").trim().ifBlank { "Fundo personalizado" },
                url = url,
                isActive = item.optBoolean("isActive", false),
                startDate = normalizePersistedThemeBackgroundDate(item.optString("startDate")),
                endDate = normalizePersistedThemeBackgroundDate(item.optString("endDate")),
                imageScale = item.optDouble("imageScale", 1.0).toFloat().coerceIn(0.5f, 3f),
                imageOffsetX = item.optDouble("imageOffsetX", 0.0).toFloat().coerceIn(-1f, 1f),
                imageOffsetY = item.optDouble("imageOffsetY", 0.0).toFloat().coerceIn(-1f, 1f),
                imageStretchX = item.optDouble("imageStretchX", 1.0).toFloat().coerceIn(0.5f, 2.5f),
                imageStretchY = item.optDouble("imageStretchY", 1.0).toFloat().coerceIn(0.5f, 2.5f)
            )
        }
    }

    private fun parseThemeBackgroundsJson(raw: org.json.JSONObject?): Map<String, List<ThemeBackground>> {
        if (raw == null) return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val array = raw.optJSONArray(themeKey) ?: return@mapNotNull null
            val items = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").trim().takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val url = item.optString("url").trim().takeIf {
                    it.startsWith("https://") || it.startsWith("http://")
                } ?: return@mapNotNull null
                ThemeBackground(
                    id = id,
                    label = item.optString("label").trim().ifBlank { "Fundo personalizado" },
                    url = url,
                    isActive = item.optBoolean("isActive", false),
                    startDate = normalizePersistedThemeBackgroundDate(item.optString("startDate")),
                    endDate = normalizePersistedThemeBackgroundDate(item.optString("endDate")),
                    imageScale = item.optDouble("imageScale", 1.0).toFloat().coerceIn(0.5f, 3f),
                    imageOffsetX = item.optDouble("imageOffsetX", 0.0).toFloat().coerceIn(-1f, 1f),
                    imageOffsetY = item.optDouble("imageOffsetY", 0.0).toFloat().coerceIn(-1f, 1f),
                    imageStretchX = item.optDouble("imageStretchX", 1.0).toFloat().coerceIn(0.5f, 2.5f),
                    imageStretchY = item.optDouble("imageStretchY", 1.0).toFloat().coerceIn(0.5f, 2.5f)
                )
            }
            if (items.isEmpty()) null else themeKey to items
        }.toMap()
    }

    private fun parseCardBackgrounds(value: Any?): Map<String, String> {
        val raw = value as? Map<*, *> ?: return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val url = (raw[themeKey] as? String)?.trim()?.take(2048)
            if (url?.startsWith("https://") == true) themeKey to url else null
        }.toMap()
    }

    private fun parseCardBackgroundsJson(raw: org.json.JSONObject?): Map<String, String> {
        if (raw == null) return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val url = raw.optString(themeKey).trim().take(2048)
            if (url.startsWith("https://")) themeKey to url else null
        }.toMap()
    }

    private fun parseCardBackgroundSchedules(value: Any?): Map<String, ThemeBackground> {
        val raw = value as? Map<*, *> ?: return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val item = raw[themeKey] as? Map<*, *> ?: return@mapNotNull null
            val url = (item["url"] as? String)?.trim()?.take(2048)
                ?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val startDate = ThemeBackground.normalizeDate(item["startDate"] as? String)
                ?: return@mapNotNull null
            val endDate = ThemeBackground.normalizeDate(item["endDate"] as? String)
            if (endDate != null && endDate < startDate) return@mapNotNull null
            themeKey to ThemeBackground(
                id = "card-$themeKey",
                label = (item["label"] as? String)?.trim()?.take(80).orEmpty().ifBlank { "Fundo do cartão" },
                url = url,
                isActive = item["isActive"] as? Boolean ?: true,
                startDate = startDate,
                endDate = endDate
            )
        }.toMap()
    }

    private fun parseCardBackgroundSchedulesJson(raw: org.json.JSONObject?): Map<String, ThemeBackground> {
        if (raw == null) return emptyMap()
        return SupportedThemeKeys.mapNotNull { themeKey ->
            val item = raw.optJSONObject(themeKey) ?: return@mapNotNull null
            val url = item.optString("url").trim().take(2048)
                .takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val startDate = normalizePersistedThemeBackgroundDate(item.optString("startDate"))
                ?: return@mapNotNull null
            val endDate = normalizePersistedThemeBackgroundDate(item.optString("endDate"))
            if (endDate != null && endDate < startDate) return@mapNotNull null
            themeKey to ThemeBackground(
                id = "card-$themeKey",
                label = item.optString("label").trim().take(80).ifBlank { "Fundo do cartão" },
                url = url,
                isActive = item.optBoolean("isActive", true),
                startDate = startDate,
                endDate = endDate
            )
        }.toMap()
    }

    private fun parseOfferBannersJson(raw: org.json.JSONObject?): Map<String, List<ThemeBackground>> {
        if (raw == null) return emptyMap()
        return SupportedOfferBannerKeys.mapNotNull { offerKey ->
            val items = parseConsultationBackgroundsJson(raw.optJSONArray(offerKey))
            if (items.isEmpty()) null else offerKey to items
        }.toMap()
    }

    fun observeNotificationSettings(): Flow<NotificationSettings> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(NotificationSettings())
            close()
            return@callbackFlow
        }

        val registration = FirebaseFirestore.getInstance()
            .collection("config")
            .document("appSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Erro ao observar notificações", error)
                    return@addSnapshotListener
                }
                trySend(
                    NotificationSettings(
                        enabled = snapshot?.getBoolean("notificationsEnabled") ?: true,
                        productAddedEnabled = snapshot?.getBoolean("notificationsProductAddedEnabled") ?: true,
                        codeChangedEnabled = snapshot?.getBoolean("notificationsCodeChangedEnabled") ?: true,
                        suggestionFixedEnabled = snapshot?.getBoolean("notificationsSuggestionFixedEnabled") ?: true,
                        appUpdateEnabled = snapshot?.getBoolean("notificationsAppUpdateEnabled") ?: true,
                        promotionUpdatedEnabled = snapshot?.getBoolean("notificationsPromotionUpdatedEnabled") ?: true
                    )
                )
            }
        awaitClose { registration.remove() }
    }

    suspend fun getNotificationSettings(): NotificationSettings =
        getNotificationSettingsOrNull() ?: NotificationSettings()

    suspend fun getNotificationSettingsOrNull(): NotificationSettings? {
        if (!isFirebaseConfigured()) return null
        return try {
            val snapshot = FirebaseFirestore.getInstance()
                .collection("config")
                .document("appSettings")
                .get()
                .await()
            NotificationSettings(
                enabled = snapshot.getBoolean("notificationsEnabled") ?: true,
                productAddedEnabled = snapshot.getBoolean("notificationsProductAddedEnabled") ?: true,
                codeChangedEnabled = snapshot.getBoolean("notificationsCodeChangedEnabled") ?: true,
                suggestionFixedEnabled = snapshot.getBoolean("notificationsSuggestionFixedEnabled") ?: true,
                appUpdateEnabled = snapshot.getBoolean("notificationsAppUpdateEnabled") ?: true,
                promotionUpdatedEnabled = snapshot.getBoolean("notificationsPromotionUpdatedEnabled") ?: true
            )
        } catch (e: Exception) {
            Log.e("FirebaseService", "Erro ao ler política de notificações", e)
            null
        }
    }

    suspend fun saveNotificationSettings(settings: NotificationSettings): Boolean {
        if (!prepareManagementWrite("publicar a política de notificações")) return false
        return try {
            FirebaseFirestore.getInstance()
                .collection("config")
                .document("appSettings")
                .set(
                    mapOf(
                        "notificationsEnabled" to settings.enabled,
                        "notificationsProductAddedEnabled" to settings.productAddedEnabled,
                        "notificationsCodeChangedEnabled" to settings.codeChangedEnabled,
                        "notificationsSuggestionFixedEnabled" to settings.suggestionFixedEnabled,
                        "notificationsAppUpdateEnabled" to settings.appUpdateEnabled,
                        "notificationsPromotionUpdatedEnabled" to settings.promotionUpdatedEnabled
                    ),
                    com.google.firebase.firestore.SetOptions.merge()
                )
                .await()
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao salvar política de notificações", e)
            false
        }
    }

    fun observeCategories(): Flow<List<CategoryDefinition>> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(CategoryDefinition.defaults)
            close()
            return@callbackFlow
        }

        val firestore = FirebaseFirestore.getInstance()
        val registration = firestore.collection("config").document("appSettings")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Erro ao observar categorias", error)
                    return@addSnapshotListener
                }

                val rawCategories = snapshot?.get("categories") as? List<*> ?: emptyList<Any?>()
                val parsed = rawCategories.mapNotNull { raw ->
                    val map = raw as? Map<*, *> ?: return@mapNotNull null
                    val id = map["id"] as? String ?: return@mapNotNull null
                    val name = map["name"] as? String ?: return@mapNotNull null
                    if (name.isBlank()) return@mapNotNull null
                    CategoryDefinition(
                        id = id,
                        name = name.trim(),
                        displayOrder = (map["displayOrder"] as? Number)?.toInt() ?: 0,
                        isActive = map["isActive"] as? Boolean ?: true
                    )
                }.sortedWith(compareBy<CategoryDefinition> { it.displayOrder }.thenBy { it.name })

                trySend(parsed.ifEmpty { CategoryDefinition.defaults })
            }

        awaitClose { registration.remove() }
    }

    suspend fun saveCategories(categories: List<CategoryDefinition>): Boolean {
        if (!prepareManagementWrite("salvar as categorias")) return false
        val normalized = categories
            .filter { it.name.isNotBlank() }
            .mapIndexed { index, category ->
                mapOf(
                    "id" to category.id,
                    "name" to category.name.trim(),
                    "displayOrder" to index,
                    "isActive" to category.isActive
                )
            }
        if (normalized.isEmpty()) {
            lastError = "Mantenha pelo menos uma categoria válida."
            return false
        }
        return try {
            FirebaseFirestore.getInstance()
                .collection("config")
                .document("appSettings")
                .set(
                    mapOf("categories" to normalized),
                    com.google.firebase.firestore.SetOptions.merge()
                )
                .await()
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao salvar categorias", e)
            false
        }
    }

    suspend fun renameProductsCategory(oldName: String, newName: String): Boolean {
        if (!isFirebaseConfigured() || !hasManagementAccess()) return false
        if (oldName.trim().equals(newName.trim(), ignoreCase = true)) return true
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val products = firestore.collection("products")
                .whereEqualTo("category", oldName.trim())
                .get()
                .await()
            products.documents.chunked(450).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { document ->
                    batch.update(document.reference, "category", newName.trim())
                }
                batch.commit().await()
            }
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao renomear categoria nos produtos", e)
            false
        }
    }

    suspend fun updateProductsCategory(codes: List<String>, category: String): Boolean {
        if (!isFirebaseConfigured() || !hasManagementAccess() || codes.isEmpty() || category.isBlank()) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            codes.map { it.trim() }.filter { it.isNotBlank() }.distinct().chunked(450).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { code ->
                    batch.update(firestore.collection("products").document(code), "category", category.trim())
                }
                batch.commit().await()
            }
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao alterar categorias em lote", e)
            false
        }
    }

    suspend fun deleteProducts(codes: List<String>): Boolean {
        if (!isFirebaseConfigured() || !hasManagementAccess() || codes.isEmpty()) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            codes.map { it.trim() }.filter { it.isNotBlank() }.distinct().chunked(450).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { code ->
                    batch.delete(firestore.collection("products").document(code))
                }
                batch.commit().await()
            }
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao excluir produtos em lote", e)
            false
        }
    }

    suspend fun saveProductsBatch(products: List<com.example.data.Product>): Boolean {
        if (!isFirebaseConfigured() || !hasManagementAccess() || products.isEmpty()) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            products.chunked(450).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { product ->
                    batch.set(
                        firestore.collection("products").document(product.code),
                        mapOf(
                            "code" to product.code,
                            "name" to product.name,
                            "searchName" to product.searchName,
                            "category" to product.category,
                            "unit" to product.unit,
                            "imageUrl" to product.imageUrl,
                            "searchCount" to product.searchCount,
                            "timestamp" to System.currentTimeMillis()
                        )
                    )
                }
                batch.commit().await()
            }
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Erro ao importar produtos em lote", e)
            false
        }
    }


    suspend fun syncAllDynamicTabs(tabs: List<com.example.data.DynamicTab>): Boolean {
        if (!prepareManagementWrite("publicar as abas")) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            val batch = firestore.batch()
            tabs.forEach { tab ->
                val docRef = firestore.collection("dynamic_tabs").document(tab.id.toString())
                batch.set(docRef, mapOf(
                    "id" to tab.id,
                    "title" to tab.title,
                    "type" to tab.type,
                    "content" to tab.content,
                    "displayOrder" to tab.displayOrder
                ))
            }
            batch.commit().await()
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Error syncing dynamic tabs", e)
            false
        }
    }

    suspend fun deleteDynamicTab(tab: com.example.data.DynamicTab): Boolean {
        if (!prepareManagementWrite("excluir a aba")) return false
        return try {
            val firestore = FirebaseFirestore.getInstance()
            firestore.collection("dynamic_tabs").document(tab.id.toString())
                .delete().await()
            true
        } catch (e: Exception) {
            lastError = e.message
            Log.e("FirebaseService", "Error deleting dynamic tab", e)
            false
        }
    }

    suspend fun submitSuggestion(text: String, installationId: String): Boolean {
        val cleanText = text.trim()
        if (cleanText.isBlank() || !isFirebaseConfigured()) return false
        return try {
            val authUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            val submittedBy = authUser?.email ?: "Usuário do aplicativo"
            val submittedByUid = authUser?.uid.orEmpty()
            val suggestionRef = FirebaseFirestore.getInstance().collection("suggestions").document()
            suggestionRef.set(mapOf(
                "text" to cleanText,
                "submittedBy" to submittedBy,
                "submittedByUid" to submittedByUid,
                "installationId" to installationId,
                "appVersion" to BuildConfig.VERSION_NAME,
                "createdAt" to System.currentTimeMillis(),
                "status" to ProductSuggestion.STATUS_PENDING
            )).await()
            Log.d("FirebaseService", "Sugestão enviada: ${suggestionRef.id}")
            true
        } catch (e: Exception) {
            Log.e("FirebaseService", "Erro ao enviar sugestão", e)
            false
        }
    }

    fun observeSuggestions(): Flow<List<ProductSuggestion>> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = FirebaseFirestore.getInstance()
            .collection("suggestions")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Erro ao observar sugestões", error)
                    return@addSnapshotListener
                }
                val suggestions = snapshot?.documents?.map { doc ->
                    ProductSuggestion(
                        id = doc.id,
                        text = doc.getString("text") ?: "",
                        submittedBy = doc.getString("submittedBy") ?: "Usuário do aplicativo",
                        submittedByUid = doc.getString("submittedByUid") ?: "",
                        appVersion = doc.getString("appVersion") ?: "",
                        createdAt = doc.getLong("createdAt") ?: 0L,
                        status = doc.getString("status") ?: ProductSuggestion.STATUS_PENDING
                    )
                }.orEmpty()
                trySend(suggestions)
            }
        awaitClose { registration.remove() }
    }

    fun observePublicSuggestions(): Flow<List<ProductSuggestion>> = callbackFlow {
        if (!isFirebaseConfigured()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = FirebaseFirestore.getInstance()
            .collection("suggestions")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Erro ao observar histórico público de sugestões", error)
                    return@addSnapshotListener
                }
                val suggestions = snapshot?.documents?.map { doc ->
                    ProductSuggestion(
                        id = doc.id,
                        text = doc.getString("text") ?: "",
                        createdAt = doc.getLong("createdAt") ?: 0L,
                        status = doc.getString("status") ?: ProductSuggestion.STATUS_PENDING
                    )
                }.orEmpty()
                trySend(suggestions)
            }
        awaitClose { registration.remove() }
    }

    fun observeUserSuggestions(installationId: String): Flow<List<ProductSuggestion>> = callbackFlow {
        val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        if (!isFirebaseConfigured() || (uid.isNullOrBlank() && installationId.isBlank())) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val suggestionsQuery = FirebaseFirestore.getInstance()
            .collection("suggestions")
            .let { collection ->
                if (!uid.isNullOrBlank()) {
                    collection.whereEqualTo("submittedByUid", uid)
                } else {
                    collection.whereEqualTo("installationId", installationId)
                }
            }
        val registration = suggestionsQuery.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e("FirebaseService", "Erro ao observar sugestões do usuário", error)
                return@addSnapshotListener
            }
            val suggestions = snapshot?.documents?.map { doc ->
                ProductSuggestion(
                    id = doc.id,
                    text = doc.getString("text") ?: "",
                    submittedBy = doc.getString("submittedBy") ?: "Usuário do aplicativo",
                    submittedByUid = doc.getString("submittedByUid") ?: "",
                    installationId = doc.getString("installationId") ?: "",
                    appVersion = doc.getString("appVersion") ?: "",
                    createdAt = doc.getLong("createdAt") ?: 0L,
                    status = doc.getString("status") ?: ProductSuggestion.STATUS_PENDING
                )
            }.orEmpty().sortedByDescending { it.createdAt }
            trySend(suggestions)
        }
        awaitClose { registration.remove() }
    }

    suspend fun deleteSuggestion(id: String, installationId: String): Boolean {
        if (id.isBlank() || !isFirebaseConfigured()) return false
        return try {
            val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            val ref = FirebaseFirestore.getInstance().collection("suggestions").document(id)
            val snapshot = ref.get().await()
            val ownerMatches = if (!uid.isNullOrBlank()) {
                snapshot.getString("submittedByUid") == uid
            } else {
                snapshot.getString("installationId") == installationId
            }
            if (!snapshot.exists() || !ownerMatches || snapshot.getString("status") != ProductSuggestion.STATUS_FIXED) {
                Log.w("FirebaseService", "Exclusão de sugestão rejeitada: $id")
                return false
            }
            ref.delete().await()
            true
        } catch (e: Exception) {
            Log.e("FirebaseService", "Erro ao excluir sugestão: $id", e)
            false
        }
    }

    suspend fun updateSuggestionStatus(id: String, status: String): Boolean {
        if (id.isBlank() || status !in setOf(ProductSuggestion.STATUS_PENDING, ProductSuggestion.STATUS_FIXED) || !isFirebaseConfigured()) return false
        return try {
            val suggestionRef = FirebaseFirestore.getInstance().collection("suggestions").document(id)
            val previous = suggestionRef.get().await()
            val previousStatus = previous.getString("status") ?: ProductSuggestion.STATUS_PENDING
            suggestionRef.update("status", status).await()
            if (status == ProductSuggestion.STATUS_FIXED && previousStatus != ProductSuggestion.STATUS_FIXED) {
                val installationId = previous.getString("installationId").orEmpty()
                val topic = com.example.util.FcmTopicSubscription.suggestionTopicForInstallation(installationId)
                publishSuggestionFixedEvent(topic, previous.getString("text").orEmpty())
            }
            true
        } catch (e: Exception) {
            Log.e("FirebaseService", "Erro ao atualizar status da sugestão: $id", e)
            false
        }
    }

    fun observeDynamicTabs(): Flow<List<com.example.data.DynamicTab>> = callbackFlow {
        if (!isFirebaseConfigured()) {
            close()
            return@callbackFlow
        }
        val firestore = FirebaseFirestore.getInstance()
        val registration = firestore.collection("dynamic_tabs")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirebaseService", "Error in observeProducts", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val tabs = snapshot.documents.mapNotNull { doc ->
                        val id = doc.getLong("id")?.toInt() ?: return@mapNotNull null
                        val title = doc.getString("title") ?: ""
                        val type = doc.getString("type") ?: ""
                        val content = doc.getString("content") ?: ""
                        val displayOrder = doc.getLong("displayOrder")?.toInt() ?: 0
                        com.example.data.DynamicTab(
                            id = id,
                            title = title,
                            type = type,
                            content = content,
                            displayOrder = displayOrder
                        )
                    }
                    trySend(tabs)
                }
            }
        awaitClose { registration.remove() }
    }
}
