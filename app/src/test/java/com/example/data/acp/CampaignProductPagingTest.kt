package com.example.data.acp

import org.junit.Assert.assertEquals
import org.junit.Test

class CampaignProductPagingTest {
    @Test fun everyResultAppearsExactlyOnceAcrossSixPages() {
        val sorted = (1..217).toList()
        val first = campaignProductPage(sorted, 0)
        val pages = (0 until first.pageCount).map { campaignProductPage(sorted, it) }
        assertEquals(6, first.pageCount)
        assertEquals(listOf(40, 40, 40, 40, 40, 17), pages.map { it.rows.size })
        assertEquals(sorted, pages.flatMap { it.rows })
        assertEquals(201, pages.last().first)
        assertEquals(217, pages.last().last)
    }

    @Test fun boundsAndSearchResultsNeverProduceAnOutOfRangePage() {
        val all = (1..217).toList()
        assertEquals(1, campaignProductPage(all, -1).first)
        val exactSearch = campaignProductPage(all.filter { it.toString().contains("217") }, 5)
        assertEquals(0, exactSearch.index)
        assertEquals(listOf(217), exactSearch.rows)
        val none = campaignProductPage(emptyList<Int>(), 5)
        assertEquals(0, none.index)
        assertEquals(0, none.first)
        assertEquals(0, none.last)
        assertEquals(0, none.total)
    }

    @Test fun horizontalGesturesMoveOnePageOnlyAndRespectBothEdges() {
        assertEquals(1, campaignPageAfterSwipe(0, 6, -56f, 56f))
        assertEquals(3, campaignPageAfterSwipe(4, 6, 90f, 56f))
        assertEquals(4, campaignPageAfterSwipe(4, 6, -30f, 56f))
        assertEquals(5, campaignPageAfterSwipe(5, 6, -400f, 56f))
        assertEquals(0, campaignPageAfterSwipe(0, 6, 400f, 56f))
    }
}
