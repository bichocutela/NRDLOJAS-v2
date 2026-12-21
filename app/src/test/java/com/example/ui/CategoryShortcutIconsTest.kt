package com.example.ui

import com.example.R
import com.example.data.ProductStandards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryShortcutIconsTest {
    @Test
    fun officialCategoriesHaveDistinctArtworkForBothFinishes() {
        val allIcons = CategoryIconFinish.values().flatMap { finish ->
            ProductStandards.officialCategories.map { category ->
                requireNotNull(themedCategoryIconRes(category, finish))
            }
        }
        assertEquals(12, allIcons.size)
        assertEquals(12, allIcons.toSet().size)
        assertTrue(allIcons.none { it == 0 })
    }

    @Test
    fun bakeryHasItsOwnIconAndAccentedNamesAreNormalized() {
        assertEquals(R.drawable.nrd_category_matte_bakery, themedCategoryIconRes("Padaria", CategoryIconFinish.MATTE))
        assertEquals(R.drawable.nrd_category_expressive_bakery, themedCategoryIconRes("Padaria", CategoryIconFinish.EXPRESSIVE))
        assertEquals(R.drawable.nrd_category_expressive_meat, themedCategoryIconRes(" AÇOUGUE ", CategoryIconFinish.EXPRESSIVE))
    }

    @Test
    fun unknownCategoriesAndNoFinishKeepTheExistingFallback() {
        CategoryIconFinish.values().forEach { finish ->
            assertNull(themedCategoryIconRes("Categoria personalizada", finish))
        }
        ProductStandards.officialCategories.forEach { category ->
            assertNull(themedCategoryIconRes(category, null))
        }
    }
}
