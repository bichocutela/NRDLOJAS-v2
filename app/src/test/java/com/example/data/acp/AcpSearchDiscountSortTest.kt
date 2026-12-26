package com.example.data.acp

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class AcpSearchDiscountSortTest {
    private fun product(id:String,price:Double,previous:Double,offer:Boolean=true):AcpProduct {
        val category=if(offer)"""[{"description":"De-Por"}]""" else "[]"
        return AcpProductParser.page(JSONObject("""{"items":[{"id":"$id","code":"$id","description":"PRODUTO $id","value":$price,"previousValue":$previous,"productCategories":$category}]}"""),0).items.single()
    }
    @Test fun globalRankingUsesPercentageAndPutsUnknownAtEndBothWays() {
        val smaller=product("a",80.0,100.0)
        val bigger=product("b",3.0,10.0)
        val missing=product("c",10.0,0.0,false)
        val list=listOf(missing,smaller,bigger)
        assertEquals(listOf("b","a","c"),list.orderedByDiscount(AcpSearchDiscountOrder.HIGHEST).map{it.id})
        assertEquals(listOf("a","b","c"),list.orderedByDiscount(AcpSearchDiscountOrder.LOWEST).map{it.id})
        assertEquals(list,list.orderedByDiscount(AcpSearchDiscountOrder.DEFAULT))
    }
    @Test fun sortedSnapshotPaginatesAfterRankingAndFiltersExpiredOffers(){
        val list=(1..23).map{product(it.toString(),100.0-it,100.0)}
        val sorted=list.orderedByDiscount(AcpSearchDiscountOrder.HIGHEST)
        val snapshot=AcpDescriptionSearchSnapshot("produto",null,sorted,0L,null)
        assertEquals("23",snapshot.page(0).items.first().id)
        assertEquals("3",snapshot.page(1).items.first().id)
        val expired=product("x",1.0,100.0).copy(validTo="2000-01-01")
        assertEquals(listOf("23","x"),listOf(expired,list.last()).orderedByDiscount(AcpSearchDiscountOrder.HIGHEST).map{it.id})
    }
}
