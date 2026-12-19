@file:OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)

package com.healthindia360.app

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.ai.configureAppCheck
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.Intensity
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WalkType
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
import com.healthindia360.app.ui.navigation.CollapsibleExpressiveSidebar
import com.healthindia360.app.ui.navigation.FloatingExpressiveBottomDock
import com.healthindia360.app.ui.navigation.HealthNavKey
import com.healthindia360.app.ui.theme.AppMotion
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthMotionScheme
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.MaterialExpressiveTheme
import com.healthindia360.app.ui.workspaces.AccountSystemSheet
import com.healthindia360.app.ui.workspaces.AiChatInsightsWorkspace
import com.healthindia360.app.ui.workspaces.CommandCenterScreen
import com.healthindia360.app.ui.workspaces.MedicationsWorkspace
import com.healthindia360.app.ui.workspaces.RecordsAndBillsWorkspace
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.adaptive.DownAdaptiveRoot
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val waterViewModel: WaterTrackerViewModel by viewModels()
    private val stepsViewModel: StepsViewModel by viewModels()
    private val exerciseViewModel: ExerciseViewModel by viewModels()
    private val sleepViewModel: SleepViewModel by viewModels()
    private val insightsViewModel: InsightsViewModel by viewModels()
    private val medicineViewModel: MedicineViewModel by viewModels()
    private val cloudSyncViewModel: CloudSyncViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)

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
                ?.scaleX(1.12f)
                ?.scaleY(1.12f)
                ?.alpha(0f)
                ?.setDuration(180L)
                ?.setInterpolator(DecelerateInterpolator())
                ?.start()
            splashViewProvider.view.animate()
                .alpha(0f)
                .setDuration(190L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { splashViewProvider.remove() }
                .start()
        }

        // Enforce dark OLED edge-to-edge system bars — zero white flashes.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        val app = application as HealthIndia360App
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            DownAdaptiveRoot(
                widthSizeClass = windowSizeClass.widthSizeClass,
                optimizer = app.downOptimizer
            ) { adaptiveSpec ->
                MaterialExpressiveTheme(motionScheme = HealthMotionScheme.Expressive) {
                    HealthIndia360Root(
                        adaptiveSpec = adaptiveSpec,
                        sduiRepository = app.sduiRepository,
                        waterViewModel = waterViewModel,
                        stepsViewModel = stepsViewModel,
                        exerciseViewModel = exerciseViewModel,
                        sleepViewModel = sleepViewModel,
                        insightsViewModel = insightsViewModel,
                        medicineViewModel = medicineViewModel,
                        cloudSyncViewModel = cloudSyncViewModel
                    )
                }
            }
        }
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
    sduiRepository: SduiRemoteConfigRepository,
    waterViewModel: WaterTrackerViewModel,
    stepsViewModel: StepsViewModel,
    exerciseViewModel: ExerciseViewModel,
    sleepViewModel: SleepViewModel,
    insightsViewModel: InsightsViewModel,
    medicineViewModel: MedicineViewModel,
    cloudSyncViewModel: CloudSyncViewModel
) {
    // Type-safe Navigation 3-style destination key state persisted as simple index + subtab.
    var activeRouteIndex by rememberSaveable { mutableStateOf(0) } // 0=CommandCenter, 1=Medications, 2=Records, 3=AiInsights, 4=Fitness
    var fitnessSubTab by rememberSaveable { mutableStateOf(0) }
    var sidebarExpanded by rememberSaveable {
        mutableStateOf(adaptiveSpec.widthSizeClass == WindowWidthSizeClass.Expanded)
    }
    var showAccountSheet by rememberSaveable { mutableStateOf(false) }

    val currentKey: HealthNavKey = remember(activeRouteIndex, fitnessSubTab) {
        when (activeRouteIndex) {
            0 -> HealthNavKey.CommandCenter
            1 -> HealthNavKey.Medications
            2 -> HealthNavKey.Records
            3 -> HealthNavKey.AiInsights
            else -> HealthNavKey.Fitness(fitnessSubTab)
        }
    }

    fun navigateTo(key: HealthNavKey) {
        when (key) {
            HealthNavKey.CommandCenter -> activeRouteIndex = 0
            HealthNavKey.Medications -> activeRouteIndex = 1
            HealthNavKey.Records -> activeRouteIndex = 2
            HealthNavKey.AiInsights -> activeRouteIndex = 3
            is HealthNavKey.Fitness -> {
                fitnessSubTab = key.subTab.coerceIn(0, 3)
                activeRouteIndex = 4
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
    val authFeedbackEvent by cloudSyncViewModel.feedbackEvent.collectAsStateWithLifecycle()
    val sduiState by sduiRepository.state.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()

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

    LaunchedEffect(activeRouteIndex) {
        if (activeRouteIndex == 3) {
            insightsViewModel.refresh(allowAiRefinement = true)
        }
    }

    LaunchedEffect(
        waterState.summary.totalMl,
        stepsState.summary.totalSteps,
        exerciseState.summary.totalMinutes,
        sleepState.summary.totalMinutes
    ) {
        insightsViewModel.refresh(allowAiRefinement = false)
    }

    BackHandler(enabled = showAccountSheet || activeRouteIndex != 0) {
        if (showAccountSheet) {
            showAccountSheet = false
        } else {
            activeRouteIndex = 0
        }
    }

    val useSidebar = adaptiveSpec.widthSizeClass != WindowWidthSizeClass.Compact
    val isPullSyncParked = cloudSyncViewModel.syncManager.isPullSyncParked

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

    val onQuickLoadSampleDay: () -> Unit = {
        if (waterState.summary.totalMl == 0) {
            waterViewModel.addOneOff(TimeUtil.nowTime(), 1000)
        }
        if (stepsState.summary.totalSteps == 0) {
            stepsViewModel.addSteps(4500, WalkType.BRISK)
        }
        if (exerciseState.summary.totalMinutes == 0) {
            exerciseViewModel.logExercise(
                exerciseType = ExerciseType.RUNNING,
                minutes = 25,
                distanceM = 3200.0,
                intensity = Intensity.MODERATE
            )
        }
        if (sleepState.summary.totalMinutes == 0) {
            sleepViewModel.logPreset(7.5)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(HealthColors.Background)
    ) {
        if (useSidebar) {
            CollapsibleExpressiveSidebar(
                currentKey = currentKey,
                expanded = sidebarExpanded,
                animationBudget = adaptiveSpec.animationBudget,
                onToggleExpanded = { sidebarExpanded = !sidebarExpanded },
                onNavigate = ::navigateTo,
                onOpenAccountSheet = { showAccountSheet = true }
            )
        }

        Scaffold(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            containerColor = HealthColors.Background,
            contentColor = HealthColors.OnSurface,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (activeRouteIndex != 0 || !useSidebar) {
                    TopAppBar(
                        modifier = Modifier.statusBarsPadding(),
                        navigationIcon = {
                            if (activeRouteIndex != 0) {
                                IconButton(
                                    onClick = { activeRouteIndex = 0 },
                                    modifier = Modifier.testTag("top_back_to_command")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back to Command Center",
                                        tint = HealthColors.OnSurface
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
                                    color = HealthColors.OnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showAccountSheet = true },
                                modifier = Modifier.testTag("top_open_cloud_sync")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountCircle,
                                    contentDescription = "Account & System",
                                    tint = if (syncState.isSignedIn) HealthColors.Primary else HealthColors.OnSurfaceVariant
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = HealthColors.Background,
                            titleContentColor = HealthColors.OnSurface
                        )
                    )
                }
            },
            bottomBar = {
                if (!useSidebar) {
                    FloatingExpressiveBottomDock(
                        currentKey = currentKey,
                        animationBudget = adaptiveSpec.animationBudget,
                        onNavigate = ::navigateTo
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding()
            ) {
                AnimatedContent(
                    targetState = activeRouteIndex,
                    transitionSpec = {
                        AppMotion.workspaceTransform<Int>(
                            budget = adaptiveSpec.animationBudget,
                            forward = targetState >= initialState
                        )
                    },
                    label = "workspaceContentTransition",
                    modifier = Modifier.fillMaxSize()
                ) { routeIdx ->
                    when (routeIdx) {
                        0 -> CommandCenterScreen(
                            adaptiveSpec = adaptiveSpec,
                            sduiState = sduiState,
                            waterState = waterState,
                            stepsState = stepsState,
                            exerciseState = exerciseState,
                            sleepState = sleepState,
                            insightsState = insightsState,
                            medicineState = medicineState,
                            isPullSyncParked = isPullSyncParked,
                            onSduiAction = handleSduiAction,
                            onQuickAddWater250 = { waterViewModel.addOneOff(TimeUtil.nowTime(), 250) },
                            onLoadSampleDay = onQuickLoadSampleDay,
                            onToggleReminderTaken = { id -> medicineViewModel.toggleReminderTaken(id) },
                            onOpenMedications = { navigateTo(HealthNavKey.Medications) },
                            onOpenScanner = { navigateTo(HealthNavKey.Medications) },
                            onOpenRecords = { navigateTo(HealthNavKey.Records) },
                            onOpenAiInsights = { navigateTo(HealthNavKey.AiInsights) },
                            onOpenFitness = { tab -> navigateTo(HealthNavKey.Fitness(tab)) },
                            onOpenAccountSheet = { showAccountSheet = true }
                        )
                        1 -> MedicationsWorkspace(
                            vm = medicineViewModel,
                            state = medicineState,
                            animationBudget = adaptiveSpec.animationBudget,
                            onJumpToBills = { navigateTo(HealthNavKey.Records) }
                        )
                        2 -> RecordsAndBillsWorkspace(
                            vm = medicineViewModel,
                            state = medicineState,
                            animationBudget = adaptiveSpec.animationBudget
                        )
                        3 -> AiChatInsightsWorkspace(
                            vm = insightsViewModel,
                            medicineState = medicineState,
                            adaptiveSpec = adaptiveSpec,
                            onNavigateToFitness = { tab -> navigateTo(HealthNavKey.Fitness(tab)) }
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
                            sleepViewModel = sleepViewModel
                        )
                    }
                }
            }
        }
    }

    if (showAccountSheet) {
        AccountSystemSheet(
            syncState = syncState,
            sduiState = sduiState,
            authFeedback = authFeedbackEvent,
            isPullSyncParked = isPullSyncParked,
            animationBudget = adaptiveSpec.animationBudget,
            onDismiss = { showAccountSheet = false },
            onSignInClick = { cloudSyncViewModel.signInWithGoogle(activityContext) },
            onSwitchAccountClick = { cloudSyncViewModel.switchAccount(activityContext) },
            onSyncNowClick = { cloudSyncViewModel.syncNow() },
            onClearCloudCopyClick = { cloudSyncViewModel.clearCloudCopy() },
            onSignOutClick = { cloudSyncViewModel.signOut() },
            onAutoSyncToggle = { cloudSyncViewModel.setAutoSyncEnabled(it) },
            onWifiOnlyToggle = { cloudSyncViewModel.setWifiOnlyEnabled(it) },
            onFcmNudgeToggle = { cloudSyncViewModel.setFcmNudgeEnabled(it) },
            onDismissAuthFeedback = { cloudSyncViewModel.dismissAuthFeedback() },
            onRefreshSdui = {
                coroutineScope.launch {
                    sduiRepository.fetchAndActivate(forceRefresh = true)
                }
            },
            onTestMalformedSdui = {
                sduiRepository.applyRawPayloadForVerification("{broken_sdui_payload")
            }
        )
    }
}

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
    sleepViewModel: SleepViewModel
) {
    val labels = listOf("Water", "Steps", "Exercise", "Sleep")
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HealthColors.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
        ) {
            labels.forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { onSelectSubTab(idx) },
                    label = {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = HealthColors.SurfaceLow,
                        selectedContainerColor = HealthColors.CyanContainer,
                        labelColor = HealthColors.OnSurfaceVariant,
                        selectedLabelColor = HealthColors.CyanAccent
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = subTab == idx,
                        borderColor = HealthColors.OutlineVariant,
                        selectedBorderColor = HealthColors.CyanAccent.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("fitness_subtab_${label.lowercase()}")
                )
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
                0 -> WaterScreenContent(waterViewModel, waterState)
                1 -> StepsScreenContent(stepsViewModel, stepsState)
                2 -> ExerciseContent(exerciseViewModel)
                else -> SleepContent(sleepViewModel)
            }
        }
    }
}
