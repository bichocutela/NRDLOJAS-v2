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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.promotions.StoreProductImageRepository
import com.example.data.promotions.strictImageEan

/** Used by a campaign LazyColumn item, never by campaign-wide prefetch. */
@Composable
internal fun CampaignProductPhoto(ean: String?, modifier: Modifier = Modifier) {
    val exactEan = remember(ean) { strictImageEan(ean) }
    var url by remember(exactEan) { mutableStateOf<String?>(null) }
    var loaded by remember(exactEan, url) { mutableStateOf(false) }

    if (exactEan != null) {
        LaunchedEffect(exactEan) {
            // Send only the packaging barcode, not a campaign/title/price or ACP credentials.
            url = StoreProductImageRepository.shared.findExactEan(exactEan)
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
