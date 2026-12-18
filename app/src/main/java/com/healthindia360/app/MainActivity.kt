@file:OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)

package com.healthindia360.app

import android.os.Bundle
import android.provider.Settings
import android.view.animation.DecelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.healthindia360.app.ui.BentoTarget
import com.healthindia360.app.ui.CloudSyncScreen
import com.healthindia360.app.ui.CloudSyncViewModel
import com.healthindia360.app.ui.BillTrackerSection
import com.healthindia360.app.ui.ExerciseContent
import com.healthindia360.app.ui.ExerciseViewModel
import com.healthindia360.app.ui.HealthIndia360BentoScreen
import com.healthindia360.app.ui.InsightsContent
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.NearbyPharmaciesSection
import com.healthindia360.app.ui.OcrStripScanSection
import com.healthindia360.app.ui.RemindersSection
import com.healthindia360.app.ui.SleepContent
import com.healthindia360.app.ui.SleepViewModel
import com.healthindia360.app.ui.StepsScreenContent
import com.healthindia360.app.ui.StepsUiState
import com.healthindia360.app.ui.StepsViewModel
import com.healthindia360.app.ui.UiState
import com.healthindia360.app.ui.WaterScreenContent
import com.healthindia360.app.ui.WaterTrackerViewModel
import com.healthindia360.app.ui.theme.AppMotion
import com.healthindia360.app.ui.theme.HealthIndia360Theme
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.adaptive.DownAdaptiveRoot
import com.projectdown.stack.optimizer.AnimationBudget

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
                ?.scaleX(1.14f)
                ?.scaleY(1.14f)
                ?.alpha(0f)
                ?.setDuration(190L)
                ?.setInterpolator(DecelerateInterpolator())
                ?.start()
            splashViewProvider.view.animate()
                .alpha(0f)
                .setDuration(200L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { splashViewProvider.remove() }
                .start()
        }
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            DownAdaptiveRoot(
                widthSizeClass = windowSizeClass.widthSizeClass,
                optimizer = (application as HealthIndia360App).downOptimizer
            ) { adaptiveSpec ->
                HealthIndia360Theme {
                    HealthIndia360Root(
                        adaptiveSpec = adaptiveSpec,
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
    waterViewModel: WaterTrackerViewModel,
    stepsViewModel: StepsViewModel,
    exerciseViewModel: ExerciseViewModel,
    sleepViewModel: SleepViewModel,
    insightsViewModel: InsightsViewModel,
    medicineViewModel: MedicineViewModel,
    cloudSyncViewModel: CloudSyncViewModel
) {
    var topTab by rememberSaveable { mutableStateOf(0) } // 0=Home(Bento), 1=Fitness, 2=Medicine, 3=Insights
    var fitnessSubTab by rememberSaveable { mutableStateOf(0) } // 0=Water, 1=Steps, 2=Exercise, 3=Sleep
    var medicineSubTab by rememberSaveable { mutableStateOf(0) } // 0=OCR, 1=Bills, 2=Reminders, 3=Pharmacies
    var showCloudSync by rememberSaveable { mutableStateOf(false) }

    val waterState by waterViewModel.state.collectAsStateWithLifecycle()
    val stepsState by stepsViewModel.state.collectAsStateWithLifecycle()
    val exerciseState by exerciseViewModel.state.collectAsStateWithLifecycle()
    val sleepState by sleepViewModel.state.collectAsStateWithLifecycle()
    val insightsState by insightsViewModel.state.collectAsStateWithLifecycle()
    val medicineState by medicineViewModel.state.collectAsStateWithLifecycle()
    val syncState by cloudSyncViewModel.state.collectAsStateWithLifecycle()
    val authFeedbackEvent by cloudSyncViewModel.feedbackEvent.collectAsStateWithLifecycle()
    val localContext = LocalContext.current
    val syncContext = remember(localContext) {
        var ctx: android.content.Context = localContext
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) {
            ctx = ctx.baseContext
        }
        ctx
    }

    BackHandler(enabled = showCloudSync || topTab != 0) {
        if (showCloudSync) showCloudSync = false else topTab = 0
    }

    LaunchedEffect(topTab) {
        if (topTab == 3) {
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

    val navItems = listOf(
        "Home" to R.drawable.ic_bento_home,
        "Fitness" to R.drawable.ic_nav_exercise,
        "Medicine" to R.drawable.ic_bento_medicine,
        "Insights" to R.drawable.ic_nav_insights
    )
    val useRail = adaptiveSpec.widthSizeClass != WindowWidthSizeClass.Compact

    val topBarTitle = if (showCloudSync) "Cloud & Account Sync" else when (topTab) {
        0 -> "HealthIndia360"
        1 -> when (fitnessSubTab) {
            0 -> "Fitness · Water"
            1 -> "Fitness · Steps"
            2 -> "Fitness · Exercise"
            else -> "Fitness · Sleep"
        }
        2 -> when (medicineSubTab) {
            0 -> "Medicine · OCR Scan"
            1 -> "Medicine · Bill Tracker"
            2 -> "Medicine · Reminders"
            else -> "Medicine · Pharmacies"
        }
        else -> "HealthIndia360 · Insights"
    }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.navigationBars),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    val useAnim = adaptiveSpec.animationBudget != AnimationBudget.NONE
                    AnimatedVisibility(
                        visible = showCloudSync || topTab != 0,
                        enter = if (useAnim) fadeIn(tween(150)) + expandHorizontally(tween(150)) else androidx.compose.animation.EnterTransition.None,
                        exit = if (useAnim) fadeOut(tween(110)) + shrinkHorizontally(tween(110)) else androidx.compose.animation.ExitTransition.None
                    ) {
                        IconButton(
                            onClick = { if (showCloudSync) showCloudSync = false else topTab = 0 },
                            modifier = Modifier.testTag("top_back_to_bento")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Bento Dashboard"
                            )
                        }
                    }
                },
                title = {
                    AnimatedContent(
                        targetState = topBarTitle,
                        transitionSpec = { AppMotion.titleTransform(adaptiveSpec.animationBudget) },
                        label = "topBarTitleTransition"
                    ) { titleText ->
                        Text(
                            titleText,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (!showCloudSync) {
                        IconButton(
                            onClick = { showCloudSync = true },
                            modifier = Modifier.testTag("top_open_cloud_sync")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccountCircle,
                                contentDescription = "Cloud & Account Sync"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            if (!useRail && !showCloudSync) {
                NavigationBar(
                    windowInsets = WindowInsets.navigationBars
                ) {
                    navItems.forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(
                            selected = topTab == index,
                            onClick = { topTab = index },
                            icon = { Icon(painterResource(icon), contentDescription = label) },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("nav_tab_${label.lowercase()}")
                        )
                    }
                }
            }
        }
    ) { padding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            if (useRail && !showCloudSync) {
                NavigationRail(modifier = Modifier.fillMaxHeight()) {
                    navItems.forEachIndexed { index, (label, icon) ->
                        NavigationRailItem(
                            selected = topTab == index,
                            onClick = { topTab = index },
                            icon = { Icon(painterResource(icon), contentDescription = label) },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("nav_rail_${label.lowercase()}")
                        )
                    }
                }
            }
            if (showCloudSync) {
                CloudSyncScreen(
                    state = syncState,
                    authFeedback = authFeedbackEvent,
                    animationBudget = adaptiveSpec.animationBudget,
                    onSignInClick = { cloudSyncViewModel.signInWithGoogle(syncContext) },
                    onSwitchAccountClick = { cloudSyncViewModel.switchAccount(syncContext) },
                    onSyncNowClick = { cloudSyncViewModel.syncNow() },
                    onSignOutClick = { cloudSyncViewModel.signOut() },
                    onClearCloudCopyClick = { cloudSyncViewModel.clearCloudCopy() },
                    onAutoSyncToggle = { cloudSyncViewModel.setAutoSyncEnabled(it) },
                    onWifiOnlyToggle = { cloudSyncViewModel.setWifiOnlyEnabled(it) },
                    onFcmNudgeToggle = { cloudSyncViewModel.setFcmNudgeEnabled(it) },
                    onDismissAuthFeedback = { cloudSyncViewModel.dismissAuthFeedback() },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            } else AnimatedContent(
                targetState = topTab,
                transitionSpec = { AppMotion.topLevelTransform(adaptiveSpec.animationBudget, this) },
                label = "topTabTransition",
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) { activeTab ->
                when (activeTab) {
                    0 -> HealthIndia360BentoScreen(
                        adaptiveSpec = adaptiveSpec,
                        waterState = waterState,
                        stepsState = stepsState,
                        exerciseState = exerciseState,
                        sleepState = sleepState,
                        insightsState = insightsState,
                        medicineState = medicineState,
                        onQuickAddWater250 = {
                            waterViewModel.addOneOff(TimeUtil.nowTime(), 250)
                        },
                        onLoadSampleDay = {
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
                        },
                        onOpenTile = { target ->
                            when (target) {
                                BentoTarget.WATER -> { topTab = 1; fitnessSubTab = 0 }
                                BentoTarget.STEPS -> { topTab = 1; fitnessSubTab = 1 }
                                BentoTarget.EXERCISE -> { topTab = 1; fitnessSubTab = 2 }
                                BentoTarget.SLEEP -> { topTab = 1; fitnessSubTab = 3 }
                                BentoTarget.INSIGHTS -> { topTab = 3 }
                                BentoTarget.OCR_SCAN -> { topTab = 2; medicineSubTab = 0 }
                                BentoTarget.BILLS -> { topTab = 2; medicineSubTab = 1 }
                                BentoTarget.REMINDERS -> { topTab = 2; medicineSubTab = 2 }
                                BentoTarget.PHARMACIES -> { topTab = 2; medicineSubTab = 3 }
                            }
                        }
                    )
                    1 -> FitnessHubContainer(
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
                    2 -> MedicineHubContainer(
                        subTab = medicineSubTab,
                        animationBudget = adaptiveSpec.animationBudget,
                        onSelectSubTab = { medicineSubTab = it },
                        medicineViewModel = medicineViewModel,
                        cloudSyncViewModel = cloudSyncViewModel
                    )
                    else -> InsightsContent(
                        vm = insightsViewModel,
                        adaptiveSpec = adaptiveSpec,
                        onNavigateToTab = { target ->
                            topTab = 1
                            fitnessSubTab = target.coerceIn(0, 3)
                        }
                    )
                }
            }
        }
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
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            labels.forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { onSelectSubTab(idx) },
                    label = {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("fitness_subtab_${label.lowercase()}")
                )
            }
        }
        AnimatedContent(
            targetState = subTab,
            transitionSpec = { AppMotion.subTabTransform(animationBudget, this) },
            label = "fitnessSubTabTransition",
            modifier = Modifier.weight(1f).fillMaxWidth()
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

@Composable
private fun MedicineHubContainer(
    subTab: Int,
    animationBudget: AnimationBudget,
    onSelectSubTab: (Int) -> Unit,
    medicineViewModel: MedicineViewModel,
    cloudSyncViewModel: CloudSyncViewModel
) {
    val labels = listOf("OCR", "Bills", "Alerts", "Map")
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            labels.forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { onSelectSubTab(idx) },
                    label = {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("medicine_subtab_${label.lowercase()}")
                )
            }
        }
        AnimatedContent(
            targetState = subTab,
            transitionSpec = { AppMotion.subTabTransform(animationBudget, this) },
            label = "medicineSubTabTransition",
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { activeSubTab ->
            when (activeSubTab) {
                0 -> OcrStripScanSection(
                    vm = medicineViewModel,
                    onNavigateToReminders = { onSelectSubTab(2) },
                    onNavigateToBills = { onSelectSubTab(1) }
                )
                1 -> BillTrackerSection(vm = medicineViewModel)
                2 -> RemindersSection(vm = medicineViewModel)
                else -> NearbyPharmaciesSection(vm = medicineViewModel)
            }
        }
    }
}
