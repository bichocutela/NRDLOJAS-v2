package com.example.data.promotions

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class NewStoreEanImageRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val varandaCode = "5000267171432"
    private val ciaShort = "85156018017"
    private val ciaPadded = "0$ciaShort"
    private val varandaPhoto = "https://varanda.vteximg.com.br/arquivos/ids/172895/product.jpg"
    private val ciaPhoto = "https://images.tcdn.com.br/img/img_prod/1306234/product.jpg"

    @Before fun clear() {
        context.getSharedPreferences("structured_ean_images_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun repository(handler: (Request) -> Pair<Request, String>): StructuredEanImageRepository =
        StructuredEanImageRepository(context, OkHttpClient.Builder().addInterceptor { chain ->
            val (request, body) = handler(chain.request())
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(body.toResponseBody("text/html; charset=UTF-8".toMediaType())).build()
        }.build())

    private fun product(ean: String, photo: String = ciaPhoto) =
        """<script type="application/ld+json">{"@type":"Product","gtin":"$ean","image":"$photo"}</script>"""

    @Test fun varandaUsesExactVtexSkuAndOnlyItsOwnImages() = runBlocking {
        val requestCodes = mutableListOf<String?>()
        val lookup = repository { req ->
            assertEquals("www.varanda.com.br", req.url.host)
            assertEquals("/api/catalog_system/pub/products/search", req.url.encodedPath)
            val query = req.url.queryParameter("fq")
            requestCodes += query
            val wrong = """{"ean":"5000267096261","images":[{"imageUrl":"$varandaPhoto?wrong=1"}]}"""
            val right = """{"ean":"$varandaCode","images":[{"imageUrl":"$varandaPhoto"}]}"""
            req to if (query == "alternateIds_Ean:$varandaCode") """[{"items":[$wrong,$right]}]""" else "[]"
        }
        assertEquals(varandaPhoto, lookup.lookup("varanda", "0$varandaCode").url)
        assertEquals(listOf("alternateIds_Ean:0$varandaCode", "alternateIds_Ean:$varandaCode"), requestCodes)
        clear()
        val otherShop = repository { req ->
            req to """[{"items":[{"ean":"$varandaCode","images":[{"imageUrl":"https://other.vteximg.com.br/arquivos/ids/172895/product.jpg"}]}]}]"""
        }
        assertNull(otherShop.lookup("varanda", varandaCode).url)
    }

    @Test fun ciaUsesCatalogLinksAndVerifiesExactUpcOnDetailPage() = runBlocking {
        val requests = mutableListOf<String>()
        val lookup = repository { req ->
            requests += req.url.encodedPath + (req.url.queryParameter("palavra_busca") ?: "")
            req to when (req.url.encodedPath) {
                "/loja/busca.php" -> {
                    assertEquals("1306234", req.url.queryParameter("loja"))
                    if (req.url.queryParameter("palavra_busca") != ciaShort) {
                        return@repository req.newBuilder().url("https://www.ciadowhisky.com.br/sem-resultados-na-busca").build() to "not found"
                    }
                    """<a class="product-info" href="/outside">promo</a><ul class="list-product flex">
                        <a class="product-info" href="https://example.com/foreign">bad</a>
                        <a class="product-info" href="/garrafa-750">750 ml</a>
                        <a href="https://www.ciawhisky.com.br/miniatura-50" class="product-info">50 ml</a></ul>"""
                }
                "/garrafa-750" -> product("85156875009", "$ciaPhoto?wrong=1")
                "/miniatura-50" -> product(ciaShort)
                else -> error("Unexpected request: ${req.url}")
            }
        }
        assertEquals(ciaPhoto, lookup.lookup("ciawhisky", ciaPadded).url)
        assertEquals(listOf("/loja/busca.php$ciaPadded", "/loja/busca.php$ciaShort", "/garrafa-750", "/miniatura-50"), requests)
        assertEquals(ciaPhoto, lookup.lookup("ciawhisky", ciaPadded).url)
        assertEquals(4, requests.size)
    }

    @Test fun ciaRejectsOtherCatalogTenantsAndDifferentPackaging() {
        assertNull(StructuredEanImageRepository.exactImage(product(ciaShort, "https://images.tcdn.com.br/img/img_prod/999999/product.jpg"), ciaPadded, "ciawhisky"))
        assertNull(StructuredEanImageRepository.exactImage(product("85156875009"), ciaPadded, "ciawhisky"))
        assertEquals(ciaPhoto, StructuredEanImageRepository.exactImage(product(ciaShort), ciaPadded, "ciawhisky"))
    }
}
