package com.example.data.promotions

import org.junit.Assert.*
import org.junit.Test

class ProductImageSourcesTest {
    @Test fun defaultsPreserveRequestedOrder() {
        assertEquals(listOf("cosmos", "promofarma", "raia", "carone", "mateus", "mercadolivre", "varanda", "ciawhisky"), ProductImageSources.Policy().order)
        assertEquals(ProductImageSources.defaults.toSet(), ProductImageSources.Policy().enabled)
    }
    @Test fun remoteOrderAndDisabledSourcesAreRespected() {
        val policy = ProductImageSources.parse(listOf("mercadolivre", "raia", "promofarma"), listOf("raia", "promofarma"))
        assertEquals(listOf("raia", "promofarma", "carone", "mateus", "varanda", "ciawhisky"), policy.order.filter { it in policy.enabled })
        assertTrue(ProductImageSources.parse(null, emptyList<String>()).enabled.isEmpty())
    }
    @Test fun unknownProvidersAndDuplicateEntriesCannotChangeLookupStrategy() {
        val policy = ProductImageSources.parse(listOf("raia", "raia", "https://example.com"), listOf("raia", "untrusted"))
        assertEquals(listOf("raia", "carone", "mateus", "varanda", "ciawhisky"), policy.order)
        assertEquals(setOf("raia", "carone", "mateus", "varanda", "ciawhisky"), policy.enabled)
        assertEquals(ProductImageSources.Policy(), ProductImageSources.parse("malformed", "malformed"))
    }
    @Test fun absentProductsAndBlockedMarketContinueToCosmosInOrder() = kotlinx.coroutines.runBlocking {
        val requests = mutableListOf<String>()
        val shown = mutableListOf<String>()
        val customOrder = listOf("promofarma", "raia", "mercadolivre", "cosmos", "carone", "mateus")
        val result = ProductImageSources.select(ProductImageSources.parse(customOrder, customOrder), "7891033777358", lookup = { source, code ->
            assertEquals("7891033777358", code)
            requests += source
            when (source) {
                "mercadolivre" -> PromofarmaImageRepository.Lookup(null, 300_000)
                "cosmos" -> PromofarmaImageRepository.Lookup("https://cdn-cosmos.bluesoft.com.br/products/$code")
                else -> PromofarmaImageRepository.Lookup(null)
            }
        }, display = { shown += it; true })
        assertEquals(customOrder.take(4), requests)
        assertEquals(listOf("https://cdn-cosmos.bluesoft.com.br/products/7891033777358"), shown)
        assertTrue(result.displayed)
    }

    @Test fun firstValidImageStopsLookupAndDisabledSourcesAreNotQueried() = kotlinx.coroutines.runBlocking {
        val requests = mutableListOf<String>()
        val policy = ProductImageSources.Policy(enabled = setOf("raia", "cosmos"))
        val result = ProductImageSources.select(policy, "7891033777358", lookup = { source, _ ->
            requests += source
            PromofarmaImageRepository.Lookup("https://product-data.raiadrogasil.io/images/3483834.webp")
        }, display = { true })
        assertTrue(result.displayed)
        assertEquals(listOf("cosmos"), requests)
    }

    @Test fun failedProviderDoesNotPreventLaterPhotoAndInvalidEanNeverStartsLookup() = kotlinx.coroutines.runBlocking {
        val requests = mutableListOf<String>()
        val policy = ProductImageSources.Policy(order = listOf("mercadolivre", "cosmos"))
        val result = ProductImageSources.select(policy, "7891033777358", lookup = { source, _ ->
            requests += source
            if (source == "mercadolivre") throw java.io.IOException("unavailable")
            PromofarmaImageRepository.Lookup("https://cdn-cosmos.bluesoft.com.br/products/7891033777358")
        }, display = { true })
        assertTrue(result.displayed)
        assertEquals(listOf("mercadolivre", "cosmos"), requests)
        requests.clear()
        val invalid = ProductImageSources.select(policy, "250090", lookup = { source, _ ->
            requests += source; PromofarmaImageRepository.Lookup(null)
        }, display = { true })
        assertFalse(invalid.displayed)
        assertTrue(requests.isEmpty())
    }

    @Test fun oldPolicyAddsNewSourcesWithoutReenablingOldDisabledProviders() {
        val oldOrder = listOf("cosmos", "promofarma", "raia", "mercadolivre")
        val migrated = ProductImageSources.parse(oldOrder, listOf("cosmos"))
        assertEquals(oldOrder + listOf("carone", "mateus", "varanda", "ciawhisky"), migrated.order)
        assertEquals(setOf("cosmos", "carone", "mateus", "varanda", "ciawhisky"), migrated.enabled)
        val explicit = ProductImageSources.parse(ProductImageSources.defaults, listOf("cosmos"))
        assertEquals(setOf("cosmos"), explicit.enabled)
    }

    @Test fun missingCaroneProductContinuesToExactMateusImageAfterAllEarlierSources() = kotlinx.coroutines.runBlocking {
        val requests = mutableListOf<String>()
        val result = ProductImageSources.select(ProductImageSources.Policy(), "7891910000197", lookup = { source, _ ->
            requests += source
            PromofarmaImageRepository.Lookup(if (source == "mateus") "https://ik.imagekit.io/glm5kjz1tud/products/None/7891910000197.png" else null)
        }, display = { true })
        assertTrue(result.displayed)
        assertEquals(ProductImageSources.defaults.takeWhile { it != "mercadolivre" }, requests)
    }


    @Test fun masterOrderFallsBackOnlyAfterDisplayFailsAndNeverQueriesDisabledSource() = kotlinx.coroutines.runBlocking {
        val order = listOf("cosmos", "promofarma", "raia", "carone", "mateus", "mercadolivre")
        val policy = ProductImageSources.parse(order, order - "raia")
        val requests = mutableListOf<String>()
        val result = ProductImageSources.select(policy, "85156875009", lookup = { source, code ->
            assertEquals("85156875009", code)
            requests += source
            PromofarmaImageRepository.Lookup(if (source == "cosmos" || source == "mateus") source else null)
        }, display = { it == "mateus" })
        assertTrue(result.displayed)
        assertEquals(listOf("cosmos", "promofarma", "carone", "mateus"), requests)
    }

    @Test fun shortUpcIsAllowedOnlyFromBarcodeFieldsAndWithValidChecksum() {
        assertEquals("85156875009", Gtin.productPhotoCode("85156875009", null, "2029385003"))
        assertEquals("85156875009", Gtin.productPhotoCode("", "85156875009", "2029385003"))
        assertNull(Gtin.productPhotoCode("", null, "85156875009"))
        assertNull(Gtin.productPhotoCode("85156875008", null, "2029385003"))
        assertNull(Gtin.productPhotoCode("00000000000", null, "2029385003"))
        assertTrue(Gtin.samePhotoCode("85156875009", "085156875009"))
        assertFalse(Gtin.samePhotoCode("85156875009", "085156875008"))
    }

    @Test fun lookupFormatsKeepTheSameGtinAcrossPaddingWithoutInventingAnotherPackage() {
        for (native in listOf("96385074", "085156875009", "7891910000197", "17891910000194")) {
            val padded = native.padStart(14, '0')
            assertTrue(Gtin.valid(native))
            assertTrue(Gtin.samePhotoCode(native, padded))
            assertTrue(native in Gtin.photoCodes(padded))
            assertTrue(Gtin.photoCodes(native).all { Gtin.samePhotoCode(native, it) })
        }
        assertTrue(Gtin.samePhotoCode("85156875009", "00085156875009"))
        assertFalse(Gtin.samePhotoCode("17891910000194", "7891910000197"))
        assertEquals(listOf("17891910000194"), Gtin.photoCodes("17891910000194"))
        for (bad in listOf("96385075", "00000000000000", "250090", "123456789", "7891910000198")) {
            assertTrue(Gtin.photoCodes(bad).isEmpty())
        }
    }

    @Test fun existingFullPolicyKeepsOrderAndDisabledChoicesWithNewStoresAppended() {
        val before = listOf("mateus", "carone", "raia", "cosmos", "promofarma", "mercadolivre")
        val migrated = ProductImageSources.parse(before, listOf("cosmos", "raia"))
        assertEquals(before + listOf("varanda", "ciawhisky"), migrated.order)
        assertEquals(setOf("cosmos", "raia", "varanda", "ciawhisky"), migrated.enabled)
        val reordered = listOf("ciawhisky", "cosmos", "varanda") + before.filterNot { it == "cosmos" }
        val saved = ProductImageSources.parse(reordered, listOf("varanda", "cosmos"))
        assertEquals(reordered, saved.order)
        assertEquals(setOf("varanda", "cosmos"), saved.enabled)
    }

    @Test fun unreadablePhotoIsInvalidatedWithoutSkippingNextEnabledSource() = kotlinx.coroutines.runBlocking {
        val requests = mutableListOf<String>()
        val failures = mutableListOf<Triple<String, String, String>>()
        val order = listOf("raia", "cosmos", "promofarma", "mateus")
        val code = "7891033777358"
        val result = ProductImageSources.select(
            ProductImageSources.Policy(order, setOf("raia", "promofarma", "mateus")), code,
            lookup = { source, ean ->
                assertEquals(code, ean)
                requests += source
                PromofarmaImageRepository.Lookup(source)
            },
            display = { it == "mateus" },
            now = { 1L },
            onDisplayFailure = { source, ean, url -> failures += Triple(source, ean, url); 300_001L }
        )
        assertTrue(result.displayed)
        assertEquals(listOf("raia", "promofarma", "mateus"), requests)
        assertEquals(listOf(Triple("raia", code, "raia"), Triple("promofarma", code, "promofarma")), failures)
    }

}
