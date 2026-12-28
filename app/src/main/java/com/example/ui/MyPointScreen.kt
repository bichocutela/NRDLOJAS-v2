package com.example.ui

import android.graphics.BitmapFactory

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BenefitSummary
import com.example.data.EmployeeProfile
import com.example.data.HoursSummary
import com.example.data.NossaGenteApi
import com.example.data.FirebaseService
import com.example.data.WorkSchedule
import com.example.data.WorkScheduleEmployee
import com.example.data.NossaGenteBenefitResult
import com.example.data.NossaGenteHoursResult
import com.example.data.NossaGentePointResult
import com.example.data.NossaGenteProfileResult
import com.example.data.PointEntry
import com.example.data.PointSummary
import com.example.ui.theme.LocalCardAppearanceSettings
import com.example.ui.theme.LocalCardThemeKey
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.LocalExpressiveGlassStyle
import com.example.ui.theme.LocalGlassSoftStyle
import com.example.ui.theme.expressiveLiquidGlass
import com.example.ui.theme.glassSoftShadow
import com.example.ui.theme.expressiveShadow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MyPointScreen(
    api: NossaGenteApi,
    onNavigateBack: () -> Unit,
    onSignOut: () -> Unit,
    focusSection: String? = null,
    focusRequestKey: Long = 0L,
    avatarId: Int = 0,
    onChooseAvatar: (() -> Unit)? = null,
    profileName: String = "Meu perfil",
    profileLabel: String = "Perfil local",
    profileLinked: Boolean = false,
    canUseOffers: Boolean = false,
    onProfileLogin: (() -> Unit)? = null,
    onProfileAction: ((String) -> Unit)? = null
) {
    val configuration = LocalConfiguration.current
    val expressiveStyle = LocalExpressiveStyle.current
    val expressiveGlassStyle = LocalExpressiveGlassStyle.current
    val glassStyle = LocalGlassSoftStyle.current
    val isExpressive = expressiveStyle.enabled
    val cardAppearance = LocalCardAppearanceSettings.current
    val cardThemeKey = LocalCardThemeKey.current
    val profileThemeKey = if (glassStyle.enabled) glassStyle.accentName else cardThemeKey
    val isDarkProfile = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val profilePalette = if (expressiveGlassStyle.enabled) null else remember(profileThemeKey, isDarkProfile) {
        profileThemePalette(profileThemeKey, isDarkProfile)
    }
    val contentPadding = if (configuration.screenWidthDp < 360) 10.dp else 16.dp
    val purchasesMaxHeight = (configuration.screenHeightDp * 0.42f).coerceIn(160f, 420f).dp
    var employeeProfile by remember { mutableStateOf<EmployeeProfile?>(null) }
    var employeePhotoModel by remember { mutableStateOf<Any?>(null) }
    var point by remember { mutableStateOf<PointSummary?>(null) }
    var hours by remember { mutableStateOf<HoursSummary?>(null) }
    // O card permanece visível mesmo quando o endpoint ainda não devolveu
    // compras, para o usuário sempre ter acesso à área de convênio.
    var benefit by remember { mutableStateOf<BenefitSummary?>(BenefitSummary()) }
    var loading by remember { mutableStateOf(true) }
    var showBenefitDetails by remember { mutableStateOf(false) }
    var benefitNotifications by remember { mutableStateOf(false) }
    var showProfileNotificationSettings by remember { mutableStateOf(false) }
    var workSchedules by remember { mutableStateOf<List<WorkSchedule>>(emptyList()) }
    var selectedScheduleKey by remember { mutableStateOf(currentMonthKey()) }
    var daysOffExpanded by remember { mutableStateOf(false) }
    var researchRevision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun requestNotificationPermission(enabled: Boolean) {
        if (enabled && android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    val profileListState = rememberLazyListState()
    val compactProfile = onChooseAvatar != null && onProfileAction != null
    var routineDetail by rememberSaveable { mutableStateOf<String?>(null) }
    var handledProfileFocus by rememberSaveable { mutableStateOf(0L) }
    fun openRoutine(section: String) {
        if (section == "days_off") daysOffExpanded = true
        routineDetail = section
        scope.launch { profileListState.scrollToItem(0) }
    }
    fun navigateProfileBack() {
        if (compactProfile && routineDetail != null) {
            routineDetail = null
            scope.launch { profileListState.scrollToItem(0) }
        } else onNavigateBack()
    }
    BackHandler(enabled = compactProfile && routineDetail != null, onBack = ::navigateProfileBack)

    val daysOffRequester = remember { BringIntoViewRequester() }
    val hoursRequester = remember { BringIntoViewRequester() }
    val pointRequester = remember { BringIntoViewRequester() }
    val benefitRequester = remember { BringIntoViewRequester() }
    val clockRepository = remember(context) { com.example.data.timeclock.TimeClockRepository(context.applicationContext) }
    var clockSettingsRevision by remember { mutableIntStateOf(0) }
    DisposableEffect(clockRepository) {
        val stop = clockRepository.observeChanges { clockSettingsRevision++ }
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { clockSettingsRevision++ }
        auth.addAuthStateListener(listener)
        onDispose { stop(); auth.removeAuthStateListener(listener) }
    }
    val clockReminders = remember(clockSettingsRevision) { clockRepository.reminders() }
    val pendingClockReminders = remember(clockSettingsRevision) { clockRepository.pendingReminders() }
    val manualDayOffReminders = remember(clockSettingsRevision) { clockRepository.dayOffReminders() }
    val manualDaysOff = remember(context) { com.example.data.ManualDaysOffRepository(context.applicationContext) }
    val researchOwnerUid = remember(clockSettingsRevision) { com.example.data.personalProfileAccountUid() }
    val researchRepository = remember(context, researchOwnerUid) { com.example.data.ResearchRepository(context.applicationContext, researchOwnerUid) }
    var researchSyncStatus by remember(researchOwnerUid) { mutableStateOf(if (researchOwnerUid == null) "Salvo neste aparelho" else "Sincronizando pesquisas…") }
    suspend fun syncResearch() {
        if (researchOwnerUid != null) {
            researchSyncStatus = "Sincronizando pesquisas…"
            researchSyncStatus = if (researchRepository.sync()) "Pesquisas sincronizadas" else "Salvo no aparelho · sincronização pendente"
            researchRevision++
        }
    }
    LaunchedEffect(researchRepository) { syncResearch() }
    LaunchedEffect(manualDaysOff) {
        manualDaysOff.observe().collect { workSchedules = it }
    }
    val credentialStore = remember(context) { com.example.data.NossaGenteCredentialStore(context.applicationContext) }

    fun load() {
        if (loading) return
        if (!api.hasSession()) return
        loading = true
        scope.launch {
            when (val result = api.fetchEmployeeProfile()) {
                is NossaGenteProfileResult.Success -> {
                    employeeProfile = result.profile
                    employeePhotoModel = null
                    scope.launch {
                        employeePhotoModel = api.fetchProfilePhoto(result.profile.photoUrl)?.let { bytes ->
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                    }
                }
                NossaGenteProfileResult.Unauthorized -> {
                    loading = false
                    return@launch
                }
                is NossaGenteProfileResult.Error -> Unit
            }
            when (val result = api.fetchBenefit()) {
                is NossaGenteBenefitResult.Success -> benefit = result.benefit
                NossaGenteBenefitResult.Unauthorized -> Unit
                is NossaGenteBenefitResult.Error -> Unit
            }
            val profileRegistration = "1"
            val today = java.util.Calendar.getInstance()
            val changedPreviousMonth = com.example.util.ScheduleReminderWorker.changedPreviousMonthKey(
                context, workSchedules, profileRegistration, today.get(java.util.Calendar.YEAR), today.get(java.util.Calendar.MONTH) + 1
            )
            selectedScheduleKey = com.example.data.resolveProfileScheduleMonth(
                workSchedules, profileRegistration, today.get(java.util.Calendar.YEAR),
                today.get(java.util.Calendar.MONTH) + 1, today.get(java.util.Calendar.DAY_OF_MONTH), changedPreviousMonth
            )
            com.example.util.ScheduleReminderWorker.cacheSchedules(context, workSchedules, profileRegistration)
            com.example.util.PersonalClockWorker.schedule(context)
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        benefitNotifications = credentialStore.isBenefitNotificationsEnabled()
        credentialStore.setHoursNotificationsEnabled(false)
        credentialStore.setPointNotificationsEnabled(false)
        com.example.util.HoursNotificationWorker.cancel(context)
        com.example.util.PointNotificationWorker.cancel(context)
        if (credentialStore.isDayOffNotificationsEnabled()) clockRepository.setDayOffReminders(true)
        credentialStore.setScheduleNotificationsEnabled(false)
        credentialStore.setDayOffNotificationsEnabled(false)
        com.example.util.ScheduleReminderWorker.cancel(context)
        loading = false
        load()
    }

    LaunchedEffect(cardAppearance.benefitCardEnabled) {
        if (!cardAppearance.benefitCardEnabled) {
            benefitNotifications = false
            credentialStore.setBenefitNotificationsEnabled(false)
            com.example.util.BenefitNotificationWorker.cancel(context)
        }
    }

    LaunchedEffect(focusRequestKey, loading, focusSection) {
        if (focusRequestKey <= 0L || focusSection == null) return@LaunchedEffect
        if (loading && focusSection == com.example.util.ProfileNotificationRouting.SECTION_BENEFIT) return@LaunchedEffect
        if (compactProfile) {
            if (handledProfileFocus == focusRequestKey) return@LaunchedEffect
            handledProfileFocus = focusRequestKey
            when (focusSection) {
                com.example.util.ProfileNotificationRouting.SECTION_DAYS_OFF -> openRoutine("days_off")
                com.example.util.ProfileNotificationRouting.SECTION_HOURS, com.example.util.ProfileNotificationRouting.SECTION_POINT -> openRoutine("point")
                "reports" -> openRoutine("reports")
                com.example.util.ProfileNotificationRouting.SECTION_BENEFIT -> openRoutine("benefit")
                else -> { routineDetail = null; profileListState.scrollToItem(0) }
            }
            return@LaunchedEffect
        }
        if (focusSection == com.example.util.ProfileNotificationRouting.SECTION_DAYS_OFF) {
            daysOffExpanded = true
        }
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        when (focusSection) {
            com.example.util.ProfileNotificationRouting.SECTION_PROFILE -> profileListState.animateScrollToItem(0)
            com.example.util.ProfileNotificationRouting.SECTION_DAYS_OFF -> daysOffRequester.bringIntoView()
            com.example.util.ProfileNotificationRouting.SECTION_HOURS -> hoursRequester.bringIntoView()
            com.example.util.ProfileNotificationRouting.SECTION_POINT, "reports" -> hoursRequester.bringIntoView()
            com.example.util.ProfileNotificationRouting.SECTION_BENEFIT -> benefitRequester.bringIntoView()
        }
    }

    Scaffold(
        containerColor = if (glassStyle.enabled || isExpressive) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
        TopAppBar(
            windowInsets = WindowInsets(0, 0, 0, 0),
            title = {
                Text(
                    when (routineDetail) {
                        "days_off" -> "Minhas folgas"
                        "research" -> "Pesquisas"
                        "point" -> "Meu ponto e banco de horas"
                        "reports" -> "Relatórios pessoais"
                        "benefit" -> "Convênio"
                        else -> "Meu Perfil"
                    },
                    fontWeight = if (isExpressive) androidx.compose.ui.text.font.FontWeight.ExtraBold else androidx.compose.ui.text.font.FontWeight.Normal
                )
            },
            navigationIcon = { IconButton(onClick = ::navigateProfileBack) { Icon(Icons.Default.ArrowBack, "Voltar") } },
            actions = {
                if (!compactProfile && onChooseAvatar != null) {
                    IconButton(onClick = onChooseAvatar) {
                        ProfileAvatarCircle(
                            avatarId = avatarId,
                            size = 32.dp,
                            description = "Avatar"
                        )
                    }
                }
                IconButton(
                    onClick = { load(); scope.launch { syncResearch() }; if (profileLinked) onProfileAction?.invoke("sync") },
                    enabled = !loading,
                    modifier = if (isExpressive) Modifier.background(
                        if (com.example.ui.theme.LocalNrdDarkMode.current) MaterialTheme.colorScheme.primaryContainer else Color(0xFFD2E5F4),
                        RoundedCornerShape(16.dp)
                    ) else Modifier
                ) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, "Atualizar dados do Área Restrita")
                    }
                }
                IconButton(
                    onClick = { showProfileNotificationSettings = true },
                    modifier = if (isExpressive) Modifier.background(
                        if (com.example.ui.theme.LocalNrdDarkMode.current) MaterialTheme.colorScheme.secondaryContainer else Color(0xFFD2E5F4),
                        RoundedCornerShape(16.dp)
                    ) else Modifier
                ) {
                    Icon(Icons.Default.Settings, "Configurações de notificações do perfil")
                }
                if (api.hasSession()) TextButton(
                    onClick = onSignOut,
                    shape = if (isExpressive) RoundedCornerShape(18.dp) else MaterialTheme.shapes.small
                ) { Text("Sair") }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = when {
                    glassStyle.enabled -> MaterialTheme.colorScheme.surface.copy(alpha = glassStyle.surfaceAlpha)
                    isExpressive -> androidx.compose.ui.graphics.Color.Transparent
                    else -> MaterialTheme.colorScheme.surface
                }
            )
        )
    }) { padding ->
            LazyColumn(state = profileListState, modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = contentPadding, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    if (compactProfile && routineDetail == null && onChooseAvatar != null && onProfileAction != null) {
                        val today = com.example.data.timeclock.TimeClock.today()
                        val folgas = workSchedules.flatMap { schedule ->
                            schedule.employees.flatMap { employee -> employee.daysOff.map { day ->
                                "${schedule.monthKey}-${day.toString().padStart(2, '0')}"
                            } }
                        }.toSet()
                        val next = folgas.filter { it >= today }.minOrNull()?.let { com.example.data.timeclock.TimeClock.displayDate(it) }
                        val closing = clockRepository.closingDay()
                        val period = com.example.data.timeclock.TimeClock.periodDates(com.example.data.timeclock.TimeClock.competence(today, closing), closing).toSet()
                        val days = clockRepository.days().filter { it.date in period }.map { if (it.date in folgas) it.copy(dayOff = true, absent = false) else it }
                        val total = com.example.data.timeclock.TimeClock.totals(days).withAdjustments(clockRepository.adjustments().filter { it.date in period })
                        PersonalProfileOverviewContent(employeeProfile?.name?.takeIf { it.isNotBlank() } ?: profileName,
                            profileLabel, profileLinked, avatarId, true, canUseOffers,
                            next, com.example.data.timeclock.TimeClock.duration(total.balance, true),
                            onChooseAvatar, onProfileLogin, ::openRoutine, onProfileAction)
                        if (employeeProfile != null || cardAppearance.benefitCardEnabled) Spacer(Modifier.height(12.dp))
                    employeeProfile?.let { profile ->
                        EmployeeProfileCard(
                            profile = profile,
                            photoModel = employeePhotoModel ?: profile.photoUrl,
                            isExpressive = isExpressive,
                            glassEnabled = glassStyle.enabled,
                            expressiveGlassEnabled = expressiveGlassStyle.enabled,
                            palette = profilePalette
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    benefit?.takeIf { cardAppearance.benefitCardEnabled }?.let { summary ->
                        BenefitCardSurface(
                            modifier = Modifier
                                .bringIntoViewRequester(benefitRequester)
                                .glassSoftShadow(RoundedCornerShape(20.dp), 3.dp),
                            backgroundUrl = cardAppearance.activeCardBackground(cardThemeKey),
                            themeKey = cardThemeKey,
                            name = employeeProfile?.name.orEmpty(),
                            limit = summary.limit.orEmpty(),
                            spent = summary.spent.orEmpty(),
                            balance = summary.balance.orEmpty(),
                            period = summary.period.orEmpty(),
                            onClick = { showBenefitDetails = true }
                        )
                    }

                    } else {
                        if (!compactProfile) {
                    employeeProfile?.let { profile ->
                        EmployeeProfileCard(
                            profile = profile,
                            photoModel = employeePhotoModel ?: profile.photoUrl,
                            isExpressive = isExpressive,
                            glassEnabled = glassStyle.enabled,
                            expressiveGlassEnabled = expressiveGlassStyle.enabled,
                            palette = profilePalette
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                        }
                        if (!compactProfile || routineDetail == "days_off") {
                    MyDaysOffCard(
                        modifier = Modifier.bringIntoViewRequester(daysOffRequester),
                        schedules = workSchedules,
                        selectedKey = selectedScheduleKey,
                        expanded = daysOffExpanded,
                        palette = profilePalette,
                        onToggle = { daysOffExpanded = !daysOffExpanded },
                        onSelectMonth = { selectedScheduleKey = it }
                    )
                        }
                        if (!compactProfile || routineDetail == "research") {
                    androidx.compose.runtime.key(researchOwnerUid) {
                        ResearchCard(
                            repository = researchRepository,
                            revision = researchRevision,
                            syncStatus = researchSyncStatus,
                            initiallyExpanded = compactProfile && routineDetail == "research",
                            palette = profilePalette,
                            onChanged = { researchRevision++; scope.launch { syncResearch() } }
                        )
                    }
                        }
                        if (!compactProfile || routineDetail == "benefit") {
                    benefit?.takeIf { cardAppearance.benefitCardEnabled }?.let { summary ->
                        BenefitCardSurface(
                            modifier = Modifier
                                .bringIntoViewRequester(benefitRequester)
                                .glassSoftShadow(RoundedCornerShape(20.dp), 3.dp),
                            backgroundUrl = cardAppearance.activeCardBackground(cardThemeKey),
                            themeKey = cardThemeKey,
                            name = employeeProfile?.name.orEmpty(),
                            limit = summary.limit.orEmpty(),
                            spent = summary.spent.orEmpty(),
                            balance = summary.balance.orEmpty(),
                            period = summary.period.orEmpty(),
                            onClick = { showBenefitDetails = true }
                        )
                    }
                        }
                        if (!compactProfile || routineDetail in setOf("point", "reports")) {
                    ManualTimeClockCard(profilePalette, workSchedules, Modifier.bringIntoViewRequester(hoursRequester), focusRequestKey, focusSection,
                        forceExpanded = compactProfile && routineDetail in setOf("point", "reports"),
                        showReportOnOpen = compactProfile && routineDetail == "reports")
                        }
                    }
                }
            }
    }
    if (showBenefitDetails && cardAppearance.benefitCardEnabled) {
        Dialog(
            onDismissRequest = { showBenefitDetails = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val dialogShape = if (isExpressive) RoundedCornerShape(32.dp) else MaterialTheme.shapes.large
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = contentPadding)
                    .heightIn(max = (configuration.screenHeightDp * 0.88f).dp)
                    .glassSoftShadow(dialogShape, if (isExpressive) 6.dp else 0.dp)
                    .expressiveShadow(dialogShape, 9.dp),
                shape = dialogShape,
                colors = CardDefaults.cardColors(
                    containerColor = if (glassStyle.enabled) MaterialTheme.colorScheme.surface
                    else MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Convênio",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = if (isExpressive) androidx.compose.ui.text.font.FontWeight.ExtraBold else androidx.compose.ui.text.font.FontWeight.Normal
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notificações do Convênio", style = MaterialTheme.typography.titleMedium)
                            Text("Gerencie as notificações do perfil pela engrenagem no topo da tela.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    androidx.compose.material3.HorizontalDivider()
                    Text("Compras", style = MaterialTheme.typography.titleMedium)
                    Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                        BenefitPurchasesList(benefit, maxHeight = purchasesMaxHeight)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showBenefitDetails = false }) { Text("Fechar") }
                    }
                }
            }
        }
    }
    if (showProfileNotificationSettings) {
        Dialog(onDismissRequest = { showProfileNotificationSettings = false }) {
            Card(shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().heightIn(max = (configuration.screenHeightDp * 0.8f).dp).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Notificações do Meu Perfil", style = MaterialTheme.typography.titleLarge)
                    Text("Ponto e banco de horas usam os registros manuais deste aparelho.", style = MaterialTheme.typography.bodySmall)
                    if (cardAppearance.benefitCardEnabled) ProfileNotificationSwitch("Convênio", benefitNotifications) { enabled ->
                        requestNotificationPermission(enabled)
                        benefitNotifications = enabled; credentialStore.setBenefitNotificationsEnabled(enabled)
                        if (enabled) com.example.util.BenefitNotificationWorker.schedule(context, resetSnapshot = true) else com.example.util.BenefitNotificationWorker.cancel(context)
                    }
                    ProfileNotificationSwitch("Lembrar entrada, almoço, retorno e saída", clockReminders) { requestNotificationPermission(it); clockRepository.setReminders(it) }
                    ProfileNotificationSwitch("Avisar batidas incompletas de dias anteriores", pendingClockReminders) { requestNotificationPermission(it); clockRepository.setPendingReminders(it) }
                    ProfileNotificationSwitch("Folgas manuais: véspera e no dia", manualDayOffReminders) { requestNotificationPermission(it); clockRepository.setDayOffReminders(it) }
                    Text("Os avisos usam sua jornada e as folgas do perfil ou marcadas no ponto. Ao tocar, o ponto abre automaticamente. Horário do almoço: configure em Meu ponto → Escalas, lembretes e compensações.", style = MaterialTheme.typography.bodySmall)
                    Text("Os lembretes precisam da permissão de notificações e podem atrasar com economia de bateria.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { showProfileNotificationSettings = false }) { Text("Concluir") }
                }
            }
        }
    }
}

@Composable
private fun ProfileNotificationSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MyDaysOffCard(
    modifier: Modifier = Modifier,
    schedules: List<WorkSchedule>, selectedKey: String, expanded: Boolean,
    palette: ProfileThemePalette? = null,
    onToggle: () -> Unit, onSelectMonth: (String) -> Unit
) {
    var selectorExpanded by remember { mutableStateOf(false) }
    val selected = schedules.firstOrNull { it.monthKey == selectedKey }
    val period = selectedKey.split("-").mapNotNull(String::toIntOrNull)
    val selectedYear = period.getOrNull(0) ?: java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    val selectedMonth = period.getOrNull(1)?.takeIf { it in 1..12 }
        ?: (java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1)
    val digits = "1"
    val employee = selected?.employees?.firstOrNull { it.registration.filter(Char::isDigit) == digits }
    var editing by remember(selectedKey, digits) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var selectedDays by remember(selectedKey, digits, employee?.daysOff) { mutableStateOf(employee?.daysOff.orEmpty().toSet()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var calendarDay by remember(selectedKey) { mutableStateOf<Int?>(null) }
    val repository = remember(context) { com.example.data.ManualDaysOffRepository(context.applicationContext) }
    Card(modifier.fillMaxWidth(), shape = if (LocalExpressiveStyle.current.enabled) RoundedCornerShape(28.dp) else MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = palette?.section ?: MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Minhas Folgas", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
                IconButton(onClick = onToggle) { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, "Expandir Minhas Folgas", tint = palette?.accent ?: MaterialTheme.colorScheme.onSurface) }
            }
            if (expanded) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f, fill = false)) {
                        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = palette?.tile ?: MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)) {
                            TextButton(onClick = { selectorExpanded = true }, modifier = Modifier.padding(horizontal = 6.dp)) {
                                val label = "${monthName(selectedMonth)}/$selectedYear"
                                Icon(Icons.Default.CalendarToday, contentDescription = null, tint = palette?.accent ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("$label  ▾", style = MaterialTheme.typography.titleSmall, color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (selectorExpanded) MonthYearPickerDialog(
                            initialYear = selectedYear,
                            initialMonth = selectedMonth,
                            onDismiss = { selectorExpanded = false },
                            onSelect = { year, month -> onSelectMonth("%04d-%02d".format(year, month)); selectorExpanded = false }
                        )
                    }
                }
                if (digits.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { selectedDays = employee?.daysOff.orEmpty().toSet(); editing = !editing; saveMessage = null },
                            enabled = !saving,
                            modifier = Modifier.weight(1f),
                            colors = palette?.let { androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = it.accent) }
                                ?: androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
                        ) { Text(if (editing) "Fechar" else "Adicionar folgas", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                    }
                }

                if (!editing) DaysOffWalletButton()

                DaysOffCalendarControls(
                    year = selectedYear,
                    month = selectedMonth,
                    enabled = !saving && !editing,
                    palette = palette
                )

                when {
                    !editing && employee == null -> Text("Nenhuma folga cadastrada para ${monthName(selectedMonth)}/$selectedYear. Toque em Adicionar folgas para escolher as datas.", color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> {
                        Spacer(Modifier.height(14.dp))
                        if (!employee?.shift.isNullOrBlank()) Text(employee!!.shift, style = MaterialTheme.typography.bodyMedium, color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(12.dp))
                        Text("Folgas", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(8.dp))
                        val visibleDays = if (editing) selectedDays.sorted() else employee?.daysOff.orEmpty().distinct().sorted()
                        if (visibleDays.isEmpty()) Text(if (editing) "Toque nas datas para marcar suas folgas." else "Nenhuma folga registrada.", color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
                        else visibleDays.chunked(4).forEach { week ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                week.forEach { day ->
                                    val sunday = java.util.GregorianCalendar(selectedYear, selectedMonth - 1, day)
                                        .get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY
                                    Box(Modifier.weight(1f).height(66.dp).background(
                                        if (sunday) (palette?.highlight ?: MaterialTheme.colorScheme.primaryContainer) else (palette?.tile ?: MaterialTheme.colorScheme.surface),
                                        RoundedCornerShape(14.dp)
                                    ).clickable { calendarDay = day }, contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(day.toString().padStart(2, '0'), style = MaterialTheme.typography.titleMedium,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
                                            if (sunday) Text("Domingo", style = MaterialTheme.typography.labelSmall,
                                                color = palette?.accent ?: MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                                repeat(4 - week.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (editing) {
                            Spacer(Modifier.height(14.dp))
                            Text("Selecione as datas de folga • ${monthName(selectedMonth)}/$selectedYear", style = MaterialTheme.typography.bodySmall, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            MyDaysOffCalendar(selectedYear, selectedMonth, selectedDays, palette = palette) { day ->
                                selectedDays = if (day in selectedDays) selectedDays - day else selectedDays + day
                            }
                            Spacer(Modifier.height(8.dp))
                            androidx.compose.material3.Button(
                                onClick = {
                                    saving = true
                                    saveMessage = null
                                    scope.launch {
                                        runCatching { repository.save(selectedYear, selectedMonth, selectedDays.sorted()) }
                                            .onSuccess {
                                                editing = false
                                                saveMessage = "Folgas salvas no aparelho." + if (repository.hasAccount()) " Sincronização da conta ativada." else ""
                                            }
                                            .onFailure { saveMessage = "Não foi possível salvar as folgas no aparelho." }
                                        saving = false
                                    }
                                },
                                enabled = !saving,
                                modifier = Modifier.fillMaxWidth(),
                                colors = palette?.let { androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = it.accent, contentColor = it.onAccent) }
                                    ?: androidx.compose.material3.ButtonDefaults.buttonColors()
                            ) {
                                if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Text("Salvar folgas")
                            }
                        }
                        saveMessage?.let { Text(it, color = if (it.startsWith("Folgas salvas")) (palette?.accent ?: MaterialTheme.colorScheme.primary) else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        if (employee?.vacationDays.orEmpty().isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("Férias (FE): ${employee?.vacationDays.orEmpty().sorted().joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    calendarDay?.let { day ->
        DaysOffCalendarDialog(selectedYear, selectedMonth, day, onDismiss = { calendarDay = null })
    }
}

@Composable
private fun DaysOffCalendarDialog(year: Int, month: Int, selectedDay: Int, onDismiss: () -> Unit) {
    val weekday = java.text.SimpleDateFormat("EEEE", java.util.Locale("pt", "BR")).format(
        java.util.GregorianCalendar(year, month - 1, selectedDay).time
    ).replaceFirstChar { it.uppercase() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$selectedDay de ${monthName(month)} • $weekday") },
        text = {
            Column {
                Text("Confira o dia no calendário completo de ${monthName(month)}/$year.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                MyDaysOffCalendar(year, month, setOf(selectedDay), onToggle = null)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}

@Composable
private fun ResearchCard(
    repository: com.example.data.ResearchRepository,
    revision: Int,
    syncStatus: String,
    initiallyExpanded: Boolean = false,
    palette: ProfileThemePalette? = null,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    var selectorExpanded by remember { mutableStateOf(false) }
    var settingsExpanded by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf(false) }
    val now = remember { java.util.Calendar.getInstance() }
    var selectedYear by remember { mutableIntStateOf(now.get(java.util.Calendar.YEAR)) }
    var selectedMonth by remember { mutableIntStateOf(now.get(java.util.Calendar.MONTH) + 1) }
    var selectedDay by remember { mutableStateOf<Int?>(null) }
    val values = remember(selectedYear, selectedMonth, revision) { repository.values(selectedYear, selectedMonth) }
    val total = values.values.sum()
    val goal = remember(revision) { repository.goal() }
    val shape = if (LocalExpressiveStyle.current.enabled) RoundedCornerShape(28.dp) else MaterialTheme.shapes.medium
    Card(Modifier.fillMaxWidth(), shape = shape, colors = CardDefaults.cardColors(containerColor = palette?.section ?: MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Pesquisas", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, "Expandir Pesquisas", tint = palette?.accent ?: MaterialTheme.colorScheme.onSurface)
                }
            }
            if (expanded) {
                Text(syncStatus, style = MaterialTheme.typography.bodySmall, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
                if (repository.hasLocalRecordsToImport()) TextButton(onClick = { confirmImport = true }) { Text("Importar pesquisas deste aparelho") }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedButton(onClick = { selectorExpanded = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${monthName(selectedMonth)}/$selectedYear")
                    }
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.TextButton(onClick = { settingsExpanded = true }) { Text("Lembrete e meta") }
                }
                if (selectorExpanded) MonthYearPickerDialog(
                    initialYear = selectedYear,
                    initialMonth = selectedMonth,
                    onDismiss = { selectorExpanded = false },
                    onSelect = { year, month -> selectedYear = year; selectedMonth = month; selectorExpanded = false }
                )
                Spacer(Modifier.height(12.dp))
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = palette?.highlight ?: MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Total realizado no mês", style = MaterialTheme.typography.labelLarge, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(total.toString(), style = MaterialTheme.typography.displaySmall, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, color = palette?.text ?: MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("pesquisas", style = MaterialTheme.typography.bodyMedium, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.height(12.dp))
                ResearchCalendar(selectedYear, selectedMonth, values, palette) { selectedDay = it }
                Spacer(Modifier.height(8.dp))
                Text("Toque em uma data para registrar ou alterar a quantidade feita naquele dia.", style = MaterialTheme.typography.bodySmall, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
                val reminder = repository.reminderText()
                if (repository.reminderEnabled() && reminder.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Lembrete: $reminder", style = MaterialTheme.typography.bodySmall, color = palette?.accent ?: MaterialTheme.colorScheme.primary)
                }
                if (goal > 0 && total >= goal) {
                    Spacer(Modifier.height(12.dp))
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE8A3)), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("🎉  Meta batida!  🎈", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = Color(0xFF6D4C00))
                            Text("Você atingiu sua meta de $goal pesquisas.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF6D4C00))
                        }
                    }
                }
            }
        }
    }
    if (confirmImport) AlertDialog(
        onDismissRequest = { confirmImport = false },
        title = { Text("Importar pesquisas locais?") },
        text = { Text("Confirme que estes registros pertencem a você. Eles serão copiados para esta conta, sem apagar os originais nem substituir registros já sincronizados.") },
        confirmButton = { TextButton(onClick = { confirmImport = false; if (repository.importLocalRecords()) onChanged() }) { Text("Importar") } },
        dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("Cancelar") } }
    )
    selectedDay?.let { day ->
        ResearchDayDialog(
            year = selectedYear,
            month = selectedMonth,
            day = day,
            initialValue = values[day] ?: 0,
            onDismiss = { selectedDay = null },
            onSave = { amount ->
                repository.save(selectedYear, selectedMonth, day, amount)
                selectedDay = null
                onChanged()
            }
        )
    }
    if (settingsExpanded) ResearchSettingsDialog(
        repository = repository,
        onDismiss = { settingsExpanded = false },
        onSaved = { settingsExpanded = false; onChanged() }
    )
}

@Composable
private fun ResearchCalendar(year: Int, month: Int, values: Map<Int, Int>, palette: ProfileThemePalette?, onDayClick: (Int) -> Unit) {
    val calendar = java.util.GregorianCalendar(year, month - 1, 1)
    val offset = calendar.get(java.util.Calendar.DAY_OF_WEEK) - 1
    val count = calendar.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    val cells = List(offset) { null } + (1..count).map { it }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb").forEach { label ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.labelSmall, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    if (day == null) Spacer(Modifier.weight(1f).height(56.dp))
                    else Box(
                        Modifier.weight(1f).height(56.dp)
                            .background(if (values.containsKey(day)) (palette?.highlight ?: MaterialTheme.colorScheme.primaryContainer) else (palette?.tile ?: MaterialTheme.colorScheme.surface), RoundedCornerShape(10.dp))
                            .clickable { onDayClick(day) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(day.toString(), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
                            values[day]?.let { Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = palette?.accent ?: MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f).height(56.dp)) }
            }
        }
    }
}

@Composable
private fun ResearchDayDialog(year: Int, month: Int, day: Int, initialValue: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember(year, month, day, initialValue) { mutableStateOf(if (initialValue == 0) "" else initialValue.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pesquisas de $day de ${monthName(month)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Informe quantas pesquisas foram feitas nesta data.", style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { value -> if (value.all(Char::isDigit) && value.length <= 5) text = value },
                    label = { Text("Quantidade") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    singleLine = true
                )
                if (initialValue > 0) Text("Digite 0 para remover o registro do dia.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text.toIntOrNull() ?: 0) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun ResearchSettingsDialog(repository: com.example.data.ResearchRepository, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var reminderEnabled by remember { mutableStateOf(repository.reminderEnabled()) }
    var reminderText by remember { mutableStateOf(repository.reminderText()) }
    var absences by remember { mutableStateOf(repository.absences().takeIf { it > 0 }?.toString() ?: "") }
    var goal by remember { mutableStateOf(repository.goal().takeIf { it > 0 }?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lembrete e meta de pesquisas") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Lembrar pesquisa", Modifier.weight(1f))
                    Switch(checked = reminderEnabled, onCheckedChange = { reminderEnabled = it })
                }
                androidx.compose.material3.OutlinedTextField(value = reminderText, onValueChange = { reminderText = it.take(160) }, label = { Text("Texto do lembrete") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                androidx.compose.material3.OutlinedTextField(value = absences, onValueChange = { if (it.all(Char::isDigit)) absences = it }, label = { Text("Quantas faltas") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                androidx.compose.material3.OutlinedTextField(value = goal, onValueChange = { if (it.all(Char::isDigit)) goal = it }, label = { Text("Meta mensal de pesquisas") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { repository.setReminderEnabled(reminderEnabled); repository.setReminderText(reminderText); repository.setAbsences(absences.toIntOrNull() ?: 0); repository.setGoal(goal.toIntOrNull() ?: 0); onSaved() }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun RosterPhotoViewerDialog(url: String, onDismiss: () -> Unit) {
    var scale by remember(url) { mutableStateOf(1f) }
    var offsetX by remember(url) { mutableStateOf(0f) }
    var offsetY by remember(url) { mutableStateOf(0f) }
    val transformState = rememberTransformableState { zoom, pan, _ ->
        val nextScale = (scale * zoom).coerceIn(1f, 5f)
        scale = nextScale
        offsetX += pan.x
        offsetY += pan.y
        if (scale == 1f) { offsetX = 0f; offsetY = 0f }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f))) {
            coil.compose.AsyncImage(
                model = url,
                contentDescription = "Foto completa da escala. Use pinça para ampliar e arraste para conferir os detalhes.",
                modifier = Modifier.fillMaxSize().transformable(transformState).graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offsetX; translationY = offsetY
                },
                contentScale = androidx.compose.ui.layout.ContentScale.Fit
            )
            androidx.compose.material3.TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                Text("FECHAR", color = Color.White)
            }
        }
    }
}

@Composable
private fun MonthYearPickerDialog(
    initialYear: Int,
    initialMonth: Int,
    onDismiss: () -> Unit,
    onSelect: (Int, Int) -> Unit
) {
    var year by remember(initialYear, initialMonth) { mutableStateOf(initialYear) }
    var month by remember(initialYear, initialMonth) { mutableStateOf(initialMonth) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Escolher mês e ano") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (year > 2000) year-- }) { Text("‹") }
                    Text(year.toString(), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { if (year < 2100) year++ }) { Text("›") }
                }
                (1..12).chunked(3).forEach { rowMonths ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowMonths.forEach { monthNumber ->
                            val label = monthName(monthNumber).take(3)
                            val selected = month == monthNumber
                            androidx.compose.material3.OutlinedButton(
                                onClick = { month = monthNumber },
                                modifier = Modifier.weight(1f),
                                colors = if (selected) androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                ) else androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
                            ) { Text(label) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSelect(year, month) }) { Text("Selecionar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun MyDaysOffCalendar(year: Int, month: Int, selected: Set<Int>, palette: ProfileThemePalette? = null, onToggle: ((Int) -> Unit)?) {
    val calendar = java.util.GregorianCalendar(year, month - 1, 1)
    val offset = calendar.get(java.util.Calendar.DAY_OF_WEEK) - 1
    val count = calendar.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    val cells = List(offset) { null } + (1..count).map { it }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb").forEach { day ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(day, style = MaterialTheme.typography.labelSmall) }
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    if (day == null) Spacer(Modifier.weight(1f).height(42.dp))
                    else Box(
                        Modifier.weight(1f).height(42.dp)
                            .background(if (day in selected) (palette?.highlight ?: MaterialTheme.colorScheme.primaryContainer) else (palette?.tile ?: MaterialTheme.colorScheme.surface),
                                RoundedCornerShape(10.dp))
                            .then(if (onToggle != null) Modifier.clickable { onToggle(day) } else Modifier),
                        contentAlignment = Alignment.Center
                    ) { Text(day.toString(), color = palette?.text ?: if (day in selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f).height(42.dp)) }
            }
        }
    }
}

internal data class ProfileThemePalette(
    val hero: Color,
    val heroText: Color,
    val heroSecondaryText: Color,
    val section: Color,
    val tile: Color,
    val highlight: Color,
    val accent: Color,
    val onAccent: Color,
    val text: Color,
    val secondaryText: Color
)

private fun profileThemePalette(themeKey: String, dark: Boolean): ProfileThemePalette {
    val key = themeKey.trim().lowercase()
        .removePrefix("glass-")
        .removePrefix("expressive-")
    val colors = when (key) {
        "red", "pink" -> listOf(Color(0xFF9A2638), Color(0xFFFFA0AE), Color(0xFFFFEFF2), Color(0xFFFFF8F9), Color(0xFFF9DCE2), Color(0xFF741729), Color(0xFF42111B), Color(0xFF293038))
        "gold", "yellow" -> listOf(Color(0xFF795500), Color(0xFFFFD66B), Color(0xFFFFF7E3), Color(0xFFFFFBF1), Color(0xFFF3E4B9), Color(0xFF624500), Color(0xFF3C321D), Color(0xFF30343A))
        "green" -> listOf(Color(0xFF246447), Color(0xFF8EE0B0), Color(0xFFEDF7F0), Color(0xFFF8FCF9), Color(0xFFD9EDDF), Color(0xFF1D573D), Color(0xFF20372B), Color(0xFF29343A))
        "blue" -> listOf(Color(0xFF245C88), Color(0xFF8CC7FF), Color(0xFFEEF6FC), Color(0xFFF8FBFE), Color(0xFFDCEBF8), Color(0xFF1C507A), Color(0xFF1F2F3F), Color(0xFF29343F))
        "orange" -> listOf(Color(0xFF984612), Color(0xFFFFB479), Color(0xFFFFF2E7), Color(0xFFFFFAF5), Color(0xFFF8E1CE), Color(0xFF79380D), Color(0xFF3D2A1E), Color(0xFF34312E))
        "purple" -> listOf(Color(0xFF59427F), Color(0xFFC5A8FF), Color(0xFFF3EFFA), Color(0xFFFAF8FE), Color(0xFFE5DDF5), Color(0xFF4C386F), Color(0xFF30283C), Color(0xFF32313A))
        "cyan" -> listOf(Color(0xFF00585D), Color(0xFF78D7DD), Color(0xFFEAF7F7), Color(0xFFF7FCFC), Color(0xFFD2EEEE), Color(0xFF004D52), Color(0xFF1D3438), Color(0xFF2B363A))
        else -> listOf(Color(0xFF3D4D5D), Color(0xFFB9DEFA), Color(0xFFF0F4F7), Color(0xFFFAFBFC), Color(0xFFE1E8EE), Color(0xFF344555), Color(0xFF272E35), Color(0xFF303840))
    }
    val hero = colors[0]
    val accent = if (dark) colors[1] else colors[5]
    val surface = if (dark) colors[6] else colors[2]
    val tile = if (dark) colors[7] else colors[3]
    val highlight = if (dark) hero.copy(alpha = 0.56f) else colors[4]
    val text = if (dark) Color(0xFFF4F6F8) else colors[6]
    val secondary = if (dark) Color(0xFFD0D7DE) else colors[5]
    return ProfileThemePalette(
        hero = hero,
        heroText = Color.White,
        heroSecondaryText = Color.White.copy(alpha = 0.88f),
        section = surface,
        tile = tile,
        highlight = highlight,
        accent = accent,
        onAccent = if (dark) Color(0xFF1B2025) else Color.White,
        text = text,
        secondaryText = secondary
    )
}

private fun currentMonthKey(): String {
    val calendar = java.util.Calendar.getInstance()
    return "%04d-%02d".format(calendar.get(java.util.Calendar.YEAR), calendar.get(java.util.Calendar.MONTH) + 1)
}

private fun monthName(month: Int): String {
    val calendar = java.util.Calendar.getInstance().apply { set(java.util.Calendar.MONTH, (month - 1).coerceIn(0, 11)) }
    return calendar.getDisplayName(java.util.Calendar.MONTH, java.util.Calendar.LONG, java.util.Locale("pt", "BR"))
        ?.replaceFirstChar { it.uppercase() } ?: "Mês"
}

@Composable
private fun EmployeeProfileCard(
    profile: EmployeeProfile,
    photoModel: Any?,
    isExpressive: Boolean,
    glassEnabled: Boolean,
    expressiveGlassEnabled: Boolean,
    palette: ProfileThemePalette? = null
) {
    val expressiveGlass = LocalExpressiveGlassStyle.current
    var showProfilePhoto by remember(photoModel) { mutableStateOf(false) }
    val shape = if (isExpressive) {
        RoundedCornerShape(topStart = 34.dp, topEnd = 24.dp, bottomEnd = 32.dp, bottomStart = 26.dp)
    } else {
        MaterialTheme.shapes.large
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                when {
                    expressiveGlassEnabled -> Modifier.expressiveLiquidGlass(
                        shape = shape,
                        accent = expressiveGlass.accent,
                        secondaryAccent = expressiveGlass.secondaryAccent,
                        intensity = 0.96f,
                        elevation = 8.dp,
                        waves = true,
                        bubbleSeed = profile.name.orEmpty().hashCode()
                    )
                    else -> Modifier
                        .glassSoftShadow(shape, if (isExpressive) 4.dp else 0.dp)
                        .expressiveShadow(shape, 7.dp)
                }
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = when {
                expressiveGlassEnabled -> Color.Transparent
                glassEnabled -> palette?.section ?: MaterialTheme.colorScheme.surface
                else -> palette?.hero ?: MaterialTheme.colorScheme.primaryContainer
            }
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(if (isExpressive) 18.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NossaGenteProfileAvatar(
                    photoModel = photoModel,
                    size = if (isExpressive) 52.dp else 48.dp,
                    iconSize = if (isExpressive) 28.dp else 26.dp,
                    shape = RoundedCornerShape(if (isExpressive) 18.dp else 16.dp),
                    backgroundColor = if (expressiveGlassEnabled) {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.46f)
                    } else {
                        palette?.tile ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    },
                    iconTint = palette?.accent ?: MaterialTheme.colorScheme.primary,
                    onPhotoClick = if (photoModel != null) {
                        { showProfilePhoto = true }
                    } else null
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Nome do usuário",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette?.let { if (glassEnabled) it.secondaryText else it.heroSecondaryText } ?: MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        profile.name ?: "—",
                        style = if (isExpressive) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        color = palette?.let { if (glassEnabled) it.text else it.heroText } ?: MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Dados sincronizados com o Área Restrita",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette?.let { if (glassEnabled) it.secondaryText else it.heroSecondaryText } ?: MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileMetric(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.AccessTime,
                    label = "Tempo de Casa",
                    value = profile.tenure ?: "—",
                    isExpressive = isExpressive,
                    palette = palette
                )
                ProfileMetric(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.CalendarToday,
                    label = "Admissão",
                    value = profile.admissionDate ?: "—",
                    isExpressive = isExpressive,
                    palette = palette
                )
            }
        }
    }

    if (showProfilePhoto && photoModel != null) {
        NossaGenteProfilePhotoDialog(
            photoModel = photoModel,
            userName = profile.name,
            onDismiss = { showProfilePhoto = false }
        )
    }
}

@Composable
private fun ProfileMetric(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    isExpressive: Boolean,
    palette: ProfileThemePalette? = null
) {
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette?.tile ?: MaterialTheme.colorScheme.surface.copy(alpha = if (isExpressive) 0.62f else 0.78f))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = palette?.accent ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = palette?.text ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun BenefitPurchasesList(benefit: BenefitSummary?, maxHeight: androidx.compose.ui.unit.Dp) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thumbHeight = 52.dp

    BoxWithConstraints(modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(end = 22.dp).verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (benefit?.purchases.isNullOrEmpty()) {
                Text("Nenhuma compra informada pela API.")
            } else {
                benefit!!.purchases.forEach { purchase ->
                    Text(formatBenefitDate(purchase.date, purchase.time))
                    Text("${purchase.place ?: "Local não informado"} · ${purchase.amount ?: "Valor não informado"}")
                    purchase.description?.let {
                        Text("Desconta em: ${formatBenefitDate(it)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (scrollState.maxValue > 0) {
            val availablePx = with(density) { (maxHeight - thumbHeight).coerceAtLeast(1.dp).toPx() }
            val thumbOffsetPx = ((scrollState.value.toFloat() / scrollState.maxValue) * availablePx).roundToInt()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxHeight()
                    .width(20.dp)
                    .pointerInput(scrollState.maxValue, availablePx) {
                        detectTapGestures { position ->
                            val target = ((position.y / size.height) * scrollState.maxValue)
                                .roundToInt().coerceIn(0, scrollState.maxValue)
                            scope.launch { scrollState.animateScrollTo(target) }
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight()
                        .width(4.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, thumbOffsetPx) }
                        .width(10.dp)
                        .height(thumbHeight)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                        .pointerInput(scrollState.maxValue, availablePx) {
                            detectVerticalDragGestures { change, dragAmount ->
                                change.consume()
                                val delta = (dragAmount / availablePx * scrollState.maxValue).roundToInt()
                                scope.launch {
                                    scrollState.scrollTo((scrollState.value + delta).coerceIn(0, scrollState.maxValue))
                                }
                            }
                        }
                )
            }
        }
    }
}

private fun formatBenefitDate(date: String?, separateTime: String? = null): String {
    val raw = date?.trim().orEmpty()
    if (raw.isBlank()) return "Data não informada"
    val iso = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::\\d{2})?)?.*$")
        .matchEntire(raw)
    if (iso != null) {
        val (year, month, day, hour, minute) = iso.destructured
        val time = separateTime?.trim().orEmpty().takeIf { it.isNotBlank() }
            ?: if (hour.isNotBlank() && (hour != "00" || minute != "00")) "$hour:$minute" else null
        return "$day/$month/$year" + (time?.let { " às ${it.take(5)}" } ?: "")
    }
    val brDate = Regex("^(\\d{2}/\\d{2}/\\d{4})(?:[ T](\\d{2}):(\\d{2})(?::\\d{2})?)?.*$")
        .matchEntire(raw)
    if (brDate != null) {
        val (dayMonthYear, hour, minute) = brDate.destructured
        val time = separateTime?.trim().orEmpty().takeIf { it.isNotBlank() }
            ?: if (hour.isNotBlank() && (hour != "00" || minute != "00")) "$hour:$minute" else null
        return dayMonthYear + (time?.let { " às ${it.take(5)}" } ?: "")
    }
    return raw.removeSuffix(" 00:00:00")
}

@Composable
private fun PointEntryCard(entry: PointEntry, palette: ProfileThemePalette? = null) {
    val expressive = LocalExpressiveStyle.current.enabled
    val glassStyle = LocalGlassSoftStyle.current
    val cardShape = if (expressive) RoundedCornerShape(24.dp) else MaterialTheme.shapes.medium
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .glassSoftShadow(cardShape, if (expressive) 3.dp else 0.dp)
            .expressiveShadow(cardShape, 6.dp),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = palette?.section ?: if (glassStyle.enabled) MaterialTheme.colorScheme.surface
            else if (expressive) MaterialTheme.colorScheme.surfaceContainerLow
            else MaterialTheme.colorScheme.surface
        )
    ) { Column(Modifier.fillMaxWidth().padding(if (expressive) 16.dp else 14.dp)) {
        Row {
            Icon(
                Icons.Default.AccessTime,
                contentDescription = null,
                tint = palette?.accent ?: if (expressive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                entry.date ?: "Dia não informado",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (expressive) androidx.compose.ui.text.font.FontWeight.ExtraBold else androidx.compose.ui.text.font.FontWeight.Normal,
                modifier = Modifier.padding(start = 8.dp),
                color = palette?.text ?: MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(5.dp)); Text("Entrada: ${entry.entry ?: "—"}   Saída: ${entry.exit ?: "—"}", color = palette?.text ?: MaterialTheme.colorScheme.onSurface)
        entry.interval?.let { Text("Intervalo: $it", color = palette?.text ?: MaterialTheme.colorScheme.onSurface) }; entry.status?.let { Text("Status: $it", color = palette?.secondaryText ?: MaterialTheme.colorScheme.onSurfaceVariant) }
    } }
}
