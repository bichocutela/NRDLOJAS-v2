package com.example

import android.os.Bundle
import android.os.Build
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay


import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

import androidx.core.view.WindowCompat
import com.example.data.AppDatabase
import com.example.data.AppearanceSettings
import com.example.data.ProductRepository
import com.example.data.UserPreferences
import com.example.data.dataStore
import com.example.entrypoints.NrdQuickAction
import com.example.ui.AppNavGraph
import com.example.ui.MainViewModel
import com.example.ui.MainViewModelFactory
import com.example.ui.expressiveResponsiveScale
import com.example.ui.interfaceLayoutScale
import com.example.ui.normalizedInterfaceScale
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NrdAppBackground
import com.example.ui.theme.LocalGlassSoftStyle
import com.example.ui.theme.LocalCardAppearanceSettings
import com.example.ui.theme.LocalCardThemeKey
import com.example.ui.theme.LocalExpressiveStyle

import com.example.util.FcmTopicSubscription
import com.example.util.CampaignNotificationRequest
import com.example.util.CampaignNotifications
import com.example.util.NewProductNotifications
import com.example.util.NewProductNoticeRequest
import com.google.firebase.auth.FirebaseAuth
import com.example.util.NotificationHelper
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch


class MainActivity : ComponentActivity() {

    private val db by lazy { AppDatabase.open(applicationContext) }
    
    private val repository by lazy {
        ProductRepository(db.productDao(), db.dynamicTabDao())
    }
    private val userPreferences by lazy {
        UserPreferences(applicationContext)
    }

    private val viewModel: MainViewModel by viewModels {
        MainViewModelFactory(repository, userPreferences)
    }

    private var trainingNotificationNavigationKey by mutableStateOf(0L)
    private var encarteNotificationNavigationKey by mutableStateOf(0L)
    private var openAboutFromNotification by mutableStateOf(false)
    private var openPromotionsFromNotification by mutableStateOf(false)
    private var promotionNotificationNavigationKey by mutableStateOf(0L)
    private var openStoreOffersFromNotification by mutableStateOf(false)
    private var storeOffersNotificationNavigationKey by mutableStateOf(0L)
    private var profileSectionFromNotification by mutableStateOf<String?>(null)
    private var profileNotificationNavigationKey by mutableStateOf(0L)
    private var productCodeFromNotification: String? = null
    private var productNotificationNavigationKey by mutableStateOf(0L)
    private var campaignNotificationRequest by mutableStateOf<CampaignNotificationRequest?>(null)
    private var newProductNoticeRequest by mutableStateOf<NewProductNoticeRequest?>(null)
    private val campaignNotificationIdentity = FirebaseAuth.AuthStateListener {
        runCatching { CampaignNotifications.reconcileIdentity(applicationContext, it.currentUser?.uid) }
        runCatching { NewProductNotifications.reconcileIdentity(applicationContext) }
    }
    private var quickAction by mutableStateOf<NrdQuickAction?>(null)
    private var sharedOrderPdfUri by mutableStateOf<String?>(null)
    private var sharedOrderPdfRequestKey by mutableStateOf(0L)

    override fun onResume() {
        super.onResume()
        com.example.util.AppIconManager.applyLastKnownRemoteIcon(applicationContext)
        runCatching { com.example.entrypoints.NrdLeafletWidgets.onAppResumed(this) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)
        captureNrdQuickAction(intent)
        captureSharedOrderPdf(intent)
        if (intent?.getStringExtra("type") == "NEW_TRAINING") trainingNotificationNavigationKey = 1L
        if (intent?.getStringExtra("type") == "NEW_ENCARTE") encarteNotificationNavigationKey = 1L
        openAboutFromNotification = shouldOpenAbout(intent)
        openPromotionsFromNotification = shouldOpenPromotions(intent)
        if (openPromotionsFromNotification) promotionNotificationNavigationKey = 1L
        openStoreOffersFromNotification = shouldOpenStoreOffers(intent)
        if (openStoreOffersFromNotification) storeOffersNotificationNavigationKey = 1L
        profileSectionFromNotification = extractProfileSection(intent)
        if (profileSectionFromNotification != null) profileNotificationNavigationKey = System.currentTimeMillis()
        productCodeFromNotification = extractProductCode(intent)
        if (productCodeFromNotification != null) {
            productNotificationNavigationKey = 1L
        }
        
        com.example.data.FirebaseService.initialize(this)
        campaignNotificationRequest = CampaignNotifications.consumeOpenRequest(intent)
        newProductNoticeRequest = NewProductNotifications.consumeOpenRequest(intent)
        FirebaseAuth.getInstance().addAuthStateListener(campaignNotificationIdentity)
        productCodeFromNotification?.let(viewModel::updateSearchQuery)

        lifecycleScope.launch {
            val notificationsEnabled = userPreferences.notificationsEnabled.first()
            runCatching { com.example.util.EncarteNotifications.reconcile(this@MainActivity, notificationsEnabled) }
            runCatching { com.example.util.TrainingNotifications.reconcile(this@MainActivity, notificationsEnabled) }
            FcmTopicSubscription.reconcile(notificationsEnabled)
            FcmTopicSubscription.reconcileMasterUpdates(
                isMaster = FcmTopicSubscription.isMasterAuthenticated(),
                notificationsEnabled = notificationsEnabled
            )
        }
        val crashLog = CrashReporter.getCrashLog(this)
        if (crashLog != null) {
            Thread {
                try {
                    val encoded = java.net.URLEncoder.encode(crashLog, "UTF-8")
                    val url = java.net.URL("http://10.0.2.2:8081/?crash=$encoded")
                    url.openConnection().getInputStream().close()
                } catch (e: Exception) { }
            }.start()
            CrashReporter.clearCrashLog(this)
            setContent {
            
                androidx.compose.material3.MaterialTheme {
                    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.fillMaxSize()) {
                            item {
                                androidx.compose.material3.Text("App crashed previously with error:\n\n$crashLog", color = Color.Red)
                            }
                        }
                    }
                }
            }
            return
        }


        NotificationHelper.createNotificationChannel(this)
        
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.app.ActivityCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                androidx.core.app.ActivityCompat.requestPermissions(
                    this,
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    101
                )
            }
        }
        
        if (intent?.action == com.example.util.OrderProcessService.ACTION_RESUME) {
            com.example.ui.VisualMixOrderProcesses.resume(intent?.getStringExtra("orderSessionId"))
        }
        enableEdgeToEdge()
        // Usa o último agendamento válido mesmo offline; a configuração pública
        // do Mestre é reconciliada novamente assim que o Firestore responder.
        com.example.util.AppIconManager.applyLastKnownRemoteIcon(applicationContext)
        com.example.util.LauncherIconCalendarWorker.schedule(applicationContext)
        setContent {

            val fontScale by userPreferences.fontScale.collectAsState(initial = 1.0f)
            val largeText by userPreferences.largeText.collectAsState(initial = false)
            val appTheme by userPreferences.appTheme.collectAsState(initial = "multicolor")
            val appearanceMode by userPreferences.appearanceMode.collectAsState(initial = "system")
            val glassAccentColor by userPreferences.glassAccentColor.collectAsState(initial = "multicolor")
            val glassTransparency by userPreferences.glassTransparency.collectAsState(initial = 0.55f)
            val glassType by userPreferences.glassType.collectAsState(initial = "soft")
            val expressiveStyle by userPreferences.expressiveStyle.collectAsState(initial = "solid")
            val expressiveGlassAccentColor by userPreferences.expressiveGlassAccentColor.collectAsState(initial = "multicolor")
            val expressiveGlassTransparency by userPreferences.expressiveGlassTransparency.collectAsState(initial = 0.58f)
            val expressiveGlassFluidity by userPreferences.expressiveGlassFluidity.collectAsState(initial = 0.68f)
            val expressiveGlassTone by userPreferences.expressiveGlassTone.collectAsState(initial = 0.45f)
            val expressiveGlassFinish by userPreferences.expressiveGlassFinish.collectAsState(initial = "glass")
            val expressiveGlassWater by userPreferences.expressiveGlassWater.collectAsState(initial = "pure")
            val expressiveGlassOpacity by userPreferences.expressiveGlassLayerOpacity.collectAsState(initial = 0.60f)
            val expressiveWaterOpacity by userPreferences.expressiveWaterOpacity.collectAsState(initial = 0.32f)
            val expressiveReflectionOpacity by userPreferences.expressiveReflectionOpacity.collectAsState(initial = 0.32f)
            val hasLocalThemeChoice by applicationContext.dataStore.data
                .map { preferences -> preferences[UserPreferences.APP_THEME] != null }
                .collectAsState(initial = false)
            val hasLocalAppearanceChoice by applicationContext.dataStore.data
                .map { preferences -> preferences[UserPreferences.APPEARANCE_MODE] != null }
                .collectAsState(initial = false)
            val remoteAppearance by com.example.data.FirebaseService.observeAppearanceSettings()
                .collectAsState(initial = AppearanceSettings())
            val remoteLauncherIconFlow = remember { com.example.data.FirebaseService.observeLauncherIconSettings() }
            val remoteLauncherIcon by remoteLauncherIconFlow
                .collectAsState(initial = com.example.data.RemoteLauncherIconSettings())
            LaunchedEffect(remoteLauncherIcon) {
                if (remoteLauncherIcon.revision <= 0L) return@LaunchedEffect
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.example.util.AppIconManager.applyRemoteIcon(applicationContext, remoteLauncherIcon)
                }
            }
            val effectiveAppTheme = com.example.data.resolveEffectiveAppearanceValue(
                remoteValue = remoteAppearance.theme,
                localValue = appTheme,
                hasLocalChoice = hasLocalThemeChoice,
                forceGlobal = remoteAppearance.globalOverrideEnabled
            )
            val effectiveAppearanceMode = com.example.data.resolveEffectiveAppearanceValue(
                remoteValue = remoteAppearance.appearanceMode,
                localValue = appearanceMode,
                hasLocalChoice = hasLocalAppearanceChoice,
                forceGlobal = remoteAppearance.globalOverrideEnabled
            )
            val systemDark = isSystemInDarkTheme()
            val resolvedDarkAppearance = when (effectiveAppearanceMode) {
                "light" -> false
                "dark" -> true
                else -> systemDark
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !resolvedDarkAppearance
                    isAppearanceLightNavigationBars = !resolvedDarkAppearance
                }
            }
            val latestFirebase by viewModel.latestProduct.collectAsState(null)
            val latestLocal by viewModel.latestProductLocal.collectAsState(null)
            val lastNotifiedCode by userPreferences.lastNotifiedProductCode.collectAsState("___LOADING___")
            val context = androidx.compose.ui.platform.LocalContext.current
            

            val currentDensity = LocalDensity.current
            val configuration = LocalConfiguration.current
            val requestedInterfaceScale = normalizedInterfaceScale(fontScale)
            val layoutScale = interfaceLayoutScale(requestedInterfaceScale)
            val responsiveScale = expressiveResponsiveScale(
                widthDp = configuration.screenWidthDp,
                enabled = effectiveAppTheme == "expressive"
            )
            val densityScale = layoutScale * responsiveScale
            val customDensity = androidx.compose.ui.unit.Density(
                density = currentDensity.density * densityScale,
                fontScale = currentDensity.fontScale *
                    (requestedInterfaceScale / layoutScale) *
                    if (largeText) 1.15f else 1.0f
            )


            CompositionLocalProvider(
                LocalDensity provides customDensity,
                LocalCardAppearanceSettings provides remoteAppearance,
                LocalCardThemeKey provides effectiveAppTheme
            ) {
                val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
                LaunchedEffect(Unit) {
                    viewModel.syncMessage.collect { msg ->
                        snackbarHostState.showSnackbar(msg)
                    }
                }

                MyApplicationTheme(
                    appTheme = effectiveAppTheme,
                    appearanceMode = effectiveAppearanceMode,
                    glassAccentColor = glassAccentColor,
                    glassTransparency = glassTransparency,
                    glassType = glassType,
                    expressiveStyle = expressiveStyle,
                    expressiveGlassAccentColor = expressiveGlassAccentColor,
                    expressiveGlassTransparency = expressiveGlassTransparency,
                    expressiveGlassFluidity = expressiveGlassFluidity,
                    expressiveGlassBubbleSpeed = remoteAppearance.bubbleSpeed,
                    expressiveGlassBubbleMotion = remoteAppearance.bubbleMotion,
                    expressiveGlassBubbleSize = remoteAppearance.bubbleSize,
                    expressiveGlassBubbleExtraCount = remoteAppearance.bubbleExtraCount,
                    expressiveGlassBubbleBrightness = remoteAppearance.bubbleBrightness,
                    expressiveGlassBubbleOutline = remoteAppearance.bubbleOutline,
                    expressiveGlassBubbleShape = remoteAppearance.bubbleShape,
                    expressiveGlassBubbleImageUrl = remoteAppearance.bubbleImageUrl,
                    expressiveGlassBubbleAlphaMin = remoteAppearance.bubbleAlphaMin,
                    expressiveGlassBubbleAlphaMax = remoteAppearance.bubbleAlphaMax,
                    expressiveGlassBubbleSway = remoteAppearance.bubbleSway,
                    expressiveGlassBubbleSpawnRate = remoteAppearance.bubbleSpawnRate,
                    expressiveGlassBubbleScalePulse = remoteAppearance.bubbleScalePulse,
                    expressiveGlassBubbleRotation = remoteAppearance.bubbleRotation,
                    expressiveGlassBubbleFade = remoteAppearance.bubbleFade,
                    expressiveGlassToneIntensity = expressiveGlassTone,
                    expressiveGlassFinish = expressiveGlassFinish,
                    expressiveGlassWaterStyle = expressiveGlassWater,
                    expressiveGlassOpacity = expressiveGlassOpacity,
                    expressiveWaterOpacity = expressiveWaterOpacity,
                    expressiveReflectionOpacity = expressiveReflectionOpacity
                ) {

                NrdAppBackground(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = if (
                            LocalGlassSoftStyle.current.enabled ||
                            LocalExpressiveStyle.current.enabled
                        ) Color.Transparent else MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onBackground
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            androidx.compose.runtime.key(productNotificationNavigationKey) {
                                AppNavGraph(
                                viewModel = viewModel,
                                trainingNotificationNavigationKey = trainingNotificationNavigationKey,
                                encarteNotificationNavigationKey = encarteNotificationNavigationKey,
                                openAboutFromNotification = openAboutFromNotification,
                                openPromotionsFromNotification = openPromotionsFromNotification,
                                promotionNotificationNavigationKey = promotionNotificationNavigationKey,
                                openStoreOffersFromNotification = openStoreOffersFromNotification,
                                storeOffersNotificationNavigationKey = storeOffersNotificationNavigationKey,
                                profileSectionFromNotification = profileSectionFromNotification,
                                profileNotificationNavigationKey = profileNotificationNavigationKey,
                                productCodeFromNotification = productCodeFromNotification,
                                campaignNotificationRequest = campaignNotificationRequest,
                                onCampaignNotificationConsumed = { campaignNotificationRequest = null },
                                newProductNoticeRequest = newProductNoticeRequest,
                                onNewProductNoticeConsumed = { newProductNoticeRequest = null },
                                quickAction = quickAction,
                                onQuickActionConsumed = { quickAction = null },
                                sharedOrderPdfUri = sharedOrderPdfUri,
                                sharedOrderPdfRequestKey = sharedOrderPdfRequestKey,
                                onSharedOrderPdfConsumed = { sharedOrderPdfUri = null }
                                )
                            }

                            androidx.compose.material3.SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.align(Alignment.BottomCenter)
                            )

                        com.example.ui.VisualMixOrderProcessOverlay()
                        com.example.ui.NrdLaunchAnimation(appTheme = effectiveAppTheme)

                }
                }
                }
            }
            }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        if (intent?.getBooleanExtra(EXTRA_INSTALL_READY_UPDATE, false) == true) {
            intent.removeExtra(EXTRA_INSTALL_READY_UPDATE)
            lifecycleScope.launch {
                runCatching { com.example.util.UpdateChecker.installLatestDownloadedApk(this@MainActivity) }
            }
        }
    }

    override fun onDestroy() {
        runCatching { FirebaseAuth.getInstance().removeAuthStateListener(campaignNotificationIdentity) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CampaignNotifications.consumeOpenRequest(intent)?.let { campaignNotificationRequest = it }
        NewProductNotifications.consumeOpenRequest(intent)?.let { newProductNoticeRequest = it }
        captureNrdQuickAction(intent)
        if (intent.getBooleanExtra(EXTRA_INSTALL_READY_UPDATE, false)) {
            intent.removeExtra(EXTRA_INSTALL_READY_UPDATE)
            lifecycleScope.launch { runCatching { com.example.util.UpdateChecker.installLatestDownloadedApk(this@MainActivity) } }
        }
        captureSharedOrderPdf(intent)
        if (intent.action == com.example.util.OrderProcessService.ACTION_RESUME) {
            com.example.ui.VisualMixOrderProcesses.resume(intent?.getStringExtra("orderSessionId"))
        }
        if (shouldOpenAbout(intent)) {
            openAboutFromNotification = true
        }
        if (intent.getStringExtra("type") == "NEW_TRAINING") trainingNotificationNavigationKey += 1L
        else trainingNotificationNavigationKey = 0L
        if (intent.getStringExtra("type") == "NEW_ENCARTE") encarteNotificationNavigationKey += 1L
        else encarteNotificationNavigationKey = 0L
        if (shouldOpenPromotions(intent)) {
            openPromotionsFromNotification = true
            promotionNotificationNavigationKey += 1L
        }
        if (shouldOpenStoreOffers(intent)) {
            openStoreOffersFromNotification = true
            storeOffersNotificationNavigationKey += 1L
        }
        extractProfileSection(intent)?.let { section ->
            profileSectionFromNotification = section
            profileNotificationNavigationKey = maxOf(System.currentTimeMillis(), profileNotificationNavigationKey + 1L)
        }
        extractProductCode(intent)?.let { code ->
            productCodeFromNotification = code
            viewModel.updateSearchQuery(code)
            productNotificationNavigationKey += 1L
        }
    }

    private fun captureNrdQuickAction(intent: Intent?) {
        val action = NrdQuickAction.fromIntent(intent) ?: return
        quickAction = action
        // Do not reopen the same destination when Android recreates this activity.
        intent?.action = null
    }

    private fun captureSharedOrderPdf(intent: Intent?) {
        val uri = extractSharedOrderPdfUri(intent) ?: return
        sharedOrderPdfUri = uri.toString()
        sharedOrderPdfRequestKey += 1L
    }

    @Suppress("DEPRECATION")
    private fun extractSharedOrderPdfUri(intent: Intent?): Uri? {
        if (intent == null) return null

        val uri = when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }
                stream ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            Intent.ACTION_VIEW -> intent.data
            else -> null
        } ?: return null

        val mimeType = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
        val looksLikePdf = mimeType.equals("application/pdf", ignoreCase = true) ||
            uri.toString().substringBefore('?').endsWith(".pdf", ignoreCase = true)

        return uri.takeIf { looksLikePdf }
    }

    private fun shouldOpenAbout(intent: Intent?): Boolean {
        return intent?.getBooleanExtra(EXTRA_OPEN_ABOUT, false) == true ||
            intent?.getStringExtra("type") == "APP_UPDATE"
    }

    private fun shouldOpenPromotions(intent: Intent?): Boolean {
        return intent?.getBooleanExtra(EXTRA_OPEN_PROMOTIONS, false) == true ||
            intent?.getStringExtra("type") == "PROMOTION_UPDATED"
    }

    private fun shouldOpenStoreOffers(intent: Intent?): Boolean {
        return intent?.getBooleanExtra(EXTRA_OPEN_STORE_OFFERS, false) == true ||
            intent?.getStringExtra("type") == "STORE_OFFER_ALERT"
    }

    private fun extractProfileSection(intent: Intent?): String? {
        val section = intent?.getStringExtra(EXTRA_OPEN_PROFILE_SECTION) ?: return null
        intent.removeExtra(EXTRA_OPEN_PROFILE_SECTION)
        return section.takeIf {
            it in setOf(
                com.example.util.ProfileNotificationRouting.SECTION_PROFILE,
                com.example.util.ProfileNotificationRouting.SECTION_HOURS,
                com.example.util.ProfileNotificationRouting.SECTION_POINT,
                com.example.util.ProfileNotificationRouting.SECTION_BENEFIT,
                com.example.util.ProfileNotificationRouting.SECTION_DAYS_OFF
            )
        }
    }

    private fun extractProductCode(intent: Intent?): String? {
        val type = intent?.getStringExtra("type")
        if (type != "NEW_PRODUCT" && type != "CODE_CHANGED") return null
        return intent.getStringExtra(EXTRA_OPEN_PRODUCT_CODE)?.trim()?.takeIf { it.isNotBlank() }
    }

    companion object {
        const val EXTRA_INSTALL_READY_UPDATE = "install_ready_update"
        const val EXTRA_OPEN_ABOUT = "open_about"
        const val EXTRA_OPEN_PROMOTIONS = "open_promotions"
        const val EXTRA_OPEN_STORE_OFFERS = "open_store_offers"
        const val EXTRA_OPEN_PROFILE_SECTION = "open_profile_section"
        const val EXTRA_OPEN_PRODUCT_CODE = "open_product_code"
        const val EXTRA_UPDATE_TAG = "update_tag"
    }
}
