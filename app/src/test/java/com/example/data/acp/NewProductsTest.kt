package com.example.data.acp

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NewProductsTest {
    @Test fun datesAreNeverInferredAndCodesRemainExact() {
        val json=JSONObject("""{"id":"one","code":"0001","name":"PÃO DE ALHO","characteristic":"COM CALABRESA","contentQuantity":500,"contentUnit":"G","barcodes":["000123","000456","000123"],"createdAt":1798290000000,"updatedAt":1798290001000,"deletedAt":null,"eventAt":1798290000000}""")
        val row=NewCatalogProduct.parse(json)
        assertEquals("0001",row.code);assertEquals(listOf("000123","000456"),row.barcodes)
        assertTrue(row.name.contains("Pão de Alho"));assertTrue(row.name.contains("500"))
        assertNull(row.deletedAt);assertEquals("Não informada",newProductDate(row.deletedAt))
        assertEquals(row.createdAt,row.eventAt)
    }
    @Test fun newProductNotificationsDescribeTheItemAndCode() {
        val line=summaryProductLine(JSONObject("""{"name":"PÃO DE ALHO","code":"0001"}"""))
        assertEquals("Pão de Alho • Cód. 0001",line)
        assertNull(ProductEventKind.fromWire("unexpected"))
        assertNull(exactMasterCampaignUid("admin@nrdlojas.com","001"))
        assertEquals("002",exactMasterCampaignUid("mestre@nrdlojas.com","002"))
    }
}
