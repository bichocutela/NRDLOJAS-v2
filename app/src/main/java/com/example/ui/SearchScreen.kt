package com.example.ui

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.withFrameNanos
import com.example.entrypoints.NrdQuickAction

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.BakeryDining
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material.icons.filled.Sanitizer
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.SetMeal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import com.example.ui.theme.getDynamicThemeColor
import com.example.ui.theme.multicolorDynamicFill
import com.example.ui.theme.LocalFocoTheme
import com.example.ui.theme.LocalGlassSoftStyle
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.LocalExpressiveGlassStyle
import com.example.ui.theme.LocalDevicePerformanceTier
import com.example.ui.theme.LocalNrdDarkMode
import com.example.ui.theme.ExpressiveGlassStyle
import com.example.ui.theme.glassSoftShadow
import com.example.ui.theme.expressiveLiquidGlass
import com.example.ui.theme.expressiveShadow
import com.example.ui.theme.glassSurface
import com.example.ui.theme.expressiveGlassTextTokens
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Image
import com.example.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector


import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.drawscope.Stroke
import android.os.Vibrator
import android.content.Context
import android.os.VibrationEffect
import android.os.Build
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import java.text.Normalizer
import java.io.File
import java.io.FileOutputStream
import androidx.core.content.FileProvider

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.example.data.AppearanceSettings
import com.example.data.focoDateInNatal
import com.example.data.FirebaseService
import com.example.data.Product
import com.example.data.displayName
import com.example.data.ProductStandards
import com.example.data.AppNotification
import com.example.util.ProfileNotificationRouting
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.graphics.FilterQuality
import com.google.zxing.EncodeHintType
import java.util.EnumMap
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap


data class HomeTextPreferences(
    val boldOutline: Boolean = false,
    val uppercaseBold: Boolean = false,
    val largeText: Boolean = false
)

@Composable
fun rememberHomeTextPreferences(userPreferences: com.example.data.UserPreferences): HomeTextPreferences {
    val boldOutline by userPreferences.boldOutline.collectAsStateWithLifecycle(initialValue = false)
    val uppercaseBold by userPreferences.uppercaseBold.collectAsStateWithLifecycle(initialValue = false)
    val largeText by userPreferences.largeText.collectAsStateWithLifecycle(initialValue = false)
    return HomeTextPreferences(boldOutline = boldOutline, uppercaseBold = uppercaseBold, largeText = largeText)
}

@Composable
fun StylizedText(
    text: String,
    baseStyle: TextStyle,
    boldOutline: Boolean,
    uppercaseBold: Boolean,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    preserveCase: Boolean = false
) {
    val finalText = if (uppercaseBold && !preserveCase) text.uppercase() else text
    val weight = if (uppercaseBold || boldOutline) FontWeight.Bold else baseStyle.fontWeight
    val styleWithMods = baseStyle.copy(
        fontWeight = weight,
        color = if (boldOutline) Color.Transparent else color
    )

    Box(modifier = modifier) {
        if (boldOutline) {
            androidx.compose.material3.Text(
                text = finalText,
                style = styleWithMods.copy(drawStyle = Stroke(width = 2f)),
                color = color,
                maxLines = maxLines,
                overflow = overflow
            )
        }
        androidx.compose.material3.Text(
            text = finalText,
            style = styleWithMods,
            color = if (boldOutline) Color.White else color,
            maxLines = maxLines,
            overflow = overflow
        )
    }
}

data class GlassVisualStyle(
    val enabled: Boolean,
    val alpha: Float,
    val fill: Color,
    val border: Color,
    val highlight: Color
)

@Composable
fun rememberGlassVisualStyle(): GlassVisualStyle {
    val style = LocalGlassSoftStyle.current
    return GlassVisualStyle(
        enabled = style.enabled,
        alpha = style.surfaceAlpha,
        fill = style.surfaceBase,
        border = style.borderColor,
        highlight = style.accent.copy(alpha = if (style.type == "crystal") 0.58f else 0.42f)
    )
}


@Composable
private fun homeDynamicColors(
    index: Int,
    appTheme: String,
    defaultColor: Color,
    defaultOnColor: Color
): Pair<Color, Color> {
    if (appTheme != "expressive") {
        return getDynamicThemeColor(index, appTheme, defaultColor, defaultOnColor)
    }

    val isDark = LocalNrdDarkMode.current
    val palette = if (isDark) {
        listOf(
            Color(0xFF64151A) to Color(0xFFFFDADB),
            Color(0xFF123D66) to Color(0xFFD7E9FF),
            Color(0xFF164A23) to Color(0xFFD1F8D2),
            Color(0xFF5D3510) to Color(0xFFFFDDBB),
            Color(0xFF59470A) to Color(0xFFFFE9A8)
        )
    } else {
        listOf(
            Color(0xFFFFDADB) to Color(0xFF3B0710),
            Color(0xFFD9E9FF) to Color(0xFF082E55),
            Color(0xFFD8F2D8) to Color(0xFF103B16),
            Color(0xFFFFE0C2) to Color(0xFF5B2D00),
            Color(0xFFFFE9A8) to Color(0xFF473800)
        )
    }
    return palette[index % palette.size]
}

private fun expressiveGlassCardAccent(style: ExpressiveGlassStyle, index: Int): Pair<Color, Color> {
    if (!style.enabled) return style.accent to style.onAccent
    val signaturePalette = listOf(
        Color(0xFFE7333F),
        Color(0xFF168447),
        Color(0xFFE56F00),
        Color(0xFF1769AA),
        Color(0xFFB8860B)
    )
    val accent = if (style.accentName == "multicolor") {
        signaturePalette[index % signaturePalette.size]
    } else style.accent
    return accent to contrastingGlassContentColor(accent)
}

private fun contrastingGlassContentColor(background: Color): Color {
    val luminance = background.luminance()
    val whiteContrast = 1.05f / (luminance + 0.05f)
    val blackContrast = (luminance + 0.05f) / 0.05f
    return if (whiteContrast >= blackContrast) Color.White else Color(0xFF111827)
}

private fun expressiveGlassCardSecondary(style: ExpressiveGlassStyle, index: Int): Color {
    val signature = listOf(Color(0xFFFFA1A8), Color(0xFFA6D9B9), Color(0xFFFFC18A), Color(0xFFA9D4F5), Color(0xFFFFE18A))
    return if (style.accentName == "multicolor") signature[index % signature.size]
    else if (style.isDark) style.accent.copy(alpha = 0.72f)
    else style.accent.copy(alpha = 0.32f)
}

private fun expressiveGlassCategoryAccent(style: ExpressiveGlassStyle, category: String, index: Int): Color {
    if (style.accentName != "multicolor") return style.accent
    val normalized = normalizeForGlassPalette(category)
    return when {
        "acougue" in normalized -> Color(0xFFE7333F)
        "cafeteria" in normalized -> Color(0xFF168447)
        "frios" in normalized -> Color(0xFFE56F00)
        "hortifruti" in normalized -> Color(0xFF1769AA)
        "mercearia" in normalized -> Color(0xFFB8860B)
        else -> listOf(Color(0xFFE7333F), Color(0xFF168447), Color(0xFFE56F00), Color(0xFF1769AA), Color(0xFFB8860B))[index % 5]
    }
}

private fun normalizeForGlassPalette(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        .lowercase()
        .trim()

private fun expressiveGlassAvatarColors(style: ExpressiveGlassStyle, index: Int): Pair<Color, Color> {
    val accents = listOf(Color(0xFFE7333F), Color(0xFF168447), Color(0xFFE56F00), Color(0xFF1769AA), Color(0xFFB8860B))
    val accent = if (style.accentName == "multicolor") accents[index % accents.size] else style.accent
    val pastel = if (style.isDark) accent.copy(alpha = 0.82f) else {
        Color(
            red = accent.red + (1f - accent.red) * 0.82f,
            green = accent.green + (1f - accent.green) * 0.82f,
            blue = accent.blue + (1f - accent.blue) * 0.82f
        )
    }
    return pastel to contrastingGlassContentColor(pastel)
}

@Composable
private fun homeStrongColors(index: Int): Pair<Color, Color> {
    val isDark = LocalNrdDarkMode.current
    val palette = if (isDark) {
        listOf(
            Color(0xFFFF7078) to Color(0xFF2B070A),
            Color(0xFF6DB6FF) to Color(0xFF041C32),
            Color(0xFFFF8B54) to Color(0xFF321003),
            Color(0xFFFFBD45) to Color(0xFF2D1C00),
            Color(0xFF63CF80) to Color(0xFF062510)
        )
    } else {
        listOf(
            Color(0xFFEF4E56) to Color.White,
            Color(0xFF2B86D9) to Color.White,
            Color(0xFFF0444C) to Color.White,
            Color(0xFFF79A18) to Color.White,
            Color(0xFF349B50) to Color.White
        )
    }
    return palette[index % palette.size]
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    viewModel: MainViewModel,
    notificationProductCode: String? = null,
    quickAction: NrdQuickAction? = null,
    onQuickActionConsumed: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    canQuickEditBanner: Boolean = false,
    canQuickAddProduct: Boolean = false,
    canUseHomePriceSearch: Boolean = false,
    canAccessProfile: Boolean = false,
    canAccessPromotions: Boolean = false,
    onOpenProfileNotification: (String) -> Unit = {},
    onQuickEditBanner: (String) -> Unit = {}
) {
    val bannerImageUri by viewModel.userPreferences.bannerImageUri.collectAsState(initial = null)
    val localAppTheme by viewModel.userPreferences.appTheme.collectAsStateWithLifecycle(initialValue = "multicolor")
    // Keep one remote subscription for this screen. Recreating callbackFlow here
    // restarts both the Firestore listener and the uncached manifest request.
    val appearanceSettingsFlow = remember { FirebaseService.observeAppearanceSettings() }
    val remoteAppearance by appearanceSettingsFlow
        .collectAsStateWithLifecycle(initialValue = AppearanceSettings())
    val glassStyle = LocalGlassSoftStyle.current
    val expressiveStyle = LocalExpressiveStyle.current
    val expressiveGlassStyle = LocalExpressiveGlassStyle.current
    val performanceTier = LocalDevicePerformanceTier.current
    val isExpressiveTheme = expressiveStyle.enabled
    val isGlassSoftTheme = glassStyle.enabled
    val isExpressiveGlassTheme = expressiveGlassStyle.enabled
    val isStandaloneGlassTheme = isGlassSoftTheme
    val isFocoTheme = LocalFocoTheme.current
    val baseAppTheme = when {
        isFocoTheme -> "foco"
        localAppTheme == "foco" -> "multicolor"
        else -> localAppTheme
    }
    val appTheme = if (isStandaloneGlassTheme) "glass" else baseAppTheme
    val glassActionBrush = remember(glassStyle.accent, glassStyle.secondaryAccent) {
        Brush.verticalGradient(
            listOf(glassStyle.accent, glassStyle.secondaryAccent)
        )
    }
    val expressiveGlassActionBrush = remember(
        expressiveGlassStyle.accentName,
        expressiveGlassStyle.isDark
    ) {
        val colors = when (expressiveGlassStyle.accentName) {
            "orange" -> listOf(Color(0xFF7A3500), Color(0xFFBD4D00), Color(0xFFA94700))
            "red" -> listOf(Color(0xFF710F1B), Color(0xFFB51E31), Color(0xFFD92F3A))
            "green" -> listOf(Color(0xFF07572E), Color(0xFF0D713A), Color(0xFF168447))
            "blue" -> listOf(Color(0xFF073B68), Color(0xFF0F5794), Color(0xFF1769AA))
            "gold" -> listOf(Color(0xFF5D4100), Color(0xFF876000), Color(0xFF9A6B00))
            else -> listOf(Color(0xFF70202A), Color(0xFF15518C), Color(0xFF17673C))
        }
        Brush.linearGradient(
            colors.map { it.copy(alpha = if (expressiveGlassStyle.isDark) 0.84f else 0.96f) }
        )
    }
    val normalizedTheme = remember(baseAppTheme) {
        when (baseAppTheme.trim().lowercase()) {
            "multicolor", "glass", "expressive" -> "multicolor"
            "gold" -> "gold"
            "green" -> "green"
            "blue" -> "blue"
            "orange" -> "orange"
            "foco" -> "foco"
            else -> "red"
        }
    }
    val backgroundThemeKey = remember(baseAppTheme, isStandaloneGlassTheme) {
        if (isStandaloneGlassTheme) {
            "glass"
        } else {
            when (val key = baseAppTheme.trim().lowercase()) {
                "multicolor", "red", "gold", "green", "blue", "orange", "expressive", "foco" -> key
                else -> "multicolor"
            }
        }
    }
    var focoDate by remember { mutableStateOf(focoDateInNatal()) }
    LaunchedEffect(isFocoTheme) {
        if (!isFocoTheme) return@LaunchedEffect
        while (true) {
            focoDate = focoDateInNatal()
            delay(30_000)
        }
    }
    val activeThemeBackground = if (isFocoTheme) remoteAppearance.activeBackgroundFor(backgroundThemeKey, focoDate)
        else remoteAppearance.activeBackgroundFor(backgroundThemeKey)


    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val modernHome = isFocoTheme || isExpressiveTheme
    var adaptiveSelectionCode by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(searchQuery) { if (searchQuery.isBlank()) adaptiveSelectionCode = null }
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val textPreferences = rememberHomeTextPreferences(viewModel.userPreferences)
    val vibrateOnFound by viewModel.userPreferences.vibrateOnFound.collectAsStateWithLifecycle(initialValue = true)
    val vibrateOnClick by viewModel.userPreferences.vibrateOnClick.collectAsStateWithLifecycle(initialValue = true)
    val mostUsed by viewModel.mostUsed.collectAsStateWithLifecycle()
    val latestAdded by viewModel.latestAdded.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val latestProductLocal by viewModel.latestProductLocal.collectAsStateWithLifecycle()
    val latestProductFirebase by viewModel.latestProduct.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val newProductsCount by viewModel.newProductsCount.collectAsStateWithLifecycle()
    val homeSettings by viewModel.homeSettings.collectAsStateWithLifecycle()
    val activeCategoryNames by viewModel.activeCategoryNames.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()

    var showProductSearchSheet by remember { mutableStateOf(false) }
    var showMostUsedSheet by remember { mutableStateOf(false) }
    var selectedMostUsedProduct by remember { mutableStateOf<Product?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var showNotificationsSheet by remember { mutableStateOf(false) }
    var showQuickAddProduct by remember { mutableStateOf(false) }
    var selectedNotificationProduct by remember { mutableStateOf<Product?>(null) }
    var handledNotificationProductCode by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(notificationProductCode, allProducts) {
        val code = notificationProductCode?.trim().orEmpty()
        if (code.isBlank() || handledNotificationProductCode == code) return@LaunchedEffect
        val resolvedProduct = allProducts.firstOrNull { it.code.trim() == code }
        if (resolvedProduct != null) {
            handledNotificationProductCode = code
            selectedNotificationProduct = resolvedProduct
            viewModel.onProductSearched(resolvedProduct)
        }
    }

    LaunchedEffect(allProducts) {
        selectedMostUsedProduct = selectedMostUsedProduct?.let { selected ->
            allProducts.firstOrNull { it.code == selected.code } ?: selected
        }
        selectedNotificationProduct = selectedNotificationProduct?.let { selected ->
            allProducts.firstOrNull { it.code == selected.code } ?: selected
        }
    }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var sheetQuery by remember { mutableStateOf("") }
    val storedNotificationHistory by viewModel.notificationHistory.collectAsStateWithLifecycle()
    val notificationHistory = storedNotificationHistory.filter {
        (canAccessProfile || com.example.util.ProfileNotificationRouting.profileSection(it.type) == null) &&
            (canAccessPromotions || it.type != "PROMOTION_UPDATED")
    }
    val unreadNotifications = notificationHistory.count { !it.read }
    val mostUsedListState = rememberLazyListState()
    val homeListState = rememberLazyListState()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val homeFocusManager = LocalFocusManager.current
    val quickSearchFocus = remember { FocusRequester() }
    var quickScannerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(quickAction) {
        when (quickAction) {
            NrdQuickAction.SEARCH -> {
                quickScannerOpen = false
                withFrameNanos { }
                quickSearchFocus.requestFocus()
                withFrameNanos { }
                keyboardController?.show()
                onQuickActionConsumed()
            }
            NrdQuickAction.SCAN -> {
                keyboardController?.hide()
                quickScannerOpen = true
                onQuickActionConsumed()
            }
            else -> Unit
        }
    }
    if (quickScannerOpen) {
        AcpBarcodeScanner(
            onResult = { code ->
                quickScannerOpen = false
                viewModel.updateSearchQuery(code)
            },
            onDismiss = { quickScannerOpen = false }
        )
    }
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }
    var hadSearchResults by remember { mutableStateOf(false) }
    val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spokenText.isNullOrBlank()) viewModel.updateSearchQuery(spokenText)
        }
    }
    LaunchedEffect(searchQuery, searchResults, vibrateOnFound) {
        val hasSearchResults = searchQuery.isNotBlank() && searchResults.isNotEmpty()
        if (hasSearchResults && !hadSearchResults && vibrateOnFound) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(50)
            }
        }
        hadSearchResults = hasSearchResults
    }

    LaunchedEffect(
        mostUsed, homeSettings.carouselIntervalSeconds, homeSettings.showMostUsed,
        homeListState, mostUsedListState, isExpressiveGlassTheme
    ) {
        if (mostUsed.isEmpty() || !homeSettings.showMostUsed) return@LaunchedEffect
        // Observe scroll state only. Check visibility once after scrolling settles,
        // without subscribing to layoutInfo changes on every scroll frame.
        snapshotFlow { homeListState.isScrollInProgress }.collectLatest { isScrolling ->
            if (isScrolling) return@collectLatest

            while (true) {
                delay(homeSettings.carouselIntervalSeconds * 1000L)
                if (!mostUsedListState.isScrollInProgress) {
                    val nextIndex = (mostUsedListState.firstVisibleItemIndex + 1) % mostUsed.size
                    mostUsedListState.animateScrollToItem(nextIndex)
                }
            }
        }
    }

    Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isGlassSoftTheme || isExpressiveTheme || isExpressiveGlassTheme) Modifier.background(Color.Transparent)
                    else Modifier.background(MaterialTheme.colorScheme.background)
                )
        ) {
        val screenProfile = rememberNrdScreenProfile()
        val compactExpressive = isExpressiveTheme && screenProfile.compact
        val compactSearchBanner = modernHome && screenProfile.expanded && searchQuery.isNotBlank()
        Box(
            modifier = Modifier
                .then(if (compactSearchBanner) Modifier.align(Alignment.CenterHorizontally).widthIn(max = 360.dp) else Modifier)
                .fillMaxWidth()
                .padding(
                    start = if (compactExpressive) 8.dp else if (isExpressiveTheme) 12.dp else 0.dp,
                    top = if (compactExpressive) 4.dp else if (isExpressiveTheme) 6.dp else 0.dp,
                    end = if (compactExpressive) 8.dp else if (isExpressiveTheme) 12.dp else 0.dp
                )
                .aspectRatio(3f)
        ) {
            val headerShape = if (isExpressiveTheme) {
                RoundedCornerShape(if (compactExpressive) 24.dp else 28.dp)
            } else {
                RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isExpressiveGlassTheme) Modifier else Modifier.glassSoftShadow(headerShape).expressiveShadow(headerShape, 8.dp))
                    .clip(headerShape)
                    .background(
                        if (isGlassSoftTheme) {
                            Color.Transparent
                        } else Color.Transparent
                    )
            ) {
                MaskedThemeBanner(
                    appTheme = if (isStandaloneGlassTheme) "glass" else normalizedTheme,
                    backgroundUrl = activeThemeBackground?.url,
                    imageScale = activeThemeBackground?.imageScale ?: 1f,
                    imageOffsetX = activeThemeBackground?.imageOffsetX ?: 0f,
                    imageOffsetY = activeThemeBackground?.imageOffsetY ?: 0f,
                    imageStretchX = activeThemeBackground?.imageStretchX ?: 1f,
                    imageStretchY = activeThemeBackground?.imageStretchY ?: 1f,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (canQuickEditBanner && activeThemeBackground != null) {
                                Modifier.combinedClickable(
                                    onClick = {},
                                    onDoubleClick = {
                                        onQuickEditBanner(backgroundThemeKey)
                                    }
                                )
                            } else {
                                Modifier
                            }
                        )
                )

                if (homeSettings.showDrawerIcon) {
                    IconButton(
                        onClick = {
                            viewModel.clearNewProductsCount()
                            onOpenDrawer()
                        },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = if (compactExpressive) 34.dp else 48.dp, start = 8.dp)
                            .then(
                                if (isGlassSoftTheme) Modifier
                                    .glassSoftShadow(CircleShape, 4.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                    .border(1.dp, glassStyle.borderColor, CircleShape)
                                else if (isExpressiveGlassTheme) {
                                    if (performanceTier.enableComplexShaders) Modifier.expressiveLiquidGlass(
                                        shape = CircleShape,
                                        accent = expressiveGlassStyle.accent,
                                        intensity = 0.92f,
                                        elevation = 7.dp,
                                        lightweight = true
                                    ) else Modifier
                                        .background(Color.White.copy(alpha = 0.85f), CircleShape)
                                        .border(1.dp, Color.White, CircleShape)
                                }
                                else if (isExpressiveTheme) Modifier
                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                else Modifier.background(Color.Transparent)
                            )
                    ) {
                        BadgedBox(
                            badge = {
                                if (newProductsCount > 0) {
                                    Badge { Text(newProductsCount.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Menu",
                                tint = when {
                                    isExpressiveGlassTheme -> expressiveGlassStyle.accent
                                    isExpressiveTheme -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }
                }
                if (homeSettings.showNotificationIcon && unreadNotifications > 0) {
                    IconButton(
                        onClick = { showNotificationsSheet = true },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = if (compactExpressive) 34.dp else 48.dp, end = 8.dp)
                            .then(
                                if (isGlassSoftTheme) Modifier
                                    .glassSoftShadow(CircleShape, 4.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                    .border(1.dp, glassStyle.borderColor, CircleShape)
                                else if (isExpressiveGlassTheme) {
                                    if (performanceTier.enableComplexShaders) Modifier.expressiveLiquidGlass(
                                        shape = CircleShape,
                                        accent = expressiveGlassStyle.accent,
                                        intensity = 0.92f,
                                        elevation = 7.dp,
                                        lightweight = true
                                    ) else Modifier
                                        .background(Color.White.copy(alpha = 0.85f), CircleShape)
                                        .border(1.dp, Color.White, CircleShape)
                                }
                                else if (isExpressiveTheme) Modifier
                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                else Modifier
                            )
                    ) {
                        BadgedBox(
                            badge = { Badge { Text(unreadNotifications.toString()) } }
                        ) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = "Notificações",
                                tint = when {
                                    isExpressiveGlassTheme -> expressiveGlassStyle.accent
                                    isExpressiveTheme -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }
                }
            }
        }
        Spacer(
            modifier = Modifier.height(
                when {
                    compactExpressive -> 10.dp
                    screenProfile.veryCompact -> 8.dp
                    else -> 16.dp
                }
            )
        )

            Column(
            modifier = Modifier.padding(horizontal = screenProfile.horizontalPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val searchFieldShape = when {
                isExpressiveGlassTheme -> {
                    val water = expressiveGlassStyle.fluidity
                    RoundedCornerShape(
                        topStart = (30f + 8f * water).dp,
                        topEnd = (22f + 10f * water).dp,
                        bottomEnd = (32f + 8f * water).dp,
                        bottomStart = (24f + 12f * water).dp
                    )
                }
                isExpressiveTheme -> RoundedCornerShape(30.dp)
                else -> RoundedCornerShape(32.dp)
            }
            TextField(
                value = searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                singleLine = true,
                placeholder = { Text("Pesquisar produto...", style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = {
                    if (isExpressiveGlassTheme) {
                        Box(
                            modifier = Modifier
                                .size(if (compactExpressive) 38.dp else 42.dp)
                                .then(if (performanceTier.enableComplexShaders) Modifier.expressiveLiquidGlass(
                                    shape = CircleShape,
                                    accent = expressiveGlassStyle.accent,
                                    secondaryAccent = expressiveGlassStyle.secondaryAccent,
                                    intensity = 0.92f,
                                    elevation = 5.dp,
                                    waves = false,
                                    bubbleSeed = 41,
                                    lightweight = true
                                ) else Modifier
                                    .background(Color.White.copy(alpha = 0.85f), CircleShape)
                                    .border(1.dp, Color.White, CircleShape)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Pesquisar",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(if (compactExpressive) 21.dp else 23.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "Pesquisar",
                            modifier = Modifier.size(if (compactExpressive) 24.dp else 28.dp)
                        )
                    }
                },
                trailingIcon = {
                    Row {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.updateSearchQuery("") },
                                modifier = Modifier.then(
                                    if (isExpressiveGlassTheme) {
                                        if (performanceTier.enableComplexShaders) Modifier.expressiveLiquidGlass(
                                            shape = CircleShape,
                                            accent = expressiveGlassStyle.secondaryAccent,
                                            intensity = 0.88f,
                                            elevation = 4.dp,
                                            waves = false,
                                            bubbleSeed = 43,
                                            lightweight = true
                                        ) else Modifier
                                            .background(Color.White.copy(alpha = 0.85f), CircleShape)
                                            .border(1.dp, Color.White, CircleShape)
                                    } else Modifier
                                )
                            ) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = "Limpar",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }

                        } else {
                            if (canQuickAddProduct) {
                                val quickAddInteraction = remember { MutableInteractionSource() }
                                val quickAddPressed by quickAddInteraction.collectIsPressedAsState()
                                val quickAddScale by animateFloatAsState(
                                    targetValue = if (quickAddPressed) 0.90f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    ),
                                    label = "quick-add-fab-scale"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(if (isExpressiveTheme) 48.dp else 40.dp)
                                        .scale(quickAddScale)
                                        .then(
                                            if (isExpressiveGlassTheme) {
                                                if (performanceTier.enableComplexShaders) Modifier.expressiveLiquidGlass(
                                                    shape = CircleShape,
                                                    accent = expressiveGlassStyle.accent,
                                                    secondaryAccent = expressiveGlassStyle.tertiaryAccent,
                                                    intensity = 1.10f,
                                                    elevation = 8.dp,
                                                    waves = false,
                                                    bubbleSeed = 47,
                                                    lightweight = true
                                                ) else Modifier
                                                    .background(Color.White.copy(alpha = 0.85f), CircleShape)
                                                    .border(1.dp, Color.White, CircleShape)
                                            } else {
                                                Modifier
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                            }
                                        )
                                        .clickable(
                                            interactionSource = quickAddInteraction,
                                            indication = null
                                        ) { showQuickAddProduct = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = "Adicionar produto",
                                        tint = if (isExpressiveGlassTheme) expressiveGlassStyle.accent else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(if (isExpressiveTheme) 28.dp else 24.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Diga o nome ou código do produto")
                                    }
                                    voiceLauncher.launch(intent)
                                },
                                modifier = Modifier
                                    .size(if (isExpressiveTheme) 42.dp else 48.dp)
                                    .then(
                                        if (isExpressiveGlassTheme) {
                                            if (performanceTier.enableComplexShaders) Modifier.expressiveLiquidGlass(
                                                shape = CircleShape,
                                                accent = expressiveGlassStyle.tertiaryAccent,
                                                secondaryAccent = expressiveGlassStyle.accent,
                                                intensity = 0.86f,
                                                elevation = 4.dp,
                                                waves = false,
                                                bubbleSeed = 53,
                                                lightweight = true
                                            ) else Modifier
                                                .background(Color.White.copy(alpha = 0.85f), CircleShape)
                                                .border(1.dp, Color.White, CircleShape)
                                        } else Modifier
                                    )
                            ) {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = "Pesquisar por voz",
                                    tint = if (isExpressiveGlassTheme) expressiveGlassStyle.tertiaryAccent else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(quickSearchFocus)
                    .heightIn(
                        min = when {
                            compactExpressive -> 58.dp
                            isExpressiveGlassTheme -> 62.dp
                            isExpressiveTheme -> 60.dp
                            else -> 56.dp
                        }
                    )
                    .then(
                        when {
                            isExpressiveGlassTheme -> if (performanceTier.enableComplexShaders) {
                                Modifier.expressiveShadow(searchFieldShape, 10.dp)
                                    .expressiveLiquidGlass(
                                        shape = searchFieldShape,
                                        accent = expressiveGlassStyle.accent,
                                        secondaryAccent = expressiveGlassStyle.secondaryAccent,
                                        intensity = 1.18f,
                                        elevation = 10.dp,
                                        waves = true,
                                        bubbleSeed = 59,
                                        lightweight = true
                                    )
                            } else Modifier
                                .background(Color.White.copy(alpha = 0.85f), searchFieldShape)
                                .border(1.dp, Color.White, searchFieldShape)
                            isGlassSoftTheme -> Modifier.glassSoftShadow(searchFieldShape)
                            isExpressiveTheme -> Modifier.expressiveShadow(searchFieldShape, 8.dp)
                            else -> Modifier
                        }
                    )
                    .clip(searchFieldShape)
                    .border(
                        1.dp,
                        when {
                            isExpressiveGlassTheme -> Color.Transparent
                            isGlassSoftTheme -> glassStyle.borderColor
                            isExpressiveTheme -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            else -> MaterialTheme.colorScheme.outline
                        },
                        searchFieldShape
                    ),
                shape = searchFieldShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    homeFocusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = when {
                        isExpressiveGlassTheme -> Color.Transparent
                        isGlassSoftTheme -> MaterialTheme.colorScheme.surface
                        isExpressiveTheme || isFocoTheme -> MaterialTheme.colorScheme.surface
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    unfocusedContainerColor = when {
                        isExpressiveGlassTheme -> Color.Transparent
                        isGlassSoftTheme -> MaterialTheme.colorScheme.surface
                        isExpressiveTheme || isFocoTheme -> MaterialTheme.colorScheme.surface
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    disabledContainerColor = when {
                        isExpressiveGlassTheme -> Color.Transparent
                        isGlassSoftTheme -> MaterialTheme.colorScheme.surface
                        isExpressiveTheme -> MaterialTheme.colorScheme.surfaceContainerHigh
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                )
            )
            
            Spacer(modifier = Modifier.height(if (screenProfile.veryCompact) 8.dp else 16.dp))
            
            val searchButtonShape = when {
                isExpressiveGlassTheme -> RoundedCornerShape(26.dp)
                isExpressiveTheme -> RoundedCornerShape(30.dp)
                else -> RoundedCornerShape(28.dp)
            }
            val openProductSearch = {
                homeFocusManager.clearFocus(force = true)
                keyboardController?.hide()
                sheetQuery = searchQuery
                showProductSearchSheet = true
            }
            val primaryActionInteraction = remember { MutableInteractionSource() }
            val primaryActionPressed by primaryActionInteraction.collectIsPressedAsState()
            val primaryActionScale by animateFloatAsState(
                targetValue = if (primaryActionPressed) 0.965f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "expressive-primary-action"
            )
            if (isGlassSoftTheme) {
                val glassSearchButtonHeight = when {
                    compactExpressive -> 54.dp
                    isExpressiveTheme -> 58.dp
                    else -> 56.dp
                }
                Surface(
                    onClick = openProductSearch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(glassSearchButtonHeight)
                        .glassSoftShadow(searchButtonShape)
                        .expressiveShadow(searchButtonShape, 9.dp),
                    shape = searchButtonShape,
                    color = Color.Transparent,
                    contentColor = glassStyle.onAccent,
                    border = BorderStroke(1.dp, glassStyle.borderColor)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(glassSearchButtonHeight)
                            .background(glassActionBrush),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .expressiveLiquidGlass(
                                    shape = CircleShape,
                                    accent = expressiveGlassStyle.accent,
                                    intensity = 0.88f,
                                    elevation = 3.dp,
                                    waves = false,
                                    bubbleSeed = 67
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Pesquisar", fontWeight = FontWeight.Black, fontSize = 17.sp)
                    }
                }
            } else if (isExpressiveGlassTheme) {
                val expressiveGlassSearchButtonHeight = 54.dp
                Surface(
                    onClick = openProductSearch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(expressiveGlassSearchButtonHeight)
                        .scale(primaryActionScale)
                        .shadow(
                            elevation = 7.dp,
                            shape = searchButtonShape,
                            clip = false,
                            ambientColor = expressiveGlassStyle.accent.copy(alpha = 0.12f),
                            spotColor = expressiveGlassStyle.accent.copy(alpha = 0.20f)
                        )
                        .graphicsLayer { shape = searchButtonShape; clip = true },
                    shape = searchButtonShape,
                    color = Color.Transparent,
                    contentColor = Color.White,
                    border = BorderStroke(
                        1.5.dp,
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.82f),
                                expressiveGlassStyle.accent.copy(alpha = 0.44f),
                                Color.White.copy(alpha = 0.58f)
                            )
                        )
                    ),
                    interactionSource = primaryActionInteraction
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(expressiveGlassActionBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(15.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.04f), Color.Transparent)
                                    )
                                )
                        )
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = expressiveGlassStyle.onAccent)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Pesquisar",
                                fontWeight = FontWeight.Black,
                                fontSize = 17.sp,
                                color = expressiveGlassStyle.onAccent,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Black,
                                    shadow = Shadow(Color.Black.copy(alpha = 0.22f), Offset(0f, 1.5f), 2f)
                                )
                            )
                        }
                    }
                }
            } else {
                Button(
                    onClick = openProductSearch,
                    shape = searchButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(
                            min = when {
                                compactExpressive -> 54.dp
                                isExpressiveTheme -> 58.dp
                                else -> 56.dp
                            }
                        )
                        .expressiveShadow(searchButtonShape, 9.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pesquisar", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(if (screenProfile.veryCompact) 8.dp else 16.dp))

        if (searchQuery.isNotEmpty()) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                if (modernHome && useAdaptiveCatalogPanes(maxWidth.value.toInt(), maxHeight.value.toInt())) {
                    AdaptiveCatalogPanes(
                        products = searchResults,
                        selectedCode = adaptiveSelectionCode,
                        onSelect = { selected ->
                            adaptiveSelectionCode = selected.code
                            viewModel.onProductSearched(selected)
                        },
                        onClear = { viewModel.updateSearchQuery("") },
                        viewModel = viewModel,
                        appTheme = appTheme,
                        textPreferences = textPreferences,
                        vibrateOnClick = vibrateOnClick,
                        vibrator = vibrator
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = screenProfile.horizontalPadding, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (searchResults.isEmpty()) {
                            item { SearchEmptyState(onClear = { viewModel.updateSearchQuery("") }) }
                        } else {
                            itemsIndexed(searchResults, key = { _, it -> it.code }) { index, product ->
                                ProductCard(product, viewModel, index, appTheme, textPreferences, vibrateOnClick = vibrateOnClick, vibrator = vibrator)
                            }
                        }
                    }
                }
            }
        } else {
            val hasVisibleHomeSection = homeSettings.showCategories ||
                (homeSettings.showMostUsed && mostUsed.isNotEmpty()) ||
                latestAdded.isNotEmpty() ||
                (homeSettings.showHistory && history.isNotEmpty()) ||
                homeSettings.showFavorites
            LazyColumn(
                state = homeListState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (homeSettings.showCategories) {
                    item {
                        CategorySection(
                            viewModel = viewModel,
                            appTheme = appTheme,
                            textPreferences = textPreferences,
                            categories = activeCategoryNames,
                            onCategoryClick = { selectedCategory = it }
                        )
                    }
                }

                if (homeSettings.showMostUsed && mostUsed.isNotEmpty()) {
                    item(key = "home-most-used") {
                        SectionHeader("Mais Utilizados", textPreferences, actionLabel = "VER TODOS", onAction = { showMostUsedSheet = true })
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val fontScale = LocalDensity.current.fontScale
                            val modernCardWidth = if (modernHome) modernHomeCardWidth(
                                maxWidth.value.toInt(), fontScale, textPreferences.largeText
                            ).dp else null
                            LazyRow(
                                state = mostUsedListState,
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(mostUsed, key = { _, it -> it.code }) { index, product ->
                                    MiniProductCard(
                                        product = product,
                                        viewModel = viewModel,
                                        index = index,
                                        appTheme = appTheme,
                                        textPreferences = textPreferences,
                                        onProductClick = { selected ->
                                            viewModel.onProductSearched(selected)
                                            selectedMostUsedProduct = selected
                                        },
                                        vibrateOnClick = vibrateOnClick,
                                        vibrator = vibrator,
                                        modernWidth = modernCardWidth
                                    )
                                }
                            }
                        }
                    }
                }

                if (latestAdded.isNotEmpty()) {
                    if (isExpressiveGlassTheme) {
                        item(key = "glass-home-latest-header") {
                            SectionHeader("Últimos Adicionados", textPreferences)
                        }
                        itemsIndexed(
                            latestAdded,
                            key = { index, product -> "glass-home-latest-${product.code}-$index" }
                        ) { index, product ->
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                HistoryItem(
                                    product = product,
                                    viewModel = viewModel,
                                    index = index,
                                    appTheme = appTheme,
                                    textPreferences = textPreferences,
                                    vibrateOnClick = vibrateOnClick,
                                    vibrator = vibrator
                                )
                            }
                        }
                    } else {
                        item {
                            SectionHeader("Últimos Adicionados", textPreferences)
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                latestAdded.forEachIndexed { index, product ->
                                    HistoryItem(product, viewModel, index, appTheme, textPreferences, vibrateOnClick = vibrateOnClick, vibrator = vibrator)
                                }
                            }
                        }
                    }
                }

                if (homeSettings.showHistory && history.isNotEmpty()) {
                    val recentHistory = history.take(5)
                    if (isExpressiveGlassTheme) {
                        item(key = "glass-home-history-header") {
                            SectionHeader("Histórico Recente", textPreferences, actionLabel = "Limpar Histórico", onAction = { showClearHistoryDialog = true })
                        }
                        itemsIndexed(
                            recentHistory,
                            key = { index, product -> "glass-home-history-${product.code}-$index" }
                        ) { index, product ->
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                HistoryItem(
                                    product = product,
                                    viewModel = viewModel,
                                    index = index,
                                    appTheme = appTheme,
                                    textPreferences = textPreferences,
                                    vibrateOnClick = vibrateOnClick,
                                    vibrator = vibrator
                                )
                            }
                        }
                    } else {
                        item {
                            SectionHeader("Histórico Recente", textPreferences, actionLabel = "Limpar Histórico", onAction = { showClearHistoryDialog = true })
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                recentHistory.forEachIndexed { index, product ->
                                    HistoryItem(product, viewModel, index, appTheme, textPreferences, vibrateOnClick = vibrateOnClick, vibrator = vibrator)
                                }
                            }
                        }
                    }
                }

                if (isExpressiveGlassTheme) {
                    if (homeSettings.showFavorites) {
                        item(key = "glass-home-favorites-header") {
                            SectionHeader("Meus Favoritos", textPreferences)
                        }
                        if (favorites.isEmpty()) {
                            item(key = "glass-home-favorites-empty") {
    
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    shape = RoundedCornerShape(if (isExpressiveTheme) 22.dp else 16.dp),
                                    color = if (isExpressiveTheme) {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.FavoriteBorder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "Toque no coração de um produto para adicioná-lo aos seus favoritos.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            
                            }
                        } else {
                            itemsIndexed(
                                favorites,
                                key = { index, product -> "glass-home-favorite-${product.code}-$index" }
                            ) { index, product ->
                                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                    ProductCard(
                                        product = product,
                                        viewModel = viewModel,
                                        index = index,
                                        appTheme = appTheme,
                                        textPreferences = textPreferences,
                                        vibrateOnClick = vibrateOnClick,
                                        vibrator = vibrator
                                    )
                                }
                            }
                        }
                    }
                } else {
    if (homeSettings.showFavorites) {
                        item {
                            SectionHeader("Meus Favoritos", textPreferences)
                            if (favorites.isEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    shape = RoundedCornerShape(if (isExpressiveTheme) 22.dp else 16.dp),
                                    color = if (isExpressiveTheme) {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.FavoriteBorder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "Toque no coração de um produto para adicioná-lo aos seus favoritos.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    favorites.forEachIndexed { index, product ->
                                        ProductCard(product, viewModel, index, appTheme, textPreferences, vibrateOnClick = vibrateOnClick, vibrator = vibrator)
                                    }
                                }
                            }
                        }
                    }
    
                }
                if (!hasVisibleHomeSection) {
                    item {
                        Text(
                            "Nenhuma seção da Home está disponível no momento.",
                            modifier = Modifier.padding(horizontal = 16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        }

        val onboardingShown by viewModel.userPreferences.onboardingShown.collectAsState(initial = true)
        if (!onboardingShown) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.8f))
                    .clickable { viewModel.setOnboardingShown() }
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Use a barra de busca para encontrar produtos rapidamente pelo nome ou código.",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(48.dp))
                    Icon(
                        imageVector = Icons.Default.FavoriteBorder,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Toque no coração para favoritar os produtos que você mais usa.",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(48.dp))
                    Button(
                        onClick = { viewModel.setOnboardingShown() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Entendi, vamos lá!")
                    }
                }
            }
        }

        if (showQuickAddProduct && canQuickAddProduct) {
            QuickAddProductDialog(
                viewModel = viewModel,
                categories = activeCategoryNames,
                onDismiss = { showQuickAddProduct = false },
                onSaved = {
                    Toast.makeText(context, "Produto adicionado com sucesso!", Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showProductSearchSheet) {
            val sheetResultsFlow = remember(sheetQuery) { viewModel.searchProducts(sheetQuery) }
            val sheetResults by sheetResultsFlow.collectAsState(initial = emptyList())
            val searchKeyboard = remember { SearchKeyboardState() }
            val sheetState = rememberModalBottomSheetState(
                confirmValueChange = { target ->
                    if (target == SheetValue.Hidden) searchKeyboard.permitDismissal()
                    else if (target == SheetValue.PartiallyExpanded && searchKeyboard.sheetReady && searchKeyboard.imeVisible) {
                        searchKeyboard.hide(); false
                    } else true
                }
            )
            LaunchedEffect(sheetState.isVisible) {
                if (sheetState.isVisible) searchKeyboard.markSheetReady()
            }
            ModalBottomSheet(
                onDismissRequest = { showProductSearchSheet = false },
                sheetState = sheetState,
                properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !searchKeyboard.imeVisible),
                containerColor = if (isGlassSoftTheme || isExpressiveGlassTheme) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                BindSearchKeyboard(searchKeyboard)
                CompositionLocalProvider(LocalSearchKeyboardState provides searchKeyboard) {
                    Column(
                        modifier = Modifier.fillMaxWidth().dismissSearchKeyboardOnOutsideTap(searchKeyboard).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (canUseHomePriceSearch) {
                            Box(Modifier.fillMaxWidth().heightIn(min = 360.dp).fillMaxHeight(0.88f)) {
                                AcpConsultationScreen(
                                    canConfigure = canQuickAddProduct,
                                    embeddedHomeSearch = true,
                                    onNavigateBack = { showProductSearchSheet = false }
                                )
                            }
                        } else {
                            Text("Pesquisar Produtos", style = MaterialTheme.typography.headlineSmall)
                            val request = remember { FocusRequester() }
                            val ime = LocalSoftwareKeyboardController.current
                            LaunchedEffect(searchKeyboard.sheetReady) {
                                if (searchKeyboard.sheetReady) {
                                    withFrameNanos { }
                                    request.requestFocus()
                                    withFrameNanos { }
                                    ime?.show()
                                }
                            }
                            OutlinedTextField(
                                value = sheetQuery,
                                onValueChange = { sheetQuery = it },
                                modifier = Modifier.fillMaxWidth().searchKeyboardField(searchKeyboard).focusRequester(request),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { searchKeyboard.hide() }),
                                label = { Text("Pesquisar") }
                            )
                            val products = if (sheetQuery.isBlank()) {
                                viewModel.allProducts.value.sortedByDescending { it.id }.take(10)
                            } else sheetResults
                            Text(
                                if (sheetQuery.isBlank()) "Adicionados recentemente" else "Resultados",
                                style = MaterialTheme.typography.titleMedium
                            )
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(products, key = { _, item -> item.code }) { index, product ->
                                    ProductCard(product, viewModel, index, appTheme, textPreferences, vibrateOnClick = vibrateOnClick, vibrator = vibrator)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showMostUsedSheet) {
            ModalBottomSheet(
                onDismissRequest = { showMostUsedSheet = false },
                containerColor = if (isGlassSoftTheme || isExpressiveGlassTheme) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Mais Utilizados", style = MaterialTheme.typography.headlineSmall)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(mostUsed, key = { _, item -> item.code }) { index, product ->
                            ProductCard(
                                product = product,
                                viewModel = viewModel,
                                index = index,
                                appTheme = appTheme,
                                textPreferences = textPreferences,
                                onProductClick = { selected ->
                                    viewModel.onProductSearched(selected)
                                    selectedMostUsedProduct = selected
                                },
                                vibrateOnClick = vibrateOnClick,
                                vibrator = vibrator
                            )
                        }
                    }
                }
            }
        }

        selectedCategory?.let { category ->
                CategoryProductsSheet(
                category = category,
                viewModel = viewModel,
                appTheme = appTheme,
                textPreferences = textPreferences,
                isExpressiveGlassTheme = isExpressiveGlassTheme,
                vibrateOnClick = vibrateOnClick,
                vibrator = vibrator,
                onDismiss = { selectedCategory = null }
            )
        }

        if (showNotificationsSheet) {
            ModalBottomSheet(
                onDismissRequest = { showNotificationsSheet = false },
                containerColor = if (isGlassSoftTheme || isExpressiveGlassTheme) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Notificações", style = MaterialTheme.typography.headlineSmall)
                        TextButton(onClick = { viewModel.markAllNotificationsRead() }) { Text("Marcar todas como lidas") }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(notificationHistory, key = { _, item -> item.id }) { _, notification ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .glassSoftShadow(MaterialTheme.shapes.medium)
                                    .clickable {
                                        viewModel.markNotificationRead(notification.id)
                                        val profileSection = ProfileNotificationRouting.profileSection(notification.type)
                                        if (profileSection != null) {
                                            showNotificationsSheet = false
                                            onOpenProfileNotification(profileSection)
                                        } else {
                                            val directCode = notification.productCode?.trim().orEmpty()
                                            val notificationTarget = "${notification.title} ${notification.body}".trim()
                                            val normalizedTarget = normalizeNotificationText(notificationTarget)
                                            val codesInText = Regex("\\b\\d{4,14}\\b")
                                                .findAll(notificationTarget)
                                                .map { it.value }
                                                .toSet()
                                            val resolvedProduct = viewModel.allProducts.value.firstOrNull {
                                                directCode.isNotBlank() && it.code.trim() == directCode
                                            } ?: viewModel.allProducts.value.firstOrNull {
                                                it.code.trim() in codesInText
                                            } ?: viewModel.allProducts.value.firstOrNull {
                                                val normalizedName = normalizeNotificationText(it.name)
                                                normalizedName.isNotBlank() && normalizedTarget.contains(normalizedName)
                                            }
                                            selectedNotificationProduct = resolvedProduct
                                            resolvedProduct?.let(viewModel::onProductSearched)
                                            showNotificationsSheet = false
                                        }
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (notification.read) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer
                                )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(ProfileNotificationRouting.iconRes(notification.type)),
                                        contentDescription = null,
                                        tint = if (com.example.ui.theme.LocalExpressiveStyle.current.enabled) when (notification.type) {
                                            "NEW_TRAINING" -> Color(0xFF7B1FA2)
                                            "NEW_ENCARTE" -> Color(0xFF1976D2)
                                            "NEW_MAIL_DOCUMENTS" -> Color(0xFF00897B)
                                            "APP_UPDATE" -> Color(0xFF0097A7)
                                            "PROMOTION_UPDATED", "STORE_OFFER_ALERT" -> Color(0xFFE53935)
                                            "NEW_PRODUCT", "CODE_CHANGED" -> Color(0xFF388E3C)
                                            "SCHEDULE_INSERTED", "SCHEDULE_CHANGED", "TODAY_OFF", "TOMORROW_OFF" -> Color(0xFFEF6C00)
                                            else -> MaterialTheme.colorScheme.primary
                                        } else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(notification.title, fontWeight = FontWeight.Bold)
                                        Text(notification.body, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            notificationLabel(notification.type),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        selectedNotificationProduct?.let { product ->
            ProductBarcodeDialog(
                product = product,
                onDismiss = { selectedNotificationProduct = null },
                highlightedFromNotification = true,
                onProductUpdated = { updated ->
                    selectedNotificationProduct = updated
                    viewModel.updateProductLocally(updated)
                },
                onProductEdited = { old, updated ->
                    viewModel.updateProductSuspend(old, updated)
                },
                onProductDeleted = { target ->
                    viewModel.deleteProductSuspend(target)
                }
            )
        }

        selectedMostUsedProduct?.let { product ->
            ProductBarcodeDialog(
                product = product,
                onDismiss = { selectedMostUsedProduct = null },
                onProductUpdated = { updated ->
                    selectedMostUsedProduct = updated
                    viewModel.updateProductLocally(updated)
                },
                onProductEdited = { old, updated ->
                    viewModel.updateProductSuspend(old, updated)
                },
                onProductDeleted = { target ->
                    viewModel.deleteProductSuspend(target)
                }
            )
        }

        if (showClearHistoryDialog) {
            AlertDialog(
                onDismissRequest = { showClearHistoryDialog = false },
                title = { Text("Limpar Histórico") },
                text = { Text("Deseja limpar somente o histórico recente de produtos?") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.clearHistory()
                        showClearHistoryDialog = false
                    }) { Text("Limpar") }
                },
                dismissButton = {
                    TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancelar") }
                }
            )
        }

    }

private fun notificationLabel(type: String): String = when (type) {
    "NEW_PRODUCT" -> "NOVO PRODUTO"
    "CODE_CHANGED" -> "CÓDIGO ALTERADO"
    "SUGGESTION_FIXED" -> "SUGESTÃO CORRIGIDA"
    "PROMOTION_UPDATED" -> "OFERTA ATUALIZADA"
    "APP_UPDATE" -> "ATUALIZAÇÃO DO APP"
    "PROFILE_UPDATED" -> "MEU PERFIL"
    "HOURS_UPDATED" -> "BANCO DE HORAS"
    "POINT_UPDATED" -> "PONTO ATUALIZADO"
    "CLOCK_REMINDER" -> "LEMBRETE DE PONTO"
    "CLOCK_PENDING" -> "BATIDAS PENDENTES"
    "CLOCK_TODAY_OFF" -> "FOLGA DE HOJE"
    "CLOCK_TOMORROW_OFF" -> "FOLGA DE AMANHÃ"
    "BENEFIT_RELEASED" -> "CONVÊNIO LIBERADO"
    "BENEFIT_PURCHASE" -> "COMPRA NO CONVÊNIO"
    "TODAY_OFF" -> "FOLGA HOJE"
    "TOMORROW_OFF" -> "FOLGA AMANHÃ"
    "SCHEDULE_INSERTED" -> "ESCALA INSERIDA"
    "SCHEDULE_CHANGED" -> "ESCALA ALTERADA"
    "NEW_INSTALLATION" -> "NOVA INSTALAÇÃO"
    else -> "NOTIFICAÇÃO"
}

@Composable
fun SectionHeader(
    title: String,
    textPreferences: HomeTextPreferences = HomeTextPreferences(),
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val expressive = LocalExpressiveStyle.current.enabled
    val isFoco = LocalFocoTheme.current
    val expressiveGlass = LocalExpressiveGlassStyle.current
    val isExpressiveGlass = expressiveGlass.enabled
    val glassText = expressiveGlassTextTokens(expressiveGlass.accentName, expressiveGlass.isDark)
    val profile = rememberNrdScreenProfile()
    val compactExpressive = expressive && profile.compact
    val sectionIcon = when {
        title.contains("Mais Utilizados", ignoreCase = true) -> Icons.Default.BarChart
        title.contains("Últimos", ignoreCase = true) -> Icons.Default.NewReleases
        title.contains("Histórico", ignoreCase = true) -> Icons.Default.History
        title.contains("Favoritos", ignoreCase = true) -> Icons.Default.Favorite
        else -> Icons.Default.Search
    }
    val sectionAccent = when {
        isExpressiveGlass && expressiveGlass.accentName != "multicolor" -> expressiveGlass.accent
        title.contains("Mais Utilizados", ignoreCase = true) -> expressiveGlass.accent
        title.contains("Últimos", ignoreCase = true) -> expressiveGlass.tertiaryAccent
        title.contains("Histórico", ignoreCase = true) -> expressiveGlass.secondaryAccent
        title.contains("Favoritos", ignoreCase = true) -> if (isExpressiveGlass) expressiveGlass.accent else Color(0xFFEF4E56)
        else -> expressiveGlass.accent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (compactExpressive) 12.dp else 16.dp,
                vertical = if (compactExpressive) 4.dp else if (expressive) 7.dp else 2.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (expressive && !isExpressiveGlass) {
                val headerIconShape = RoundedCornerShape(if (compactExpressive) 10.dp else 12.dp)
                Box(
                    modifier = Modifier
                        .size(if (compactExpressive) 30.dp else 34.dp)
                        .then(
                            if (isExpressiveGlass) {
                                Modifier.glassSurface(headerIconShape, sectionAccent, elevation = 4.dp)
                            } else {
                                Modifier
                                    .clip(headerIconShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        sectionIcon,
                        contentDescription = null,
                        tint = if (isExpressiveGlass) sectionAccent else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(if (compactExpressive) 18.dp else 20.dp)
                    )
                }
                Spacer(Modifier.width(if (compactExpressive) 7.dp else 10.dp))
            }
            StylizedText(
                text = title,
                baseStyle = if (expressive || isFoco) {
                    MaterialTheme.typography.titleLarge.copy(fontSize = if (compactExpressive || isFoco) 18.sp else 19.sp, fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.labelMedium
                },
                boldOutline = textPreferences.boldOutline,
                uppercaseBold = textPreferences.uppercaseBold,
                color = if (isExpressiveGlass) glassText.primary else if (expressive || isFoco) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (actionLabel != null && onAction != null) {
            val actionShape = RoundedCornerShape(18.dp)
            TextButton(
                onClick = onAction,
                modifier = Modifier.then(
                    if (isExpressiveGlass) {
                        Modifier.glassSurface(actionShape, sectionAccent, elevation = 2.dp)
                    } else Modifier
                ),
                shape = actionShape,
                contentPadding = PaddingValues(
                    horizontal = if (compactExpressive) 5.dp else if (expressive) 8.dp else 12.dp,
                    vertical = if (compactExpressive) 4.dp else 6.dp
                ),
                colors = ButtonDefaults.textButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                StylizedText(
                    text = actionLabel,
                    baseStyle = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (expressive) FontWeight.ExtraBold else FontWeight.Normal
                    ),
                    boldOutline = textPreferences.boldOutline,
                    uppercaseBold = textPreferences.uppercaseBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (expressive) {
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(if (compactExpressive) 15.dp else 17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchEmptyState(onClear: () -> Unit) {
    val expressive = LocalExpressiveStyle.current.enabled
    val shape = if (expressive) RoundedCornerShape(28.dp) else RoundedCornerShape(20.dp)
    Card(
        modifier = Modifier.fillMaxWidth().glassSoftShadow(shape),
        colors = CardDefaults.cardColors(
            containerColor = if (expressive) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = shape
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text("Nenhum produto encontrado", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Tente uma parte do nome ou confira o código.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onClear) { Text("Limpar busca") }
        }
    }
}

/** All active categories are kept, including categories added in Painel Mestre. */
@Composable
internal fun ModernHomeCategories(
    categories: List<String>,
    isFoco: Boolean,
    textPreferences: HomeTextPreferences,
    onCategoryClick: (String) -> Unit
) {
    val glass = LocalExpressiveGlassStyle.current
    val dark = LocalNrdDarkMode.current
    val surface = MaterialTheme.colorScheme.surface
    val opaqueSurface = surface.copy(alpha = 1f)
    val fontScale = LocalDensity.current.fontScale * if (textPreferences.largeText) 1.2f else 1f
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        val columns = modernHomeCategoryColumns(maxWidth.value.toInt(), fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.chunked(columns).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { index, category ->
                        val categoryIndex = rowIndex * columns + index
                        val color = when (ProductStandards.categoryId(category)) {
                            "acougue", "frios" -> Color(0xFFEF4E56)
                            "cafeteria" -> Color(0xFF2B86D9)
                            "hortifruti" -> Color(0xFFF79A18)
                            "mercearia" -> Color(0xFF349B50)
                            "padaria" -> Color(0xFFC87830)
                            else -> homeStrongColors(categoryIndex).first
                        }
                        val accent = if (!isFoco && glass.enabled && glass.accentName != "multicolor")
                            glass.accent else color
                        val shape = RoundedCornerShape(if (isFoco) 16.dp else 18.dp)
                        val fill = if (isFoco) surface else lerp(
                            opaqueSurface, accent, if (dark) 0.23f else 0.18f
                        )
                        Surface(
                            onClick = { onCategoryClick(category) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = shape,
                            color = fill,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isFoco) MaterialTheme.colorScheme.outline.copy(alpha = if (dark) .55f else .36f)
                                else if (dark) glass.borderColor else Color.White.copy(alpha = .86f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                CategoryShortcutIcon(
                                    category = category,
                                    finish = if (isFoco) CategoryIconFinish.MATTE else CategoryIconFinish.EXPRESSIVE,
                                    fallbackTint = accent,
                                    modifier = Modifier.size(28.dp)
                                )
                                StylizedText(
                                    text = category,
                                    baseStyle = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 11.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold
                                    ),
                                    boldOutline = textPreferences.boldOutline,
                                    uppercaseBold = true,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
fun CategorySection(
    viewModel: MainViewModel,
    appTheme: String,
    textPreferences: HomeTextPreferences = HomeTextPreferences(),
    categories: List<String> = ProductStandards.officialCategories,
    onCategoryClick: (String) -> Unit = {}
) {
    val isFoco = LocalFocoTheme.current
    val glass = rememberGlassVisualStyle()
    val expressive = LocalExpressiveStyle.current.enabled
    val expressiveGlass = LocalExpressiveGlassStyle.current
    val isExpressiveGlass = expressiveGlass.enabled
    val glassText = expressiveGlassTextTokens(expressiveGlass.accentName, expressiveGlass.isDark)
    val profile = rememberNrdScreenProfile()
    val compactExpressive = expressive && profile.compact
    val categoryColors = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    )

    if (isFoco || expressive) {
        ModernHomeCategories(
            categories = categories,
            isFoco = isFoco,
            textPreferences = textPreferences,
            onCategoryClick = onCategoryClick
        )
        return
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = if (compactExpressive) 12.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(if (compactExpressive) 6.dp else 8.dp),
        modifier = Modifier.padding(bottom = 2.dp)
    ) {
        itemsIndexed(categories) { index, category ->
            val colors = categoryColors[index % categoryColors.size]
            val dynamicColors = if (appTheme == "multicolor") multicolorDynamicFill(index)
            else homeDynamicColors(index, appTheme, colors.first, colors.second)
            val strongColors = homeStrongColors(index)
            val liquidAccent = expressiveGlassCategoryAccent(expressiveGlass, category, index)
            val categoryGlassFill = when {
                isFoco -> MaterialTheme.colorScheme.surface
                glass.enabled -> glass.fill.copy(alpha = glass.alpha)
                isExpressiveGlass -> expressiveGlass.surfaceBase.copy(alpha = expressiveGlass.surfaceAlpha)
                expressive -> strongColors.first
                else -> dynamicColors.first
            }
            val categoryGlassBorder = when {
                isFoco -> MaterialTheme.colorScheme.outline
                glass.enabled -> glass.border
                isExpressiveGlass -> expressiveGlass.borderColor
                else -> Color.Transparent
            }
            val categoryShape = when {
                isExpressiveGlass -> CircleShape
                expressive -> RoundedCornerShape(if (compactExpressive) 18.dp else 22.dp)
                else -> RoundedCornerShape(16.dp)
            }
            Box(
                modifier = Modifier
                    .then(
                        if (isExpressiveGlass) {
                            Modifier.glassSurface(categoryShape, liquidAccent, elevation = 4.dp)
                        } else {
                            Modifier
                                .then(Modifier.glassSoftShadow(categoryShape))
                                .then(Modifier.expressiveShadow(categoryShape, 6.dp))
                                .clip(categoryShape)
                                .background(categoryGlassFill)
                                .border(1.dp, categoryGlassBorder, categoryShape)
                        }
                    )
                    .clickable { onCategoryClick(category) }
                    .then(if (isExpressiveGlass) Modifier.height(38.dp) else Modifier)
                    .padding(
                        horizontal = when {
                            isExpressiveGlass -> 14.dp
                            compactExpressive -> 13.dp
                            expressive -> 18.dp
                            else -> 16.dp
                        },
                        vertical = when {
                            isExpressiveGlass -> 0.dp
                            compactExpressive -> 8.dp
                            expressive -> 11.dp
                            else -> 10.dp
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (expressive || isFoco) {
                        CategoryShortcutIcon(
                            category = category,
                            finish = if (isFoco) CategoryIconFinish.MATTE else CategoryIconFinish.EXPRESSIVE,
                            fallbackTint = when {
                                isFoco -> strongColors.first
                                isExpressiveGlass -> liquidAccent
                                glass.enabled -> strongColors.first
                                else -> strongColors.second
                            },
                            modifier = Modifier.size(if (compactExpressive) 18.dp else 20.dp)
                        )
                        Spacer(Modifier.width(if (compactExpressive) 6.dp else 8.dp))
                    }
                    StylizedText(
                        text = category,
                        baseStyle = if (expressive) {
                            MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = if (isExpressiveGlass) 0.6.sp else MaterialTheme.typography.labelLarge.letterSpacing
                            )
                        } else {
                            MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        },
                        boldOutline = textPreferences.boldOutline,
                        uppercaseBold = true,
                        color = when {
                        isFoco -> MaterialTheme.colorScheme.onSurface
                        isExpressiveGlass -> glassText.primary
                            glass.enabled -> MaterialTheme.colorScheme.onSurface
                            expressive -> strongColors.second
                            else -> dynamicColors.second
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryProductsSheet(
    category: String,
    viewModel: MainViewModel,
    appTheme: String,
    textPreferences: HomeTextPreferences = HomeTextPreferences(),
    isExpressiveGlassTheme: Boolean = false,
    vibrateOnClick: Boolean = true,
    vibrator: Vibrator? = null,
    onDismiss: () -> Unit
) {
    val glass = rememberGlassVisualStyle()
    var query by remember { mutableStateOf("") }
    val productsFlow = remember(category, query) { viewModel.searchProductsByCategory(category, query) }
    val products by productsFlow.collectAsState(initial = emptyList())
    val searchKeyboard = remember { SearchKeyboardState() }
    val sheetState = rememberModalBottomSheetState(
        confirmValueChange = { target ->
            if (target == SheetValue.Hidden) searchKeyboard.permitDismissal()
            else true
        }
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !searchKeyboard.imeVisible),
        containerColor = if (glass.enabled) glass.fill.copy(alpha = glass.alpha) else MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        BindSearchKeyboard(searchKeyboard)
        Column(
            modifier = Modifier.fillMaxWidth().dismissSearchKeyboardOnOutsideTap(searchKeyboard).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StylizedText(
                text = category,
                baseStyle = MaterialTheme.typography.headlineSmall,
                boldOutline = textPreferences.boldOutline,
                uppercaseBold = true,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().searchKeyboardField(searchKeyboard),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { searchKeyboard.hide() }),
                label = { Text("Pesquisar em $category") }
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(products, key = { _, item -> item.code }) { index, product ->
                    ProductCard(
                        product,
                        viewModel,
                        index,
                        appTheme,
                        textPreferences,
                        vibrateOnClick = vibrateOnClick,
                        vibrator = vibrator
                    )
                }
            }
        }
    }
}

private fun normalizeNotificationText(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        .lowercase()
        .trim()

@Composable
private fun FavoriteToggleButton(
    product: Product,
    viewModel: MainViewModel,
    compact: Boolean = false
) {
    val expressiveGlass = LocalExpressiveGlassStyle.current
    val isExpressiveGlass = expressiveGlass.enabled
    val heartScale by animateFloatAsState(
        targetValue = if (product.isFavorite) 1.10f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "favorite-liquid-scale"
    )
    val heartAccent = expressiveGlass.accent
    val heartTint = if (product.isFavorite && !isExpressiveGlass) Color(0xFFEF4E56)
        else if (isExpressiveGlass) expressiveGlass.accent
        else MaterialTheme.colorScheme.primary
    IconButton(
        onClick = { viewModel.toggleFavorite(product) },
        modifier = Modifier
            .size(if (compact) 34.dp else 38.dp)
            .then(
                if (expressiveGlass.enabled) Modifier.glassSurface(
                    shape = CircleShape,
                    accent = heartAccent,
                    elevation = if (product.isFavorite) 4.dp else 2.dp
                ) else Modifier
            )
    ) {
        Icon(
            imageVector = if (product.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            contentDescription = if (product.isFavorite) "Remover dos favoritos" else "Adicionar aos favoritos",
            tint = heartTint,
            modifier = Modifier
                .size(if (compact) 19.dp else 21.dp)
                .scale(heartScale)
        )
    }
}

/** Uses the local catalog only. Price consultation, account permissions and
 * editing continue through their original screens and dialogs. */
@Composable
private fun AdaptiveCatalogPanes(
    products: List<Product>,
    selectedCode: String?,
    onSelect: (Product) -> Unit,
    onClear: () -> Unit,
    viewModel: MainViewModel,
    appTheme: String,
    textPreferences: HomeTextPreferences,
    vibrateOnClick: Boolean,
    vibrator: Vibrator?
) {
    val selected = products.firstOrNull { it.code == selectedCode }
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .32f))
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Text("Resultados da pesquisa", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (products.isEmpty()) item { SearchEmptyState(onClear = onClear) }
                    itemsIndexed(products, key = { _, product -> product.code }) { index, product ->
                        Box(Modifier.then(
                            if (product.code == selectedCode) Modifier.border(
                                2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)
                            ).padding(2.dp) else Modifier
                        )) {
                            ProductCard(
                                product, viewModel, index, appTheme, textPreferences,
                                onProductClick = onSelect,
                                vibrateOnClick = vibrateOnClick,
                                vibrator = vibrator
                            )
                        }
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .32f))
        ) {
            if (selected == null) {
                Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                    Text("Selecione um produto para ver o código e os detalhes.",
                        style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                }
            } else {
                AdaptiveCatalogDetail(selected, viewModel, textPreferences)
            }
        }
    }
}

@Composable
private fun AdaptiveCatalogDetail(
    product: Product,
    viewModel: MainViewModel,
    textPreferences: HomeTextPreferences
) {
    val context = LocalContext.current
    val isFoco = LocalFocoTheme.current
    var showDialog by remember(product.code) { mutableStateOf(false) }
    val photo = rememberOfficialProductImage(product.code, product.name, existingUrl = product.imageUrl)
    if (showDialog) {
        ProductBarcodeDialog(
            product = product,
            onDismiss = { showDialog = false },
            onProductUpdated = { viewModel.updateProductLocally(it) },
            onProductEdited = { old, updated -> viewModel.updateProductSuspend(old, updated) },
            onProductDeleted = { viewModel.deleteProductSuspend(it) }
        )
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (photo != null) {
            AsyncImage(
                model = photo,
                contentDescription = product.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.expandProductPhoto(photo, product.name).size(96.dp)
            )
        } else {
            Box(
                Modifier.size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                CategoryShortcutIcon(
                    category = product.category,
                    finish = if (isFoco) CategoryIconFinish.MATTE else CategoryIconFinish.EXPRESSIVE,
                    fallbackTint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(72.dp)
                )
            }
        }
        StylizedText(product.category, MaterialTheme.typography.labelMedium,
            textPreferences.boldOutline, true, MaterialTheme.colorScheme.onSurfaceVariant)
        StylizedText(product.displayName, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            textPreferences.boldOutline, textPreferences.uppercaseBold, MaterialTheme.colorScheme.onSurface, preserveCase = true)
        Text("Código cadastrado · ${product.unit.uppercase()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            product.code,
            modifier = Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)).padding(10.dp),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black, fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Button(
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Código do produto", product.code))
                if (clipboard != null) Toast.makeText(context, "Código copiado", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text("Copiar código", fontWeight = FontWeight.Bold) }
        androidx.compose.material3.OutlinedButton(
            onClick = { viewModel.toggleFavorite(product) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(if (product.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null)
            Spacer(Modifier.width(8.dp))
            Text(if (product.isFavorite) "Remover dos favoritos" else "Favoritar")
        }
        TextButton(onClick = { showDialog = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Ver detalhes e código de barras")
        }
    }
}

@Composable
fun ProductCard(
    product: Product,
    viewModel: MainViewModel,
    index: Int = 0,
    appTheme: String = "multicolor",
    textPreferences: HomeTextPreferences = HomeTextPreferences(),
    onProductClick: ((Product) -> Unit)? = null,
    vibrateOnClick: Boolean = true,
    vibrator: Vibrator? = null
) {
    val isFoco = LocalFocoTheme.current
    val glass = rememberGlassVisualStyle()
    val expressive = LocalExpressiveStyle.current.enabled
    val expressiveGlass = LocalExpressiveGlassStyle.current
    val isExpressiveGlass = expressiveGlass.enabled
    val glassText = expressiveGlassTextTokens(expressiveGlass.accentName, expressiveGlass.isDark)
    val performanceTier = LocalDevicePerformanceTier.current
    val profile = rememberNrdScreenProfile()
    val compactExpressive = expressive && profile.compact
    val cardShape = when {
        isFoco -> RoundedCornerShape(14.dp)
        isExpressiveGlass -> RoundedCornerShape(26.dp)
        expressive -> RoundedCornerShape(
            topStart = if (compactExpressive) 26.dp else 34.dp,
            topEnd = if (compactExpressive) 18.dp else 22.dp,
            bottomEnd = if (compactExpressive) 24.dp else 30.dp,
            bottomStart = if (compactExpressive) 20.dp else 26.dp
        )
        else -> RoundedCornerShape(24.dp)
    }
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var cardWidth by remember { mutableIntStateOf(0) }
    var cardHeight by remember { mutableIntStateOf(0) }
    val cardAccent = if (isExpressiveGlass) {
        expressiveGlassCardAccent(expressiveGlass, index)
    } else if (appTheme == "multicolor") {
        multicolorDynamicFill(index)
    } else {
        homeDynamicColors(
            index,
            appTheme,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
    val shareAccentColor = cardAccent.first.toArgb()
    val shareCodeColor = cardAccent.first.toArgb()
    val shareCodeTextColor = cardAccent.second.toArgb()
    val avatarColors = expressiveGlassAvatarColors(expressiveGlass, index)
    var showDialog by remember(product.code) { mutableStateOf(false) }
    if (showDialog) {
        ProductBarcodeDialog(
            product = product,
            onDismiss = { showDialog = false },
            onProductUpdated = { updated -> viewModel.updateProductLocally(updated) },
            onProductEdited = { old, updated ->
                viewModel.updateProductSuspend(old, updated)
            },
            onProductDeleted = { target ->
                viewModel.deleteProductSuspend(target)
            }
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isExpressiveGlass) {
                    Modifier.glassSurface(cardShape, cardAccent.first, elevation = 5.dp)
                } else {
                    Modifier
                        .glassSoftShadow(cardShape)
                        .clip(cardShape)
                        .background(
                            when {
                                glass.enabled -> glass.fill.copy(alpha = glass.alpha)
                                expressive -> MaterialTheme.colorScheme.surfaceContainerLow
                                else -> MaterialTheme.colorScheme.surface
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                glass.enabled -> glass.border
                                expressive -> MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            },
                            cardShape
                        )
                }
            )
            .onSizeChanged {
                cardWidth = it.width
                cardHeight = it.height
            }
            .vibrateClickable(
                vibrateOnClick = vibrateOnClick,
                vibrator = vibrator,
                onLongClick = {
                    scope.launch {
                        val copied = copyHomeProductCardToClipboard(
                            context = context,
                            widthRaw = cardWidth,
                            heightRaw = cardHeight,
                            product = product,
                            accentColor = shareAccentColor,
                            codeBackgroundColor = shareCodeColor,
                            codeTextColor = shareCodeTextColor
                        )
                        Toast.makeText(
                            context,
                            if (copied) "Copiado na Área de Transferência"
                            else "Não foi possível copiar o quadradinho.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            ) {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                if (onProductClick != null) {
                    onProductClick(product)
                } else {
                    viewModel.onProductSearched(product)
                    showDialog = true
                }
            }
            
            .padding(if (compactExpressive) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val displayedImageUrl = rememberOfficialProductImage(
                code = product.code,
                name = product.name,
                existingUrl = product.imageUrl
            )
            if (displayedImageUrl != null) {
            AsyncImage(
                model = displayedImageUrl,
                contentDescription = product.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.expandProductPhoto(displayedImageUrl, product.name)
                    .size(if (compactExpressive) 42.dp else 48.dp)
                    .then(if (performanceTier.isEntryLevel) Modifier else Modifier.clip(CircleShape))
            )
        } else {
            val dynColors = cardAccent
            Box(
                modifier = Modifier
                    .size(if (compactExpressive) 42.dp else 48.dp)
                    .then(
                        if (performanceTier.isEntryLevel) Modifier
                        else Modifier.clip(
                            if (expressive) RoundedCornerShape(if (compactExpressive) 14.dp else 16.dp)
                            else CircleShape
                        )
                    )
                    .background(if (isExpressiveGlass) avatarColors.first else dynColors.first),
                contentAlignment = Alignment.Center
            ) {
                StylizedText(
                    text = product.name.take(1),
                    baseStyle = MaterialTheme.typography.titleMedium,
                    boldOutline = textPreferences.boldOutline,
                    uppercaseBold = true,
                    color = if (isExpressiveGlass) avatarColors.second else dynColors.second
                )
            }
        }

        Spacer(modifier = Modifier.width(if (compactExpressive) 11.dp else 16.dp))

        Column(modifier = Modifier.weight(1f)) {
            StylizedText(
                text = product.displayName,
                baseStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                boldOutline = textPreferences.boldOutline,
                uppercaseBold = textPreferences.uppercaseBold,
                preserveCase = true,
                color = if (isExpressiveGlass) glassText.primary else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isExpressiveGlass) "•" else getCategoryIcon(product.category),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isExpressiveGlass) glassText.secondary else Color.Unspecified
                )
                Spacer(modifier = Modifier.width(4.dp))
                StylizedText(
                    text = product.category,
                    baseStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    boldOutline = textPreferences.boldOutline,
                    uppercaseBold = true,
                    color = if (isExpressiveGlass) glassText.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.width(if (compactExpressive) 8.dp else 12.dp))

        Column(horizontalAlignment = Alignment.End) {
            FavoriteToggleButton(product, viewModel, compact = compactExpressive)
            val codeShape = if (expressive) RoundedCornerShape(20.dp) else RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .then(
                        if (isExpressiveGlass) {
                            Modifier
                                .background(cardAccent.first, codeShape)
                                .border(1.dp, Color.White.copy(alpha = 0.72f), codeShape)
                        } else {
                            Modifier
                                .then(if (performanceTier.isEntryLevel) Modifier else Modifier.clip(codeShape))
                                .background(if (expressive) cardAccent.first else MaterialTheme.colorScheme.primaryContainer)
                        }
                    )
                    .padding(
                        horizontal = when {
                            compactExpressive -> 12.dp
                            expressive -> 18.dp
                            else -> 16.dp
                        },
                        vertical = when {
                            compactExpressive -> 7.dp
                            expressive -> 10.dp
                            else -> 8.dp
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = product.code,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = if (isFoco) (if (product.code.length > 10) 17.sp else 20.sp) else 16.sp,
                            fontFeatureSettings = if (isFoco) "tnum" else MaterialTheme.typography.titleMedium.fontFeatureSettings
                        ),
                        color = if (isExpressiveGlass) cardAccent.second else if (expressive) cardAccent.second else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = product.unit.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Black),
                        color = when {
                            isExpressiveGlass -> cardAccent.second
                            expressive -> cardAccent.second.copy(alpha = 0.78f)
                            appTheme == "multicolor" -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }
        }

    }
}


private suspend fun copyHomeProductCardToClipboard(
    context: Context,
    widthRaw: Int,
    heightRaw: Int,
    product: Product,
    accentColor: Int,
    codeBackgroundColor: Int,
    codeTextColor: Int
): Boolean = runCatching {

    val width = widthRaw.coerceAtLeast(1)
    val height = heightRaw.coerceAtLeast(1)
    val density = context.resources.displayMetrics.density
    fun dp(value: Float) = value * density

    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)

    val neutral = 0xFFE5E5E5.toInt()
    val border = 0xFFC7C7C7.toInt()
    val titleColor = 0xFF202124.toInt()
    val metaColor = 0xFF666666.toInt()

    canvas.drawColor(neutral)

    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = neutral
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = border
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    val outer = RectF(dp(1f), dp(1f), width - dp(1f), height - dp(1f))
    val radius = dp(22f)
    canvas.drawRoundRect(outer, radius, radius, cardPaint)
    canvas.drawRoundRect(outer, radius, radius, borderPaint)

    val pad = dp(16f)
    val circleSize = dp(48f).coerceAtMost(height - dp(20f))
    val circleCx = pad + circleSize / 2f
    val circleCy = height / 2f

    val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
    canvas.drawCircle(circleCx, circleCy, circleSize / 2f, circlePaint)

    val initialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = dp(18f)
    }
    val initialBaseline = circleCy - (initialPaint.ascent() + initialPaint.descent()) / 2f
    canvas.drawText(product.name.take(1).uppercase(), circleCx, initialBaseline, initialPaint)

    val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = codeTextColor
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        textSize = dp(16f)
    }
    val codeHorizontal = dp(14f)
    val codeWidth = (codePaint.measureText(product.code) + codeHorizontal * 2f)
        .coerceIn(dp(92f), dp(150f))
    val codeHeight = dp(48f).coerceAtMost(height - dp(20f))
    val codeRight = width - pad
    val codeLeft = codeRight - codeWidth
    val codeTop = (height - codeHeight) / 2f
    val codeRect = RectF(codeLeft, codeTop, codeRight, codeTop + codeHeight)
    val codeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = codeBackgroundColor }
    canvas.drawRoundRect(codeRect, dp(14f), dp(14f), codeBg)
    val codeBaseline = codeRect.centerY() - (codePaint.ascent() + codePaint.descent()) / 2f
    canvas.drawText(product.code, codeRect.centerX(), codeBaseline, codePaint)

    val textX = circleCx + circleSize / 2f + dp(16f)
    val textRight = codeLeft - dp(14f)
    val maxTextWidth = (textRight - textX).coerceAtLeast(dp(80f))

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = titleColor
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = dp(17f)
    }
    val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = metaColor
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = dp(11f)
    }

    fun drawWrapped(
        text: String,
        paint: Paint,
        startX: Float,
        startY: Float,
        maxWidth: Float,
        maxLines: Int,
        lineHeight: Float
    ): Float {
        var remaining = text.trim()
        var y = startY
        repeat(maxLines) { lineIndex ->
            if (remaining.isEmpty()) return y
            var count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
            if (count < remaining.length) {
                val wordEnd = remaining.lastIndexOf(' ', count - 1)
                if (wordEnd > 0) count = wordEnd
            }
            var line = remaining.take(count).trim()
            remaining = remaining.drop(count).trim()
            if (lineIndex == maxLines - 1 && remaining.isNotEmpty()) {
                while (line.isNotEmpty() && paint.measureText("${line}…") > maxWidth) {
                    line = line.dropLast(1)
                }
                line += "…"
                remaining = ""
            }
            canvas.drawText(line, startX, y, paint)
            y += lineHeight
        }
        return y
    }

    val titleLineHeight = dp(20f)
    val metaLineHeight = dp(15f)
    val titleStart = (height / 2f - dp(10f)).coerceAtLeast(dp(24f))
    val afterTitle = drawWrapped(
        product.displayName,
        titlePaint,
        textX,
        titleStart,
        maxTextWidth,
        2,
        titleLineHeight
    )
    drawWrapped(
        "${getCategoryIcon(product.category)} ${product.category.uppercase()}",
        metaPaint,
        textX,
        (afterTitle + dp(3f)).coerceAtMost(height - dp(10f)),
        maxTextWidth,
        1,
        metaLineHeight
    )

    val file = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        directory.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > 24 * 60 * 60 * 1000L) old.delete()
        }
        val safeName = product.name
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
            .ifBlank { "produto" }
        File(directory, "nrd-home-${safeName}-${System.currentTimeMillis()}.png").also { target ->
            FileOutputStream(target).use { stream ->
                check(output.compress(Bitmap.CompressFormat.PNG, 100, stream))
            }
        }
    }

    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, "Produto NRD", uri))
    true
}.getOrDefault(false)

@Composable
fun MiniProductCard(
    product: Product,
    viewModel: MainViewModel,
    index: Int = 0,
    appTheme: String = "multicolor",
    textPreferences: HomeTextPreferences = HomeTextPreferences(),
    onProductClick: ((Product) -> Unit)? = null,
    vibrateOnClick: Boolean = true,
    vibrator: Vibrator? = null,
    modernWidth: Dp? = null
) {
    val isFoco = LocalFocoTheme.current
    val modern = modernWidth != null
    val glass = rememberGlassVisualStyle()
    val expressive = LocalExpressiveStyle.current.enabled
    val expressiveGlass = LocalExpressiveGlassStyle.current
    val isExpressiveGlass = expressiveGlass.enabled
    val glassText = expressiveGlassTextTokens(expressiveGlass.accentName, expressiveGlass.isDark)
    val performanceTier = LocalDevicePerformanceTier.current
    val profile = rememberNrdScreenProfile()
    val compactExpressive = expressive && profile.compact
    val cardShape = when {
        isFoco -> RoundedCornerShape(14.dp)
        isExpressiveGlass -> RoundedCornerShape(26.dp)
        expressive -> RoundedCornerShape(
            topStart = if (compactExpressive) 24.dp else 30.dp,
            topEnd = if (compactExpressive) 15.dp else 18.dp,
            bottomEnd = if (compactExpressive) 28.dp else 34.dp,
            bottomStart = if (compactExpressive) 18.dp else 22.dp
        )
        else -> RoundedCornerShape(24.dp)
    }
    val cardAccent = if (isExpressiveGlass) {
        expressiveGlassCardAccent(expressiveGlass, index)
    } else if (appTheme == "multicolor") {
        multicolorDynamicFill(index)
    } else {
        homeDynamicColors(
            index,
            appTheme,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
    val strongAccent = if (isExpressiveGlass) cardAccent else homeStrongColors(index)
    val avatarColors = expressiveGlassAvatarColors(expressiveGlass, index)
    var showDialog by remember(product.code) { mutableStateOf(false) }
    if (showDialog) {
        ProductBarcodeDialog(
            product = product,
            onDismiss = { showDialog = false },
            onProductUpdated = { updated -> viewModel.updateProductLocally(updated) },
            onProductEdited = { old, updated ->
                viewModel.updateProductSuspend(old, updated)
            },
            onProductDeleted = { target ->
                viewModel.deleteProductSuspend(target)
            }
        )
    }
    Column(
        modifier = Modifier
            .then(
                if (modernWidth != null) {
                    Modifier.width(modernWidth).heightIn(min = 132.dp).clip(cardShape)
                } else if (isExpressiveGlass) {
                    Modifier
                        .width(if (compactExpressive) 154.dp else 176.dp)
                        .height(if (compactExpressive) 164.dp else 184.dp)
                } else {
                    Modifier
                        .widthIn(
                            min = when {
                                compactExpressive -> 138.dp
                                expressive -> 154.dp
                                else -> 144.dp
                            },
                            max = when {
                                compactExpressive -> 164.dp
                                expressive -> 184.dp
                                else -> 176.dp
                            }
                        )
                        .heightIn(
                            min = when {
                                compactExpressive -> 154.dp
                                expressive -> 176.dp
                                textPreferences.largeText -> 168.dp
                                else -> 132.dp
                            }
                        )
                        .glassSoftShadow(cardShape)
                        .expressiveShadow(cardShape, 7.dp)
                        .clip(cardShape)
                }
            )
            .then(
                if (isExpressiveGlass) {
                    Modifier.glassSurface(cardShape, cardAccent.first, elevation = 5.dp)
                } else {
                    Modifier
                        .background(
                            when {
                                glass.enabled -> glass.fill.copy(alpha = glass.alpha)
                                expressive -> MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                                else -> MaterialTheme.colorScheme.surface
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                glass.enabled -> glass.border
                                expressive -> MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                                isFoco -> MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            },
                            cardShape
                        )
                }
            )
            .vibrateClickable(vibrateOnClick, vibrator) {
                if (onProductClick != null) {
                    onProductClick(product)
                } else {
                    viewModel.onProductSearched(product)
                    showDialog = true
                }
            }
            
            .padding(
                when {
                    modern -> 8.dp
                    compactExpressive -> 9.dp
                    expressive -> 12.dp
                    else -> 10.dp
                }
            ),
        verticalArrangement = Arrangement.spacedBy(
            when {
                compactExpressive -> 5.dp
                expressive -> 7.dp
                else -> 5.dp
            }
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            val displayedImageUrl = rememberOfficialProductImage(
                code = product.code,
                name = product.name,
                existingUrl = product.imageUrl
            )
            if (displayedImageUrl != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(displayedImageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = product.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.expandProductPhoto(displayedImageUrl, product.name)
                        .size(
                            when {
                                modern -> 34.dp
                                compactExpressive -> 46.dp
                                expressive -> 54.dp
                                else -> 32.dp
                            }
                        )
                        .then(
                            if (performanceTier.isEntryLevel) Modifier
                            else Modifier.clip(
                                if (expressive) RoundedCornerShape(if (compactExpressive) 14.dp else 17.dp)
                                else CircleShape
                            )
                        )
                        .background(if (isExpressiveGlass) avatarColors.first else cardAccent.first)
                        .then(
                            if (isExpressiveGlass && !performanceTier.isEntryLevel) Modifier.border(
                                1.dp,
                                Color.White.copy(alpha = 0.82f),
                                RoundedCornerShape(if (compactExpressive) 14.dp else 17.dp)
                            ) else Modifier
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(
                            when {
                                modern -> 34.dp
                                compactExpressive -> 46.dp
                                expressive -> 54.dp
                                else -> 32.dp
                            }
                        )
                        .then(
                            if (performanceTier.isEntryLevel) Modifier
                            else Modifier.clip(
                                if (expressive) RoundedCornerShape(if (compactExpressive) 14.dp else 17.dp)
                                else CircleShape
                            )
                        )
                        .background(if (isExpressiveGlass) avatarColors.first else cardAccent.first)
                        .then(
                            if (isExpressiveGlass && !performanceTier.isEntryLevel) Modifier.border(
                                1.dp,
                                Color.White.copy(alpha = 0.82f),
                                RoundedCornerShape(if (compactExpressive) 14.dp else 17.dp)
                            ) else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    StylizedText(
                        text = product.name.take(1),
                        baseStyle = MaterialTheme.typography.titleMedium.copy(fontSize = if (expressive) 18.sp else 14.sp),
                        boldOutline = textPreferences.boldOutline,
                        uppercaseBold = true,
                        color = if (isExpressiveGlass) avatarColors.second else if (expressive) strongAccent.first else cardAccent.second
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                FavoriteToggleButton(product, viewModel, compact = compactExpressive)
                if (expressive && !modern) {
                    val unitShape = RoundedCornerShape(14.dp)
                    Box(
                        modifier = Modifier
                            .then(
                                if (isExpressiveGlass) {
                                    Modifier
                                        .background(cardAccent.first, unitShape)
                                        .border(1.dp, Color.White.copy(alpha = 0.78f), unitShape)
                                } else {
                                    Modifier
                                        .clip(unitShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = product.unit.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                            color = if (isExpressiveGlass) cardAccent.second else MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    Text(
                        text = product.unit.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        StylizedText(
            text = product.displayName,
            baseStyle = MaterialTheme.typography.titleMedium.copy(
                fontSize = when {
                    modern -> 12.sp
                    compactExpressive -> 14.sp
                    expressive -> 15.sp
                    else -> 14.sp
                },
                fontWeight = if (expressive) FontWeight.ExtraBold else FontWeight.Bold
            ),
            boldOutline = textPreferences.boldOutline,
            uppercaseBold = textPreferences.uppercaseBold,
            preserveCase = true,
            color = if (isExpressiveGlass) glassText.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (isExpressiveGlass) "•" else getCategoryIcon(product.category),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (isExpressiveGlass) glassText.secondary else Color.Unspecified
            )
            Spacer(modifier = Modifier.width(4.dp))
            StylizedText(
                text = product.category,
                baseStyle = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                ),
                boldOutline = textPreferences.boldOutline,
                uppercaseBold = true,
                color = if (isExpressiveGlass) glassText.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = product.code,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Black,
                    fontFeatureSettings = if (isFoco) "tnum" else MaterialTheme.typography.titleMedium.fontFeatureSettings,
                    fontSize = when {
                        modern -> if (product.code.length > 10) 12.sp else 18.sp
                    isFoco -> if (product.code.length > 10) 16.sp else 20.sp
                        compactExpressive -> 16.sp
                        expressive -> 18.sp
                        else -> 16.sp
                    }
                ),
                color = if (modern) MaterialTheme.colorScheme.onPrimaryContainer else if (isExpressiveGlass) glassText.primary else if (isFoco) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = if (modern || isFoco) Modifier.weight(1f, fill = false).background(
                    MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp)
                ).padding(horizontal = 4.dp, vertical = 2.dp) else Modifier,
                maxLines = if (modern) Int.MAX_VALUE else 1,
                overflow = if (modern) TextOverflow.Clip else TextOverflow.Ellipsis
            )
            if (expressive && !modern) {
                Box(
                    modifier = Modifier
                        .then(
                            if (isExpressiveGlass) {
                                Modifier
                                    .background(cardAccent.first, CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.78f), CircleShape)
                            } else {
                                Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            }
                        )
                        .padding(if (compactExpressive) 5.dp else 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = "Abrir produto",
                        tint = if (isExpressiveGlass) cardAccent.second else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(if (compactExpressive) 16.dp else 18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun HistoryItem(
    product: Product,
    viewModel: MainViewModel,
    index: Int = 0,
    appTheme: String = "multicolor",
    textPreferences: HomeTextPreferences = HomeTextPreferences(),
    vibrateOnClick: Boolean = true,
    vibrator: Vibrator? = null
) {
    val isFoco = LocalFocoTheme.current
    val glass = rememberGlassVisualStyle()
    val expressive = LocalExpressiveStyle.current.enabled
    val expressiveGlass = LocalExpressiveGlassStyle.current
    val isExpressiveGlass = expressiveGlass.enabled
    val glassText = expressiveGlassTextTokens(expressiveGlass.accentName, expressiveGlass.isDark)
    val performanceTier = LocalDevicePerformanceTier.current
    val profile = rememberNrdScreenProfile()
    val compactExpressive = expressive && profile.compact
    val itemShape = when {
        isExpressiveGlass -> RoundedCornerShape(36.dp)
        expressive -> RoundedCornerShape(
            topStart = if (compactExpressive) 22.dp else 28.dp,
            topEnd = if (compactExpressive) 14.dp else 18.dp,
            bottomEnd = if (compactExpressive) 26.dp else 32.dp,
            bottomStart = if (compactExpressive) 17.dp else 21.dp
        )
        else -> RoundedCornerShape(16.dp)
    }
    var showDialog by remember { mutableStateOf(false) }
    if (showDialog) {
        ProductBarcodeDialog(
            product = product,
            onDismiss = { showDialog = false },
            onProductUpdated = { updated -> viewModel.updateProductLocally(updated) },
            onProductEdited = { old, updated ->
                viewModel.updateProductSuspend(old, updated)
            },
            onProductDeleted = { target ->
                viewModel.deleteProductSuspend(target)
            }
        )
    }
    val dynColors = if (isExpressiveGlass) {
        expressiveGlassCardAccent(expressiveGlass, index)
    } else {
        homeDynamicColors(
            index,
            appTheme,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
    val strongColors = if (isExpressiveGlass) dynColors else homeStrongColors(index)
    val historyOrbBrush = remember(dynColors.first, expressiveGlass.isDark) {
        Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (expressiveGlass.isDark) 0.48f else 0.82f),
                dynColors.first.copy(alpha = 0.92f),
                dynColors.first.copy(alpha = 0.72f)
            )
        )
    }
    val historyOrbBorder = remember(dynColors.first) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.92f), dynColors.first.copy(alpha = 0.64f)))
    }

    if (expressive) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isExpressiveGlass) Modifier.heightIn(min = 64.dp)
                    else Modifier.heightIn(min = if (compactExpressive) 72.dp else 84.dp)
                )
                .then(
                    when {
                        isExpressiveGlass -> Modifier.glassSurface(itemShape, dynColors.first, elevation = 3.dp)
                        glass.enabled -> Modifier
                            .glassSoftShadow(itemShape)
                            .expressiveShadow(itemShape, 6.dp)
                            .clip(itemShape)
                            .background(glass.fill.copy(alpha = glass.alpha))
                            .border(1.dp, strongColors.first.copy(alpha = 0.42f), itemShape)
                        else -> Modifier
                            .glassSoftShadow(itemShape)
                            .expressiveShadow(itemShape, 6.dp)
                            .clip(itemShape)
                            .background(dynColors.first.copy(alpha = 0.62f))
                            .border(1.dp, strongColors.first.copy(alpha = 0.52f), itemShape)
                    }
                )
                .vibrateClickable(vibrateOnClick, vibrator) {
                    viewModel.onProductSearched(product)
                    showDialog = true
                }
                
                .padding(
                    horizontal = if (compactExpressive) 8.dp else 10.dp,
                    vertical = if (isExpressiveGlass) 4.dp else if (compactExpressive) 7.dp else 9.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val historyIconShape = if (isExpressiveGlass) CircleShape else RoundedCornerShape(if (compactExpressive) 12.dp else 15.dp)
            Box(
                modifier = Modifier
                    .size(if (isExpressiveGlass) 50.dp else if (compactExpressive) 38.dp else 46.dp)
                    .then(
                        if (isExpressiveGlass) {
                            Modifier
                                .background(historyOrbBrush, CircleShape)
                                .border(1.dp, historyOrbBorder, CircleShape)
                        } else {
                            Modifier
                                .clip(historyIconShape)
                                .background(strongColors.first)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = "Histórico",
                    tint = if (isExpressiveGlass) dynColors.second else strongColors.second,
                    modifier = Modifier.size(if (compactExpressive) 19.dp else 23.dp)
                )
            }
            Spacer(modifier = Modifier.width(if (compactExpressive) 7.dp else 9.dp))
            val displayedImageUrl = rememberOfficialProductImage(
                code = product.code,
                name = product.name,
                existingUrl = product.imageUrl
            )
            if (displayedImageUrl != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(displayedImageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = product.name,
                    contentScale = ContentScale.Crop,
                            modifier = Modifier.expandProductPhoto(displayedImageUrl, product.name)
                                .size(if (compactExpressive) 46.dp else 54.dp)
                                .then(
                                    if (performanceTier.isEntryLevel) Modifier
                                    else Modifier.clip(RoundedCornerShape(if (compactExpressive) 13.dp else 16.dp))
                                )
                        .background(MaterialTheme.colorScheme.surface)
                )
                Spacer(modifier = Modifier.width(if (compactExpressive) 7.dp else 10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                StylizedText(
                    text = product.displayName,
                    baseStyle = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (compactExpressive) 13.sp else 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    boldOutline = textPreferences.boldOutline,
                    uppercaseBold = textPreferences.uppercaseBold,
                    preserveCase = true,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isExpressiveGlass) "•" else getCategoryIcon(product.category),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (isExpressiveGlass) glassText.secondary else Color.Unspecified
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    StylizedText(
                        text = product.category,
                        baseStyle = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        ),
                        boldOutline = textPreferences.boldOutline,
                        uppercaseBold = true,
                        color = if (isExpressiveGlass) glassText.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "Código: ${product.code}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpressiveGlass) glassText.primary else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            FavoriteToggleButton(product, viewModel, compact = compactExpressive)
            Box(
                modifier = Modifier,
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = "Abrir produto",
                    tint = if (isExpressiveGlass) expressiveGlass.accent else strongColors.first,
                    modifier = Modifier
                        .padding(if (isExpressiveGlass) 4.dp else 0.dp)
                        .size(if (compactExpressive) 20.dp else 24.dp)
                )
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassSoftShadow(itemShape)
            .clip(itemShape)
            .background(
                if (glass.enabled) glass.fill.copy(alpha = glass.alpha)
                else if (isFoco) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
            )
            .border(
                1.dp,
                if (glass.enabled) glass.border else if (isFoco) MaterialTheme.colorScheme.outline.copy(alpha = 0.32f) else dynColors.first,
                itemShape
            )
            .vibrateClickable(vibrateOnClick, vibrator) {
                viewModel.onProductSearched(product)
                showDialog = true
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = if (isFoco) Modifier.weight(1f) else Modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = "Histórico",
                tint = if (isFoco) strongColors.first else dynColors.first,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                StylizedText(
                    text = product.displayName,
                    baseStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                    boldOutline = textPreferences.boldOutline,
                    uppercaseBold = textPreferences.uppercaseBold,
                    preserveCase = true,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = getCategoryIcon(product.category),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    StylizedText(
                        text = product.category,
                        baseStyle = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        ),
                        boldOutline = textPreferences.boldOutline,
                        uppercaseBold = true,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Código: ${product.code}",
                    style = if (isFoco) MaterialTheme.typography.titleSmall.copy(
                        fontSize = 17.sp, fontWeight = FontWeight.Black, fontFeatureSettings = "tnum"
                    ) else MaterialTheme.typography.bodySmall,
                    color = if (isFoco) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
                )
            }
        }
        FavoriteToggleButton(product, viewModel, compact = true)
    }
}

@Composable
fun NordestaoLogo() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LogoCircle(color = Color(0xFFD32F2F), icon = Icons.Default.Eco)
            LogoCircle(color = Color(0xFF388E3C), icon = Icons.Default.Restaurant)
            LogoCircle(color = Color(0xFFF57C00), icon = Icons.Default.BakeryDining)
            LogoCircle(color = Color(0xFF1976D2), icon = Icons.Default.LocalLaundryService)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.Start) {
            Text(
                text = "supermercado",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    fontSize = 8.sp
                ),
                color = Color.DarkGray
            )
            Text(
                text = "Nordestão",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                ),
                color = Color(0xFF424242)
            )
        }
    }
}

@Composable
fun LogoCircle(color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(color = color, shape = CircleShape)
            .border(width = 1.dp, color = Color.White, shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(16.dp)
        )
    }
}

fun getCategoryIcon(category: String): String {
    return when (category.lowercase()) {
        "padaria" -> "🥖"
        "açougue" -> "🥩"
        "hortifruti" -> "🥬"
        "frios" -> "🧀"
        "cafeteria" -> "☕"
        "mercearia" -> "🛒"
        else -> "🏷️"
    }
}

fun generateBarcodeBitmap(data: String, profile: String = "Padrão"): ImageBitmap? {
    try {
        val writer = MultiFormatWriter()
        val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java)
        hints[EncodeHintType.MARGIN] = 0

        val baseWidth = when (profile) {
            "Symbol" -> 800
            "Datalogic" -> 1200
            else -> 1024
        }
        val baseHeight = when (profile) {
            "Symbol" -> 200
            "Datalogic" -> 300
            else -> 256
        }

        val format = if (
            data.length == 13 &&
            data.all { it in '0'..'9' } &&
            hasValidEan13Checksum(data)
        ) BarcodeFormat.EAN_13 else BarcodeFormat.CODE_128

        // Ask ZXing for the symbol's natural module width, then scale whole modules
        // onto a white canvas so rasterization cannot shrink or crop quiet zones.
        val raw = writer.encode(data, format, 1, baseHeight, hints)
        val quietModules = when (format) {
            // EAN-13 requires 11X on the left and 7X on the right. A symmetric 14X
            // quiet zone gives the fixed reader additional horizontal alignment room.
            BarcodeFormat.EAN_13 -> 14
            else -> when (profile) {
                "Symbol" -> 12
                "Datalogic" -> 14
                else -> 10
            }
        }
        val moduleScale = ((baseWidth - 2 * quietModules) / raw.width).coerceAtLeast(1)
        val symbolWidth = raw.width * moduleScale
        val quietPixels = quietModules * moduleScale
        val left = maxOf((baseWidth - symbolWidth) / 2, quietPixels)
        val width = maxOf(baseWidth, left + symbolWidth + quietPixels)
        val output = com.google.zxing.common.BitMatrix(width, baseHeight)
        for (x in 0 until raw.width) {
            if (raw.get(x, 0)) {
                output.setRegion(left + x * moduleScale, 0, moduleScale, baseHeight)
            }
        }

        val bitmap = android.graphics.Bitmap.createBitmap(
            width,
            baseHeight,
            android.graphics.Bitmap.Config.ARGB_8888
        )
        val pixels = IntArray(width * baseHeight) { android.graphics.Color.WHITE }
        for (y in 0 until baseHeight) {
            for (x in 0 until width) {
                if (output.get(x, y)) pixels[y * width + x] = android.graphics.Color.BLACK
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, baseHeight)
        return bitmap.asImageBitmap()
    } catch (_: Exception) {
        return null
    }
}

private fun hasValidEan13Checksum(value: String): Boolean {
    if (value.length != 13 || value.any { it !in '0'..'9' }) return false
    val weightedSum = value.take(12).mapIndexed { index, digit ->
        digit.digitToInt() * if (index % 2 == 0) 1 else 3
    }.sum()
    return (10 - weightedSum % 10) % 10 == value.last().digitToInt()
}

@Composable
fun ThemeBanner(
    appTheme: String,
    backgroundUrl: String? = null,
    imageScale: Float = 1f,
    imageOffsetX: Float = 0f,
    imageOffsetY: Float = 0f,
    imageStretchX: Float = 1f,
    imageStretchY: Float = 1f,
    modifier: Modifier = Modifier
) {
    val normalizedTheme = when (appTheme.trim().lowercase()) {
        "multicolor", "glass", "expressive" -> "multicolor"
        "gold" -> "gold"
        "green" -> "green"
        "blue" -> "blue"
        "orange" -> "orange"
        "foco" -> "foco"
        else -> "red"
    }

    val fallbackModel: Any = when (normalizedTheme) {
        "multicolor" -> R.drawable.theme_multicolor_header
        "foco" -> R.drawable.home_banner_foco
        else -> "file:///android_asset/themes/theme_${normalizedTheme}.jpg"
    }
    val imageModel: Any = backgroundUrl?.takeIf {
        it.startsWith("https://") || it.startsWith("http://")
    }?.let(com.example.data.training.TrainingImageUrl::normalize) ?: fallbackModel

    val safeScale = imageScale.coerceIn(0.5f, 3f)
    val safeOffsetX = imageOffsetX.coerceIn(-1f, 1f)
    val safeOffsetY = imageOffsetY.coerceIn(-1f, 1f)
    val safeStretchX = imageStretchX.coerceIn(0.5f, 2.5f)
    val safeStretchY = imageStretchY.coerceIn(0.5f, 2.5f)
    AsyncImage(
        model = imageModel,
        contentDescription = "Banner do tema $normalizedTheme",
        error = if (normalizedTheme == "foco") painterResource(R.drawable.home_banner_foco) else null,
        modifier = modifier.graphicsLayer {
            scaleX = safeScale * safeStretchX
            scaleY = safeScale * safeStretchY
            translationX = size.width * safeOffsetX
            translationY = size.height * safeOffsetY
        },
        contentScale = ContentScale.Fit,
        alignment = Alignment.Center
    )
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.vibrateClickable(
    vibrateOnClick: Boolean,
    vibrator: Vibrator?,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier {
    fun vibrate() {
        if (vibrateOnClick && vibrator != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(50)
            }
        }
    }

    return if (onLongClick == null) {
        clickable {
            vibrate()
            onClick()
        }
    } else {
        combinedClickable(
            onClick = {
                vibrate()
                onClick()
            },
            onLongClick = {
                vibrate()
                onLongClick()
            }
        )
    }
}

