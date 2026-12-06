package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.example.R
import com.example.data.FirebaseService
import com.example.data.RemoteLauncherIconSettings
import com.example.data.LauncherIconCalendar
import com.example.data.LauncherIconPeriod
import com.example.data.LauncherIconFit
import com.example.util.AppIconManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private data class LauncherIconOption(
    val key: String,
    val name: String,
    val resource: Int,
    val adaptive: Int? = null
)

private val launcherIconOptions = listOf(
    LauncherIconOption("multicolor", "Multicolor original", R.drawable.icon_multicolor_original),
    LauncherIconOption("multicolor_glass", "Multicolorido Glass 2.0", R.drawable.icon_multicolor_glass, R.drawable.icon_multicolor_glass_launcher),
    LauncherIconOption("christmas", "Natal", R.drawable.icon_christmas, R.drawable.icon_christmas_launcher),
    LauncherIconOption("new_year", "Fim de ano", R.drawable.icon_new_year, R.drawable.icon_new_year_launcher),
    LauncherIconOption("summer", "Verão", R.drawable.icon_summer, R.drawable.icon_summer_launcher),
    LauncherIconOption("carnival", "Carnaval", R.drawable.icon_carnival, R.drawable.icon_carnival_launcher),
    LauncherIconOption("fathers_day", "Dia dos Pais", R.drawable.icon_fathers_day, R.drawable.icon_fathers_day_launcher),
    LauncherIconOption("mothers_day", "Dia das Mães", R.drawable.icon_mothers_day, R.drawable.icon_mothers_day_launcher),
    LauncherIconOption("easter", "Páscoa", R.drawable.icon_easter, R.drawable.icon_easter_launcher),
    LauncherIconOption("sao_joao", "São João", R.drawable.icon_sao_joao, R.drawable.icon_sao_joao_launcher)
)

@Composable
internal fun MestreLauncherIconSettings() {
    val remoteFlow = remember { FirebaseService.observeLauncherIconSettings() }
    val remote by remoteFlow.collectAsState(initial = RemoteLauncherIconSettings())
    var selectedTheme by remember(remote.theme) { mutableStateOf(remote.theme) }
    val supportsCalendar = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
    val suggestedPeriods = remember {
        if (supportsCalendar) LauncherIconCalendar.suggested(LauncherIconCalendar.today()) else emptyList()
    }
    var calendarPeriods by remember(remote.calendarPeriods) {
        mutableStateOf(remote.calendarPeriods ?: suggestedPeriods)
    }
    var startDate by remember(remote.startDate) { mutableStateOf(remote.startDate.orEmpty()) }
    var endDate by remember(remote.endDate) { mutableStateOf(remote.endDate.orEmpty()) }
    var message by remember { mutableStateOf<String?>(null) }
    var calendarMessage by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var fitting by remember { mutableStateOf<LauncherIconOption?>(null) }
    var fitSaving by remember { mutableStateOf(false) }
    var fitMessage by remember { mutableStateOf<String?>(null) }
    var fitError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var diagnostic by remember { mutableStateOf(AppIconManager.diagnose(context, remote)) }
    val selected = launcherIconOptions.firstOrNull { it.key == selectedTheme } ?: launcherIconOptions.first()

    fun openDatePicker(current: String, onSelected: (String) -> Unit) {
        val calendar = Calendar.getInstance()
        runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(current)?.let { calendar.time = it }
        }
        android.app.DatePickerDialog(
            context,
            { _, year, month, day -> onSelected("%04d-%02d-%02d".format(Locale.US, year, month + 1, day)) },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    fitting?.let { option ->
        option.adaptive?.let { adaptive ->
            LauncherIconFitEditor(
                theme = option.key,
                title = option.name,
                artwork = option.resource,
                adaptive = adaptive,
                publishedFit = remote.fits[option.key] ?: LauncherIconFit.STANDARD,
                saving = fitSaving,
                error = fitError,
                onDismiss = { fitting = null },
                onPublish = { fit ->
                    fitSaving = true
                    fitError = null
                    scope.launch {
                        try {
                            FirebaseService.saveLauncherIconFit(option.key, fit).fold(
                                onSuccess = {
                                    fitMessage = "Tamanho ${fit.label()} publicado para ${option.name}. A agenda não mudou."
                                    fitting = null
                                },
                                onFailure = { fitError = "Não foi possível publicar o tamanho. Confira sua conexão e permissão." }
                            )
                        } finally { fitSaving = false }
                    }
                }
            )
        }
    }

    MestreSectionHeader(
        title = "Ícones",
        description = "Escolha a arte e programe quando ela será exibida para todos os usuários."
    )
    Spacer(Modifier.height(10.dp))
    if (supportsCalendar) OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Agenda dos ícones", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                when (remote.calendarEnabled) {
                    true -> "Agenda automática ativa."
                    false -> "Seleção manual ativa. Publique a agenda para voltar ao automático."
                    null -> "Datas sugeridas do calendário brasileiro. Um ícone manual ainda válido tem prioridade."
                },
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "Início e fim inclusivos, no horário de Natal (RN). Datas comemorativas têm prioridade sobre Verão. " +
                    "Fora dos períodos: Multicolorido Glass 2.0.",
                style = MaterialTheme.typography.bodySmall
            )
            calendarPeriods.forEach { period ->
                val label = launcherIconOptions.firstOrNull { it.key == period.theme }?.name ?: period.theme
                Text(label, style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        openDatePicker(period.startDate) { date ->
                            calendarPeriods = calendarPeriods.map { if (it.theme == period.theme) it.copy(startDate = date) else it }
                            calendarMessage = null
                        }
                    }, modifier = Modifier.weight(1f)) {
                        Text("Início: ${period.startDate}")
                    }
                    TextButton(onClick = {
                        openDatePicker(period.endDate) { date ->
                            calendarPeriods = calendarPeriods.map { if (it.theme == period.theme) it.copy(endDate = date) else it }
                            calendarMessage = null
                        }
                    }, modifier = Modifier.weight(1f)) {
                        Text("Fim: ${period.endDate}")
                    }
                }
            }
            Button(
                onClick = {
                    scope.launch {
                        saving = true
                        try {
                            val ok = FirebaseService.saveLauncherIconCalendar(calendarPeriods)
                            calendarMessage = if (ok) "Agenda dos ícones publicada." else FirebaseService.lastError
                        } finally { saving = false }
                    }
                },
                enabled = !saving && calendarPeriods.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Publicar as datas do calendário") }
            TextButton(
                enabled = !saving,
                onClick = {
                    scope.launch {
                        saving = true
                        try {
                            val ok = FirebaseService.saveLauncherIconCalendar(null)
                            if (ok) calendarPeriods = suggestedPeriods
                            calendarMessage = if (ok) "Calendário anual publicado com as datas sugeridas." else FirebaseService.lastError
                        } finally { saving = false }
                    }
                }
            ) { Text("Usar datas sugeridas todos os anos") }
            calendarMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }

    Spacer(Modifier.height(12.dp))
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Escolha um ícone", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            launcherIconOptions.forEach { option ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        selectedTheme = option.key
                        message = null
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (selectedTheme == option.key) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(option.resource),
                            contentDescription = option.name,
                            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                        RadioButton(selected = selectedTheme == option.key, onClick = {
                            selectedTheme = option.key
                            message = null
                        })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(option.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (selectedTheme == option.key) "Selecionado para publicação" else "Toque para ver e selecionar",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selectedTheme == option.key) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Text("Ícone selecionado: ${selected.name}", fontWeight = FontWeight.SemiBold)
            val selectedAdaptive = selected.adaptive
            if (supportsCalendar && selectedAdaptive != null) {
                val publishedFit = remote.fits[selected.key] ?: LauncherIconFit.STANDARD
                Box(
                    modifier = Modifier.fillMaxWidth().height(150.dp).clickable(
                        onClickLabel = "Ajustar tamanho de ${selected.name}"
                    ) { fitError = null; fitMessage = null; fitting = selected },
                    contentAlignment = Alignment.Center
                ) {
                    LauncherIconFitPreview(selected.key, selected.resource, selectedAdaptive,
                        publishedFit.zoomPercent.toFloat(), false, false, 112)
                }
                TextButton(onClick = { fitError = null; fitMessage = null; fitting = selected }) {
                    Text("Ajustar tamanho · ${publishedFit.label()}")
                }
                fitMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            } else {
                Image(
                    painter = painterResource(selected.resource),
                    contentDescription = "Prévia do ícone ${selected.name}",
                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(22.dp)),
                    contentScale = ContentScale.Fit
                )
            }
            Text("Período de exibição para todos", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("Use o formato AAAA-MM-DD. Deixe em branco para não limitar aquele lado do período.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = {},
                        label = { Text("Data inicial") },
                        placeholder = { Text("Toque para escolher") },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        readOnly = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Box(Modifier.matchParentSize().clickable {
                        openDatePicker(startDate) { startDate = it; message = null }
                    })
                }
                Box(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = endDate,
                        onValueChange = {},
                        label = { Text("Data final") },
                        placeholder = { Text("Toque para escolher") },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        readOnly = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Box(Modifier.matchParentSize().clickable {
                        openDatePicker(endDate) { endDate = it; message = null }
                    })
                }
            }
            Button(
                onClick = {
                    scope.launch {
                        saving = true
                        val ok = FirebaseService.saveLauncherIconSettings(
                            RemoteLauncherIconSettings(selectedTheme, startDate.trim().ifBlank { null }, endDate.trim().ifBlank { null })
                        )
                        message = if (ok) "Ícone publicado para todos os usuários." else FirebaseService.lastError ?: "Não foi possível publicar."
                        saving = false
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(if (saving) "Publicando..." else "Publicar seleção manual")
            }
            message?.let { Text(it, color = if (it.startsWith("Ícone")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
        }
    }

    Spacer(Modifier.height(12.dp))
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Diagnóstico do launcher", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Dados reais recebidos e retornados pelo Android. Toque em atualizar depois de abrir o app.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Firestore: tema=${diagnostic.remoteTheme}, início=${diagnostic.remoteStartDate ?: "-"}, fim=${diagnostic.remoteEndDate ?: "-"}, revisão=${diagnostic.remoteRevision}")
            Text("Esperado: ${diagnostic.expectedTheme} → ${diagnostic.expectedAlias}")
            Text("Habilitados agora: ${diagnostic.enabledAliases.joinToString().ifBlank { "nenhum" }}")
            Text("Resultado da última aplicação: ${diagnostic.lastResult}")
            Text("Último alias solicitado: ${diagnostic.lastAlias}")
            Text("Último erro: ${diagnostic.lastError}")
            Text("Estados dos aliases:", fontWeight = FontWeight.SemiBold)
            diagnostic.componentStates.forEach { (alias, state) ->
                Text("• $alias = $state", style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = { diagnostic = AppIconManager.diagnose(context, remote) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Atualizar diagnóstico")
            }
        }
    }
}
