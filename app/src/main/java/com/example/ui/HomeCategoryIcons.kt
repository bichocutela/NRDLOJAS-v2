package com.example.ui

import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.ProductStandards

internal enum class CategoryIconFinish { MATTE, EXPRESSIVE }

@DrawableRes
internal fun themedCategoryIconRes(category: String, finish: CategoryIconFinish?): Int? {
    if (finish == null) return null
    val matte = finish == CategoryIconFinish.MATTE
    return when (ProductStandards.categoryId(category)) {
        "acougue" -> if (matte) R.drawable.nrd_category_matte_meat else R.drawable.nrd_category_expressive_meat
        "cafeteria" -> if (matte) R.drawable.nrd_category_matte_cafe else R.drawable.nrd_category_expressive_cafe
        "frios" -> if (matte) R.drawable.nrd_category_matte_coldcuts else R.drawable.nrd_category_expressive_coldcuts
        "hortifruti" -> if (matte) R.drawable.nrd_category_matte_produce else R.drawable.nrd_category_expressive_produce
        "mercearia" -> if (matte) R.drawable.nrd_category_matte_grocery else R.drawable.nrd_category_expressive_grocery
        "padaria" -> if (matte) R.drawable.nrd_category_matte_bakery else R.drawable.nrd_category_expressive_bakery
        else -> null
    }
}

@Composable
internal fun CategoryShortcutIcon(
    category: String,
    finish: CategoryIconFinish?,
    fallbackTint: Color,
    modifier: Modifier = Modifier
) {
    val artwork = themedCategoryIconRes(category, finish)
    Icon(
        painter = painterResource(artwork ?: expressiveCategoryIconRes(category)),
        contentDescription = if (artwork == null) category else null,
        tint = if (artwork == null) fallbackTint else Color.Unspecified,
        modifier = modifier
    )
}
