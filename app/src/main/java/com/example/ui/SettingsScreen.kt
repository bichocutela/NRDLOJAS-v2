package com.example.ui

import com.example.util.FcmTopicSubscription
import com.example.util.NotificationHelper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import com.example.ui.theme.getDynamicThemeColor
import com.example.ui.theme.LocalGlassSoftStyle
import com.example.ui.theme.glassSoftBackgroundColors
import com.example.ui.theme.glassSoftShadow
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.LocalExpressiveGlassStyle
import com.example.ui.theme.LocalDevicePerformanceTier
import com.example.ui.theme.expressiveGlassBackgroundColors
import com.example.ui.theme.expressiveShadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: MainViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    
    val vibrateOnClick by viewModel.userPreferences.vibrateOnClick.collectAsState(initial = true)
    val vibrateOnFound by viewModel.userPreferences.vibrateOnFound.collectAsState(initial = true)
    val largeText by viewModel.userPreferences.largeText.collectAsState(initial = false)
    val fontScale by viewModel.userPreferences.fontScale.collectAsState(initial = 1.0f)
    var interfaceScaleDraft by remember(fontScale) { mutableFloatStateOf(fontScale) }
    val barcodeNumberScale by viewModel.userPreferences.barcodeNumberScale.collectAsState(initial = 1.0f)
    val barcodeTitleScale by viewModel.userPreferences.barcodeTitleScale.collectAsState(initial = 1.0f)
    val boldOutline by viewModel.userPreferences.boldOutline.collectAsState(initial = false)
    val uppercaseBold by viewModel.userPreferences.uppercaseBold.collectAsState(initial = false)
    val appTheme by viewModel.userPreferences.appTheme.collectAsState(initial = "multicolor")
    val appearanceMode by viewModel.userPreferences.appearanceMode.collectAsState(initial = "system")
    val glassAccentColor by viewModel.userPreferences.glassAccentColor.collectAsState(initial = "multicolor")
    val glassTransparency by viewModel.userPreferences.glassTransparency.collectAsState(initial = 0.55f)
    val glassType by viewModel.userPreferences.glassType.collectAsState(initial = "soft")
    val expressiveStyle by viewModel.userPreferences.expressiveStyle.collectAsState(initial = "solid")
    val expressiveGlassAccentColor by viewModel.userPreferences.expressiveGlassAccentColor.collectAsState(initial = "multicolor")
    val expressiveGlassTransparency by viewModel.userPreferences.expressiveGlassTransparency.collectAsState(initial = 0.58f)
    val expressiveGlassFluidity by viewModel.userPreferences.expressiveGlassFluidity.collectAsState(initial = 0.68f)
    val expressiveGlassTone by viewModel.userPreferences.expressiveGlassTone.collectAsState(initial = 0.45f)
    val expressiveGlassFinish by viewModel.userPreferences.expressiveGlassFinish.collectAsState(initial = "glass")
    val expressiveGlassWater by viewModel.userPreferences.expressiveGlassWater.collectAsState(initial = "pure")
    val expressiveWaterOpacity by viewModel.userPreferences.expressiveWaterOpacity.collectAsState(initial = 0.32f)
    val expressiveReflectionOpacity by viewModel.userPreferences.expressiveReflectionOpacity.collectAsState(initial = 0.32f)
    var expressiveGlassTransparencyDraft by remember(expressiveGlassTransparency) { mutableFloatStateOf(expressiveGlassTransparency) }
    var expressiveGlassFluidityDraft by remember(expressiveGlassFluidity) { mutableFloatStateOf(expressiveGlassFluidity) }
    var expressiveWaterOpacityDraft by remember(expressiveWaterOpacity) { mutableFloatStateOf(expressiveWaterOpacity) }
    var expressiveReflectionOpacityDraft by remember(expressiveReflectionOpacity) { mutableFloatStateOf(expressiveReflectionOpacity) }
    val glassStyle = LocalGlassSoftStyle.current
    val expressiveGlassStyleValue = LocalExpressiveGlassStyle.current
    val currentExpressiveStyle = LocalExpressiveStyle.current
    val performanceTier = LocalDevicePerformanceTier.current
    val supportsExpressiveGlass = performanceTier.enableComplexShaders
    val selectedExpressiveStyle = if (supportsExpressiveGlass) expressiveStyle else "solid"
    val isExpressive = currentExpressiveStyle.enabled
    val isExpressiveGlass = supportsExpressiveGlass && currentExpressiveStyle.isGlass
    val expressiveSliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        activeTickColor = MaterialTheme.colorScheme.onPrimary,
        inactiveTrackColor = if (isExpressive) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val expressiveSwitchColors = SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary,
        checkedBorderColor = MaterialTheme.colorScheme.primary,
        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        uncheckedBorderColor = MaterialTheme.colorScheme.outline
    )
    
    val notificationsEnabled by viewModel.userPreferences.notificationsEnabled.collectAsState(initial = true)
    val notificationsProductAddedEnabled by viewModel.userPreferences.notificationsProductAddedEnabled.collectAsState(initial = true)
    val notificationsCodeChangedEnabled by viewModel.userPreferences.notificationsCodeChangedEnabled.collectAsState(initial = true)
    val appearanceExpanded by viewModel.userPreferences.settingsAppearanceExpanded.collectAsState(initial = false)
    val notificationsExpanded by viewModel.userPreferences.settingsNotificationsExpanded.collectAsState(initial = false)
    val feedbackExpanded by viewModel.userPreferences.settingsFeedbackExpanded.collectAsState(initial = false)
    var textExpanded by rememberSaveable { mutableStateOf(false) }
    var textAdvancedExpanded by rememberSaveable { mutableStateOf(false) }
    var dynamicExpanded by rememberSaveable { mutableStateOf(false) }
    var vibrationExpanded by rememberSaveable { mutableStateOf(false) }
    var historyExpanded by rememberSaveable { mutableStateOf(false) }

    var showSuggestionDialog by remember { mutableStateOf(false) }
    var suggestionText by remember { mutableStateOf("") }
    var suggestionSending by remember { mutableStateOf(false) }
    var selectedCorrectedSuggestion by remember { mutableStateOf<com.example.data.ProductSuggestion?>(null) }
    var suggestionPendingDeletion by remember { mutableStateOf<com.example.data.ProductSuggestion?>(null) }
    var deletingSuggestion by remember { mutableStateOf(false) }
    val installationId by produceState(initialValue = "") {
        value = viewModel.userPreferences.getOrCreateInstallationId()
    }
    val userSuggestions by remember(installationId) {
        com.example.data.FirebaseService.observeUserSuggestions(installationId)
    }.collectAsState(initial = emptyList())
    val publicSuggestions by com.example.data.FirebaseService.observePublicSuggestions().collectAsState(initial = emptyList())

    Scaffold(
        containerColor = if (glassStyle.enabled || isExpressive) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Configurações") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = when {
                        glassStyle.enabled || isExpressive -> androidx.compose.ui.graphics.Color.Transparent
                        else -> getDynamicThemeColor(0, appTheme, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary).first
                    },
                    titleContentColor = if (glassStyle.enabled || isExpressive) MaterialTheme.colorScheme.onBackground else getDynamicThemeColor(0, appTheme, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary).second,
                    navigationIconContentColor = if (glassStyle.enabled || isExpressive) MaterialTheme.colorScheme.onBackground else getDynamicThemeColor(0, appTheme, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary).second
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            
            PersonalSettingsSection(
                title = "Aparência",
                summary = "${personalThemeLabel(appTheme)} · ${personalAppearanceModeLabel(appearanceMode)}",
                expanded = appearanceExpanded,
                onToggle = { coroutineScope.launch { viewModel.userPreferences.setSettingsAppearanceExpanded(!appearanceExpanded) } }
            ) {
            Text("Tema do Aplicativo", style = MaterialTheme.typography.titleMedium, color = getDynamicThemeColor(1, appTheme, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary).first)
            
            var expandedThemeMenu by remember { mutableStateOf(false) }
            val themeOptions = personalThemeOptions

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = themeOptions.find { it.first == appTheme }?.second ?: "Multicolorido",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Selecione o Tema") },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                        .expressiveShadow(if (isExpressive) RoundedCornerShape(22.dp) else MaterialTheme.shapes.extraSmall, 5.dp),
                    shape = if (isExpressive) RoundedCornerShape(22.dp) else MaterialTheme.shapes.extraSmall,
                )
                Box(Modifier.matchParentSize().clickable(onClick = { expandedThemeMenu = !expandedThemeMenu }))
                DropdownMenu(

                    expanded = expandedThemeMenu,
                    onDismissRequest = { expandedThemeMenu = false }
                ) {
                    themeOptions.forEach { (themeKey, themeLabel) ->
                        DropdownMenuItem(
                            text = { Text(themeLabel) },
                            onClick = {
                                coroutineScope.launch { viewModel.userPreferences.setAppTheme(themeKey) }
                                expandedThemeMenu = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Modo de aparência",
                style = MaterialTheme.typography.titleMedium,
                color = getDynamicThemeColor(2, appTheme, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary).first
            )
            Spacer(modifier = Modifier.height(4.dp))

            val normalizedAppearanceMode = appearanceMode.takeIf { it in setOf("light", "dark", "system") } ?: "system"
            val appearanceOptions = listOf(
                "light" to "Claro",
                "dark" to "Escuro",
                "system" to "Padrão"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                appearanceOptions.forEach { (modeKey, modeLabel) ->
                    val isSelected = normalizedAppearanceMode == modeKey
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .glassSoftShadow(MaterialTheme.shapes.medium, 4.dp)
                            .clickable {
                                coroutineScope.launch {
                                    viewModel.userPreferences.setAppearanceMode(modeKey)
                                }
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        ),
                        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(modeLabel, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            Text(
                if (normalizedAppearanceMode == "dark") {
                    "Modo escuro ativo: os destaques seguem a cor predominante do tema selecionado."
                } else if (normalizedAppearanceMode == "system") {
                    "Padrão segue a configuração de aparência do telefone."
                } else {
                    "Modo claro ativo."
                },
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (appTheme == "expressive") {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Estilo do Expressivo",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "O layout permanece o mesmo. A variação muda somente o acabamento das superfícies.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf("solid" to "Sólido", "glass" to "Glass Expressivo")
                        .filter { it.first == "solid" || supportsExpressiveGlass }
                        .forEach { (styleKey, styleLabel) ->
                        val selected = selectedExpressiveStyle == styleKey
                        val previewShape = RoundedCornerShape(28.dp)
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .expressiveShadow(previewShape, if (selected) 8.dp else 4.dp)
                                .clickable {
                                    coroutineScope.launch {
                                        viewModel.userPreferences.setExpressiveStyle(styleKey)
                                    }
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    styleKey == "glass" && isExpressiveGlass -> MaterialTheme.colorScheme.surface
                                    selected -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                contentColor = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            ),
                            border = BorderStroke(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = previewShape
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(
                                        androidx.compose.ui.graphics.Color(0xFFEF4E56),
                                        androidx.compose.ui.graphics.Color(0xFF2B86D9),
                                        androidx.compose.ui.graphics.Color(0xFFF79A18),
                                        androidx.compose.ui.graphics.Color(0xFF349B50),
                                        androidx.compose.ui.graphics.Color(0xFFC89300)
                                    ).forEach { color ->
                                        Box(
                                            Modifier
                                                .size(9.dp)
                                                .clip(androidx.compose.foundation.shape.CircleShape)
                                                .background(color)
                                        )
                                    }
                                }
                                Text(
                                    styleLabel,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    if (styleKey == "solid") "Superfícies sólidas" else "Vidro translúcido",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    if (selectedExpressiveStyle == "glass") {
                        "Glass Expressivo tem transparência, cores, bordas e profundidade próprias. Ele não usa nem altera as configurações do Glass Soft."
                    } else {
                        "Sólido é o padrão: multicolorido, vibrante, com hierarquia forte e superfícies definidas."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selectedExpressiveStyle == "glass") {
                    Spacer(modifier = Modifier.height(8.dp))
                    val liquidRadius = 22f + (expressiveGlassFluidityDraft * 18f)
                    val liquidShape = RoundedCornerShape(
                        topStart = (liquidRadius + 6f).dp,
                        topEnd = (liquidRadius - 4f).coerceAtLeast(14f).dp,
                        bottomEnd = (liquidRadius + 10f).dp,
                        bottomStart = (liquidRadius - 2f).coerceAtLeast(14f).dp
                    )
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressiveShadow(liquidShape, 10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = expressiveGlassStyleValue.strongSurfaceAlpha),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, expressiveGlassStyleValue.borderColor),
                        shape = liquidShape
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Personalizar Glass Expressivo", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Vidro líquido independente do Glass Soft: cores vivas, reflexo, transparência e forma de água próprias.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            var expandedExpressiveGlassColorMenu by remember { mutableStateOf(false) }
                            var expandedExpressiveWater by remember { mutableStateOf(false) }
                            val expressiveGlassColorOptions = listOf(
                                "multicolor" to "Multicolorido",
                                "red" to "Vermelho",
                                "green" to "Verde",
                                "orange" to "Laranja",
                                "blue" to "Azul",
                                "gold" to "Dourado"
                            )
                            GlassSettingGroupTitle("Cor", "Escolha a cor do fundo e dos reflexos.")
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = expressiveGlassColorOptions.find { it.first == expressiveGlassAccentColor }?.second ?: "Multicolorido",
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Cor do vidro") },
                                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Box(Modifier.matchParentSize().clickable { expandedExpressiveGlassColorMenu = !expandedExpressiveGlassColorMenu })
                                DropdownMenu(expanded = expandedExpressiveGlassColorMenu, onDismissRequest = { expandedExpressiveGlassColorMenu = false }) {
                                    expressiveGlassColorOptions.forEach { (key, label) ->
                                        DropdownMenuItem(text = { Text(label) }, onClick = {
                                            coroutineScope.launch { viewModel.userPreferences.setExpressiveGlassAccentColor(key) }
                                            expandedExpressiveGlassColorMenu = false
                                        })
                                    }
                                }
                            }

                            GlassSettingGroupTitle("Vidro", "Fosco, Vidro e Cristal mudam a densidade e o reflexo dos cartões.")
                            val glassFinishes = listOf("frosted" to "Fosco", "glass" to "Vidro", "crystal" to "Cristal")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                glassFinishes.forEach { (key, label) ->
                                    FilterChip(
                                        selected = expressiveGlassFinish == key,
                                        onClick = { coroutineScope.launch { viewModel.userPreferences.setExpressiveGlassFinish(key) } },
                                        label = { Text(label) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            GlassExpressiveLivePreview(
                                accentName = expressiveGlassAccentColor,
                                isDark = expressiveGlassStyleValue.isDark,
                                tone = expressiveGlassTone,
                                transparency = expressiveGlassTransparencyDraft,
                                finish = expressiveGlassFinish
                            )
                            GlassSettingSlider(
                                "Transparência do vidro",
                                expressiveGlassTransparencyDraft,
                                "Mais opaco",
                                "Mais transparente",
                                expressiveSliderColors,
                                onValueChange = { expressiveGlassTransparencyDraft = it },
                                onValueChangeFinished = {
                                    coroutineScope.launch { viewModel.userPreferences.setExpressiveGlassTransparency(expressiveGlassTransparencyDraft) }
                                }
                            )

                            GlassSettingGroupTitle("Água", "Ajuste a presença do efeito aquático no fundo.")
                            val waterTypes = listOf(
                                "crystal" to "Água Cristalina",
                                "pure" to "Água Pura",
                                "potable" to "Água Potável"
                            )
                            Box(Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = waterTypes.firstOrNull { it.first == expressiveGlassWater }?.second ?: "Água Pura",
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Tipo de água") },
                                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Box(Modifier.matchParentSize().clickable { expandedExpressiveWater = true })
                                DropdownMenu(expanded = expandedExpressiveWater, onDismissRequest = { expandedExpressiveWater = false }) {
                                    waterTypes.forEach { (key, label) ->
                                        DropdownMenuItem(text = { Text(label) }, onClick = {
                                            coroutineScope.launch { viewModel.userPreferences.setExpressiveGlassWater(key) }
                                            expandedExpressiveWater = false
                                        })
                                    }
                                }
                            }
                            GlassSettingSlider(
                                "Intensidade da água",
                                expressiveWaterOpacityDraft,
                                "Discreta",
                                "Visível",
                                expressiveSliderColors,
                                onValueChange = { expressiveWaterOpacityDraft = it },
                                onValueChangeFinished = {
                                    coroutineScope.launch { viewModel.userPreferences.setExpressiveWaterOpacity(expressiveWaterOpacityDraft) }
                                }
                            )

                            GlassSettingGroupTitle("Efeitos", "Ajuste o brilho das bordas do vidro.")
                            GlassSettingSlider(
                                "Reflexo especular",
                                expressiveReflectionOpacityDraft,
                                "Discreto",
                                "Brilhante",
                                expressiveSliderColors,
                                onValueChange = { expressiveReflectionOpacityDraft = it },
                                onValueChangeFinished = {
                                    coroutineScope.launch { viewModel.userPreferences.setExpressiveReflectionOpacity(expressiveReflectionOpacityDraft) }
                                }
                            )
                        }
                    }
                }
            }

            if (appTheme == "glass") {
                Spacer(modifier = Modifier.height(4.dp))
                val settingsGlassShape = RoundedCornerShape(18.dp)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassSoftShadow(settingsGlassShape),
                    colors = CardDefaults.cardColors(
                        containerColor = glassStyle.surfaceBase.copy(alpha = glassStyle.strongSurfaceAlpha),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, glassStyle.borderColor),
                    shape = settingsGlassShape
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Personalizar Glass Soft", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Esses ajustes aparecem somente no Glass Soft e não alteram o Glass Expressivo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        var expandedGlassColorMenu by remember { mutableStateOf(false) }
                        val glassColorOptions = listOf(
                            "multicolor" to "Pastel multicolorido",
                            "blue" to "Azul",
                            "green" to "Verde",
                            "purple" to "Lilás",
                            "pink" to "Rosa",
                            "orange" to "Laranja",
                            "cyan" to "Ciano"
                        )
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = glassColorOptions.find { it.first == glassAccentColor }?.second ?: "Multicolorido",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Cor do vidro") },
                                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Box(Modifier.matchParentSize().clickable(onClick = { expandedGlassColorMenu = !expandedGlassColorMenu }))
                            DropdownMenu(

                                expanded = expandedGlassColorMenu,
                                onDismissRequest = { expandedGlassColorMenu = false }
                            ) {
                                glassColorOptions.forEach { (key, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            coroutineScope.launch { viewModel.userPreferences.setGlassAccentColor(key) }
                                            expandedGlassColorMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        val previewColors = glassSoftBackgroundColors(
                            name = glassAccentColor,
                            isDark = glassStyle.isDark
                        )
                        val previewShape = RoundedCornerShape(20.dp)
                        val previewCardShape = RoundedCornerShape(16.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(96.dp)
                                .glassSoftShadow(previewShape, 4.dp)
                                .clip(previewShape)
                                .background(Brush.linearGradient(previewColors))
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .glassSoftShadow(previewCardShape, 6.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = glassStyle.surfaceBase.copy(alpha = glassStyle.surfaceAlpha),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(1.dp, glassStyle.borderColor),
                                shape = previewCardShape
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text("Prévia do vidro", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                    Text(
                                        when (glassType) {
                                            "frosted" -> "Fosco • superfície mais preenchida"
                                            "crystal" -> "Cristal • mais transparente e brilhante"
                                            else -> "Suave • equilíbrio entre cor e transparência"
                                        },
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }

                        Text("Transparência do vidro: ${(glassTransparency * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
                        Slider(
                            value = glassTransparency,
                            onValueChange = { coroutineScope.launch { viewModel.userPreferences.setGlassTransparency(it) } },
                            valueRange = 0.20f..0.90f,
                            steps = 13,
                            colors = expressiveSliderColors
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Mais sólido", style = MaterialTheme.typography.labelSmall)
                            Text("Equilibrado", style = MaterialTheme.typography.labelSmall)
                            Text("Mais transparente", style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            "Menor valor deixa o vidro mais sólido; maior valor deixa o fundo mais aparente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text("Tipo de vidro", style = MaterialTheme.typography.titleSmall)
                        val glassTypes = listOf(
                            "soft" to "Suave",
                            "frosted" to "Fosco",
                            "crystal" to "Cristal"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            glassTypes.forEach { (key, label) ->
                                val selected = glassType == key
                                FilterChip(
                                    selected = selected,
                                    onClick = { coroutineScope.launch { viewModel.userPreferences.setGlassType(key) } },
                                    label = { Text(label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
            
            }

            PersonalSettingsSection(
                title = "Texto e acessibilidade",
                summary = "Escala da interface, letras e código de barras",
                expanded = textExpanded,
                onToggle = { textExpanded = !textExpanded }
            ) {
            Text(
                "Escala da interface",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                "Ajusta letras, espaçamentos, cartões, ícones e botões.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Slider(
                    value = interfaceScaleDraft,
                    onValueChange = { interfaceScaleDraft = it },
                    onValueChangeFinished = {
                        coroutineScope.launch {
                            viewModel.userPreferences.setFontScale(interfaceScaleDraft)
                        }
                    },
                    valueRange = 0.75f..1.30f,
                    steps = 10,
                    colors = expressiveSliderColors,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    String.format("%.2fx", interfaceScaleDraft),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            TextButton(
                onClick = {
                    interfaceScaleDraft = 1.0f
                    coroutineScope.launch { viewModel.userPreferences.setFontScale(1.0f) }
                },
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Text("Restaurar Padrão")
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Aumentar letras da tela inicial", modifier = Modifier.weight(1f))
                Switch(checked = largeText, onCheckedChange = { coroutineScope.launch { viewModel.userPreferences.setLargeText(it) } }, colors = expressiveSwitchColors)
            }
            
                PersonalSettingsSection(
                    title = "Ajustes avançados de texto",
                    summary = "Tamanho do código, título, contorno e negrito",
                    expanded = textAdvancedExpanded,
                    onToggle = { textAdvancedExpanded = !textAdvancedExpanded }
                ) {
            Text("Tamanho do número do código", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Slider(
                    value = barcodeNumberScale,
                    onValueChange = { coroutineScope.launch { viewModel.userPreferences.setBarcodeNumberScale(it) } },
                    valueRange = 0.8f..1.6f,
                    steps = 7,
                    colors = expressiveSliderColors,
                    modifier = Modifier.weight(1f)
                )
                Text(String.format("%.1fx", barcodeNumberScale), style = MaterialTheme.typography.labelLarge)
            }
            Text("Controla o número exibido acima do código de barras.", style = MaterialTheme.typography.bodySmall)

            Text("Tamanho do título do produto", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Slider(
                    value = barcodeTitleScale,
                    onValueChange = { coroutineScope.launch { viewModel.userPreferences.setBarcodeTitleScale(it) } },
                    valueRange = 0.8f..1.5f,
                    steps = 6,
                    colors = expressiveSliderColors,
                    modifier = Modifier.weight(1f)
                )
                Text(String.format("%.1fx", barcodeTitleScale), style = MaterialTheme.typography.labelLarge)
            }
            Text("Controla somente o título no diálogo do código de barras.", style = MaterialTheme.typography.bodySmall)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Letras em contorno negrito", modifier = Modifier.weight(1f))
                Switch(checked = boldOutline, onCheckedChange = { coroutineScope.launch { viewModel.userPreferences.setBoldOutline(it) } }, colors = expressiveSwitchColors)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Outros textos em maiúsculas e negrito", modifier = Modifier.weight(1f))
                Switch(checked = uppercaseBold, onCheckedChange = { coroutineScope.launch { viewModel.userPreferences.setUppercaseBold(it) } }, colors = expressiveSwitchColors)
            }
            
                }
            }

            PersonalSettingsSection(
                title = "Notificações",
                summary = if (notificationsEnabled) "Ativadas" else "Desativadas",
                expanded = notificationsExpanded,
                onToggle = { coroutineScope.launch { viewModel.userPreferences.setSettingsNotificationsExpanded(!notificationsExpanded) } }
            ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Notificações Gerais", modifier = Modifier.weight(1f))
                Switch(
                    checked = notificationsEnabled,
                    colors = expressiveSwitchColors,
                    onCheckedChange = { enabled ->
                        coroutineScope.launch {
                            viewModel.userPreferences.setNotificationsEnabled(enabled)
                            FcmTopicSubscription.reconcile(enabled)
                            runCatching { com.example.util.TrainingNotifications.reconcile(context, enabled) }
                            val installationId = viewModel.userPreferences.getOrCreateInstallationId()
                            FcmTopicSubscription.reconcileSuggestionTopic(enabled, installationId)
                        }
                    }
                )
            }
            if (notificationsEnabled) {
                Text("Preferências de notificações", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                Row(modifier = Modifier.fillMaxWidth().padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Produto alterado", modifier = Modifier.weight(1f))
                    Switch(checked = notificationsCodeChangedEnabled, onCheckedChange = { coroutineScope.launch { viewModel.userPreferences.setNotificationsCodeChangedEnabled(it) } }, colors = expressiveSwitchColors)
                }
                Row(modifier = Modifier.fillMaxWidth().padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Produto adicionado", modifier = Modifier.weight(1f))
                    Switch(checked = notificationsProductAddedEnabled, onCheckedChange = { coroutineScope.launch { viewModel.userPreferences.setNotificationsProductAddedEnabled(it) } }, colors = expressiveSwitchColors)
                }
            }
                PersonalSettingsSection(
                    title = "Personalização dinâmica",
                    summary = "Interface do aparelho, cores e prévia",
                    expanded = dynamicExpanded,
                    onToggle = { dynamicExpanded = !dynamicExpanded }
                ) {
                    DynamicNotificationSettings()
                }
            }

            NrdQuickAccessSettings()

            PersonalSettingsSection(
                title = "Vibração",
                summary = if (vibrateOnClick || vibrateOnFound) "Ao tocar ou encontrar produtos" else "Desativada",
                expanded = vibrationExpanded,
                onToggle = { vibrationExpanded = !vibrationExpanded }
            ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Vibrar ao clicar no balão", modifier = Modifier.weight(1f))
                Switch(checked = vibrateOnClick, onCheckedChange = { coroutineScope.launch { viewModel.userPreferences.setVibrateOnClick(it) } }, colors = expressiveSwitchColors)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Vibrar ao achar produto", modifier = Modifier.weight(1f))
                Switch(checked = vibrateOnFound, onCheckedChange = { coroutineScope.launch { viewModel.userPreferences.setVibrateOnFound(it) } }, colors = expressiveSwitchColors)
            }
            
            }

            val feedbackColors = getDynamicThemeColor(4, appTheme, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
            PersonalSettingsSection(
                title = "Ajuda e feedback",
                summary = "Enviar sugestões e consultar o histórico",
                expanded = feedbackExpanded,
                onToggle = { coroutineScope.launch { viewModel.userPreferences.setSettingsFeedbackExpanded(!feedbackExpanded) } }
            ) {
            Button(
                onClick = { showSuggestionDialog = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = feedbackColors.first,
                    contentColor = feedbackColors.second
                )
            ) {
                Text("Enviar Sugestão de Melhoria")
            }

            userSuggestions.filter { it.status == com.example.data.ProductSuggestion.STATUS_FIXED }.forEach { suggestion ->
                SuggestionResolvedCard(
                    suggestion = suggestion,
                    onClick = { selectedCorrectedSuggestion = suggestion }
                )
            }
                PersonalSettingsSection(
                    title = "Histórico de sugestões",
                    summary = if (publicSuggestions.isEmpty()) "Nenhuma sugestão registrada" else "Consulte sugestões anteriores",
                    expanded = historyExpanded,
                    onToggle = { historyExpanded = !historyExpanded }
                ) {
            Text(
                "Consulte antes de enviar uma nova sugestão para evitar pedidos repetidos.",
                style = MaterialTheme.typography.bodySmall
            )
            if (publicSuggestions.isEmpty()) {
                Text("Nenhuma sugestão registrada.", style = MaterialTheme.typography.bodyMedium)
            } else {
                publicSuggestions.forEach { suggestion ->
                    PublicSuggestionCard(suggestion = suggestion)
                }
                        }
                }
            }
        }
    }
    selectedCorrectedSuggestion?.let { suggestion ->

        val message = if (suggestion.appVersion.isBlank() || suggestion.appVersion == com.example.BuildConfig.VERSION_NAME) {
            "Atualize o aplicativo pra verificar as correções solicitadas"
        } else {
            "Verifique as correções solicitadas"
        }
        AlertDialog(
            onDismissRequest = { selectedCorrectedSuggestion = null },
            title = { Text("Solução Corrigida") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Sua sugestão:", style = MaterialTheme.typography.labelLarge)
                    Text(suggestion.text, style = MaterialTheme.typography.bodyLarge)
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedCorrectedSuggestion = null }) {
                    Text("Fechar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        suggestionPendingDeletion = suggestion
                        selectedCorrectedSuggestion = null
                    },
                    enabled = !deletingSuggestion
                ) {
                    Text("Excluir sugestão", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    suggestionPendingDeletion?.let { suggestion ->
        AlertDialog(
            onDismissRequest = { if (!deletingSuggestion) suggestionPendingDeletion = null },
            title = { Text("Excluir sugestão?") },
            text = { Text("A sugestão já foi marcada como corrigida. Deseja removê-la da sua caixa de sugestões?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingSuggestion = true
                        coroutineScope.launch {
                            val deleted = com.example.data.FirebaseService.deleteSuggestion(suggestion.id, installationId)
                            deletingSuggestion = false
                            suggestionPendingDeletion = null
                            NotificationHelper.showToast(
                                context,
                                if (deleted) "Sugestão excluída." else "Não foi possível excluir a sugestão.",
                                android.widget.Toast.LENGTH_LONG
                            )
                        }
                    },
                    enabled = !deletingSuggestion
                ) { Text(if (deletingSuggestion) "Excluindo..." else "Excluir") }
            },
            dismissButton = {
                TextButton(onClick = { suggestionPendingDeletion = null }, enabled = !deletingSuggestion) { Text("Cancelar") }
            }
        )
    }

    if (showSuggestionDialog) {
        AlertDialog(
            onDismissRequest = { showSuggestionDialog = false },
            title = { Text("Sugestão") },
            text = {
                OutlinedTextField(
                    value = suggestionText,
                    onValueChange = { suggestionText = it },
                    label = { Text("Descreva sua sugestão") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanSuggestion = suggestionText.trim()
                        if (cleanSuggestion.isBlank()) {
                            NotificationHelper.showToast(context, "Digite uma sugestão antes de enviar.", android.widget.Toast.LENGTH_SHORT)
                            return@Button
                        }
                        suggestionSending = true
                        coroutineScope.launch {
                            val sent = com.example.data.FirebaseService.submitSuggestion(cleanSuggestion, installationId)
                            suggestionSending = false
                            if (sent) {
                                showSuggestionDialog = false
                                suggestionText = ""
                                NotificationHelper.showToast(context, "Sugestão enviada ao painel do Mestre.", android.widget.Toast.LENGTH_LONG)
                            } else {
                                NotificationHelper.showToast(context, "Não foi possível enviar a sugestão. Tente novamente.", android.widget.Toast.LENGTH_LONG)
                            }
                        }
                    },
                    enabled = !suggestionSending && suggestionText.isNotBlank()
                ) {
                    if (suggestionSending) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Enviar")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSuggestionDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}



@Composable
private fun GlassSettingSlider(
    title: String,
    value: Float,
    lowLabel: String,
    highLabel: String,
    colors: SliderColors,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Text("$title: ${(value * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
    Slider(value = value, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished, valueRange = 0f..1f, colors = colors)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(lowLabel, style = MaterialTheme.typography.labelSmall)
        Text(highLabel, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun GlassSettingGroupTitle(title: String, description: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GlassExpressiveLivePreview(
    accentName: String,
    isDark: Boolean,
    tone: Float,
    transparency: Float,
    finish: String
) {
    val shape = RoundedCornerShape(22.dp)
    val colors = expressiveGlassBackgroundColors(accentName, isDark, tone)
    val accent = when (accentName) {
        "red" -> Color(0xFFCB3E55)
        "green" -> Color(0xFF31996A)
        "orange" -> Color(0xFFE78329)
        "blue" -> Color(0xFF398BC4)
        "gold" -> Color(0xFFC69A24)
        else -> Color(0xFF7286C7)
    }
    val progress = ((transparency.coerceIn(0.20f, 0.90f) - 0.20f) / 0.70f).coerceIn(0f, 1f)
    val surfaceAlpha = when (finish) {
        "frosted" -> 0.96f + (0.86f - 0.96f) * progress
        "crystal" -> 0.76f + (0.56f - 0.76f) * progress
        else -> 0.88f + (0.68f - 0.88f) * progress
    }
    val rimAlpha = when (finish) { "frosted" -> 0.52f; "crystal" -> 0.92f; else -> 0.70f }
    val base = if (isDark) Color(0xFF101721) else Color.White
    val accentWash = when (finish) { "frosted" -> 0.10f; "crystal" -> 0.055f; else -> 0.08f } * (0.75f + tone.coerceIn(0f, 1f) * 0.5f)
    val fillBrush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = (if (finish == "crystal") 0.42f else 0.30f) * surfaceAlpha),
            accent.copy(alpha = accentWash),
            base.copy(alpha = surfaceAlpha)
        )
    )
    Box(
        modifier = Modifier.fillMaxWidth().height(132.dp)
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .padding(10.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().border(
                1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = rimAlpha), accent.copy(alpha = 0.22f))),
                shape
            ),
            shape = shape,
            color = Color.Transparent
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.matchParentSize().clip(shape).background(fillBrush))
                Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Prévia do Glass Expressivo", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("${finish.replaceFirstChar { it.uppercase() }} · superfície ${(surfaceAlpha * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("Ajuste a transparência para ver o cartão mudar.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionHeader(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .glassSoftShadow(MaterialTheme.shapes.medium, 5.dp)
            .clickable(onClick = onToggle),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Recolher $title" else "Expandir $title"
            )
        }
    }
}

@Composable
private fun SuggestionResolvedCard(
    suggestion: com.example.data.ProductSuggestion,
    onClick: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth().glassSoftShadow(MaterialTheme.shapes.medium),
        onClick = onClick,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Solução Corrigida",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Toque para ver sua sugestão e as orientações.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                "Ver",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
        }
    }
}


@Composable
private fun PublicSuggestionCard(suggestion: com.example.data.ProductSuggestion) {
    val isFixed = suggestion.status == com.example.data.ProductSuggestion.STATUS_FIXED
    OutlinedCard(modifier = Modifier.fillMaxWidth().glassSoftShadow(MaterialTheme.shapes.medium)) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(suggestion.text, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isFixed) "Corrigido" else "Pendente",
                style = MaterialTheme.typography.labelLarge,
                color = if (isFixed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
            if (isFixed) {
                Text(
                    "A correção solicitada foi concluída.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
