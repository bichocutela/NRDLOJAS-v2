package com.example.data.promotions

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Public product pages only. A search hit never proves the EAN of its photo. */
internal class StructuredEanImageRepository(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build(),
    private val now: () -> Long = System::currentTimeMillis
) {
    private val imageDirectory = java.io.File(context.applicationContext.cacheDir, "verified_cosmos_images")
    private val cache = context.applicationContext.getSharedPreferences("structured_ean_images_v1", Context.MODE_PRIVATE)
    private val locks = Array(32) { Mutex() }
    private val slots = Semaphore(2)
    private val unavailableUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
    // An invalid raster on one EAN is not proof that the provider is down.
    private class InvalidProductImageException(message: String) : IOException(message)

    // Raia's previous cache could retain a false miss for seven days.
    private fun cacheKey(source: String, code: String) = when (source) {
        "mercadolivre" -> "$source:$code"
        "raia" -> "gtin-v2:$source:$code"
        else -> "gtin:$source:$code"
    }

    /** A URL can expire or become unreadable after the catalog lookup succeeded. */
    suspend fun markUndisplayable(source: String, ean: String, url: String): Long? = withContext(Dispatchers.IO) {
        val key = cacheKey(source, ean.trim())
        locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            val entry = cache.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?: return@withLock null
            if (entry.optString("url") != url) {
                return@withLock entry.optLong("retryAt").takeIf { it > now() }
            }
            val retry = now() + 300_000L
            cache.edit().putString(key, JSONObject().put("url", "").put("expires", retry)
                .put("retryAt", retry).put("rejectedUrl", url).toString()).apply()
            retry
        }
    }

    suspend fun lookup(source: String, ean: String?): PromofarmaImageRepository.Lookup = withContext(Dispatchers.IO) {
        val code = ean?.trim().orEmpty()
        val codes = if (source == "mercadolivre") listOf(code).filter(Gtin::valid)
            else Gtin.photoCodes(code, includeLegacyUpc = source in setOf("cosmos", "ciawhisky"))
        if (source !in listOf("raia", "mercadolivre", "cosmos", "carone", "mateus", "varanda", "ciawhisky") || codes.isEmpty()) return@withContext PromofarmaImageRepository.Lookup(null)
        // Recheck misses from before the GTIN lookup change. Mercado Livre is unchanged.
        val key = cacheKey(source, code)
        locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
            val entry = cache.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (entry != null && entry.optLong("expires") > now()) {
                var cachedUrl = entry.optString("url").takeIf { it.isNotBlank() }
                if (source == "cosmos" && cachedUrl != null) {
                    val old = android.net.Uri.parse(cachedUrl).path?.let { java.io.File(it) }
                    if (old != null && !old.isFile && VerifiedImageDiskBudget.isManagedName(old.name)) {
                        val relocated = java.io.File(imageDirectory, old.name)
                        if (relocated.isFile) {
                            cachedUrl = android.net.Uri.fromFile(relocated).toString()
                            entry.put("url", cachedUrl)
                            cache.edit().putString(key, entry.toString()).apply()
                        }
                    }
                }
                if (source != "cosmos" || cachedUrl == null ||
                    android.net.Uri.parse(cachedUrl).path?.let { java.io.File(it).isFile } == true) {
                    if (source == "cosmos" && cachedUrl != null) android.net.Uri.parse(cachedUrl).path?.let { VerifiedImageDiskBudget.touch(java.io.File(it), now()) }
                    return@withLock PromofarmaImageRepository.Lookup(cachedUrl, entry.optLong("retryAt").takeIf { it > 0 })
                }
            }
            unavailableUntil[source]?.takeIf { it > now() }?.let { return@withLock PromofarmaImageRepository.Lookup(null, it) }
            val rejected = entry?.optString("rejectedUrl")?.takeIf { it.isNotBlank() }
            var transient = false
            val image = try { slots.withPermit { codes.firstNotNullOfOrNull { fetch(source, it, rejected) } } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: InvalidProductImageException) { transient = true; null }
                catch (_: Exception) { transient = true; unavailableUntil[source] = now() + 300_000; null }
            val until = now() + when { transient -> 300_000L; image == null -> if (source in setOf("cosmos", "raia")) 86_400_000L else 7 * 86_400_000L; else -> 30 * 86_400_000L }
            cache.edit().putString(key, JSONObject().put("url", image.orEmpty()).put("expires", until)
                .put("retryAt", if (transient) until else 0)
                .put("rejectedUrl", if (image == null) rejected.orEmpty() else "").toString()).apply()
            PromofarmaImageRepository.Lookup(image, until.takeIf { transient })
        }
    }

    private fun page(url: String, source: String): String? {
        client.newCall(Request.Builder().url(url).header("Accept", "text/html")
            .header("User-Agent", "Mozilla/5.0 (compatible; NRDProductImages/1.0)").build()).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("Product source unavailable")
            val target = response.request.url
            if (target.scheme != "https" || !allowedPage(source, target.host)) throw IOException("Unexpected redirect")
            if (source == "ciawhisky" && target.encodedPath == "/sem-resultados-na-busca") return null
            if (source == "mercadolivre" && target.encodedPath.startsWith("/gz/account-verification"))
                throw IOException("Product source requires verification")
            val body = response.body ?: throw IOException("Empty page")
            // Bound page memory; blocked or truncated pages are retried, not cached as misses.
            val bytes = boundedBytes(body)
            return bytes.toString(body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
        }
    }

    private fun catalogResponse(request: Request): String? {
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("Product catalog unavailable")
            val target = response.request.url
            if (target.scheme != "https" || target.host != request.url.host) throw IOException("Unexpected catalog redirect")
            return boundedBytes(response.body ?: throw IOException("Empty catalog")).toString(Charsets.UTF_8)
        }
    }

    private fun catalogImage(value: String, source: String): String? {
        val url = value.toHttpUrlOrNull() ?: return null
        if (url.scheme != "https" || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        val valid = when (source) {
            "carone" -> url.host in setOf("tezegw.vteximg.com.br", "tezegw.vtexassets.com") && url.encodedPath.startsWith("/arquivos/ids/")
            "varanda" -> url.host in setOf("varanda.vteximg.com.br", "varanda.vtexassets.com") && url.encodedPath.startsWith("/arquivos/ids/")
            "mateus" -> url.host == "ik.imagekit.io" && url.encodedPath.startsWith("/glm5kjz1tud/products/")
            else -> false
        }
        return url.toString().takeIf { valid }
    }

    private fun vtexImage(ean: String, source: String): String? {
        val host = if (source == "varanda") "www.varanda.com.br" else "www.carone.com.br"
        val url = "https://$host/api/catalog_system/pub/products/search".toHttpUrl().newBuilder()
            .addQueryParameter("fq", "alternateIds_Ean:$ean").build()
        val raw = catalogResponse(Request.Builder().url(url).header("Accept", "application/json").build()) ?: return null
        val products = JSONArray(raw)
        val matching = mutableListOf<JSONObject>()
        for (p in 0 until products.length()) {
            val items = products.optJSONObject(p)?.optJSONArray("items") ?: continue
            for (i in 0 until items.length()) {
                items.optJSONObject(i)?.takeIf { Gtin.samePhotoCode(ean, it.optString("ean")) }?.let(matching::add)
            }
        }
        val images = matching.singleOrNull()?.optJSONArray("images") ?: return null
        return (0 until images.length()).firstNotNullOfOrNull { index ->
            catalogImage(images.optJSONObject(index)?.optString("imageUrl").orEmpty(), source)
        }
    }

    private fun mateusImage(ean: String): String? {
        val body = JSONObject().put("facets", JSONArray()).put("params", "query=$ean&hitsPerPage=10&page=0")
            .put("index", "SHOWCASE_catalog_product_api_index_PROD").put("service", "meilisearch")
            .toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("https://app.mateusmais.com.br/api/products/internal/v1/service/")
            .header("Accept", "application/json").post(body).build()
        val raw = catalogResponse(request) ?: return null
        val hits = JSONObject(raw).optJSONArray("hits") ?: throw IOException("Invalid product catalog")
        val images = mutableListOf<okhttp3.HttpUrl>()
        for (i in 0 until hits.length()) {
            val product = hits.optJSONObject(i) ?: continue
            // Search is fuzzy: even a numeric query can return different barcodes.
            if (!Gtin.samePhotoCode(ean, product.optString("barcode"))) continue
            catalogImage(product.optString("image"), "mateus")?.toHttpUrlOrNull()?.let(images::add)
        }
        // Stores can return the same exact image with different cache-busting versions.
        // Only collapse those versions; different paths or other parameters remain ambiguous.
        val matches = images.groupBy { it.newBuilder().removeAllQueryParameters("v").build() }
            .values.singleOrNull() ?: return null
        return matches.maxByOrNull { it.queryParameter("v")?.toLongOrNull() ?: Long.MIN_VALUE }?.toString()
    }

    private fun cosmosImage(ean: String): String? {
        val url = "https://cdn-cosmos.bluesoft.com.br/products/$ean"
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful || response.request.url.toString() != url) throw IOException("Image source unavailable")
            val body = response.body ?: throw IOException("Empty image")
            val bytes = boundedBytes(body)
            if (!rasterSignature(bytes)) throw InvalidProductImageException("Response is not a product image")
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..10000 || bounds.outHeight !in 1..10000) throw InvalidProductImageException("Invalid image")
            // Display the validated bytes, avoiding a second download with missing MIME metadata.
            if (!imageDirectory.isDirectory && !imageDirectory.mkdirs() && !imageDirectory.isDirectory) {
                throw IOException("Image cache unavailable")
            }
            val extension = when {
                bytes[0] == 0x89.toByte() -> "png"
                bytes[0] == 0xff.toByte() -> "jpg"
                String(bytes, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"
                else -> "webp"
            }
            val target = java.io.File(imageDirectory, "$ean.$extension")
            val temporary = java.io.File.createTempFile("ean-$ean-", ".tmp", imageDirectory)
            try {
                temporary.writeBytes(bytes)
                if (!temporary.renameTo(target)) throw IOException("Could not save verified image")
            } finally {
                temporary.delete()
            }
            VerifiedImageDiskBudget.touch(target, now())
            VerifiedImageDiskBudget.trim(imageDirectory, keep = target, now = now())
            return android.net.Uri.fromFile(target).toString()
        }
    }

    private fun rasterSignature(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val jpeg = bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
        val png = bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))
        val gif = String(bytes, 0, 6, Charsets.US_ASCII) in setOf("GIF87a", "GIF89a")
        val webp = String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        return jpeg || png || gif || webp
    }

    private fun boundedBytes(body: okhttp3.ResponseBody): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        val stream = body.byteStream()
        while (output.size() <= 2_000_000) {
            val read = stream.read(buffer, 0, minOf(buffer.size, 2_000_001 - output.size()))
            if (read < 0) break
            output.write(buffer, 0, read)
        }
        if (output.size() > 2_000_000) throw IOException("Product response too large")
        return output.toByteArray()
    }

    private fun ciaWhiskyImage(ean: String): String? {
        val source = "ciawhisky"
        val search = "https://www.ciadowhisky.com.br/loja/busca.php".toHttpUrl().newBuilder()
            .addQueryParameter("loja", "1306234").addQueryParameter("palavra_busca", ean).build()
        val html = page(search.toString(), source) ?: return null
        val catalog = ciaCatalog.find(html)?.groupValues?.get(1) ?: throw IOException("Unrecognized product search")
        val links = catalogAnchor.findAll(catalog).mapNotNull { match ->
            val attrs = match.groupValues[1]
            val classes = classAttribute.find(attrs)?.groupValues?.get(1)?.split(Regex("\\s+")).orEmpty()
            if ("product-info" !in classes) return@mapNotNull null
            val link = hrefAttribute.find(attrs)?.groupValues?.get(1)?.let(search::resolve) ?: return@mapNotNull null
            link.takeIf {
                it.scheme == "https" && allowedPage(source, it.host) && it.username.isEmpty() && it.password.isEmpty() &&
                    Regex("/[a-z0-9][a-z0-9-]*/?").matches(it.encodedPath)
            }?.toString()
        }.distinct().take(5).toList()
        if (links.size > 4) return null // Unexpectedly broad results: do not assume a winner.
        return links.mapNotNull { link -> page(link, source)?.let { exactImage(it, ean, source) } }
            .distinct().singleOrNull()
    }

    private fun fetch(source: String, ean: String, rejectedUrl: String?): String? {
        if (source == "cosmos") return cosmosImage(ean)
        if (source == "carone" || source == "varanda") return vtexImage(ean, source)
        if (source == "ciawhisky") return ciaWhiskyImage(ean)
        if (source == "mateus") return mateusImage(ean)
        val search = if (source == "raia") "https://www.drogaraia.com.br/search?w=$ean"
            else "https://lista.mercadolivre.com.br/$ean"
        val html = page(search, source) ?: return null
        val direct = exactImage(html, ean, source)
        if (source != "raia") {
            if (direct != null) return direct
            val links = marketLinks(html)
            if (links.isEmpty()) throw IOException("No verifiable search response")
            for (link in links.take(4)) {
                val detail = page(link, source) ?: continue
                exactImage(detail, ean, source)?.let { return it }
            }
            return null
        }
        if (direct != null && direct != rejectedUrl) return direct
        // More than four candidates may be returned even for an exact EAN search.
        // Prefer an alternate verified image after the previous URL failed to display.
        var previous = direct
        val links = raiaLinks(html)
        for (link in links.take(8)) {
            val detail = page(link, source) ?: continue
            val found = exactImage(detail, ean, source) ?: continue
            if (found != rejectedUrl) return found
            previous = found
        }
        // A temporary CDN failure is not proof the exact product disappeared.
        if (previous != null) return previous
        if (links.size > 8) throw IOException("Incomplete product search")
        return null
    }

    companion object {
        private val ciaCatalog = Regex(
            """<ul\b[^>]*class=["'][^"']*\blist-product\b[^"']*["'][^>]*>(.*?)</ul\s*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val catalogAnchor = Regex("""<a\b([^>]+)>""", RegexOption.IGNORE_CASE)
        private val classAttribute = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val hrefAttribute = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        @Volatile private var instance: StructuredEanImageRepository? = null
        fun get(context: Context): StructuredEanImageRepository = instance ?: synchronized(this) {
            instance ?: StructuredEanImageRepository(context).also { instance = it }
        }
        private fun allowedPage(source: String, host: String) = when (source) {
            "raia" -> host == "www.drogaraia.com.br"
            "ciawhisky" -> host in setOf("www.ciadowhisky.com.br", "www.ciawhisky.com.br")
            "mercadolivre" -> host in setOf("www.mercadolivre.com.br", "produto.mercadolivre.com.br", "lista.mercadolivre.com.br")
            else -> false
        }
        private fun safeImage(value: String, source: String): String? {
            val url = value.toHttpUrlOrNull() ?: return null
            if (source == "ciawhisky") {
                return url.takeIf {
                    it.scheme == "https" && it.host == "images.tcdn.com.br" &&
                        it.encodedPath.startsWith("/img/img_prod/1306234/") &&
                        it.username.isEmpty() && it.password.isEmpty()
                }?.toString()
            }
            val hosts = if (source == "raia") setOf("product-data.raiadrogasil.io", "img.drogaraia.com.br", "img.drogasil.com.br")
                else setOf("http2.mlstatic.com")
            return url.takeIf { it.scheme == "https" && it.host in hosts && it.username.isEmpty() && it.password.isEmpty() }?.toString()
        }
        internal fun exactImage(html: String, ean: String, source: String): String? {
            if (!Gtin.validPhotoCode(ean)) return null
            val results = mutableSetOf<String>()
            fun visit(node: Any?) {
                when (node) {
                    is JSONArray -> for (i in 0 until node.length()) visit(node.opt(i))
                    is JSONObject -> {
                        val type = node.opt("@type")
                        val product = type == "Product" || (type is JSONArray && (0 until type.length()).any { type.optString(it) == "Product" })
                        if (product && listOf("gtin", "gtin8", "gtin12", "gtin13", "gtin14", "ean").any {
                                val actual = node.optString(it).trim()
                                if (source == "mercadolivre") actual == ean
                                else Gtin.samePhotoCode(ean, actual)
                            }) {
                            fun image(value: Any?) {
                                when (value) {
                                    is String -> safeImage(value, source)?.let(results::add)
                                    is JSONObject -> image(value.opt("url") ?: value.opt("contentUrl"))
                                    is JSONArray -> if (value.length() > 0) image(value.opt(0))
                                }
                            }
                            image(node.opt("image"))
                        }
                        visit(node.opt("@graph"))
                        if (node.optString("@type") == "ItemList") visit(node.opt("itemListElement"))
                        if (node.optString("@type") == "ListItem") visit(node.opt("item"))
                    }
                }
            }
            Regex("<script\\b[^>]*type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .findAll(html).forEach { match -> runCatching { visit(JSONTokener(match.groupValues[1]).nextValue()) } }
            return results.singleOrNull()
        }
        private fun raiaLinks(html: String): List<String> {
            val raw = Regex("<script\\b[^>]*id\\s*=\\s*[\"']__NEXT_DATA__[\"'][^>]*>(.*?)</script>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1) ?: throw IOException("Unrecognized Raia search")
            val products = runCatching { JSONObject(raw).getJSONObject("props").getJSONObject("pageProps")
                .getJSONObject("pageProps").getJSONObject("results").getJSONArray("products") }.getOrNull()
                ?: throw IOException("Unrecognized Raia catalog")
            val links = (0 until products.length()).mapNotNull { i ->
                val candidate = products.optJSONObject(i)?.optString("url")?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                "https://www.drogaraia.com.br".toHttpUrl().resolve(candidate)
                    ?.takeIf { it.scheme == "https" && it.host == "www.drogaraia.com.br" &&
                        it.username.isEmpty() && it.password.isEmpty() && it.encodedPath.endsWith(".html") }?.toString()
            }.distinct()
            if (products.length() > 0 && links.isEmpty()) throw IOException("Raia catalog without recognizable links")
            return links
        }
        private fun marketLinks(html: String): List<String> = Regex("href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .findAll(html).mapNotNull { it.groupValues[1].replace("&amp;", "&").toHttpUrlOrNull() }
            .filter { allowedPage("mercadolivre", it.host) && Regex("MLB-?\\d+", RegexOption.IGNORE_CASE).containsMatchIn(it.encodedPath) }
            .map { it.toString() }.distinct().take(4).toList()
    }
}
