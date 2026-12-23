package com.example.entrypoints

import com.example.data.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NrdWidgetCatalogTest {
    @Test
    fun localCatalogDistinguishesUnavailableAndMissAndPreservesRanking() {
        fun product(code: String, name: String) = Product(code = code, name = name, searchName = name, category = "Padaria")
        val catalog = listOf(product("789", "Pão"), product("0789", "Pão Doce"), product("7891", "Bolo"), product("9", "Pão 789"))
        assertNull(widgetCatalogMatches(emptyList(), "pao"))
        assertEquals(emptyList<WidgetProduct>(), widgetCatalogMatches(catalog, "inexistente"))
        assertEquals(listOf("789", "7891", "0789", "9"), widgetCatalogMatches(catalog, "789")?.map { it.code })
        assertEquals(listOf("789", "9", "0789"), widgetCatalogMatches(catalog, "PÃO")?.map { it.code })
    }

    @Test
    fun `widget shows formatted names without changing product codes`() {
        val original = Product(code = "000123", name = "LINGUIÇA SEARA KG", searchName = "linguica seara kg", category = "Açougue")
        assertEquals(listOf(WidgetProduct("Linguiça Seara Kg", "000123")), widgetCatalogMatches(listOf(original), "000123"))
        assertEquals("LINGUIÇA SEARA KG", original.name)
    }

    @Test
    fun `widget keeps top five and reads new catalog snapshots`() {
        val products = (1..8).map { Product(code = "000$it", name = "Pão $it", searchName = "pao $it", category = "Padaria") }
        assertEquals(listOf("0001", "0002", "0003", "0004", "0005"), widgetCatalogMatches(products, "pao")?.map { it.code })
        assertEquals(listOf("0002", "0003", "0004", "0005", "0006"), widgetCatalogMatches(products.drop(1), "pão")?.map { it.code })
    }
}
