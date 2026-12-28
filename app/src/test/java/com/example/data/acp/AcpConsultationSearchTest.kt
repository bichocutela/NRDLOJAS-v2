package com.example.data.acp

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AcpConsultationSearchTest {
    private class Memory : AcpStorage {
        private val values = mutableMapOf("access" to """{"login":"synthetic","password":"synthetic"}""")
        override fun read(name: String) = values[name]
        override fun write(name: String, value: String) { values[name] = value }
    }
    private class Server(
        val rows: List<JSONObject>, val providerChanges: Boolean = false,
        val filter: (Request, JSONObject) -> Boolean = { _, _ -> true }
    ) : Interceptor {
        val queries = mutableListOf<Request>()
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val body = if (request.url.encodedPath.endsWith("/api/auth/session")) {
                JSONObject("""{"user":{"accessToken":"synthetic","proxyEnable":false}}""")
            } else {
                check(request.url.encodedPath.endsWith("/Product/all"))
                queries += request
                val page = request.url.queryParameter("pageIndex")!!.toInt()
                val size = request.url.queryParameter("pageSize")!!.toInt()
                val filtered = rows.filter { filter(request, it) }
                JSONObject().put("items", JSONArray(filtered.drop(page * size).take(size)))
                    .put("totalCount", filtered.size).put("pageIndex", page).put("totalPages", (filtered.size + size - 1) / size)
                    .put("nrdProvider", if (providerChanges && page > 0) "acptech" else "legacy")
            }
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("synthetic")
                .body(body.toString().toResponseBody("application/json".toMediaType())).build()
        }
        fun api(local: suspend (String) -> List<AcpCodeHint> = { emptyList() }) =
            AcpApi(Memory(), OkHttpClient.Builder().addInterceptor(this), lookupLocalCodes = local)
    }
    private fun row(id: Int, description: String) = JSONObject().put("id", id.toString()).put("code", id.toString())
        .put("description", description).put("value", 10)

    @Test fun sortsAllFilteredPagesBeforeSplittingAndReusesTheSameResultForNextPage() = runBlocking {
        val server = Server((0..300).reversed().map { row(it, "Água %04d 1L".format(it)) })
        val api = server.api()
        val first = api.searchProducts(AcpSearchField.DESCRIPTION, "agua", null, 0)
        val requestsAfterFirst = server.queries.size
        val second = api.searchProducts(AcpSearchField.DESCRIPTION, "agua", null, 1)
        assertEquals("Água 0000 1L", first.items.first().description)
        assertEquals("Água 0020 1L", second.items.first().description)
        assertEquals(301, first.totalCount)
        assertEquals(16, first.totalPages)
        assertEquals(requestsAfterFirst, server.queries.size)
        assertEquals(2, server.queries.count { it.url.queryParameter("description") == "agua" })
        assertTrue(server.queries.all { it.url.queryParameter("pageSize") == "250" })
        assertFalse(first.partial)
        assertTrue((first.items + second.items).all { it.provider == "legacy" })
    }

    @Test fun liveSuggestionReadsABoundedNumberOfFirstPages() = runBlocking {
        val server = Server((0..300).reversed().map { row(it, "KitKat ${it}g") })
        val result = server.api().searchProductsSuggestion("kitkat")
        assertEquals(20, result.items.size)
        assertTrue(result.partial)
        assertTrue(result.totalCount in 20..301)
        assertTrue(server.queries.size in 1..6)
        assertTrue(server.queries.all { it.url.queryParameter("pageSize") == "250" })
        assertEquals("kitkat", server.queries.first().url.queryParameter("description"))
    }


    @Test fun accentedAndUnaccentedDescriptionsMergeWithoutDuplicateProducts() = runBlocking {
        val data = (1..242).map { row(it, "Nordestao produto %04d".format(it)) } +
            (243..377).map { row(it, "Nordestão produto %04d".format(it)) } + row(378, "Nordeste")
        val server = Server(data, filter = { req, item ->
            item.getString("description").contains(req.url.queryParameter("description").orEmpty(), ignoreCase = true)
        })
        val api = server.api()
        val plain = api.searchProducts(AcpSearchField.DESCRIPTION, "nordestao", null, 0)
        val accented = api.searchProducts(AcpSearchField.DESCRIPTION, "Nordestão", null, 0)
        assertEquals(377, plain.totalCount)
        assertEquals(377, accented.totalCount)
        assertEquals(plain.items.map { it.id }, accented.items.map { it.id })
        assertFalse(plain.partial)
        assertFalse(accented.partial)
        val plainPreview = api.searchProductsSuggestion("nordestao")
        val accentPreview = api.searchProductsSuggestion("Nordestão")
        assertEquals(plainPreview.items.map { it.id }, accentPreview.items.map { it.id })
        assertEquals(plainPreview.totalCount, accentPreview.totalCount)
        assertEquals(acpDescriptionSeeds("nordestao"), acpDescriptionSeeds("Nordestão"))
    }

    @Test fun genericAccentSearchIncludesCedillaAndAccentedVowels() = runBlocking {
        val server = Server(listOf(row(1, "Açúcar"), row(2, "Acucar"), row(3, "Maçã"), row(4, "Maca"),
            row(5, "Café"), row(6, "Cafe"), row(7, "Açaí"), row(8, "Acai"), row(9, "Feijão"), row(10, "Feijao")),
            filter = { req, item -> item.getString("description").contains(req.url.queryParameter("description").orEmpty(), ignoreCase = true) })
        val api = server.api()
        for ((plain, accented) in listOf("acucar" to "açúcar", "maca" to "maçã", "cafe" to "café", "acai" to "açaí", "feijao" to "feijão")) {
            val first = api.searchProducts(AcpSearchField.DESCRIPTION, plain, null, 0)
            val second = api.searchProducts(AcpSearchField.DESCRIPTION, accented, null, 0)
            assertEquals(2, first.totalCount)
            assertEquals(first.items.map { it.id }, second.items.map { it.id })
            assertFalse(first.partial)
        }
    }

    @Test fun hashFilterFindsMatchesInLaterUpstreamPagesWithoutAnEmptyFirstPage() = runBlocking {
        val server = Server((0..249).map { row(it, "Amaciante Downy 500ml") } +
            listOf(row(250, "Amaciante Downy 1L"), row(251, "Amaciante Downy 1000ml")))
        val result = server.api().searchProducts(AcpSearchField.DESCRIPTION, "downy#1l#", null, 0)
        assertEquals(2, result.totalCount)
        assertEquals(1, result.totalPages)
        assertEquals(setOf("250", "251"), result.items.map { it.id }.toSet())
    }

    @Test fun chocolateHashKitkatFiltersSuggestionsAndFullResults() = runBlocking {
        val server = Server(listOf(
            row(1, "Chocolate Kit Kat 41 g"), row(2, "Chocolate Garoto 90 g"),
            row(3, "Biscoito KitKat"), row(4, "Chocolate ao leite").put("brand", JSONObject().put("name", "KitKat")),
            row(5, "Chocolate KitKater"), row(6, "Chocolate Kit 100 g Kat")
        ))
        val api = server.api()
        val query = "chocolate#kitkat"
        assertEquals(setOf("1", "4"), api.searchProductsSuggestion(query).items.map { it.id }.toSet())
        assertEquals(setOf("1", "4"), api.searchProducts(AcpSearchField.DESCRIPTION, query, null, 0).items.map { it.id }.toSet())
        assertTrue(server.queries.any { it.url.queryParameter("description") == "chocolate" })
        assertTrue(server.queries.any { it.url.queryParameter("description") == "kitkat" })
        assertEquals(api.searchProducts(AcpSearchField.DESCRIPTION, query, null, 0).items.map { it.id },
            api.searchProducts(AcpSearchField.DESCRIPTION, "kitkat#chocolate", null, 0).items.map { it.id })
    }

    @Test fun accentSensitiveProviderFindsFeijaoHashTioJoaoByShortSeed() = runBlocking {
        val server = Server(listOf(
            row(1, "Feijão Tio João"), row(2, "Feijão Camil"), row(3, "Arroz Tio João"),
            row(4, "Feijão Tio Joãozinho")
        ), filter = { req, row -> row.getString("description").contains(
            req.url.queryParameter("description").orEmpty(), ignoreCase = true)
        })
        val api = server.api()
        assertEquals(listOf("1"), api.searchProductsSuggestion("Feijao#tiojoao").items.map { it.id })
        val result = api.searchProducts(AcpSearchField.DESCRIPTION, "Feijao#tiojoao", null, 0)
        assertEquals(listOf("1"), result.items.map { it.id })
        assertTrue(server.queries.any { it.url.queryParameter("description") == "feijao" })
        assertTrue(server.queries.any { it.url.queryParameter("description") == "feij" })
        assertTrue(server.queries.size <= 46)
    }


    @Test fun hashSearchIsSymmetricAcrossAccentsAndSeparateBrandFields() = runBlocking {
        val rows = listOf(
            row(1, "Feijão Nordestão Carioca"), row(2, "Feijao Nordestao Preto"),
            row(3, "Feijão Carioca").put("brand", JSONObject().put("name", "Nordestão")),
            row(4, "Feijão Outra Marca"), row(5, "Arroz Nordestão"), row(6, "Feijão Nordestãozinho")
        )
        val server = Server(rows, filter = { req, item ->
            item.getString("description").contains(req.url.queryParameter("description").orEmpty(), ignoreCase = true)
        })
        val api = server.api()
        val keys = acpHashSeeds(listOf("feijao", "nordestao"))
        assertEquals(keys, acpHashSeeds(listOf("Nordestão", "Feijão")))
        var expectedOrder: List<String>? = null
        for (query in listOf("feijao#nordestao", "nordestao#feijao", "FEIJÃO#NORDESTÃO", "Nordestão#feijão")) {
            val result = api.searchProducts(AcpSearchField.DESCRIPTION, query, null, 0)
            val ids = result.items.map { it.id }
            assertEquals(setOf("1", "2", "3"), ids.toSet())
            if (expectedOrder == null) expectedOrder = ids else assertEquals(expectedOrder, ids)
            assertEquals(ids.toSet(), api.searchProductsSuggestion(query).items.map { it.id }.toSet())
        }
    }

    @Test fun hashSearchReachesLaterPagesAndBothSpellings() = runBlocking {
        val rows = (1..270).map { row(it, "Feijao Outra Marca $it") } +
            (271..540).map { row(it, "Nordestao Arroz $it") } +
            listOf(row(541, "Feijao Nordestao"), row(542, "Feijão Nordestão"))
        val server = Server(rows, filter = { req, item ->
            item.getString("description").contains(req.url.queryParameter("description").orEmpty(), ignoreCase = true)
        })
        val result = server.api().searchProducts(AcpSearchField.DESCRIPTION, "Nordestão#Feijão", null, 0)
        assertEquals(setOf("541","542"), result.items.map { it.id }.toSet())
        assertTrue(server.queries.any { it.url.queryParameter("pageIndex") == "1" })
    }

    @Test fun hashSearchPreservesWholeCompoundBrandForDarkKitKat() = runBlocking {
        val rows = listOf(row(1, "Chocolate Kit Kat Dark"), row(2, "Chocolate KitKat Dark"),
            row(3, "Chocolate KitKater Dark"), row(4, "Chocolate Kit Kat branco"),
            row(5, "Chocolate Kit recheio Kat Dark"), row(6, "Chocolate Dark").put("brand", "Kit Kat"))
        val api = Server(rows, filter = { req, item ->
            item.getString("description").contains(req.url.queryParameter("description").orEmpty(), ignoreCase = true)
        }).api()
        for (query in listOf("dark#kitkat", "kitkat#dark", "DARK#KIT KAT", "kit kat#dark")) {
            val result = api.searchProducts(AcpSearchField.DESCRIPTION, query, null, 0)
            assertEquals(setOf("1","2","6"), result.items.map { it.id }.toSet())
        }
    }

    @Test fun incompleteCodeOffersKnownMatchesOnAnEmptyAcpResponseWithoutInventingPrice() = runBlocking {
        val server = Server(emptyList())
        val query = "7513209"
        val api = server.api { requested ->
            assertEquals(query, requested)
            listOf(AcpCodeHint("00875132091", "", "Trecho no meio"), AcpCodeHint("75132091", "", "Prefixo"),
                AcpCodeHint("9917513209", "", "Sufixo"), AcpCodeHint("7513290", "", "Não bate"))
        }
        val complete = api.searchProducts(AcpSearchField.CODE, query, null, 0).withMatchingCodeHints(api, query)
        assertTrue(complete.items.isEmpty())
        assertEquals(listOf("75132091", "9917513209", "00875132091"), complete.codeHints.map { it.code })
        assertTrue(complete.codeHints.all { it.asProduct().value == null })
        assertEquals(2, server.queries.size)
        val suggestions = api.searchProductsSuggestion(query)
        assertEquals(complete.codeHints, suggestions.codeHints)
    }

    @Test fun exactResultWinsAndRecentBarcodesCanBeSuggestedByTheirMiddle() = runBlocking {
        val server = Server(listOf(row(23, "Farinha").put("code", "00412").put("barCode", "7897513209123")))
        var localReads = 0
        val api = server.api { localReads++; emptyList() }
        val exact = api.searchConsultationCodes("00412", 0)
        assertEquals("00412", exact.items.single().code)
        assertTrue(exact.codeHints.isEmpty())
        assertEquals(1, localReads)
        val barHint = AcpProductPage(emptyList(), 0, 0, 0).withMatchingCodeHints(api, "7513209")
        assertEquals("7897513209123", barHint.codeHints.single().barcode)
        assertEquals("00412", barHint.codeHints.single().asProduct().code)
    }

    @Test fun numericConsultationMergesBothFieldsEvenWhenTheFirstAlreadyMatches() = runBlocking {
        val query = "789284082"
        val server = Server(listOf(
            row(1, "Interno com sufixo").put("code", "00$query"),
            row(2, "EAN com prefixo").put("code", "923").put("barCode", "${query}2743"),
            row(3, "EAN com trecho no meio").put("code", "924").put("barCode", "00${query}59"),
            row(4, "Ambos os campos").put("code", query).put("barCode", "${query}0701"),
            row(5, "Sem correspondência").put("code", "951").put("barCode", "789284802"),
        ), filter = { request, product ->
            val codeField = request.url.queryParameter("code") != null
            product.getString("id") == "5" ||
                product.optString(if (codeField) "code" else "barCode").contains(query)
        })
        val api = server.api { listOf(AcpCodeHint("995${query}7", "", "Produto local")) }
        val automatic = api.searchProductsSuggestion(query)
        val explicit = api.searchConsultationCodes(query, 0)
        for (result in listOf(automatic, explicit)) {
            assertEquals(listOf("4", "2", "1", "3"), result.items.map { it.id })
            assertEquals(listOf("995${query}7"), result.codeHints.map { it.code })
        }
        assertEquals(4, server.queries.size)
        assertEquals(2, server.queries.count { it.url.queryParameter("code") == query })
        assertEquals(2, server.queries.count { it.url.queryParameter("barCode") == query })
    }

    @Test fun rejectsProviderChangesInsteadOfMixingTheTwoCatalogues() = runBlocking {
        val api = Server((0..250).map { row(it, "Água $it") }, providerChanges = true).api()
        try {
            api.searchProducts(AcpSearchField.DESCRIPTION, "agua", null, 0)
            fail("Mixed providers must not be published")
        } catch (_: AcpFailure) {
            assertNull(api.descriptionSearchSnapshot)
        }
    }

    private fun now(value: String): Long = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.ROOT).parse(value)!!.time
    private fun product(): AcpProduct = AcpProductParser.page(JSONObject().put("items", JSONArray().put(
        row(1, "Água").put("previousValue", 12).put("productCategories", JSONArray("""[{"description":"De-Por"}]"""))
    )), 0).items.single()

    @Test fun expiredOrFutureOffersShowTheNormalPriceAndActiveCampaignReplacesOldConditions() {
        val time = now("2026-10-21T15:00:00Z")
        val item = product().copy(validFrom = "2026-10-19", validTo = "2026-10-20")
        assertTrue(item.visibleOffers(nowMillis = time).isEmpty())
        assertEquals("R$ 12,00", item.normalPrice(time)?.brl())
        val future = item.copy(validFrom = "2026-10-22", validTo = "2026-10-23")
        assertTrue(future.visibleOffers(nowMillis = time).isEmpty())
        val active = AcpOffer("Clube de Vantagens", "Atual", java.math.BigDecimal("8"), validFrom = "2026-10-21T15:00:00Z", validTo = "2026-10-21T16:00:00Z")
        assertTrue(item.visibleOffers(listOf(active), nowMillis = time - 1).isEmpty())
        assertEquals("R$ 8,00", item.visibleOffers(listOf(active), nowMillis = time).single().price?.brl())
        assertTrue(item.visibleOffers(listOf(active), nowMillis = now("2026-10-21T16:00:01Z")).isEmpty())
        assertTrue(item.visibleOffers(listOf(active.copy(enabled = false)), nowMillis = time).isEmpty())
        assertEquals(AcpOfferValidity("21/10/2026", "21/10/2026"), active.validityFor(item, null))
    }
}
