package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.promotions.ManualProductPhotos
import com.example.data.promotions.ProductImageSources
import com.example.data.promotions.PromofarmaImageRepository
import com.example.data.promotions.StoreProductImageRepository
import com.example.data.promotions.StructuredEanImageRepository
import com.example.data.promotions.strictCampaignPhotoGtin
import com.example.util.ImageUrlHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Used by a campaign LazyColumn item, never by campaign-wide prefetch. */
@Composable
internal fun CampaignProductPhoto(ean: String?, modifier: Modifier = Modifier, internalCode: String? = null, directUrl: String? = null) {
    val context = LocalContext.current
    val policy by ProductImageSources.updates.collectAsState(initial = ProductImageSources.Policy(enabled = emptySet()))
    val savedPhotos by ManualProductPhotos.updates.collectAsState(initial = emptyMap())
    val originalGtin = remember(ean) { strictCampaignPhotoGtin(ean) }
    var resolvedGtin by remember(ean, internalCode) { mutableStateOf(originalGtin) }
    // A photo saved for the retail ERP code isn't proof of a different valid case GTIN.
    val manual = ManualProductPhotos.selected(savedPhotos, code = "", barcode = resolvedGtin.orEmpty())
    var url by remember(ean, internalCode, manual, policy, directUrl) { mutableStateOf<String?>(null) }
    var loaded by remember(ean, internalCode, url) { mutableStateOf(false) }

    LaunchedEffect(ean, internalCode, manual, policy, directUrl) {
        suspend fun display(candidate: String?): Boolean {
            if (candidate == null) return false
            val result = try {
                context.imageLoader.execute(ImageRequest.Builder(context).data(candidate).size(256, 256).build())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return false
            }
            if (result !is SuccessResult) return false
            url = candidate
            return true
        }

        fun savedUrl(value: String?): String? = value?.trim()?.takeIf { it.isNotBlank() }
            ?.let(ImageUrlHelper::normalizeUrl)
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

        if (display(savedUrl(manual))) return@LaunchedEffect
        if (display(savedUrl(directUrl))) return@LaunchedEffect
        while (true) {
            // The storefront receives only an exact GTIN or an explicit ERP code, never campaign details.
            val storefront = StoreProductImageRepository.shared.lookupCampaignPhoto(ean, internalCode)
            val verifiedGtin = storefront.ean ?: originalGtin
            if (resolvedGtin != verifiedGtin) {
                resolvedGtin = verifiedGtin
                val saved = ManualProductPhotos.selected(savedPhotos, code = "", barcode = verifiedGtin.orEmpty())
                if (saved != manual && display(savedUrl(saved))) return@LaunchedEffect
            }
            if (display(storefront.url)) return@LaunchedEffect
            val selection = ProductImageSources.select(
                policy, verifiedGtin,
                lookup = { source, code ->
                    if (source == "promofarma") PromofarmaImageRepository.get(context).lookup(code)
                    else StructuredEanImageRepository.get(context).lookup(source, code)
                },
                display = { display(it) },
                    onDisplayFailure = { source, code, url -> ProductImageSources.markUndisplayable(context, source, code, url) }
            )
            if (selection.displayed) return@LaunchedEffect
            val retryAt = listOfNotNull(storefront.retryAt, selection.retryAt).minOrNull() ?: return@LaunchedEffect
            delay((retryAt - System.currentTimeMillis()).coerceAtLeast(1_000L))
        }
    }

    Box(
        modifier = modifier.size(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (loaded) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded) {
            Icon(
                Icons.Default.Inventory,
                contentDescription = null, // Decorative; the corresponding product name is displayed beside it.
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(25.dp)
            )
        }
        url?.let {
            AsyncImage(
                model = it,
                contentDescription = if (loaded) "Foto do produto" else null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
                onSuccess = { loaded = true },
                onError = { loaded = false }
            )
        }
    }
}
