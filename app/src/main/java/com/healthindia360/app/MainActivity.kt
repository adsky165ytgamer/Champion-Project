@file:OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)

package com.healthindia360.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.provider.Settings
import android.view.animation.DecelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.ai.configureAppCheck
import com.healthindia360.app.data.HomeLayoutStore
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.UiPreferences
import com.healthindia360.app.reminder.MedicineReminders
import com.healthindia360.app.sdui.SduiActionId
import com.healthindia360.app.sdui.SduiRemoteConfigRepository
import com.healthindia360.app.ui.CloudSyncViewModel
import com.healthindia360.app.ui.ExerciseContent
import com.healthindia360.app.ui.ExerciseViewModel
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.SleepContent
import com.healthindia360.app.ui.SleepViewModel
import com.healthindia360.app.ui.StepsScreenContent
import com.healthindia360.app.ui.StepsUiState
import com.healthindia360.app.ui.StepsViewModel
import com.healthindia360.app.ui.UiState
import com.healthindia360.app.ui.WaterScreenContent
import com.healthindia360.app.ui.WaterTrackerViewModel
import com.healthindia360.app.ui.navigation.CenteredSectionsOverlaySheet
import com.healthindia360.app.ui.navigation.CollapsibleExpressiveSidebar
import com.healthindia360.app.ui.navigation.HealthNavKey
import com.healthindia360.app.ui.navigation.HealthNavigationBar
import com.healthindia360.app.ui.navigation.RouteQuickActionsSheet
import com.healthindia360.app.ui.sections.AccountSystemSheet
import com.healthindia360.app.ui.sections.AiChatInsightsSection
import com.healthindia360.app.ui.sections.CommandCenterScreen
import com.healthindia360.app.ui.sections.MedicationsSection
import com.healthindia360.app.ui.sections.OtherUtilitiesSection
import com.healthindia360.app.ui.sections.RecordsAndBillsSection
import com.healthindia360.app.widget.triggerWellnessWidgetUpdate
import com.healthindia360.app.ui.theme.AppMotion
import com.healthindia360.app.ui.theme.ExpressiveHealthTheme
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.supercore.ClientAuthBridge
import com.healthindia360.app.supercore.DeepLinkTarget
import com.healthindia360.app.supercore.ParsedSuperCoreDeepLink
import com.healthindia360.app.supercore.SuperCoreClient
import com.healthindia360.app.supercore.SuperCoreDeepLinkRouter
import com.healthindia360.app.supercore.SuperCoreSyncBus
import com.healthindia360.app.supercore.rememberSuperCoreDataHost
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.adaptive.DownAdaptiveNavigationContainer
import com.projectdown.stack.adaptive.DownAdaptiveRoot
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val superCoreClient by lazy {
        SuperCoreClient(applicationContext)
    }
    private lateinit var clientAuthBridge: ClientAuthBridge
    private val appViewModelFactory by lazy {
        ViewModelProvider.AndroidViewModelFactory(application)
    }
    private val waterViewModel: WaterTrackerViewModel by viewModels { appViewModelFactory }
    private val stepsViewModel: StepsViewModel by viewModels { appViewModelFactory }
    private val exerciseViewModel: ExerciseViewModel by viewModels { appViewModelFactory }
    private val sleepViewModel: SleepViewModel by viewModels { appViewModelFactory }
    private val insightsViewModel: InsightsViewModel by viewModels { appViewModelFactory }
    private val medicineViewModel: MedicineViewModel by viewModels { appViewModelFactory }
    private val cloudSyncViewModel: CloudSyncViewModel by viewModels { appViewModelFactory }
    private val pendingDeepLinkState = MutableStateFlow<ParsedSuperCoreDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        handleDeepLinkIntent(intent)
        clientAuthBridge = ClientAuthBridge(
            activity = this,
            onSyncState = { authState ->
                cloudSyncViewModel.onBrokerAuthStateChanged(authState)
            },
            onFirebaseUserReady = { firebaseUser ->
                cloudSyncViewModel.onFirebaseUserAuthenticated(firebaseUser)
            },
            onAuthError = { code, message ->
                cloudSyncViewModel.onBrokerAuthError(code, message)
            },
            onBrokerDiagnostic = { diagnostic ->
                cloudSyncViewModel.onBrokerDiagnosticChanged(diagnostic)
            }
        )

        splashScreen.setOnExitAnimationListener { splashViewProvider ->
            val animEnabled = runCatching {
                Settings.Global.getFloat(
                    contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) > 0f
            }.getOrDefault(true)
            if (!animEnabled) {
                splashViewProvider.remove()
                return@setOnExitAnimationListener
            }
            val iconView = runCatching { splashViewProvider.iconView }.getOrNull()
            iconView?.animate()
                ?.scaleX(1.1f)
                ?.scaleY(1.1f)
                ?.alpha(0f)
                ?.setDuration(170L)
                ?.setInterpolator(DecelerateInterpolator())
                ?.start()
            splashViewProvider.view.animate()
                .alpha(0f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { splashViewProvider.remove() }
                .start()
        }

        // Honor system dark/light appearance seamlessly with zero cold-launch flash.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val app = application as HealthIndia360App
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val hapticsEnabled by app.uiPreferences.hapticsEnabled.collectAsStateWithLifecycle()
            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
            DownAdaptiveRoot(
                widthSizeClass = windowSizeClass.widthSizeClass,
                optimizer = app.downOptimizer
            ) { adaptiveSpec ->
                ExpressiveHealthTheme(
                    hapticsEnabled = hapticsEnabled,
                    motionScheme = MotionScheme.expressive()
                ) {
                    HealthIndia360Root(
                        adaptiveSpec = adaptiveSpec,
                        uiPreferences = app.uiPreferences,
                        homeLayoutStore = app.homeLayoutStore,
                        hapticsEnabled = hapticsEnabled,
                        sduiRepository = app.sduiRepository,
                        waterViewModel = waterViewModel,
                        stepsViewModel = stepsViewModel,
                        exerciseViewModel = exerciseViewModel,
                        sleepViewModel = sleepViewModel,
                        insightsViewModel = insightsViewModel,
                        medicineViewModel = medicineViewModel,
                        cloudSyncViewModel = cloudSyncViewModel,
                        pendingDeepLinkState = pendingDeepLinkState,
                        onConsumeDeepLink = { pendingDeepLinkState.value = null },
                        onBrokerSignIn = {
                            val webClientId = getString(R.string.supercore_web_client_id)
                            clientAuthBridge.launchSignIn(webClientId = webClientId, allowFallback = false)
                        },
                        onSwitchAccount = {
                            val webClientId = getString(R.string.supercore_web_client_id)
                            clientAuthBridge.launchSwitchAccount(webClientId = webClientId)
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    internal fun handleDeepLinkIntent(intent: Intent?): Boolean {
        val parsed = SuperCoreDeepLinkRouter.parseIntent(intent, packageName) ?: return false
        pendingDeepLinkState.value = parsed
        return true
    }

    override fun onStart() {
        super.onStart()
        superCoreClient.start()
    }

    override fun onStop() {
        superCoreClient.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        waterViewModel.refresh()
        stepsViewModel.refresh()
        exerciseViewModel.refresh()
        sleepViewModel.refresh()
        medicineViewModel.refresh()
        cloudSyncViewModel.refresh()
        insightsViewModel.refresh(allowAiRefinement = false)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        (application as? HealthIndia360App)?.downOptimizer?.pressureMonitor?.reportMemoryTrim(level)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HealthIndia360Root(
    adaptiveSpec: AdaptiveUiSpec,
    uiPreferences: UiPreferences,
    homeLayoutStore: HomeLayoutStore,
    hapticsEnabled: Boolean,
    sduiRepository: SduiRemoteConfigRepository,
    waterViewModel: WaterTrackerViewModel,
    stepsViewModel: StepsViewModel,
    exerciseViewModel: ExerciseViewModel,
    sleepViewModel: SleepViewModel,
    insightsViewModel: InsightsViewModel,
    medicineViewModel: MedicineViewModel,
    cloudSyncViewModel: CloudSyncViewModel,
    pendingDeepLinkState: MutableStateFlow<ParsedSuperCoreDeepLink?>,
    onConsumeDeepLink: () -> Unit,
    onBrokerSignIn: () -> Unit,
    onSwitchAccount: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var activeRouteIndex by rememberSaveable { mutableStateOf(0) } // 0=Home, 1=Meds, 2=Bills, 3=Insights, 4=Fitness
    var fitnessSubTab by rememberSaveable { mutableStateOf(0) }
    var sidebarExpanded by rememberSaveable {
        mutableStateOf(adaptiveSpec.widthSizeClass == WindowWidthSizeClass.Expanded)
    }
    var showAccountSheet by rememberSaveable { mutableStateOf(false) }
    var showAllAppsSheet by rememberSaveable { mutableStateOf(false) }
    var longPressedRouteId by rememberSaveable { mutableStateOf<String?>(null) }

    val currentKey: HealthNavKey = remember(activeRouteIndex, fitnessSubTab, showAccountSheet) {
        if (showAccountSheet) {
            HealthNavKey.System
        } else when (activeRouteIndex) {
            0 -> HealthNavKey.CommandCenter
            1 -> HealthNavKey.Medications
            2 -> HealthNavKey.Records
            3 -> HealthNavKey.AiInsights
            5 -> HealthNavKey.OtherUtilities
            else -> HealthNavKey.Fitness(fitnessSubTab)
        }
    }

    fun navigateTo(key: HealthNavKey) {
        showAllAppsSheet = false
        when (key) {
            HealthNavKey.CommandCenter -> {
                showAccountSheet = false
                activeRouteIndex = 0
            }
            HealthNavKey.Medications -> {
                showAccountSheet = false
                activeRouteIndex = 1
            }
            HealthNavKey.Records -> {
                showAccountSheet = false
                activeRouteIndex = 2
            }
            HealthNavKey.AiInsights -> {
                showAccountSheet = false
                activeRouteIndex = 3
            }
            HealthNavKey.System -> {
                showAccountSheet = true
            }
            is HealthNavKey.Fitness -> {
                showAccountSheet = false
                fitnessSubTab = key.subTab.coerceIn(0, 3)
                activeRouteIndex = 4
            }
            HealthNavKey.OtherUtilities -> {
                showAccountSheet = false
                activeRouteIndex = 5
            }
        }
    }

    val waterState by waterViewModel.state.collectAsStateWithLifecycle()
    val stepsState by stepsViewModel.state.collectAsStateWithLifecycle()
    val exerciseState by exerciseViewModel.state.collectAsStateWithLifecycle()
    val sleepState by sleepViewModel.state.collectAsStateWithLifecycle()
    val insightsState by insightsViewModel.state.collectAsStateWithLifecycle()
    val medicineState by medicineViewModel.state.collectAsStateWithLifecycle()
    val syncState by cloudSyncViewModel.state.collectAsStateWithLifecycle()
    val syncAppliedVersion by cloudSyncViewModel.syncManager.syncAppliedVersion.collectAsStateWithLifecycle()
    val authFeedbackEvent by cloudSyncViewModel.feedbackEvent.collectAsStateWithLifecycle()
    val brokerAuthState by cloudSyncViewModel.brokerAuthState.collectAsStateWithLifecycle()
    val brokerDiagnostic by cloudSyncViewModel.brokerDiagnostic.collectAsStateWithLifecycle()
    val sduiState by sduiRepository.state.collectAsStateWithLifecycle()

    val localContext = LocalContext.current
    val activityContext = remember(localContext) {
        var ctx: android.content.Context = localContext
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) {
            ctx = ctx.baseContext
        }
        ctx
    }

    // Fallback-first Remote Config fetch (non-blocking — compiled defaults render immediately).
    LaunchedEffect(Unit) {
        sduiRepository.fetchAndActivate(forceRefresh = false)
    }

    // Handle deep links from SuperCore notification taps/actions or direct ACTION_VIEW intents.
    val pendingDeepLink by pendingDeepLinkState.collectAsStateWithLifecycle()
    LaunchedEffect(pendingDeepLink) {
        val deepLink = pendingDeepLink ?: return@LaunchedEffect
        val appCtx = activityContext.applicationContext
        when (val target = deepLink.target) {
            DeepLinkTarget.CommandCenter -> navigateTo(HealthNavKey.CommandCenter)
            DeepLinkTarget.Medications -> navigateTo(HealthNavKey.Medications)
            DeepLinkTarget.Records -> navigateTo(HealthNavKey.Records)
            DeepLinkTarget.AiInsights -> navigateTo(HealthNavKey.AiInsights)
            is DeepLinkTarget.Fitness -> navigateTo(HealthNavKey.Fitness(target.subTab))
            DeepLinkTarget.OtherUtilities -> navigateTo(HealthNavKey.OtherUtilities)
            DeepLinkTarget.AccountSystem -> navigateTo(HealthNavKey.System)
            is DeepLinkTarget.MarkReminderTaken -> {
                val repo = MedicineRepository(appCtx)
                repo.markReminderTaken(target.reminderId, taken = true)
                MedicineReminders.cancelNotification(appCtx, target.reminderId)
                triggerWellnessWidgetUpdate(appCtx)
                cloudSyncViewModel.syncManager.notifyLocalMutation(
                    namespace = "reminder",
                    mutatedIds = listOf(target.reminderId)
                )
                medicineViewModel.refresh()
                navigateTo(HealthNavKey.Medications)
            }
            is DeepLinkTarget.SnoozeReminder -> {
                val repo = MedicineRepository(appCtx)
                val updated = repo.snoozeReminder(target.reminderId, minutes = target.minutes)
                MedicineReminders.cancelNotification(appCtx, target.reminderId)
                if (updated != null) {
                    MedicineReminders.scheduleSnooze(appCtx, updated, delayMinutes = target.minutes)
                }
                triggerWellnessWidgetUpdate(appCtx)
                cloudSyncViewModel.syncManager.notifyLocalMutation(
                    namespace = "reminder",
                    mutatedIds = listOf(target.reminderId)
                )
                medicineViewModel.refresh()
                navigateTo(HealthNavKey.Medications)
            }
        }
        onConsumeDeepLink()
    }

    // Observe structured metadata & deep-link events relayed from SuperCore.
    LaunchedEffect(Unit) {
        SuperCoreSyncBus.events.collect { event ->
            if (event.eventType.equals("sync", ignoreCase = true) ||
                event.eventType.equals("health_sync_nudge", ignoreCase = true)
            ) {
                cloudSyncViewModel.syncManager.onRemoteNudgeReceived()
            }
            val parsedFromUri = SuperCoreDeepLinkRouter.parse(
                event.routeUri,
                activityContext.packageName
            )
            when (event.routeKey?.lowercase() ?: parsedFromUri?.routeKey) {
                "home", "command_center", "appointments" -> navigateTo(HealthNavKey.CommandCenter)
                "meds", "medications", "reminders" -> navigateTo(HealthNavKey.Medications)
                "bills", "records" -> navigateTo(HealthNavKey.Records)
                "insights", "ai", "ai_insights" -> navigateTo(HealthNavKey.AiInsights)
                "fitness", "water" -> navigateTo(HealthNavKey.Fitness(0))
                "steps" -> navigateTo(HealthNavKey.Fitness(1))
                "exercise" -> navigateTo(HealthNavKey.Fitness(2))
                "sleep" -> navigateTo(HealthNavKey.Fitness(3))
                "utilities", "other_utilities", "bmi", "calories" -> navigateTo(HealthNavKey.OtherUtilities)
                "system", "account" -> navigateTo(HealthNavKey.System)
            }
        }
    }

    // Reload every local ViewModel immediately whenever a cloud pull/merge lands.
    LaunchedEffect(syncAppliedVersion) {
        if (syncAppliedVersion > 0L) {
            waterViewModel.refresh()
            stepsViewModel.refresh()
            exerciseViewModel.refresh()
            sleepViewModel.refresh()
            medicineViewModel.refresh()
            insightsViewModel.refresh(allowAiRefinement = false)
            triggerWellnessWidgetUpdate(activityContext)
        }
    }

    LaunchedEffect(activeRouteIndex) {
        if (activeRouteIndex == 3) {
            insightsViewModel.refresh(allowAiRefinement = true)
        }
    }

    LaunchedEffect(
        waterState.summary.totalMl,
        stepsState.summary.totalSteps,
        exerciseState.summary.totalMinutes,
        sleepState.summary.totalMinutes,
        medicineState.takenTodayCount
    ) {
        insightsViewModel.refresh(allowAiRefinement = false)
    }

    BackHandler(enabled = longPressedRouteId != null || showAllAppsSheet || showAccountSheet || activeRouteIndex != 0) {
        when {
            longPressedRouteId != null -> longPressedRouteId = null
            showAllAppsSheet -> showAllAppsSheet = false
            showAccountSheet -> showAccountSheet = false
            else -> activeRouteIndex = 0
        }
    }

    val useSidebar = adaptiveSpec.widthSizeClass != WindowWidthSizeClass.Compact

    val intFmt = remember { java.text.NumberFormat.getIntegerInstance(java.util.Locale.getDefault()) }
    val sectionMetadata = remember(
        insightsState.readinessResult,
        medicineState.takenTodayCount,
        medicineState.reminders.size,
        medicineState.activeReminderCount,
        medicineState.bills.size,
        medicineState.totalBillsInr,
        waterState.summary.totalMl,
        stepsState.summary.totalSteps,
        syncState.isSignedIn
    ) {
        mapOf(
            HealthNavKey.CommandCenter.routeId to "Readiness ${ReadinessFormatter.formatScoreOutOf100(insightsState.readinessResult.score)} · ${insightsState.readinessResult.statusLabel}",
            HealthNavKey.Medications.routeId to "${intFmt.format(medicineState.takenTodayCount)}/${intFmt.format(medicineState.reminders.size)} doses · ${intFmt.format(medicineState.activeReminderCount)} active",
            HealthNavKey.Records.routeId to "${intFmt.format(medicineState.bills.size)} bills · ₹${String.format(java.util.Locale.getDefault(), "%.0f", medicineState.totalBillsInr)}",
            HealthNavKey.AiInsights.routeId to "Coach & Your Activity Table (${ReadinessFormatter.formatScoreOutOf100(insightsState.readinessResult.score)})",
            "fitness" to "${intFmt.format(waterState.summary.totalMl)} ml water · ${intFmt.format(stepsState.summary.totalSteps)} steps",
            HealthNavKey.OtherUtilities.routeId to "BMI & Calorie calculators",
            HealthNavKey.System.routeId to if (syncState.isSignedIn) "Cloud sync connected" else "Local only · Data & settings"
        )
    }

    val handleSduiAction: (SduiActionId) -> Unit = { actionId ->
        when (actionId) {
            SduiActionId.OPEN_SCANNER,
            SduiActionId.OPEN_REMINDERS -> navigateTo(HealthNavKey.Medications)
            SduiActionId.OPEN_BILLS,
            SduiActionId.OPEN_PHARMACIES -> navigateTo(HealthNavKey.Records)
            SduiActionId.OPEN_AI_INSIGHTS -> navigateTo(HealthNavKey.AiInsights)
            SduiActionId.OPEN_ACCOUNT_SHEET -> showAccountSheet = true
            SduiActionId.QUICK_ADD_WATER_250 -> waterViewModel.addOneOff(TimeUtil.nowTime(), 250)
            SduiActionId.OPEN_FITNESS -> navigateTo(HealthNavKey.Fitness(0))
        }
    }

    DownAdaptiveNavigationContainer(
        widthSizeClass = adaptiveSpec.widthSizeClass,
        rail = {
            CollapsibleExpressiveSidebar(
                currentKey = currentKey,
                expanded = sidebarExpanded,
                animationBudget = adaptiveSpec.animationBudget,
                onToggleExpanded = { sidebarExpanded = !sidebarExpanded },
                onNavigate = ::navigateTo,
                onLongPressRoute = { route -> longPressedRouteId = route.routeId },
                onOpenAccountSheet = { navigateTo(HealthNavKey.System) }
            )
        },
        content = { railActive ->
            val isImeVisible = DownEdgeToEdgePolicy.isImeVisible()
            val scrollBottomClearance = DownEdgeToEdgePolicy.floatingBottomClearance(railActive)
            val isAiInsightsRoute = activeRouteIndex == 3
            val spatialSpec = if (adaptiveSpec.animationBudget == AnimationBudget.NONE) {
                snap()
            } else {
                AppMotion.defaultSpatialSpec<Float>()
            }
            val dpSpatialSpec = if (adaptiveSpec.animationBudget == AnimationBudget.NONE) {
                snap()
            } else {
                AppMotion.defaultSpatialSpec<Dp>()
            }
            val backdropScale by animateFloatAsState(
                targetValue = if (showAllAppsSheet) 0.92f else 1f,
                animationSpec = spatialSpec,
                label = "pageSheetBackdropScale"
            )
            val backdropCorner by animateDpAsState(
                targetValue = if (showAllAppsSheet) 28.dp else 0.dp,
                animationSpec = dpSpatialSpec,
                label = "pageSheetBackdropCorner"
            )
            val backdropOffsetY by animateDpAsState(
                targetValue = if (showAllAppsSheet) 10.dp else 0.dp,
                animationSpec = dpSpatialSpec,
                label = "pageSheetBackdropOffsetY"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (showAllAppsSheet) colors.surfaceContainerHighest else colors.background
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = backdropScale
                            scaleY = backdropScale
                            translationY = backdropOffsetY.toPx()
                        }
                        .clip(RoundedCornerShape(backdropCorner.coerceAtLeast(0.dp)))
                ) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = colors.background,
                        contentColor = colors.onSurface,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        topBar = {
                            if (activeRouteIndex != 0 || !useSidebar) {
                                TopAppBar(
                                    navigationIcon = {
                                        if (activeRouteIndex != 0) {
                                            IconButton(
                                                onClick = { activeRouteIndex = 0 },
                                                modifier = Modifier.testTag("top_back_to_command")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = "Back to Home",
                                                    tint = colors.onSurface
                                                )
                                            }
                                        }
                                    },
                                    title = {
                                        AnimatedContent(
                                            targetState = currentKey.label,
                                            transitionSpec = { AppMotion.titleTransform(adaptiveSpec.animationBudget) },
                                            label = "topBarTitleTransition"
                                        ) { title ->
                                            Text(
                                                text = if (activeRouteIndex == 0) "Health India 360" else title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    actions = {
                                        IconButton(
                                            onClick = { navigateTo(HealthNavKey.System) },
                                            modifier = Modifier.testTag("top_open_cloud_sync")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.AccountCircle,
                                                contentDescription = "Account & System",
                                                tint = if (syncState.isSignedIn) colors.primary else colors.onSurfaceVariant
                                            )
                                        }
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = colors.background,
                                        titleContentColor = colors.onSurface
                                    )
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                        ) {
                            AnimatedContent(
                                targetState = activeRouteIndex,
                                transitionSpec = {
                                    AppMotion.sectionTransform<Int>(
                                        budget = adaptiveSpec.animationBudget,
                                        forward = targetState >= initialState
                                    )
                                },
                                label = "sectionContentTransition",
                                modifier = Modifier.fillMaxSize()
                            ) { routeIdx ->
                                when (routeIdx) {
                                    0 -> CommandCenterScreen(
                                        adaptiveSpec = adaptiveSpec,
                                        homeLayoutStore = homeLayoutStore,
                                        sduiState = sduiState,
                                        waterState = waterState,
                                        stepsState = stepsState,
                                        exerciseState = exerciseState,
                                        sleepState = sleepState,
                                        insightsState = insightsState,
                                        medicineState = medicineState,
                                        syncState = syncState,
                                        onSduiAction = handleSduiAction,
                                        onQuickAddWater250 = { waterViewModel.addOneOff(TimeUtil.nowTime(), 250) },
                                        onToggleReminderTaken = { id -> medicineViewModel.toggleReminderTaken(id) },
                                        onSnoozeReminder15m = { id -> medicineViewModel.snoozeReminder(id, 15) },
                                        onOpenMedications = { navigateTo(HealthNavKey.Medications) },
                                        onOpenScanner = { navigateTo(HealthNavKey.Medications) },
                                        onOpenRecords = { navigateTo(HealthNavKey.Records) },
                                        onOpenAiInsights = { navigateTo(HealthNavKey.AiInsights) },
                                        onOpenFitness = { tab -> navigateTo(HealthNavKey.Fitness(tab)) },
                                        onOpenAccountSheet = { showAccountSheet = true },
                                        bottomContentPadding = scrollBottomClearance,
                                        addStatusBarsPadding = (activeRouteIndex == 0 && useSidebar)
                                    )
                                    1 -> MedicationsSection(
                                        vm = medicineViewModel,
                                        state = medicineState,
                                        animationBudget = adaptiveSpec.animationBudget,
                                        onJumpToBills = { navigateTo(HealthNavKey.Records) },
                                        bottomContentPadding = scrollBottomClearance
                                    )
                                    2 -> RecordsAndBillsSection(
                                        vm = medicineViewModel,
                                        state = medicineState,
                                        animationBudget = adaptiveSpec.animationBudget,
                                        bottomContentPadding = scrollBottomClearance
                                    )
                                    3 -> AiChatInsightsSection(
                                        vm = insightsViewModel,
                                        medicineState = medicineState,
                                        adaptiveSpec = adaptiveSpec,
                                        onNavigateToFitness = { tab -> navigateTo(HealthNavKey.Fitness(tab)) },
                                        floatingBarClearance = 0.dp,
                                        integratedNavBar = {
                                            AnimatedVisibility(
                                                visible = !railActive && !isImeVisible,
                                                enter = fadeIn(tween(140)),
                                                exit = fadeOut(tween(100)),
                                                modifier = Modifier.graphicsLayer {
                                                    alpha = if (showAllAppsSheet) 0f else 1f
                                                }
                                            ) {
                                                HealthNavigationBar(
                                                    currentKey = currentKey,
                                                    onNavigate = ::navigateTo,
                                                    onLongPressRoute = { route -> longPressedRouteId = route.routeId },
                                                    onOpenAllApps = { showAllAppsSheet = !showAllAppsSheet },
                                                    isOverflowOpen = showAllAppsSheet,
                                                    overflowSectionMetadata = sectionMetadata,
                                                    animationBudget = adaptiveSpec.animationBudget,
                                                    integrated = true
                                                )
                                            }
                                        }
                                    )
                                    5 -> OtherUtilitiesSection(
                                        animationBudget = adaptiveSpec.animationBudget,
                                        bottomContentPadding = scrollBottomClearance
                                    )
                                    else -> FitnessHubContainer(
                                        subTab = fitnessSubTab,
                                        animationBudget = adaptiveSpec.animationBudget,
                                        onSelectSubTab = { fitnessSubTab = it },
                                        waterViewModel = waterViewModel,
                                        waterState = waterState,
                                        stepsViewModel = stepsViewModel,
                                        stepsState = stepsState,
                                        exerciseViewModel = exerciseViewModel,
                                        sleepViewModel = sleepViewModel,
                                        bottomContentPadding = scrollBottomClearance
                                    )
                                }
                            }
                        }
                    }
                }

                CenteredSectionsOverlaySheet(
                    visible = showAllAppsSheet,
                    currentKey = currentKey,
                    onDismiss = { showAllAppsSheet = false },
                    onSelectRoute = ::navigateTo,
                    animationBudget = adaptiveSpec.animationBudget,
                    sectionMetadata = sectionMetadata,
                    bottomClearance = if (railActive) 24.dp else 88.dp
                )

                val pillEnter = when (adaptiveSpec.animationBudget) {
                    AnimationBudget.NONE -> EnterTransition.None
                    AnimationBudget.REDUCED -> fadeIn(tween(110))
                    AnimationBudget.FULL ->
                        fadeIn(AppMotion.fastEffectsSpec<Float>()) +
                            slideInVertically(AppMotion.fastSpatialSpec<IntOffset>()) { it / 2 }
                }
                val pillExit = when (adaptiveSpec.animationBudget) {
                    AnimationBudget.NONE -> ExitTransition.None
                    AnimationBudget.REDUCED -> fadeOut(tween(90))
                    AnimationBudget.FULL ->
                        fadeOut(AppMotion.fastEffectsSpec<Float>()) +
                            slideOutVertically(AppMotion.fastSpatialSpec<IntOffset>()) { it / 2 }
                }
                AnimatedVisibility(
                    visible = !railActive && !isImeVisible && (!isAiInsightsRoute || showAllAppsSheet),
                    enter = pillEnter,
                    exit = pillExit,
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    HealthNavigationBar(
                        currentKey = currentKey,
                        onNavigate = ::navigateTo,
                        onLongPressRoute = { route -> longPressedRouteId = route.routeId },
                        onOpenAllApps = { showAllAppsSheet = !showAllAppsSheet },
                        isOverflowOpen = showAllAppsSheet,
                        overflowSectionMetadata = sectionMetadata,
                        animationBudget = adaptiveSpec.animationBudget
                    )
                }
            }
        }
    )

    val superCoreDataHost = rememberSuperCoreDataHost(
        onExportDataJson = { medicineViewModel.exportLocalDataJson() },
        onImportDataJson = { rawJson -> medicineViewModel.importLocalDataJson(rawJson) }
    )

    if (showAccountSheet && !superCoreDataHost.isSheetOpen) {
        AccountSystemSheet(
            syncState = syncState,
            authFeedback = authFeedbackEvent,
            brokerAuthState = brokerAuthState,
            brokerDiagnostic = brokerDiagnostic,
            hapticsEnabled = hapticsEnabled,
            animationBudget = adaptiveSpec.animationBudget,
            onDismiss = { showAccountSheet = false },
            onSignInClick = onBrokerSignIn,
            onSwitchAccountClick = onSwitchAccount,
            onSyncNowClick = { cloudSyncViewModel.syncNow() },
            onClearCloudCopyClick = { cloudSyncViewModel.clearCloudCopy() },
            onSignOutClick = { cloudSyncViewModel.signOut() },
            onResetMedicineDataClick = { medicineViewModel.resetMedicineDemoData() },
            dataHostState = superCoreDataHost,
            onAutoSyncToggle = { cloudSyncViewModel.setAutoSyncEnabled(it) },
            onWifiOnlyToggle = { cloudSyncViewModel.setWifiOnlyEnabled(it) },
            onFcmNudgeToggle = { cloudSyncViewModel.setFcmNudgeEnabled(it) },
            onHapticsToggle = { uiPreferences.setHapticsEnabled(it) },
            onDismissAuthFeedback = { cloudSyncViewModel.dismissAuthFeedback() },
            onDismissBrokerDiagnostic = { cloudSyncViewModel.dismissBrokerDiagnostic() },
            onOpenHealthHub = {
                navigateTo(HealthNavKey.Fitness(0))
            }
        )
    }



    longPressedRouteId?.let { routeId ->
        HealthNavKey.fromRouteId(routeId)?.let { targetRoute ->
            RouteQuickActionsSheet(
                route = targetRoute,
                onDismiss = { longPressedRouteId = null },
                onOpenRoute = ::navigateTo,
                onQuickAddWater = { waterViewModel.addOneOff(TimeUtil.nowTime(), 250) },
                onOpenScanner = { navigateTo(HealthNavKey.Medications) },
                onOpenFitnessTab = { tab -> navigateTo(HealthNavKey.Fitness(tab)) },
                onRefreshInsights = { insightsViewModel.refresh(allowAiRefinement = true) },
                onSyncOrAccount = { navigateTo(HealthNavKey.System) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FitnessHubContainer(
    subTab: Int,
    animationBudget: AnimationBudget,
    onSelectSubTab: (Int) -> Unit,
    waterViewModel: WaterTrackerViewModel,
    waterState: UiState,
    stepsViewModel: StepsViewModel,
    stepsState: StepsUiState,
    exerciseViewModel: ExerciseViewModel,
    sleepViewModel: SleepViewModel,
    bottomContentPadding: Dp = 0.dp
) {
    val colors = MaterialTheme.colorScheme
    val labels = listOf("Water", "Steps", "Exercise", "Sleep")
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Sm),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            labels.forEachIndexed { idx, label ->
                ToggleButton(
                    checked = subTab == idx,
                    onCheckedChange = { onSelectSubTab(idx) },
                    colors = ToggleButtonDefaults.tonalToggleButtonColors(),
                    shapes = when (idx) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .semantics { role = Role.RadioButton }
                        .testTag("fitness_subtab_${label.lowercase()}")
                ) {
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        AnimatedContent(
            targetState = subTab,
            transitionSpec = { AppMotion.subTabTransform(animationBudget, this) },
            label = "fitnessSubTabTransition",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { activeSubTab ->
            when (activeSubTab) {
                0 -> WaterScreenContent(waterViewModel, waterState, bottomContentPadding = bottomContentPadding)
                1 -> StepsScreenContent(stepsViewModel, stepsState, bottomContentPadding = bottomContentPadding)
                2 -> ExerciseContent(exerciseViewModel, bottomContentPadding = bottomContentPadding)
                else -> SleepContent(sleepViewModel, bottomContentPadding = bottomContentPadding)
            }
        }
    }
}
