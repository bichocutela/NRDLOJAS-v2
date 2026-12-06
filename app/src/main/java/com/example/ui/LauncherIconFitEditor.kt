package com.example.ui

import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.LauncherIconFit
import com.example.data.LauncherIconFitting
import kotlin.math.roundToInt

internal fun LauncherIconFit.label(): String = when (this) {
    LauncherIconFit.STANDARD -> "Atual"
    LauncherIconFit.PLUS_5 -> "+5%"
    LauncherIconFit.PLUS_10 -> "+10%"
}

@Composable
internal fun LauncherIconFitEditor(
    theme: String,
    title: String,
    artwork: Int,
    adaptive: Int,
    publishedFit: LauncherIconFit,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onPublish: (LauncherIconFit) -> Unit
) {
    var applyFit by remember(theme, publishedFit) { mutableStateOf(publishedFit) }
    var zoom by remember(theme, publishedFit) { mutableFloatStateOf(publishedFit.zoomPercent.toFloat()) }
    var round by remember(theme) { mutableStateOf(false) }
    var guide by remember(theme) { mutableStateOf(true) }
    val previewOnly = zoom != applyFit.zoomPercent.toFloat()
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Ajustar ícone: $title") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Compare como a arte ocupa o espaço na gaveta. O recorte real varia de acordo com o aparelho.")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Publicado")
                        LauncherIconFitPreview(theme, artwork, adaptive, publishedFit.zoomPercent.toFloat(), round, false, 54)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Prévia")
                        LauncherIconFitPreview(theme, artwork, adaptive, zoom, round, guide, 54)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !round, onClick = { round = false }, label = { Text("Quadrado") })
                    FilterChip(selected = round, onClick = { round = true }, label = { Text("Redondo") })
                }
                TextButton(onClick = { guide = !guide }) {
                    Text(if (guide) "Ocultar guia de segurança" else "Mostrar guia de segurança")
                }
                Text("Zoom da prévia: +${zoom.roundToInt()}%")
                Slider(
                    value = zoom,
                    onValueChange = { zoom = it.roundToInt().toFloat() },
                    valueRange = 0f..22f,
                    enabled = !saving
                )
                if (guide) Text("A linha indica a área segura. Mantenha o texto e os enfeites dentro dela.", style = MaterialTheme.typography.bodySmall)
                Text("Tamanho que será publicado", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LauncherIconFit.entries.forEach { fit ->
                        FilterChip(
                            selected = fit == applyFit,
                            onClick = { applyFit = fit; zoom = fit.zoomPercent.toFloat() },
                            enabled = !saving,
                            label = { Text(fit.label()) }
                        )
                    }
                }
                Text(
                    if (previewOnly) "O zoom livre é só para visualizar. Toque em um tamanho acima para aplicar."
                    else "A publicação ajusta apenas este estilo nos aparelhos atualizados. A agenda não muda.",
                    style = MaterialTheme.typography.bodySmall
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onPublish(applyFit) },
                enabled = !saving && !previewOnly && applyFit != publishedFit
            ) { Text(if (saving) "Publicando..." else "Publicar tamanho") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Fechar") } }
    )
}

@Composable
internal fun LauncherIconFitPreview(
    theme: String,
    artwork: Int,
    adaptive: Int,
    zoom: Float,
    round: Boolean,
    guide: Boolean,
    sizeDp: Int
) {
    val context = LocalContext.current
    val backgroundLayer = remember(context, adaptive) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            (ContextCompat.getDrawable(context, adaptive) as? AdaptiveIconDrawable)?.background?.mutate()
        else null
    }
    val mask = if (round) CircleShape else RoundedCornerShape(28)
    val layerSize = sizeDp.dp * LauncherIconFitting.previewFraction(theme, zoom)
    Box(Modifier.size(sizeDp.dp).clip(mask), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val bg = backgroundLayer ?: return@Canvas
            val inset = (size.width / 4f).roundToInt()
            bg.setBounds(-inset, -inset, size.width.roundToInt() + inset, size.height.roundToInt() + inset)
            bg.draw(drawContext.canvas.nativeCanvas)
        }
        Image(
            painter = painterResource(artwork),
            contentDescription = null,
            modifier = Modifier.size(layerSize),
            contentScale = ContentScale.Fit
        )
        if (guide) Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha = 0.9f), radius = size.minDimension * 66f / 144f, style = Stroke(width = 1.dp.toPx()))
        }
    }
}
