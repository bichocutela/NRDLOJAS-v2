package com.example.data.promotions

import android.app.Application
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class StoreProductImageRepositoryTest {
    private val session = "public-store-session-".repeat(4)
    private val photo = "8fde000e-da0b-48a2-bd13-4b5eb95f2be5.jpg"
    private fun client(handler: (Request) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val (status, body) = handler(request)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()
    private fun catalog(rows: String) = """{"data":{"produtos":[$rows]}}"""
    private fun row(code: String, image: String = photo) =
        """{"codigo_erp":"$code","produto_id":11599,"descricao":"Pão Francês 380g","imagem":"$image"}"""

    @Test fun exactCodeUsesOfficialPhotoAndConcurrentReadsShareLookup() = runBlocking {
        val requests = mutableListOf<Request>()
        val repository = StoreProductImageRepository(client { request ->
            requests += request
            200 to if (request.method == "POST") """{"data":"$session"}""" else catalog(row("250090"))
        })
        val urls = List(8) { async { repository.find("250090") } }.awaitAll()
        assertTrue(urls.all { it == "https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/$photo" })
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.url.host == "services.vipcommerce.com.br" })
        assertEquals("Bearer $session", requests.last().header("Authorization"))
    }

    @Test fun missingWrongCodeAmbiguousAndUnsafeImageStayHidden() = runBlocking {
        for (rows in listOf("", row("250702"), row("250090") + "," + row("250090"),
            row("250090", ""), row("250090", "../other.jpg"), row("250090", "null"))) {
            val repository = StoreProductImageRepository(client { request ->
                200 to if (request.method == "POST") """{"data":"$session"}""" else catalog(rows)
            })
            assertNull(repository.find("250090"))
        }
    }

    @Test fun leadingZeroesAreNotDiscardedAndInvalidCodesNeverRequest() = runBlocking {
        val paths = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            paths += request.url.encodedPath
            200 to if (request.method == "POST") """{"data":"$session"}""" else catalog(row("250090"))
        })
        assertNull(repository.find(""))
        assertNull(repository.find("../250090"))
        assertTrue(paths.isEmpty())
        assertNull(repository.find("0250090"))
        assertTrue(paths.last().contains("/0250090/"))
    }

    @Test fun missesExpireAndTemporaryFailuresDoNotBecomePermanentMisses() = runBlocking {
        var clock = 0L
        var searches = 0
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                searches++
                when (searches) {
                    1 -> 503 to "{}"
                    2 -> 200 to catalog("")
                    else -> 200 to catalog(row("250090"))
                }
            }
        }, { clock })
        assertNull(repository.find("250090"))
        assertNull(repository.find("250090"))
        assertEquals(1, searches)
        clock += 60_000
        assertNull(repository.find("250090"))
        clock += 3_600_000
        assertNotNull(repository.find("250090"))
        assertEquals(3, searches)
    }

    @Test fun expiredStoreSessionIsRefreshedOnce() = runBlocking {
        var logins = 0
        var searches = 0
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") { logins++; 200 to """{"data":"$session"}""" }
            else if (++searches == 1) 401 to "{}" else 200 to catalog(row("250090"))
        })
        assertNotNull(repository.find("250090"))
        assertEquals(2, logins)
        assertEquals(2, searches)
    }
    @Test fun officialEanIsShownOnlyForAnUnambiguousExactInternalCode() = runBlocking {
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else catalog("""{"produto_id":3653,"codigo_erp":"2003235","codigo_barras":"7896001045446","descricao":"Esponja Limp Esfrebom Multiuso C/4 Un","imagem":"$photo"}""")
        })
        val result = repository.lookup("2003235", "Esponja Limp Esfrebom Multiuso C/4 Un")
        assertEquals("7896001045446", result.ean)
        assertNotNull(result.url)
    }

    @Test fun barcodeIsNotGuessedFromOnlyNameWrongCodeOrAmbiguousMatches() = runBlocking {
        val code = "2003235"
        val rows = listOf(
            """{"produto_id":9,"codigo_erp":"9999999","codigo_barras":"7896001045446","descricao":"Esponja Limp Esfrebom Multiuso C/4 Un","imagem":"$photo"}""",
            """{"produto_id":1,"codigo_erp":"$code","codigo_barras":"7896001045446","imagem":"$photo"},{"produto_id":2,"codigo_erp":"$code","codigo_barras":"7896001045446","imagem":"$photo"}""",
            """{"produto_id":9,"codigo_erp":"$code","codigo_barras":"invalid","imagem":"$photo"}"""
        )
        rows.forEach { candidate ->
            val repository = StoreProductImageRepository(client { request ->
                200 to if (request.method == "POST") """{"data":"$session"}"""
                else catalog(candidate)
            })
            assertNull(repository.lookup(code).ean)
        }
    }

    @Test fun descriptionFallbackReturnsEanOnlyForOneConfidentCatalogMatch() = runBlocking {
        val match = """{"produto_id":3653,"codigo_erp":"2003235","codigo_barras":"7896001045446","descricao":"Esponja Limp Esfrebom Multiuso C/4 Un","imagem":"$photo"}"""
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else if (request.url.encodedPath.contains("/999999/")) catalog("") else catalog(match)
        })
        val result = repository.lookup("999999", "Esponja Limp Esfrebom Multiuso C/4 Un")
        assertEquals("7896001045446", result.ean)
    }

    @Test fun descriptionFallbackDoesNotReturnEanForAmbiguousProducts() = runBlocking {
        val rows = listOf(
            """{"produto_id":1,"codigo_erp":"2003235","codigo_barras":"7896001045446","descricao":"Esponja Limp Esfrebom Multiuso C/4 Un","imagem":"$photo"}""",
            """{"produto_id":2,"codigo_erp":"2003236","codigo_barras":"7896001045453","descricao":"Esponja Limp Esfrebom Multiuso C/4 Un","imagem":"$photo"}"""
        ).joinToString(",")
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}""" else catalog(rows)
        })
        val result = repository.lookup("999999", "Esponja Limp Esfrebom Multiuso C/4 Un")
        assertNull(result.ean)
    }

    @Test fun barcodeCanDifferFromInternalCodeAndAcceptGtinPadding() = runBlocking {
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else catalog("""{"produto_id":3653,"codigo_erp":2021000,"codigo_barras":"7891149840878","imagem":"$photo"}""")
        })
        assertNotNull(repository.find("7891149840878"))
        assertNotNull(repository.find("07891149840878"))
    }

    @Test fun descriptionFallbackNormalizesAccentsUnitsAndUpdatesCacheAfterRename() = runBlocking {
        val paths = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            paths += request.url.encodedPath
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else if (request.url.encodedPath.contains("/999999/")) catalog("")
            else catalog("""{"produto_id":9,"codigo_erp":123456,"descricao":"Pão de Queijo Marca 0,5kg","imagem":"$photo"}""")
        })
        assertNull(repository.find("999999", "Produto inexistente"))
        assertNotNull(repository.find("999999", "Pao Queijo Marca 500g."))
        assertTrue(paths.any { it.contains("Pao+Queijo+Marca+500g.") })
    }

    @Test fun descriptionRejectsOtherSizesFlavoursAndAmbiguity() = runBlocking {
        for (rows in listOf(
            """{"produto_id":1,"descricao":"Iogurte Marca Morango 200g","imagem":"$photo"}""",
            """{"produto_id":1,"descricao":"Iogurte Marca Coco 100g","imagem":"$photo"}""",
            """{"produto_id":1,"descricao":"Iogurte Marca Morango 100g","imagem":"$photo"},{"produto_id":2,"descricao":"Iogurte Marca Morango 100g","imagem":"$photo"}"""
        )) {
            val repository = StoreProductImageRepository(client { request ->
                200 to if (request.method == "POST") """{"data":"$session"}""" else catalog(rows)
            })
            assertNull(repository.find("999999", "Iogurte Marca Morango 100g"))
        }
    }

    @Test fun explicitInternalCodeAndBarcodeAreSearchedIndependently() = runBlocking {
        val terms = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                terms += request.url.encodedPath
                200 to if (request.url.encodedPath.contains("/7891149840878/"))
                    catalog("""{"produto_id":3653,"codigo_erp":"2021000","codigo_barras":"7891149840878","imagem":"$photo"}""")
                else catalog("")
            }
        })
        assertNotNull(repository.find("251196", "Produto", "7891149840878"))
        assertTrue(terms.any { it.contains("/251196/") })
        assertTrue(terms.any { it.contains("/7891149840878/") })
    }

    @Test fun descriptionMatchesUnitAbbreviationWithoutInventingCode() = runBlocking {
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else if (request.url.encodedPath.contains("/251196/")) catalog("")
            else catalog("""{"produto_id":900,"codigo_erp":"501001","descricao":"Alface Americana","imagem":"$photo"}""")
        })
        assertNotNull(repository.find("251196", "Alface Americana - Un", ""))
    }

    @Test fun descriptionNeverOverrulesAConflictingValidBarcode() = runBlocking {
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else catalog("""{"produto_id":1,"codigo_barras":"3017620422003","descricao":"Produto Marca 100g","imagem":"$photo"}""")
        })
        assertNull(repository.find("7891149840878", "Produto Marca 100g"))
    }

    @Test fun slowCategoryProductDoesNotBlockAnotherVisibleProduct() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else if (request.url.encodedPath.contains("/253940/")) {
                entered.countDown()
                check(release.await(8, TimeUnit.SECONDS))
                catalog("")
            } else catalog(row("7894900010015"))
        })
        val slow = async { repository.find("253940") }
        try {
            withContext(Dispatchers.IO) { assertTrue(entered.await(3, TimeUnit.SECONDS)) }
            assertNotNull(withTimeout(3_000) { repository.find("7894900010015") })
        } finally {
            release.countDown()
        }
        assertNull(slow.await())
    }

    @Test fun temporaryOutageHasRetryTimeAndDoesNotHidePreviouslyCachedPhotos() = runBlocking {
        var clock = 0L
        var searches = 0
        var unavailable = false
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                searches++
                if (unavailable) 503 to "{}"
                else 200 to catalog(row(request.url.pathSegments[request.url.pathSegments.lastIndex - 1]))
            }
        }, { clock })
        assertNotNull(repository.find("1"))
        unavailable = true
        val failed = repository.lookup("2")
        assertNull(failed.url)
        assertEquals(60_000L, failed.retryAt)
        assertNotNull(repository.lookup("1").url)
        assertEquals(60_000L, repository.lookup("3").retryAt)
        assertEquals(2, searches) // The provider cooldown avoids one failed request per card.
        unavailable = false
        clock += 60_000
        val recovered = repository.lookup("2")
        assertNotNull(recovered.url)
        assertNull(recovered.retryAt)
    }

    @Test fun confirmedAbsenceDoesNotRequestAutomaticRetry() = runBlocking {
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}""" else catalog("")
        })
        val result = repository.lookup("253940")
        assertNull(result.url)
        assertNull(result.retryAt)
    }


    @Test fun paddedGtinUsesExactStoreBarcodeNotAnotherProductsErpCode() = runBlocking {
        val ean = "7891910000197"
        val repository = StoreProductImageRepository(client { request ->
            200 to when {
                request.method == "POST" -> """{"data":"$session"}"""
                request.url.encodedPath.contains("/0$ean/") -> catalog(row("0$ean", "wrong.jpg"))
                request.url.encodedPath.contains("/$ean/") -> catalog(
                    """{"produto_id":1,"codigo_erp":"2021000","codigo_barras":"$ean","imagem":"$photo"}""")
                else -> catalog("")
            }
        })
        val result = repository.lookup("2021000", barcode = "0$ean")
        assertTrue(result.url.orEmpty().endsWith("/$photo"))
    }

    @Test fun exactCampaignEanRequestsOnlyOneBarcodeAndSharesItsCachedPhoto() = runBlocking {
        val ean = "7896004009025"
        val terms = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                terms += request.url.pathSegments[request.url.pathSegments.lastIndex - 1]
                200 to catalog("""{"codigo_barras":"$ean","descricao":"Panettone","imagem":"$photo"}""")
            }
        })
        assertTrue(List(6) { async { repository.findExactEan(ean) } }.awaitAll().all {
            it == "https://produto-assets-vipcommerce-com-br.br-se1.magaluobjects.com/250x250/$photo"
        })
        assertEquals(listOf(ean), terms)
    }

    @Test fun exactCampaignEanDoesNotUsePaddedBarcodesOrErpCodeMatches() = runBlocking {
        val ean = "7896004009025"
        val terms = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                terms += request.url.pathSegments[request.url.pathSegments.lastIndex - 1]
                200 to catalog("""{"codigo_erp":"$ean","codigo_barras":"0$ean","imagem":"$photo"}""")
            }
        })
        // A flexible cache entry cannot satisfy the stricter campaign request.
        assertNotNull(repository.find(ean))
        assertNull(repository.findExactEan(ean))
        assertNull(repository.findExactEan(ean))
        assertEquals(listOf(ean, ean), terms)
    }

    @Test fun exactCampaignEanRejectsAmbiguousRowsAndUnsafeImageNames() = runBlocking {
        val ean = "7896004009025"
        val match = """{"codigo_barras":"$ean","imagem":"$photo"}"""
        for (rows in listOf("$match,$match", """{"codigo_barras":"$ean","imagem":"../other.jpg"}""")) {
            val repository = StoreProductImageRepository(client { request ->
                200 to if (request.method == "POST") """{"data":"$session"}""" else catalog(rows)
            })
            assertNull(repository.findExactEan(ean))
        }
    }

    @Test fun missingInvalidAndUpcCampaignBarcodesNeverReachProvider() = runBlocking {
        var requests = 0
        val repository = StoreProductImageRepository(client {
            requests++
            200 to catalog("")
        })
        for (value in listOf(null, "", "00000000", "0000000000000", "2014098001", "036000291452",
            "07896004009025", "7896004009024", "7896004009025/..")) {
            assertNull(repository.findExactEan(value))
        }
        assertEquals(0, requests)
        assertEquals("96385074", strictImageEan("96385074"))
        assertEquals("7896004009025", strictImageEan(" 7896004009025 "))
    }

    @Test fun campaignPhotoResolvesAPlaceholderViaUniqueExactErpMatchEvenWithoutAStoreImage() = runBlocking {
        val gtin = "7896004009025"
        val code = "2021000"
        val terms = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                terms += request.url.pathSegments[request.url.pathSegments.lastIndex - 1]
                200 to catalog(
                    """{"codigo_erp":"12021000","codigo_barras":"7891910000197","imagem":"other.jpg"},
                        {"codigo_erp":"$code","codigo_barras":"$gtin","imagem":""}"""
                )
            }
        })
        repeat(2) {
            val result = repository.lookupCampaignPhoto("123", code)
            assertEquals(gtin, result.ean)
            assertNull(result.url)
        }
        assertEquals(listOf(code), terms)
    }

    @Test fun campaignPhotoNeverReplacesAValidCaseGtinWithTheRetailItem() = runBlocking {
        val caseGtin = "17891910000194"
        val terms = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                terms += request.url.pathSegments[request.url.pathSegments.lastIndex - 1]
                200 to catalog("""{"codigo_erp":"2021000","codigo_barras":"7891910000197","imagem":"$photo"}""")
            }
        })
        val result = repository.lookupCampaignPhoto(caseGtin, "2021000")
        assertEquals(caseGtin, result.ean)
        assertNull(result.url)
        assertEquals(listOf(caseGtin), terms)
    }

    @Test fun campaignPhotoDoesNotTrustNonmatchingErpDuplicateRowsOrBadBarcode() = runBlocking {
        val good = """{"codigo_erp":"2021000","codigo_barras":"7896004009025","imagem":"$photo"}"""
        for (rows in listOf(
            good.replace("2021000", "2021001"),
            "$good,$good",
            good.replace("7896004009025", "7896004009024")
        )) {
            val repository = StoreProductImageRepository(client { request ->
                200 to if (request.method == "POST") """{"data":"$session"}""" else catalog(rows)
            })
            val result = repository.lookupCampaignPhoto(null, "2021000")
            assertNull(result.ean)
            assertNull(result.url)
        }
    }

    @Test fun campaignPhotoAllowsOnlyStandardCheckedBarcodeFormatsOrExplicitCode() = runBlocking {
        val repository = StoreProductImageRepository(client { error("No request expected") })
        assertEquals("036000291452", strictCampaignPhotoGtin("036000291452"))
        assertEquals("07896004009025", strictCampaignPhotoGtin("07896004009025"))
        assertEquals("17891910000194", strictCampaignPhotoGtin("17891910000194"))
        assertNull(strictCampaignPhotoGtin("85156875009"))
        assertNull(strictCampaignPhotoGtin("7896004009024"))
        assertNull(strictCampaignPhotoGtin("00000000000000"))
        assertEquals(StoreProductImageRepository.Lookup(null), repository.lookupCampaignPhoto("123", null))
        assertEquals(StoreProductImageRepository.Lookup(null), repository.lookupCampaignPhoto(null, "000"))
    }

    @Test fun existingPromotionGtinDoesNotUseAnUnrelatedErpOrNameForOfficialPhoto() = runBlocking {
        val ean = "7891132165674"
        val other = "7891132165407"
        val terms = mutableListOf<String>()
        val repository = StoreProductImageRepository(client { request ->
            if (request.method == "POST") 200 to """{"data":"$session"}"""
            else {
                val term = request.url.pathSegments[request.url.pathSegments.lastIndex - 1]
                terms += term
                200 to catalog("""{"codigo_erp":"$ean","codigo_barras":"$other","descricao":"Tempero Sazón","imagem":"wrong.jpg"}""")
            }
        })
        val result = repository.lookupExactPhotoCode(ean)
        assertEquals(ean, result.ean)
        assertNull(result.url)
        assertTrue(terms.isNotEmpty())
        assertTrue(terms.all { Gtin.samePhotoCode(ean, it) })
    }

    @Test fun explicitGtinReturnsOnlyTheMatchingOfficialProduct() = runBlocking {
        val ean = "7896045111824"
        val repository = StoreProductImageRepository(client { request ->
            200 to if (request.method == "POST") """{"data":"$session"}"""
            else catalog("""{"codigo_erp":"$ean","codigo_barras":"7891132165407","imagem":"wrong.jpg"},{"codigo_erp":"2035056","codigo_barras":"$ean","imagem":"$photo"}""")
        })
        assertTrue(repository.lookupExactPhotoCode(ean).url.orEmpty().endsWith("/$photo"))
    }
}
