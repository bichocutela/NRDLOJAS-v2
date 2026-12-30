package com.example.ui

import com.example.data.displayName
import android.graphics.BitmapFactory

import android.util.Log
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import kotlinx.coroutines.tasks.await
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import com.example.util.sessionFailureMessage
import com.example.util.performLogoutWithFeedback
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.example.ui.theme.LocalGlassSoftStyle
import com.example.ui.theme.LocalExpressiveStyle
import com.example.ui.theme.LocalNrdDrawerIsOpen
import com.example.ui.theme.glassSoftShadow
import com.example.ui.theme.expressiveShadow
import com.example.data.RemoteHomeSettings
import com.example.data.FirebaseService
import com.example.data.avaria.avariaOwnerForSession
import com.example.data.acp.campaignsOwnerForSession
import com.example.data.acp.exactMasterCampaignUid
import com.example.data.acp.ProductEventKind
import com.example.util.NewProductNotifications
import com.example.util.NewProductNoticeRequest
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.example.entrypoints.NrdQuickAction
import com.example.util.CampaignNotificationRequest
import com.example.util.CampaignNotifications
import kotlinx.coroutines.withTimeoutOrNull

private const val ADMIN_LOGIN_TIMEOUT_MS = 45_000L
private const val ADMIN_LOGIN_TAG = "AdminLogin"

@Composable
fun AppNavGraph(
    viewModel: MainViewModel,
    encarteNotificationNavigationKey: Long = 0L,
    trainingNotificationNavigationKey: Long = 0L,
    openAboutFromNotification: Boolean = false,
    openPromotionsFromNotification: Boolean = false,
    promotionNotificationNavigationKey: Long = 0L,
    openStoreOffersFromNotification: Boolean = false,
    storeOffersNotificationNavigationKey: Long = 0L,
    profileSectionFromNotification: String? = null,
    profileNotificationNavigationKey: Long = 0L,
    productCodeFromNotification: String? = null,
    campaignNotificationRequest: CampaignNotificationRequest? = null,
    onCampaignNotificationConsumed: () -> Unit = {},
    newProductNoticeRequest: NewProductNoticeRequest? = null,
    onNewProductNoticeConsumed: () -> Unit = {},
    quickAction: NrdQuickAction? = null,
    onQuickActionConsumed: () -> Unit = {},
    sharedOrderPdfUri: String? = null,
    sharedOrderPdfRequestKey: Long = 0L,
    onSharedOrderPdfConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val activeEntry by navController.currentBackStackEntryAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerOpenSignal = LocalNrdDrawerIsOpen.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val updatePolicy by remember { com.example.data.UpdatePolicyRepository.observe(context) }
        .collectAsState(initial = com.example.data.UpdatePolicyRepository.cached(context))
    var showRequiredUpdatePage by remember { mutableStateOf(false) }
    val requiresUpdate = updatePolicy.requiresUpdate(com.example.BuildConfig.VERSION_NAME)
    LaunchedEffect(requiresUpdate) { if (!requiresUpdate) showRequiredUpdatePage = false }
    if (requiresUpdate) {
        androidx.activity.compose.BackHandler { showRequiredUpdatePage = false }
        if (showRequiredUpdatePage) {
            AboutScreen(onNavigateBack = { showRequiredUpdatePage = false }, updateRequired = true)
        } else {
            Surface(modifier = Modifier.fillMaxSize()) {
                AlertDialog(
                    onDismissRequest = {},
                    properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
                    title = { Text("Vamos atualizar o NRD?") },
                    text = { Text("Uma atualização importante está disponível para continuar usando o NRD. Seus dados serão mantidos. Toque em Atualizar para acessar a tela de atualização.") },
                    confirmButton = { Button(onClick = { showRequiredUpdatePage = true }) { Text("Atualizar") } }
                )
            }
        }
        return
    }
    val nossaGenteApi = remember { com.example.data.NossaGenteApi(context) }
    val nossaGenteCredentialStore = remember { com.example.data.NossaGenteCredentialStore(context.applicationContext) }
    var profileEnabled by remember { mutableStateOf(nossaGenteCredentialStore.isProfileEnabled()) }
    var promotionsEnabled by remember { mutableStateOf(nossaGenteCredentialStore.isPromotionsEnabled()) }
    var drawerEmployeeProfile by remember { mutableStateOf<com.example.data.EmployeeProfile?>(null) }
    var drawerProfilePhotoModel by remember { mutableStateOf<Any?>(null) }
    var profileRefreshKey by remember { mutableIntStateOf(0) }
    var requestedProfileSection by remember { mutableStateOf<String?>(null) }
    var profileFocusRequestKey by remember { mutableLongStateOf(0L) }
    val trainingConfig by remember { com.example.data.training.TrainingRepository.observe() }.collectAsState(initial = null)
    val firebaseAuth = remember { FirebaseAuth.getInstance() }
    val access by remember { com.example.data.RestrictedAccessRepository.observe() }.collectAsState(initial = com.example.data.RestrictedAccess(loading = true))
    val initialRole = remember(firebaseAuth) { managementRoleForEmail(firebaseAuth.currentUser?.email) }
    var isLoggedIn by remember { mutableStateOf(firebaseAuth.currentUser != null) }
    var signedInEmail by remember(firebaseAuth) { mutableStateOf(firebaseAuth.currentUser?.email) }
    var signedInUid by remember(firebaseAuth) { mutableStateOf(firebaseAuth.currentUser?.uid) }
    val avatarOwnerUid = signedInUid?.takeIf { isLoggedIn && firebaseAuth.currentUser?.isAnonymous == false }
    val avatarStore = remember(context) { ProfileAvatarStore(context.applicationContext) }
    var selectedAvatar by remember(avatarOwnerUid) { mutableIntStateOf(if (avatarOwnerUid == null) avatarStore.getGuest() else avatarStore.get(avatarOwnerUid)) }
    var showAvatarPicker by remember(avatarOwnerUid) { mutableStateOf(false) }
    var showAvatarOfficialPhoto by remember(avatarOwnerUid) { mutableStateOf(false) }
    val canChooseAvatar = true
    fun avatarSessionMatches() = com.example.data.personalProfileAccountUid() == avatarOwnerUid
    LaunchedEffect(avatarOwnerUid) {
        if (avatarOwnerUid != null) {
            avatarStore.syncAccount(avatarOwnerUid)
            if (avatarSessionMatches()) selectedAvatar = avatarStore.get(avatarOwnerUid)
        }
    }
    LaunchedEffect(avatarOwnerUid) {
        avatarOwnerUid?.let { com.example.data.AccountPreferenceBridge.sync(context, it); viewModel.syncPersonalActivity(it) }
    }
    fun openAvatarPicker() {
        if (avatarSessionMatches()) showAvatarPicker = true
    }
    if (showAvatarPicker) {
        ProfileAvatarPicker(
            currentAvatar = selectedAvatar,
            hasOfficialPhoto = avatarOwnerUid != null && access.profile && drawerProfilePhotoModel != null,
            onViewOfficialPhoto = {
                showAvatarPicker = false
                if (avatarOwnerUid != null && avatarSessionMatches() && access.profile) showAvatarOfficialPhoto = true
            },
            onDismiss = { showAvatarPicker = false },
            onSelect = { choice ->
                if (avatarSessionMatches()) {
                    val saved = if (avatarOwnerUid == null) avatarStore.saveGuest(choice) else avatarStore.save(avatarOwnerUid, choice)
                    if (saved) {
                        selectedAvatar = choice
                        if (avatarOwnerUid != null) scope.launch {
                            avatarStore.syncAccount(avatarOwnerUid)
                            if (avatarSessionMatches()) selectedAvatar = avatarStore.get(avatarOwnerUid)
                        }
                    }
                }
                showAvatarPicker = false
            }
        )
    }
    if (showAvatarOfficialPhoto && avatarOwnerUid != null && avatarSessionMatches() && access.profile) {
        drawerProfilePhotoModel?.let { photo ->
            NossaGenteProfilePhotoDialog(
                photoModel = photo, userName = drawerEmployeeProfile?.name,
                onDismiss = { showAvatarOfficialPhoto = false }
            )
        }
    }
    var userRole by remember { mutableStateOf(initialRole ?: "user") }
    fun currentAvariaOwnerUid(): String? {
        val user = firebaseAuth.currentUser
        return avariaOwnerForSession(isLoggedIn, user?.email, user?.uid, access.avariaOwnerUid)
    }
    val avariaOwnerUid = currentAvariaOwnerUid()
    fun currentCampaignsOwnerUid(): String? {
        val user = firebaseAuth.currentUser
        return campaignsOwnerForSession(isLoggedIn, user?.email, user?.uid, access.campaignsOwnerUid)
    }
    val campaignsOwnerUid = currentCampaignsOwnerUid()
    val latestCampaignsOwnerUid by rememberUpdatedState(campaignsOwnerUid)
    var pendingCampaignRequest by remember { mutableStateOf<CampaignNotificationRequest?>(null) }
    LaunchedEffect(campaignNotificationRequest) {
        val request = campaignNotificationRequest ?: return@LaunchedEffect
        val allowed = CampaignNotifications.matchesCurrentAccount(context, request) && withTimeoutOrNull(15_000) {
            snapshotFlow { latestCampaignsOwnerUid }.first { it != null }
        } != null
        if (allowed && CampaignNotifications.matchesCurrentAccount(context, request)) {
            pendingCampaignRequest = request
            navController.navigate("acp_campaigns") { launchSingleTop = true }
        } else {
            android.widget.Toast.makeText(context, "Este aviso não está disponível para esta conta.", android.widget.Toast.LENGTH_LONG).show()
        }
        onCampaignNotificationConsumed()
    }
    fun currentNewProductsOwner(): String? = firebaseAuth.currentUser?.let { user ->
        if (isLoggedIn && userRole == "mestre") exactMasterCampaignUid(user.email,user.uid) else null
    }
    val newProductsOwnerUid = currentNewProductsOwner()
    LaunchedEffect(newProductNoticeRequest, newProductsOwnerUid) {
        val request = newProductNoticeRequest ?: return@LaunchedEffect
        if (newProductsOwnerUid != null && NewProductNotifications.matches(context,request)) {
            navController.navigate("new_products/${request.kind.wire}") { launchSingleTop = true }
            onNewProductNoticeConsumed()
        } else if (newProductsOwnerUid != null || firebaseAuth.currentUser == null || managementRoleForEmail(firebaseAuth.currentUser?.email) != "mestre") {
            onNewProductNoticeConsumed()
        }
    }
    val glassSoftStyle = LocalGlassSoftStyle.current
    val expressiveStyle = LocalExpressiveStyle.current
    val screenProfile = rememberNrdScreenProfile()
    val expressiveDrawerShape = RoundedCornerShape(
        topEnd = if (screenProfile.compact) 28.dp else 36.dp,
        bottomEnd = if (screenProfile.compact) 28.dp else 36.dp
    )
    val glassDrawerShape = RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp)

    LaunchedEffect(drawerState, drawerOpenSignal) {
        snapshotFlow { drawerState.isOpen }.collectLatest { isOpen ->
            drawerOpenSignal?.value = isOpen
        }
    }

    // Public release discovery must work for every profile and for guests.
    // The existing About screen continues to handle download and installation.
    LaunchedEffect(drawerState, context) {
        snapshotFlow { drawerState.isOpen }.collect { isOpen ->
            if (isOpen) com.example.util.UpdateAvailabilityState.refreshForDrawer(context)
        }
    }

    DisposableEffect(firebaseAuth) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            signedInEmail = auth.currentUser?.email
            signedInUid = auth.currentUser?.uid
            val authenticatedRole = managementRoleForEmail(signedInEmail)
            if (authenticatedRole != null) {
                isLoggedIn = true
                userRole = authenticatedRole
            } else {
                isLoggedIn = auth.currentUser != null
                userRole = "user"
            }
            scope.launch {
                com.example.util.FcmTopicSubscription.reconcileMasterUpdates(
                    isMaster = authenticatedRole == "mestre"
                )
                com.example.util.FcmTopicSubscription.reconcileMasterMailDocuments(
                    isMaster = authenticatedRole == "mestre",
                    mailNotificationsEnabled = viewModel.userPreferences.masterMailDocumentNotificationsEnabled.first(),
                    notificationsEnabled = viewModel.userPreferences.notificationsEnabled.first()
                )
            }
        }
        firebaseAuth.addAuthStateListener(listener)
        onDispose { firebaseAuth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(access.profile) {
        val enabled = access.profile && nossaGenteCredentialStore.isScheduleNotificationsEnabled() &&
            viewModel.userPreferences.notificationsEnabled.first() &&
            runCatching { FirebaseService.getNotificationSettings().enabled }.getOrDefault(false)
        com.example.util.FcmTopicSubscription.reconcileWorkSchedules(enabled)
    }

    LaunchedEffect(profileEnabled, profileRefreshKey, access.profile) {
        if (!access.profile || !profileEnabled || !nossaGenteApi.hasSession()) {
            drawerEmployeeProfile = null
            drawerProfilePhotoModel = null
        } else {
            when (val result = nossaGenteApi.fetchEmployeeProfile()) {
                is com.example.data.NossaGenteProfileResult.Success -> {
                    drawerEmployeeProfile = result.profile
                    drawerProfilePhotoModel = nossaGenteApi
                        .fetchProfilePhoto(result.profile.photoUrl)
                        ?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(openAboutFromNotification) {
        if (openAboutFromNotification) {
            navController.navigate("about") { launchSingleTop = true }
        }
    }

    var consumedTrainingNotification by remember { mutableLongStateOf(0L) }
    LaunchedEffect(trainingNotificationNavigationKey, trainingConfig?.visibility) {
        if (trainingNotificationNavigationKey > consumedTrainingNotification && trainingConfig?.visibility == com.example.data.training.TrainingVisibility.ALL) {
            consumedTrainingNotification = trainingNotificationNavigationKey
            navController.navigate("training") { launchSingleTop = true }
        }
    }
    LaunchedEffect(quickAction) {
        when (quickAction) {
            NrdQuickAction.SEARCH, NrdQuickAction.SCAN -> {
                drawerState.close()
                if (navController.currentDestination?.route != "search") navController.navigateToSearch()
            }
            NrdQuickAction.FLYERS -> {
                drawerState.close()
                navController.navigate("encartes") { launchSingleTop = true }
                onQuickActionConsumed()
            }
            null -> Unit
        }
    }
    LaunchedEffect(encarteNotificationNavigationKey) {
        if (encarteNotificationNavigationKey > 0) navController.navigate("encartes") { launchSingleTop = true }
    }
    LaunchedEffect(openPromotionsFromNotification, promotionNotificationNavigationKey, access.promotions) {
        if (openPromotionsFromNotification && access.promotions) {
            // Launch the new-offers filter, even on a repeated tap while the app is open.
            navController.navigate("promotions?novas=true&request=$promotionNotificationNavigationKey") { launchSingleTop = true }
        }
    }
    var consumedStoreOfferAlert by remember { mutableLongStateOf(0L) }
    LaunchedEffect(openStoreOffersFromNotification, storeOffersNotificationNavigationKey, access.stores) {
        if (openStoreOffersFromNotification && access.stores &&
            storeOffersNotificationNavigationKey > consumedStoreOfferAlert) {
            consumedStoreOfferAlert = storeOffersNotificationNavigationKey
            navController.navigate("nordestao_stores_offers") { launchSingleTop = true }
        }
    }

    fun clearPersonalSession() {
        nossaGenteApi.logout()
        nossaGenteCredentialStore.clear()
        nossaGenteCredentialStore.setProfileEnabled(false)
        nossaGenteCredentialStore.setPromotionsEnabled(false)
        profileEnabled = false
        promotionsEnabled = false
        drawerEmployeeProfile = null
        drawerProfilePhotoModel = null
        listOf("profile_schedule_reminders", "nossa_gente_point_snapshot", "nossa_gente_hours_snapshot", "nossa_gente_benefit_snapshot").forEach {
            context.applicationContext.getSharedPreferences(it, android.content.Context.MODE_PRIVATE).edit().clear().apply()
        }
        scope.launch { viewModel.userPreferences.clearRestrictedNotifications() }
    }

    // Release the NRD device reservation before clearing local state or navigating.
    // Every explicit exit for Mestre-created users must use this same path.
    suspend fun logoutNrdSession() {
        performLogoutWithFeedback(
            release = { com.example.data.RestrictedAccessRepository.logout() },
            clearLocal = {
                // Clean up before any new suspension after the successful release.
                clearPersonalSession()
                isLoggedIn = false
                userRole = "user"
            },
            finish = {
                com.example.util.FcmTopicSubscription.reconcileMasterUpdates(isMaster = false)
                drawerState.close()
                navController.navigate("search") {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            onFailure = { error, message ->
                android.util.Log.w("NRD", "Falha ao encerrar sessão", error)
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
            }
        )
    }

    fun openProfileSection(section: String) {
        if (!access.profile) return
        requestedProfileSection = section
        profileFocusRequestKey = maxOf(System.currentTimeMillis(), profileFocusRequestKey + 1L)
        val destination = "my_profile"
        navController.navigate(destination) {
            popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
            launchSingleTop = true
        }
    }

    LaunchedEffect(profileSectionFromNotification, profileNotificationNavigationKey, access.profile) {
        val section = profileSectionFromNotification
        if (profileNotificationNavigationKey > 0L && !section.isNullOrBlank()) {
            openProfileSection(section)
        }
    }

    LaunchedEffect(sharedOrderPdfUri, sharedOrderPdfRequestKey, isLoggedIn, userRole) {
        if (sharedOrderPdfUri != null && isLoggedIn && userRole == "mestre") {
            navController.navigate("acp_consultation") {
                launchSingleTop = true
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true, // Open Categorias by swiping right in Nossas Lojas too.
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier
                    .widthIn(max = if (screenProfile.compact) 312.dp else 352.dp)
                    .glassSoftShadow(glassDrawerShape)
                    .expressiveShadow(expressiveDrawerShape, 10.dp),
                drawerShape = when {
                    glassSoftStyle.enabled -> glassDrawerShape
                    expressiveStyle.enabled -> expressiveDrawerShape
                    else -> DrawerDefaults.shape
                },
                drawerContainerColor = when {
                    glassSoftStyle.enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
                    expressiveStyle.enabled -> MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)
                    else -> DrawerDefaults.modalContainerColor
                }
            ) {
                LoginDrawerContent(
                    viewModel = viewModel,
                    isLoggedIn = isLoggedIn,
                    userRole = userRole,
                    signedInEmail = signedInEmail,
                    showMyProfile = access.profile,
                    showPromotions = access.promotions,
                    showPrices = access.prices,
                    showFlyers = access.flyers,
                    showStores = access.stores,
                    showTraining = trainingConfig?.visibleTo(isLoggedIn && userRole in setOf("admin", "mestre")) == true,
                    onGoToTraining = { navController.navigate("training"); scope.launch { drawerState.close() } },
                    myProfilePhotoModel = drawerProfilePhotoModel,
                    myProfileName = drawerEmployeeProfile?.name,
                    avatarId = selectedAvatar,
                    onChooseAvatar = if (canChooseAvatar) ::openAvatarPicker else null,
                    onLoginSuccess = { role ->
                        if (role == "user") clearPersonalSession()
                        isLoggedIn = true
                        userRole = role
                        scope.launch { drawerState.close() }
                        when (role) {
                            "mestre" -> navController.navigate("mestre")
                            "admin" -> navController.navigate("admin")
                            else -> navController.navigate("search")
                        }
                    },
                    onLogout = {
                        scope.launch {
                            logoutNrdSession()
                        }
                    },
                    onGoToPromotions = {
                        scope.launch { drawerState.close() }
                        navController.navigate("promotions")
                    },
                    onGoToMyPoint = {
                        scope.launch { drawerState.close() }
                        navController.navigate("my_profile") { launchSingleTop = true }
                    },
                    onGoToNewProducts = if (newProductsOwnerUid != null) ({
                        scope.launch { drawerState.close() }
                        navController.navigate("new_products/new") { launchSingleTop = true }
                    }) else null,
                    onGoToEncartes = { scope.launch { drawerState.close() }; navController.navigate("encartes") { launchSingleTop = true } },
                    onGoToStores = { scope.launch { drawerState.close() }; navController.navigate("nordestao_stores") { launchSingleTop = true } },
                    onGoToSettings = { scope.launch { drawerState.close() }; navController.navigate("settings") },
                    onGoToAcp = { scope.launch { drawerState.close() }; navController.navigate("acp_consultation") { launchSingleTop = true } },
                    onGoToAdmin = {
                        scope.launch { drawerState.close() }
                        navController.navigate(if (userRole == "mestre") "mestre" else "admin")
                    },
                    onGoToCampaigns = if (campaignsOwnerUid != null) ({
                        navController.navigate("acp_campaigns") { launchSingleTop = true }
                        scope.launch { drawerState.close() }
                    }) else null,
                    onGoToAvaria = if (avariaOwnerUid != null) ({
                        navController.navigate("avaria_cft") { launchSingleTop = true }
                        scope.launch { drawerState.close() }
                    }) else null,
                    onGoToAbout = { scope.launch { drawerState.close() }; navController.navigate("about") },
                    onGoToDynamicTab = { tabId -> scope.launch { drawerState.close() }; navController.navigate("dynamic_tab/$tabId") }
                )
            }
        }
    ) {
        Scaffold(
            containerColor = if (glassSoftStyle.enabled || expressiveStyle.enabled) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.background
            }
        ) { innerPadding ->
            NavHost(navController = navController, startDestination = "search", modifier = Modifier.padding(innerPadding)) {
                composable("dynamic_tab/{tabId}") { backStackEntry ->
                    val tabId = backStackEntry.arguments?.getString("tabId")?.toIntOrNull()
                    val dynamicTabs by viewModel.dynamicTabs.collectAsState()
                    val tab = dynamicTabs.find {
                        it.id == tabId && com.example.data.DynamicPageCodec.isVisible(it)
                    }
                    if (tab != null) {
                        DynamicTabScreen(tab = tab, onNavigateBack = { navController.popBackStack() })
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Este conteúdo não está disponível no momento.")
                        }
                    }
                }
                composable("search") {
                    val priceSearchUid = firebaseAuth.currentUser?.uid.orEmpty()
                    val personalHomePriceSearch by remember(priceSearchUid) { HomePriceSearchAccess.userUpdates(priceSearchUid) }.collectAsState(initial = null)
                    val homePriceSearch by remember { HomePriceSearchAccess.updates }.collectAsState(initial = false)
                    SearchScreen(
                        viewModel = viewModel,
                        notificationProductCode = productCodeFromNotification,
                        quickAction = quickAction?.takeIf { activeEntry?.destination?.route == "search" },
                        onQuickActionConsumed = onQuickActionConsumed,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        canQuickEditBanner = isLoggedIn && userRole == "mestre",
                        canQuickAddProduct = isLoggedIn && userRole in setOf("admin", "mestre"),
                        canUseHomePriceSearch = (isLoggedIn && userRole in setOf("admin", "mestre")) || (isLoggedIn && homePriceSearch && personalHomePriceSearch == true && access.prices),
                        canAccessProfile = access.profile,
                        canAccessPromotions = access.promotions,
                        onOpenProfileNotification = ::openProfileSection,
                        onQuickEditBanner = { themeKey ->
                            navController.navigate("mestre/banner/$themeKey") { launchSingleTop = true }
                        }
                    )
                }
                composable("new_products/{kind}") { entry ->
                    RestrictedRoute(false,newProductsOwnerUid != null,{ navController.navigateToSearch() }) {
                        newProductsOwnerUid?.let { uid -> key(uid) {
                            NewProductsScreen(uid, { currentNewProductsOwner() == uid },
                                ProductEventKind.fromWire(entry.arguments?.getString("kind")) ?: ProductEventKind.NEW,
                                onBack = { navController.popBackStack() })
                        } }
                    }
                }
                composable("acp_campaigns") {
                    RestrictedRoute(access.loading && campaignsOwnerUid == null, campaignsOwnerUid != null, {
                        pendingCampaignRequest = null
                        navController.navigateToSearch()
                    }) {
                        campaignsOwnerUid?.let { ownerUid ->
                            key(ownerUid) {
                                AcpCampaignsDrawerDestination(
                                    uid = ownerUid,
                                    mayAccess = { currentCampaignsOwnerUid() == ownerUid },
                                    showDiagnostics = managementRoleForEmail(firebaseAuth.currentUser?.email) == "mestre",
                                    requestedCampaignId = pendingCampaignRequest?.takeIf {
                                        CampaignNotifications.matchesCurrentAccount(context, it)
                                    }?.campaignId,
                                    onRequestedCampaignConsumed = { pendingCampaignRequest = null },
                                    onBack = { pendingCampaignRequest = null; navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
                composable("avaria_cft") {
                    RestrictedRoute(access.loading && avariaOwnerUid == null, avariaOwnerUid != null, {
                        navController.navigateToSearch()
                    }) {
                        avariaOwnerUid?.let { ownerUid ->
                            key(ownerUid) {
                                AvariaCftScreen(
                                    ownerUid = ownerUid,
                                    mayAccess = { currentAvariaOwnerUid() == ownerUid },
                                    findLocal = viewModel::findAvariaProduct,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
                composable("admin") {
                    ProtectedManagementRoute(isLoggedIn, userRole, setOf("admin", "mestre"), { navController.navigateToSearch() }) {
                        AdminScreen(viewModel, onNavigateBack = { navController.popBackStack() })
                    }
                }
                composable("mestre") {
                    ProtectedManagementRoute(isLoggedIn, userRole, setOf("mestre"), { navController.navigateToSearch() }) {
                        MestreScreen(
                            viewModel = viewModel,
                            onNavigateToAdmin = { navController.navigate("admin") },
                            onNavigateToManageTabs = { navController.navigate("manage_tabs") },
                            onNavigateToManageProducts = { navController.navigate("manage_products") },
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToTraining = { navController.navigate("training_admin") },
                            onNavigateToEncartes = if (access.flyers) { { navController.navigate("encartes") } } else null,
                            quickActionsOwnerUid = firebaseAuth.currentUser?.uid
                        )
                    }
                }
                composable("mestre/banner/{themeKey}") { backStackEntry ->
                    val themeKey = backStackEntry.arguments?.getString("themeKey")
                    ProtectedManagementRoute(isLoggedIn, userRole, setOf("mestre"), { navController.navigateToSearch() }) {
                        MestreScreen(
                            viewModel = viewModel,
                            onNavigateToAdmin = { navController.navigate("admin") },
                            onNavigateToManageTabs = { navController.navigate("manage_tabs") },
                            onNavigateToManageProducts = { navController.navigate("manage_products") },
                            onNavigateBack = { navController.popBackStack() },
                            onNavigateToTraining = { navController.navigate("training_admin") },
                            quickEditThemeKey = themeKey,
                            onNavigateToEncartes = if (access.flyers) { { navController.navigate("encartes") } } else null,
                            quickActionsOwnerUid = firebaseAuth.currentUser?.uid
                        )
                    }
                }
                composable("training") {
                    val config = trainingConfig
                    if (config != null && config.visibleTo(isLoggedIn && userRole in setOf("admin", "mestre"))) {
                        com.example.ui.training.TrainingScreen(config, { navController.popBackStack() })
                    } else {
                        Column(Modifier.fillMaxSize().padding(24.dp)) {
                            Text("Treinamento indisponível no momento.")
                            TextButton(onClick = { navController.popBackStack() }) { Text("Voltar") }
                        }
                    }
                }
                composable("training_admin") {
                    ProtectedManagementRoute(isLoggedIn, userRole, setOf("mestre"), { navController.navigateToSearch() }) {
                        com.example.ui.training.TrainingAdminScreen { navController.popBackStack() }
                    }
                }
                composable("manage_tabs") {
                    ProtectedManagementRoute(isLoggedIn, userRole, setOf("mestre"), { navController.navigateToSearch() }) {
                        ManageTabsScreen(viewModel = viewModel, onNavigateBack = { navController.popBackStack() })
                    }
                }
                composable("manage_products") {
                    ProtectedManagementRoute(isLoggedIn, userRole, setOf("mestre"), { navController.navigateToSearch() }) {
                        ManageProductsScreen(viewModel = viewModel, onNavigateBack = { navController.popBackStack() })
                    }
                }
                composable("promotions_login") {
                    RestrictedRoute(access.loading, access.promotions, { navController.navigateToSearch() }) {
                        LaunchedEffect(Unit) {
                            navController.navigate("promotions") { popUpTo("promotions_login") { inclusive = true }; launchSingleTop = true }
                        }
                    }
                }
                composable("restricted_prompt") {
                    RestrictedAccessPromptScreen(
                        onYes = {
                            navController.navigate("restricted_login") {
                                popUpTo("restricted_prompt") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onNo = { navController.navigateToSearch() },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable("restricted_login") {
                    PromotionsLoginScreen(
                        api = nossaGenteApi,
                        title = "Acesso Restrito",
                        onNavigateBack = { navController.popBackStack() },
                        onLoginSuccess = {
                            // O acesso Restrito sempre entrega o Meu Perfil após autenticar.
                            profileEnabled = true
                            promotionsEnabled = true
                            nossaGenteCredentialStore.setProfileEnabled(true)
                            nossaGenteCredentialStore.setPromotionsEnabled(true)
                            navController.navigate("restricted_hub") {
                                popUpTo("restricted_login") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }
                composable("restricted_hub") {
                    if (!nossaGenteApi.hasSession()) {
                        LaunchedEffect(Unit) {
                            navController.navigate("restricted_login") {
                                popUpTo("restricted_hub") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    } else {
                        RestrictedHubScreen(
                            onOpenProfile = { navController.navigate("restricted_profile") },
                            onOpenPromotions = { navController.navigate("restricted_promotions") },
                            onNavigateBack = { navController.popBackStack() },
                            onLogout = {
                                nossaGenteApi.logout()
                                nossaGenteCredentialStore.clear()
                                nossaGenteCredentialStore.setProfileEnabled(false)
                                nossaGenteCredentialStore.setPromotionsEnabled(false)
                                profileEnabled = false
                                promotionsEnabled = false
                                navController.navigate("search") {
                                    popUpTo("restricted_hub") { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                }
                composable("restricted_profile") {
                    if (!nossaGenteApi.hasSession()) {
                        LaunchedEffect(Unit) {
                            navController.navigate("restricted_login") {
                                popUpTo("restricted_profile") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    } else {
                        MyPointScreen(
                            api = nossaGenteApi,
                            onNavigateBack = { navController.popBackStack() },
                            onSignOut = {
                                nossaGenteApi.logout()
                                nossaGenteCredentialStore.clear()
                                nossaGenteCredentialStore.setProfileEnabled(false)
                                nossaGenteCredentialStore.setPromotionsEnabled(false)
                                profileEnabled = false
                                promotionsEnabled = false
                                navController.navigate("search") {
                                    popUpTo("restricted_profile") { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                }
                composable("restricted_promotions") {
                    if (!nossaGenteApi.hasSession()) {
                        LaunchedEffect(Unit) {
                            navController.navigate("restricted_login") {
                                popUpTo("restricted_promotions") { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    } else {
                        PromotionsScreen(
                            api = nossaGenteApi,
                            onNavigateBack = { navController.popBackStack() },
                            onLogout = {
                                nossaGenteApi.logout()
                                nossaGenteCredentialStore.clear()
                                nossaGenteCredentialStore.setProfileEnabled(false)
                                nossaGenteCredentialStore.setPromotionsEnabled(false)
                                profileEnabled = false
                                promotionsEnabled = false
                                navController.navigate("search") {
                                    popUpTo("restricted_promotions") { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                }
                composable(
                    route = "promotions?novas={novas}&request={request}",
                    arguments = listOf(
                        navArgument("novas") { type = NavType.BoolType; defaultValue = false },
                        navArgument("request") { type = NavType.LongType; defaultValue = 0L }
                    )
                ) { backStackEntry ->
                    RestrictedRoute(access.loading, access.promotions, { navController.navigateToSearch() }) {
                        PromotionsScreen(
                            showSyncDiagnostics = isLoggedIn && userRole == "mestre",
                            showNewOnOpen = backStackEntry.arguments?.getBoolean("novas") == true,
                            newOffersRequestId = backStackEntry.arguments?.getLong("request") ?: 0L,
                            api = nossaGenteApi,
                            onNavigateBack = { navController.popBackStack() },
                            onLogout = {
                                if (firebaseAuth.currentUser?.email?.endsWith("@usuarios.nrdlojas.com") == true) {
                                    scope.launch { logoutNrdSession() }
                                } else {
                                    promotionsEnabled = false
                                    nossaGenteCredentialStore.setPromotionsEnabled(false)
                                    if (!profileEnabled) nossaGenteApi.logout()
                                    navController.navigateToSearch()
                                }
                            },
                            showReactivateProfile = access.profile && !profileEnabled && nossaGenteApi.hasSession(),
                            onReactivateProfile = {
                                profileEnabled = true
                                nossaGenteCredentialStore.setProfileEnabled(true)
                            }
                        )
                    }
                }
                composable("my_point_login") {
                    RestrictedRoute(access.loading, access.profile, { navController.navigateToSearch() }) {
                        LaunchedEffect(Unit) {
                            navController.navigate("my_profile") { popUpTo("my_point_login") { inclusive = true }; launchSingleTop = true }
                        }
                    }
                }
                composable("my_profile") {
                    val linked = avatarOwnerUid != null
                    val displayProfileName = if (linked) signedInEmail?.substringBefore('@')?.replaceFirstChar { it.titlecase(java.util.Locale.ROOT) } ?: "Meu perfil" else "Visitante"
                    val displayProfileLabel = if (!linked) "Perfil local" else when (userRole) { "mestre" -> "MESTRE · Conta vinculada"; "admin" -> "ADM · Conta vinculada"; else -> "Conta vinculada" }
                    val loginAction: (() -> Unit)? = if (linked) null else ({ scope.launch { drawerState.open() } })
                    var confirmPreferencesImport by remember(avatarOwnerUid) { mutableStateOf(false) }
                    var showProfileSyncOptions by remember(avatarOwnerUid) { mutableStateOf(false) }
                    fun profileAction(action: String) {
                        when(action) {
                            "favorites", "history" -> navController.navigate("profile_activity/$action")
                            "offers" -> if (access.promotions) navController.navigate("promotions")
                            "point" -> openProfileSection("point")
                            "reports" -> openProfileSection("reports")
                            "import_preferences" -> if (linked) confirmPreferencesImport = true
                            "sync_options" -> if (linked) showProfileSyncOptions = true
                            "appearance", "notifications" -> scope.launch {
                                viewModel.userPreferences.setSettingsAppearanceExpanded(action == "appearance")
                                viewModel.userPreferences.setSettingsNotificationsExpanded(action == "notifications")
                                navController.navigate("settings")
                            }
                            "sync" -> avatarOwnerUid?.let { owner -> scope.launch {
                                val avatarOk = avatarStore.syncAccount(owner)
                                val preferencesOk = com.example.data.AccountPreferenceBridge.sync(context, owner)
                                viewModel.syncPersonalActivity(owner)
                                if (avatarSessionMatches()) {
                                    selectedAvatar = avatarStore.get(owner)
                                    android.widget.Toast.makeText(context, if (avatarOk && preferencesOk) "Avatar e preferências atualizados" else "Sincronização pendente. Seus dados continuam salvos.", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            } }
                        }
                    }
                    if (showProfileSyncOptions && linked) AlertDialog(
                        onDismissRequest = { showProfileSyncOptions = false },
                        title = { Text("Sincronização de dados") },
                        text = { Text("Atualize as escolhas desta conta ou importe suas preferências antigas deste aparelho.") },
                        confirmButton = { TextButton(onClick = { showProfileSyncOptions = false; profileAction("sync") }) { Text("Sincronizar agora") } },
                        dismissButton = { TextButton(onClick = { showProfileSyncOptions = false; confirmPreferencesImport = true }) { Text("Importar preferências locais") } }
                    )
                    if (confirmPreferencesImport && avatarOwnerUid != null) AlertDialog(
                        onDismissRequest = { confirmPreferencesImport = false },
                        title = { Text("Importar preferências locais?") },
                        text = { Text("Confirme que são suas escolhas. Apenas os campos ainda não configurados na conta serão copiados; as preferências existentes serão preservadas.") },
                        confirmButton = { TextButton(onClick = {
                            confirmPreferencesImport = false
                            scope.launch {
                                val ok = com.example.data.AccountPreferenceBridge.importLocalChoices(context, avatarOwnerUid)
                                if (avatarSessionMatches()) android.widget.Toast.makeText(context, if (ok) "Preferências sincronizadas" else "Importação salva; sincronização pendente", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Importar") } },
                        dismissButton = { TextButton(onClick = { confirmPreferencesImport = false }) { Text("Cancelar") } }
                    )
                    if (access.profile) androidx.compose.runtime.key(avatarOwnerUid) {
                        MyPointScreen(
                            api = nossaGenteApi,
                            focusSection = requestedProfileSection,
                            focusRequestKey = profileFocusRequestKey,
                            avatarId = selectedAvatar,
                            onChooseAvatar = if (canChooseAvatar) ::openAvatarPicker else null,
                            profileName = displayProfileName,
                            profileLabel = displayProfileLabel,
                            profileLinked = linked,
                            canUseOffers = access.promotions,
                            onProfileLogin = loginAction,
                            onProfileAction = ::profileAction,
                            onNavigateBack = { navController.popBackStack() },
                            onSignOut = {
                                if (firebaseAuth.currentUser?.email?.endsWith("@usuarios.nrdlojas.com") == true) {
                                    scope.launch { logoutNrdSession() }
                                } else {
                                    profileEnabled = false
                                    nossaGenteCredentialStore.setProfileEnabled(false)
                                    if (!promotionsEnabled) nossaGenteApi.logout()
                                    navController.navigate("search") { popUpTo("my_profile") { inclusive = true } }
                                }
                            }
                        )

                    } else {
                        LocalPersonalProfileScreen(displayProfileName, displayProfileLabel, linked, selectedAvatar,
                            access.promotions, ::openAvatarPicker, loginAction, { navController.popBackStack() }, ::profileAction)
                    }
                }
                composable("profile_activity/{kind}") { entry ->
                    val kind = entry.arguments?.getString("kind").orEmpty()
                    androidx.compose.runtime.key(avatarOwnerUid) {
                        ProfileActivityScreen(kind, viewModel, { navController.popBackStack() }) { code ->
                            viewModel.updateSearchQuery(code)
                            navController.navigate("search") { popUpTo(navController.graph.findStartDestination().id) { inclusive = false }; launchSingleTop = true }
                        }
                    }
                }
                composable("my_point") {
                    RestrictedRoute(access.loading, access.profile, { navController.navigateToSearch() }) {
                        LaunchedEffect(Unit) {
                            navController.navigate("my_profile") { popUpTo("my_point") { inclusive = true } }
                        }
                    }
                }
                composable("nordestao_stores") {
                    RestrictedRoute(access.loading, access.stores, { navController.navigateToSearch() }) {
                        NordestaoStoresScreen(onBack = { navController.popBackStack() })
                    }
                }
                composable("nordestao_stores_offers") {
                    RestrictedRoute(access.loading, access.stores, { navController.navigateToSearch() }) {
                        NordestaoStoresScreen(onBack = { navController.popBackStack() }, initialOffers = true)
                    }
                }
                composable("encartes") {
                    RestrictedRoute(access.loading, access.flyers, { navController.navigateToSearch() }) {
                        EncartesScreen(onNavigateBack = { navController.popBackStack() })
                    }
                }
                composable("settings") { SettingsScreen(viewModel, onNavigateBack = { navController.popBackStack() }) }
                composable("acp_consultation") {
                    RestrictedRoute(access.loading, access.prices, { navController.navigateToSearch() }) {
                        AcpConsultationScreen(
                            canConfigure = isLoggedIn && userRole in setOf("admin", "mestre"),
                            onNavigateBack = { navController.popBackStack() },
                            externalPdfUri = if (isLoggedIn && userRole == "mestre") sharedOrderPdfUri else null,
                            externalPdfRequestKey = sharedOrderPdfRequestKey,
                            onExternalPdfConsumed = onSharedOrderPdfConsumed
                        )
                    }
                }
                composable("about") { AboutScreen(onNavigateBack = { navController.popBackStack() }) }
            }
        }
    }
}

internal fun managementRoleForEmail(email: String?): String? = when (email?.trim()?.lowercase()) {
    "admin@nrdlojas.com" -> "admin"
    "mestre@nrdlojas.com" -> "mestre"
    else -> null
}

@Composable
private fun ProtectedManagementRoute(isLoggedIn: Boolean, userRole: String, allowedRoles: Set<String>, onDenied: () -> Unit, content: @Composable () -> Unit) {
    if (isLoggedIn && userRole in allowedRoles) content() else LaunchedEffect(isLoggedIn, userRole) { onDenied() }
}

private fun androidx.navigation.NavHostController.navigateToSearch() {
    navigate("search") { popUpTo(graph.findStartDestination().id) { inclusive = false }; launchSingleTop = true }
}

@Composable
private fun DrawerDynamicLink(
    label: String,
    onClick: () -> Unit
) {
    val expressive = LocalExpressiveStyle.current.enabled
    val profile = rememberNrdScreenProfile()
    if (expressive) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(if (profile.compact) 16.dp else 18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = if (profile.compact) 8.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.School,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(if (profile.compact) 17.dp else 19.dp)
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    } else {
        TextButton(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
        ) { Text(label) }
    }
}

@Composable
fun LoginDrawerContent(
    viewModel: MainViewModel,
    isLoggedIn: Boolean,
    userRole: String,
    signedInEmail: String?,
    showMyProfile: Boolean,
    showPromotions: Boolean,
    showPrices: Boolean,
    showFlyers: Boolean,
    showStores: Boolean,
    myProfilePhotoModel: Any?,
    myProfileName: String?,
    onLoginSuccess: (String) -> Unit,
    onLogout: () -> Unit,
    onGoToAdmin: () -> Unit,
    onGoToPromotions: () -> Unit,
    onGoToMyPoint: () -> Unit,
    onGoToSettings: () -> Unit,
    onGoToEncartes: () -> Unit,
    onGoToStores: () -> Unit = {},
    onGoToAbout: () -> Unit,
    onGoToDynamicTab: (Int) -> Unit,
    onGoToAcp: () -> Unit = {},
    showTraining: Boolean = false,
    onGoToTraining: () -> Unit = {},
    onGoToAvaria: (() -> Unit)? = null,
    onGoToCampaigns: (() -> Unit)? = null,
    onGoToNewProducts: (() -> Unit)? = null,
    avatarId: Int = 0,
    onChooseAvatar: (() -> Unit)? = null
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loginStatus by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var loginExpanded by remember { mutableStateOf(false) }
    var showMyProfilePhoto by remember(myProfilePhotoModel) { mutableStateOf(false) }
    val activeCategoryNames by viewModel.activeCategoryNames.collectAsState()
    var expandedCategory by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val categoryPreferences = remember(context) { context.getSharedPreferences("drawer_preferences", android.content.Context.MODE_PRIVATE) }
    val categoryPreferenceKey = "categories_expanded_" + (signedInEmail ?: "guest")
    var categoriesExpanded by remember(categoryPreferenceKey) {
        mutableStateOf(categoryPreferences.getBoolean(categoryPreferenceKey, false))
    }
    com.example.util.UpdateAvailabilityState.initialize(context)
    val drawerUpdateAvailable by com.example.util.UpdateAvailabilityState.available.collectAsState()
    val remoteHomeSettings by FirebaseService.observeHomeSettings().collectAsState(initial = RemoteHomeSettings())
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    val withinNoveltyDates = (remoteHomeSettings.noveltyStartDate.isNullOrBlank() || today >= remoteHomeSettings.noveltyStartDate.orEmpty()) &&
        (remoteHomeSettings.noveltyEndDate.isNullOrBlank() || today <= remoteHomeSettings.noveltyEndDate.orEmpty())
    val noveltyVisible = remoteHomeSettings.noveltyEnabled == true &&
        !remoteHomeSettings.noveltyText.isNullOrBlank() &&
        withinNoveltyDates &&
        (remoteHomeSettings.noveltyLocation.isNullOrBlank() || remoteHomeSettings.noveltyLocation == "menu" || remoteHomeSettings.noveltyLocation == "all") &&
        isNoveltyVersionEligible(
            installedVersion = com.example.BuildConfig.VERSION_NAME,
            target = remoteHomeSettings.noveltyTarget,
            referenceVersion = remoteHomeSettings.noveltyVersion
        )
    val expressive = LocalExpressiveStyle.current.enabled
    val screenProfile = rememberNrdScreenProfile()

    LaunchedEffect(isLoggedIn, userRole) {
        com.example.util.UpdateAvailabilityState.clearIfCurrent(context)
        if (isLoggedIn && userRole == "mestre") {
            com.example.util.UpdateAvailabilityState.refreshForDrawer(context)
        }
    }

    if (showMyProfilePhoto && myProfilePhotoModel != null) {
        NossaGenteProfilePhotoDialog(
            photoModel = myProfilePhotoModel,
            userName = myProfileName,
            onDismiss = { showMyProfilePhoto = false }
        )
    }

    val plan = organizedDrawerPlan(DrawerPermissions(
        signedIn = isLoggedIn, role = userRole, prices = showPrices, promotions = showPromotions,
        campaigns = onGoToCampaigns != null, flyers = showFlyers, newProducts = onGoToNewProducts != null,
        training = showTraining, stores = showStores, avaria = onGoToAvaria != null
    ))
    val showAvaria = plan.pinAvaria
    val menuContent: @Composable (Modifier) -> Unit = { menuModifier ->
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(menuModifier)
            .padding(
                horizontal = if (expressive && screenProfile.compact) 12.dp else 16.dp,
                vertical = if (expressive && screenProfile.compact) 8.dp else 10.dp
            )
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isLoggedIn) {
            val loginName = signedInEmail?.takeIf { it.endsWith("@usuarios.nrdlojas.com") && userRole == "user" }
                ?.substringBefore('@')?.replaceFirstChar { it.titlecase(java.util.Locale.ROOT) }
            OrganizedDrawerProfile(
                role = userRole, canOpen = true,
                userName = myProfileName?.takeIf { showMyProfile } ?: loginName,
                photoModel = myProfilePhotoModel?.takeIf { showMyProfile },
                avatarId = avatarId,
                onChooseAvatar = onChooseAvatar,
                onPhotoClick = if (showMyProfile && myProfilePhotoModel != null) ({ showMyProfilePhoto = true }) else null,
                onClick = onGoToMyPoint
            )
        } else {
            OrganizedDrawerProfile(role = "visitante", canOpen = true, userName = "Visitante", photoModel = null,
                avatarId = avatarId, onChooseAvatar = onChooseAvatar, onPhotoClick = null, onClick = onGoToMyPoint)
        }
        if (!isLoggedIn) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = { loginExpanded = !loginExpanded },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (expressive) Modifier.expressiveShadow(
                            RoundedCornerShape(if (screenProfile.compact) 18.dp else 22.dp),
                            4.dp
                        ) else Modifier
                    ),
                shape = if (expressive) {
                    RoundedCornerShape(if (screenProfile.compact) 18.dp else 22.dp)
                } else {
                    MaterialTheme.shapes.small
                },
                colors = ButtonDefaults.textButtonColors(
                    containerColor = if (expressive) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Login", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Icon(
                        imageVector = if (loginExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (loginExpanded) "Recolher login" else "Expandir login",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (loginExpanded) {
                Spacer(modifier = Modifier.height(8.dp))
                val loginFieldShape = if (expressive) {
                    RoundedCornerShape(if (screenProfile.compact) 18.dp else 22.dp)
                } else {
                    MaterialTheme.shapes.extraSmall
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Usuário") },
                    enabled = !isLoading,
                    singleLine = true,
                    shape = loginFieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    enabled = !isLoading,
                    singleLine = true,
                    shape = loginFieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                onClick = {
                    if (isLoading) return@Button
                    val passwordSnapshot = password
                    isLoading = true
                    loginStatus = null
                    scope.launch {
                        try {
                            val auth = FirebaseAuth.getInstance()
                            val email = com.example.data.RestrictedAccessRepository.loginEmail(username)
                            val result = withTimeout(ADMIN_LOGIN_TIMEOUT_MS) {
                                auth.signInWithEmailAndPassword(email, passwordSnapshot).await()
                            }
                            val role = managementRoleForEmail(result.user?.email)
                            if (role == null) com.example.data.RestrictedAccessRepository.claimDeviceSession()
                            if (role != null || com.example.data.RestrictedAccessRepository.current().enabled) {
                                password = ""
                                onLoginSuccess(role ?: "user")
                            } else {
                                com.example.data.RestrictedAccessRepository.abandonLogin()
                                loginStatus = "Acesso não liberado pelo Mestre."
                            }
                        } catch (timeout: TimeoutCancellationException) {
                            runCatching { com.example.data.RestrictedAccessRepository.abandonLogin() }
                            loginStatus = "A conexão demorou demais. Tente entrar novamente."
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            runCatching { com.example.data.RestrictedAccessRepository.abandonLogin() }
                            android.util.Log.w("NRD", "Falha ao entrar", error)
                            loginStatus = sessionFailureMessage(error, signingOut = false)
                        } finally { isLoading = false }
                    }
                },
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (expressive && screenProfile.compact) 46.dp else 48.dp)
                    .then(
                        if (expressive) Modifier.expressiveShadow(
                            RoundedCornerShape(if (screenProfile.compact) 18.dp else 22.dp),
                            5.dp
                        ) else Modifier
                    ),
                shape = if (expressive) {
                    RoundedCornerShape(if (screenProfile.compact) 18.dp else 22.dp)
                } else {
                    MaterialTheme.shapes.small
                }
                ) { Text(if (isLoading) "Autenticando..." else "Entrar") }
                if (loginStatus != null) { Spacer(modifier = Modifier.height(8.dp)); Text(loginStatus!!, color = MaterialTheme.colorScheme.error) }
            }
        }
        val dynamicTabs by viewModel.dynamicTabs.collectAsState()
        val supportedDynamicTabs = dynamicTabs.filter { tab ->
            val supported = tab.type == "text" || tab.type == "image" ||
                com.example.data.DynamicPageCodec.isPage(tab.content)
            supported && com.example.data.DynamicPageCodec.isVisible(tab)
        }
        val categoryToggle = {
            categoriesExpanded = !categoriesExpanded
            categoryPreferences.edit().putBoolean(categoryPreferenceKey, categoriesExpanded).apply()
        }
        plan.groups.forEachIndexed { groupIndex, group ->
            // Keep custom pages and courses distinct, and preserve their remote
            // visibility/order independently of the reorganized fixed actions.
            if (group.destinations.contains(DrawerDestination.SETTINGS) && supportedDynamicTabs.isNotEmpty()) {
                OrganizedDrawerSection("Páginas e Cursos", groupIndex)
                supportedDynamicTabs.sortedWith(compareBy<com.example.data.DynamicTab> { it.displayOrder }.thenBy { it.id }).forEach { tab ->
                    DrawerDynamicLink(label = tab.title, onClick = { onGoToDynamicTab(tab.id) })
                }
            }
            OrganizedDrawerSection(group.title, groupIndex)
            group.destinations.forEach { destination ->
                when (destination) {
                    DrawerDestination.PRICES -> OrganizedDrawerRow(destination, onGoToAcp)
                    DrawerDestination.PROMOTIONS -> OrganizedDrawerRow(destination, onGoToPromotions)
                    DrawerDestination.CAMPAIGNS -> onGoToCampaigns?.let { OrganizedDrawerRow(destination, it) }
                    DrawerDestination.FLYERS -> OrganizedDrawerRow(destination, onGoToEncartes)
                    DrawerDestination.NEW_PRODUCTS -> onGoToNewProducts?.let { OrganizedDrawerRow(destination, it) }
                    DrawerDestination.CATEGORIES -> {
                        OrganizedDrawerRow(destination, categoryToggle, expanded = categoriesExpanded)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = categoriesExpanded,
                            enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(250)) + androidx.compose.animation.fadeIn(),
                            exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(250)) + androidx.compose.animation.fadeOut()
                        ) {
                            Column(Modifier.padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                activeCategoryNames.forEach { categoryName ->
                                    CategoryItem(categoryName, viewModel, expandedCategory == categoryName) {
                                        expandedCategory = if (expandedCategory == categoryName) null else categoryName
                                    }
                                }
                            }
                        }
                    }
                    DrawerDestination.TRAINING -> OrganizedDrawerRow(destination, onGoToTraining)
                    DrawerDestination.STORES -> OrganizedDrawerRow(destination, onGoToStores)
                    DrawerDestination.MASTER, DrawerDestination.ADMIN -> OrganizedDrawerRow(destination, onGoToAdmin)
                    DrawerDestination.SETTINGS -> {
                        if (noveltyVisible) {
                            Surface(
                                color = when (remoteHomeSettings.noveltyColor) {
                                    "blue" -> Color(0xFF1565C0)
                                    "green" -> Color(0xFF2E7D32)
                                    else -> Color(0xFFD91C1C)
                                },
                                shape = if (remoteHomeSettings.noveltyModel == "tag") RoundedCornerShape(10.dp) else RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                            ) {
                                Text(remoteHomeSettings.noveltyText.orEmpty(), color = Color.White, maxLines = 2,
                                    style = when (remoteHomeSettings.noveltySize) {
                                        "small" -> MaterialTheme.typography.labelSmall
                                        "large" -> MaterialTheme.typography.labelLarge
                                        else -> MaterialTheme.typography.labelMedium
                                    }, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                            }
                        }
                        OrganizedDrawerRow(destination, onGoToSettings)
                    }
                    DrawerDestination.ABOUT -> OrganizedDrawerRow(destination, onGoToAbout)
                    DrawerDestination.VERSION -> OrganizedDrawerVersion(drawerUpdateAvailable, onGoToAbout)
                    DrawerDestination.LOGOUT -> OrganizedDrawerRow(destination, { loginStatus = null; onLogout() })
                }
                Spacer(Modifier.height(if (expressive) 4.dp else 3.dp))
            }
        }
    }
    }
    if (showAvaria && onGoToAvaria != null) {
        Column(Modifier.fillMaxSize()) {
            menuContent(Modifier.weight(1f))
            HorizontalDivider()
            Button(
                onClick = onGoToAvaria,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 56.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Icon(Icons.Default.Assignment, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text("Avaria CFT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    } else menuContent(Modifier)
}

@Composable
fun CategoryItem(category: String, viewModel: MainViewModel, isExpanded: Boolean, onExpandToggle: () -> Unit) {
    val productsFlow = remember(category) { viewModel.getProductsByCategory(category) }
    val products by if (isExpanded) productsFlow.collectAsState(initial = emptyList()) else remember { mutableStateOf(emptyList()) }
    val expressive = LocalExpressiveStyle.current.enabled
    val profile = rememberNrdScreenProfile()

    if (expressive) {
        val shape = RoundedCornerShape(if (profile.compact) 16.dp else 18.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Surface(
                onClick = onExpandToggle,
                modifier = Modifier
                    .fillMaxWidth()
                    .expressiveShadow(shape, if (isExpanded) 4.dp else 2.dp),
                shape = shape,
                color = if (isExpanded) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                contentColor = if (isExpanded) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                border = BorderStroke(
                    1.dp,
                    if (isExpanded) {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.34f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.52f)
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (profile.compact) 10.dp else 12.dp,
                            vertical = if (profile.compact) 8.dp else 9.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(if (profile.compact) 10.dp else 12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.secondary
                    ) {
                        CategoryShortcutIcon(
                            category = category,
                            finish = CategoryIconFinish.EXPRESSIVE,
                            fallbackTint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(if (profile.compact) 17.dp else 19.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        category,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Icon(
                        if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Recolher" else "Expandir",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(if (profile.compact) 20.dp else 22.dp)
                    )
                }
            }

            if (isExpanded) {
                Spacer(Modifier.height(4.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(if (profile.compact) 14.dp else 16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (profile.compact) 10.dp else 12.dp,
                                vertical = 7.dp
                            )
                    ) {
                        if (products.isEmpty()) {
                            Text("Carregando...", style = MaterialTheme.typography.bodySmall)
                        } else {
                            products.forEach { product ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = if (profile.compact) 3.dp else 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        product.displayName,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        product.code,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            TextButton(
                onClick = onExpandToggle,
                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(category, style = MaterialTheme.typography.titleSmall)
                    Icon(
                        if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Recolher" else "Expandir",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (isExpanded) {
                Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 4.dp)) {
                    if (products.isEmpty()) Text("Carregando...", style = MaterialTheme.typography.bodySmall)
                    else products.forEach { product ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(product.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(product.code, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RestrictedRoute(loading: Boolean, allowed: Boolean, onDenied: () -> Unit, content: @Composable () -> Unit) {
    if (loading) { CircularProgressIndicator() }
    else if (allowed) content()
    else LaunchedEffect(Unit) { onDenied() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AcpCampaignsDrawerDestination(
    uid: String, mayAccess: () -> Boolean, showDiagnostics: Boolean,
    requestedCampaignId: String?, onRequestedCampaignConsumed: () -> Unit, onBack: () -> Unit
) {
    Scaffold(topBar = {
        TopAppBar(title = { Text("Campanhas") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
        })
    }) { padding ->
        AcpCampaignsPage(
            uid, mayAccess, showDiagnostics, Modifier.padding(padding).fillMaxSize(),
            requestedCampaignId, onRequestedCampaignConsumed
        )
    }
}
