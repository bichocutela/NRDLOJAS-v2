package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ProductNameFormattingTest {
    @Test
    fun `existing names use Portuguese title case and are idempotent`() {
        val examples = mapOf(
            "LINGUIÇA SEARA KG" to "Linguiça Seara Kg",
            "PÃO DE ALHO COM CALABRESA" to "Pão de Alho com Calabresa",
            "BISCOITO DE CHOCOLATE E AVELÃ" to "Biscoito de Chocolate e Avelã",
            "FRANGO À PASSARINHO" to "Frango à Passarinho",
            "BOLO LIMÃO S/GLÚTEN" to "Bolo Limão s/Glúten",
            "PÃO DE ALHO C/ CALABRESA" to "Pão de Alho c/ Calabresa",
            "LEITE UHT INTEGRAL 1L" to "Leite UHT Integral 1L",
            "VITAMINA C 500MG" to "Vitamina C 500Mg",
            "CARREGADOR USB 3M" to "Carregador USB 3M",
            "COCA-COLA  2L" to "Coca-Cola  2L",
            "ÁGUA MINERAL 500ML" to "Água Mineral 500Ml",
            "DELICIA DA CASA" to "Delicia da Casa"
        )
        examples.forEach { (input, expected) ->
            assertEquals(expected, ProductStandards.formatProductName(input))
            assertEquals(expected, ProductStandards.formatProductName(expected))
            assertEquals(
                ProductStandards.searchNameFrom(input),
                ProductStandards.searchNameFrom(expected)
            )
        }
    }

    @Test
    fun `new and imported products use the same casing and existing unit normalization`() {
        assertEquals("Linguiça Seara Kg", ProductStandards.normalizeProductName(" LINGUIÇA SEARA KG "))
        assertEquals("Arroz de Leite Kg", ProductStandards.normalizeProductName("ARROZ DE LEITE QUILOGRAMA"))
        assertEquals("Água Mineral Ml", ProductStandards.normalizeProductName("ÁGUA MINERAL MILILITRO"))
        assertEquals("linguica seara kg", ProductStandards.searchNameFrom(ProductStandards.normalizeProductName("LINGUIÇA SEARA KG")))
    }

    @Test
    fun `offline display is read only and preserves codes and metadata`() {
        val original = Product(
            id = 42, code = "000123", name = "PÃO DE ALHO", searchName = "pao de alho",
            category = "Padaria", isFavorite = true, searchCount = 12, lastSearchedAt = 12345,
            unit = "un", imageUrl = "https://example.com/photo", categoryMemberships = "Padaria"
        )
        assertEquals("Pão de Alho", original.displayName)
        assertEquals("PÃO DE ALHO", original.name)
        assertEquals("000123", original.code)
        assertEquals("000123", rankProductsByRelevance(listOf(original), "pão de alho").single().code)
        assertEquals(original, rankProductsByRelevance(listOf(original), "000123").single())
    }
}
