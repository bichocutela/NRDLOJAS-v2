package com.example.data.acp

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CampaignOfferPresentationTest {
    private fun offer(json: String) = MasterCampaignItem(JSONObject(json))

    @Test fun fullNameKeepsOriginalBrandAndVerifiedVariantAndSearch() {
        val row = offer("""{"name":"BEBIDA SABORIZADA H2OH!","characteristic":"LIMONETO","contentQuantity":350,"contentUnit":"ML","packageType":"LATA","packageQuantity":1,"code":"2052878"}""")
        assertEquals("Bebida Saborizada H2OH! • Limoneto • 350 Ml",row.displayName)
        assertEquals("Embalagem: Lata (1)",row.packagingLabel)
        assertTrue(row.matches(campaignSearchTerms("limoneto 350")))
        assertEquals("2052878",row.code)
    }

    @Test fun duplicateQuantityAndConnectorsAreNotRepeated() {
        assertEquals("Pão de Alho com Calabresa 350Ml",campaignDisplayName("PÃO DE ALHO COM CALABRESA 350ML","CALABRESA",350.0,"ML"))
        assertEquals("Creme de Leite Betânia",campaignDisplayName("CREME DE LEITE BETÂNIA",null,null,"G"))
    }

    @Test fun oldSnapshotHasReadableNameAndNoInventedPackaging() {
        val row=offer("""{"name":"ÁGUA MINERAL STER BOM","unit":"cada","price":2.19}""")
        assertEquals("Água Mineral Ster Bom",row.displayName)
        assertNull(row.packagingLabel)
        val summary=campaignPricePresentation(row)
        assertEquals("Preço na campanha",summary.label)
        assertNull(summary.previousPrice)
        assertEquals(" / un.",summary.unitSuffix)
        assertTrue(summary.benefits.isEmpty())
    }

    @Test fun dePorUsesRealPricesAndWeightUnit() {
        val summary=campaignPricePresentation(offer("""{"name":"COSTELA SUÍNA SEARA","unit":"kg","price":27.99,"previousPrice":35.99}"""))
        assertEquals("De/Por",summary.label)
        assertEquals(27.99,summary.price!!,0.0)
        assertEquals(35.99,summary.previousPrice!!,0.0)
        assertEquals(" / kg",summary.unitSuffix)
    }

    @Test fun clubAndLevePagueKeepTheirDistinctConditions() {
        val summary=campaignPricePresentation(offer("""{"name":"PRODUTO","price":3.49,"previousPrice":3.49,"clubPrice":2.99,"quantityTake":3,"quantityPay":2,"condition":"LEVE_PAGUE","unit":"cada"}"""))
        assertEquals("Leve/Pague",summary.label)
        assertNull(summary.previousPrice)
        assertTrue(summary.benefits.any { it.startsWith("Clube:") && it.contains("2,99") })
        assertTrue(summary.benefits.contains("Leve 3, pague 2"))
        assertEquals(3.49,summary.price!!,0.0)
    }

    @Test fun clubOnlyHasItsOwnHighlightedPrice() {
        val summary=campaignPricePresentation(offer("""{"name":"PRODUTO","price":0,"clubPrice":2.99,"unit":"cada"}"""))
        assertEquals("Clube",summary.label)
        assertEquals(2.99,summary.price!!,0.0)
        assertNull(summary.previousPrice)
        assertTrue(summary.benefits.isEmpty())
    }

    @Test fun invalidLevePagueAndPlaceholderPricesDoNotInventAnOffer() {
        val summary=campaignPricePresentation(offer("""{"name":"PRODUTO","price":0,"previousPrice":0,"clubPrice":0,"quantityTake":2,"quantityPay":3}"""))
        assertNull(summary.price)
        assertNull(summary.previousPrice)
        assertTrue(summary.benefits.isEmpty())
    }
}
