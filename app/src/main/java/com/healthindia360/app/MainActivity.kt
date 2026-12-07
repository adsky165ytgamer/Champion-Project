@file:OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)

package com.healthindia360.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.R
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.StridePreset
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.sensor.StepSensorController
import com.healthindia360.app.ui.ExerciseViewModel
import com.healthindia360.app.ui.InsightsContent
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.SleepContent
import com.healthindia360.app.ui.SleepViewModel
import com.healthindia360.app.ui.StepsViewModel
import com.healthindia360.app.ui.WaterTrackerViewModel
import com.healthindia360.app.ui.ExerciseContent
import com.healthindia360.app.ui.components.AmountPresets
import com.healthindia360.app.ui.components.EmptyState
import com.healthindia360.app.ui.components.EntryRow
import com.healthindia360.app.ui.components.HeroIntakeCard
import com.healthindia360.app.ui.components.HeroStepCard
import com.healthindia360.app.ui.components.StepEmptyState
import com.healthindia360.app.ui.components.StepPresets
import com.healthindia360.app.ui.components.StepRow
import com.healthindia360.app.ui.components.StridePresetSelector
import com.healthindia360.app.ui.components.WalkTypeSelector
import com.healthindia360.app.ui.theme.HealthIndia360Theme
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.adaptive.DownAdaptiveRoot

class MainActivity : ComponentActivity() {
    private val waterViewModel: WaterTrackerViewModel by viewModels()
    private val stepsViewModel: StepsViewModel by viewModels()
    private val exerciseViewModel: ExerciseViewModel by viewModels()
    private val sleepViewModel: SleepViewModel by viewModels()
    private val insightsViewModel: InsightsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Install the splash screen BEFORE super.onCreate() so the system keeps
        // showing the frozen splash frame until the first Compose frame is ready —
        // eliminates the blank frame between process start and the first draw.
        installSplashScreen()
        super.onCreate(savedInstanceState)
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
                        insightsViewModel = insightsViewModel
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // "Today" can change while the app sits in the background (midnight
        // rollover), so re-derive every screen's data whenever the app returns.
        // Keep allowAiRefinement = false here so onResume never triggers AICore/LLM eagerly.
        waterViewModel.refresh()
        stepsViewModel.refresh()
        exerciseViewModel.refresh()
        sleepViewModel.refresh()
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
    insightsViewModel: InsightsViewModel
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val waterState by waterViewModel.state.collectAsStateWithLifecycle()
    val stepsState by stepsViewModel.state.collectAsStateWithLifecycle()

    BackHandler(enabled = tab != 0) {
        tab = 0
    }

    LaunchedEffect(tab) {
        if (tab == 4) {
            insightsViewModel.refresh(allowAiRefinement = true)
        }
    }

    val navItems = listOf(
        "Water" to R.drawable.ic_nav_water,
        "Steps" to R.drawable.ic_nav_steps,
        "Exercise" to R.drawable.ic_nav_exercise,
        "Sleep" to R.drawable.ic_nav_sleep,
        "Insights" to R.drawable.ic_nav_insights
    )
    val useRail = adaptiveSpec.widthSizeClass != WindowWidthSizeClass.Compact

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.navigationBars),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (tab) {
                            0 -> "HealthIndia360 · Water"
                            1 -> "HealthIndia360 · Steps"
                            2 -> "HealthIndia360 · Exercise"
                            3 -> "HealthIndia360 · Sleep"
                            else -> "HealthIndia360 · Insights"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            if (!useRail) {
                NavigationBar(
                    windowInsets = WindowInsets.navigationBars
                ) {
                    navItems.forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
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
            if (useRail) {
                NavigationRail(
                    modifier = Modifier.fillMaxHeight()
                ) {
                    navItems.forEachIndexed { index, (label, icon) ->
                        NavigationRailItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Icon(painterResource(icon), contentDescription = label) },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("nav_rail_${label.lowercase()}")
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (tab) {
                    0 -> WaterScreenContent(waterViewModel, waterState)
                    1 -> StepsScreenContent(stepsViewModel, stepsState)
                    2 -> ExerciseContent(exerciseViewModel)
                    3 -> SleepContent(sleepViewModel)
                    else -> InsightsContent(
                        vm = insightsViewModel,
                        adaptiveSpec = adaptiveSpec,
                        onNavigateToTab = { target -> tab = target.coerceIn(0, 4) }
                    )
                }
            }
        }
    }
}

// ===========================================================================
// Water Tracker (Feature 1)
// ===========================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WaterScreenContent(
    viewModel: WaterTrackerViewModel,
    state: com.healthindia360.app.ui.UiState
) {
    var showLogDialog by remember { mutableStateOf(false) }
    var logTime by remember { mutableStateOf(state.nowTime) }
    var logAmount by remember { mutableStateOf(250) }

    var showScheduleDialog by remember { mutableStateOf(false) }
    var schStart by remember { mutableStateOf("08:00") }
    var schEnd by remember { mutableStateOf("20:00") }
    var schInterval by remember { mutableStateOf("2") }
    var schAmount by remember { mutableStateOf(250) }

    var showGoalDialog by remember { mutableStateOf(false) }
    var goalInput by remember { mutableStateOf(state.goalMl.toString()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroIntakeCard(
            totalMl = state.summary.totalMl,
            goalMl = state.goalMl,
            glasses = state.summary.glasses,
            progress = state.summary.progressPercent,
            goalReached = state.summary.isGoalReached
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = { logTime = TimeUtil.nowTime(); showLogDialog = true },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Log Water", fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(
                onClick = { showScheduleDialog = true },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Text("Hourly Schedule", fontWeight = FontWeight.SemiBold)
            }
            AssistChip(
                onClick = { showGoalDialog = true; goalInput = state.goalMl.toString() },
                label = { Text("Goal ${state.goalMl}ml") },
                modifier = Modifier.height(56.dp)
            )
        }

        Text(
            "Today's Log",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )

        val todays = state.entries
        if (todays.isEmpty()) {
            EmptyState()
        } else {
            todays.forEach { entry ->
                EntryRow(
                    entry = entry,
                    onToggle = { viewModel.toggleDrunk(entry.id) },
                    onDelete = { viewModel.removeEntry(entry.id) }
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            title = { Text("Log Water") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = logTime, onValueChange = { logTime = TimeUtil.sanitizeTime(it) },
                        label = { Text("Time (HH:MM)") }, singleLine = true,
                        isError = logTime.isNotEmpty() && !TimeUtil.isValidTime(logTime),
                        modifier = Modifier.fillMaxWidth()
                    )
                    AmountPresets(selected = logAmount, onSelected = { logAmount = it })
                    TextField(
                        value = logAmount.toString(),
                        onValueChange = { it.toIntOrNull()?.let { v -> if (v in 1..5000) logAmount = v } },
                        label = { Text("Amount (ml) — custom") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.addOneOff(logTime, logAmount); showLogDialog = false },
                    enabled = TimeUtil.isValidTime(logTime)
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showLogDialog = false }) { Text("Cancel") } }
        )
    }

    if (showScheduleDialog) {
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            title = { Text("Repeat Hourly Schedule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(value = schStart, onValueChange = { schStart = TimeUtil.sanitizeTime(it) }, label = { Text("Start (HH:MM)") }, singleLine = true, isError = schStart.isNotEmpty() && !TimeUtil.isValidTime(schStart), modifier = Modifier.fillMaxWidth())
                    TextField(value = schEnd, onValueChange = { schEnd = TimeUtil.sanitizeTime(it) }, label = { Text("End (HH:MM)") }, singleLine = true, isError = schEnd.isNotEmpty() && !TimeUtil.isValidTime(schEnd), supportingText = { if (TimeUtil.isValidTime(schStart) && TimeUtil.isValidTime(schEnd) && schEnd < schStart) Text("End must be after start") }, modifier = Modifier.fillMaxWidth())
                    TextField(
                        value = schInterval,
                        onValueChange = { schInterval = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("Every N hours") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    AmountPresets(selected = schAmount, onSelected = { schAmount = it })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    schInterval.toIntOrNull()?.let { n ->
                        if (n in 1..12) { viewModel.addHourlySchedule(schStart, schEnd, n, schAmount); showScheduleDialog = false }
                    }
                }, enabled = TimeUtil.isValidTime(schStart) && TimeUtil.isValidTime(schEnd) && schEnd >= schStart) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showScheduleDialog = false }) { Text("Cancel") } }
        )
    }

    if (showGoalDialog) {
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Daily Goal") },
            text = {
                TextField(
                    value = goalInput,
                    onValueChange = { goalInput = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text("Goal (ml)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = { goalInput.toIntOrNull()?.let { viewModel.setGoal(it) }; showGoalDialog = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showGoalDialog = false }) { Text("Cancel") } }
        )
    }
}

// ===========================================================================
// Step Counter (Feature 2)
// ===========================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepsScreenContent(
    viewModel: StepsViewModel,
    state: com.healthindia360.app.ui.StepsUiState
) {
    val context = LocalContext.current

    // ---- Add-steps form state ----
    var stepInput by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf<Int?>(null) }
    var walkType by remember { mutableStateOf(WalkType.CASUAL) }

    // ---- Stride / goal dialog state ----
    var showGoalDialog by remember { mutableStateOf(false) }
    var goalInput by remember { mutableStateOf(state.goal.toString()) }
    var showStrideDialog by remember { mutableStateOf(false) }
    var customStride by remember { mutableStateOf(state.stride.strideMeters.toString()) }

    // ---- Sensor (gated, unverified) ----
    val sensorController = remember(context) {
        val sleepRepo = SleepRepository(context.applicationContext)
        StepSensorController(
            context = context,
            onSteps = { delta -> viewModel.addSensorSteps(delta) },
            quietWindow = { sleepRepo.quietWindow() }
        )
    }
    val sensorStatus by sensorController.status.collectAsStateWithLifecycle()
    var askedPermission by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        askedPermission = true
        if (granted) sensorController.start()
    }
    // Listen only while the app is visible (saves battery on low-end phones) and
    // re-check permission on return, e.g. after the user flips it in system Settings.
    DisposableEffect(context) {
        val owner = context as? LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> sensorController.start()
                Lifecycle.Event.ON_STOP -> sensorController.stop()
                else -> Unit
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose {
            owner?.lifecycle?.removeObserver(observer)
            sensorController.stop()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroStepCard(
            totalSteps = state.summary.totalSteps,
            distanceKm = state.summary.distanceKm,
            distanceM = state.summary.distanceM,
            goal = state.goal,
            progress = state.summary.progressPercent,
            estimatedCalories = state.summary.estimatedCalories,
            estimatedMinutes = state.summary.estimatedMinutes,
            goalReached = state.summary.isGoalReached
        )

        // ---- Add steps card ----
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Log Steps",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextField(
                    value = stepInput,
                    onValueChange = {
                        stepInput = it.filter { c -> c.isDigit() }.take(6)
                        selectedPreset = null
                    },
                    label = { Text("Enter Your Steps") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                )
                StepPresets(
                    selected = selectedPreset,
                    onSelected = { s -> selectedPreset = s; stepInput = s.toString() }
                )
                Text("Walk type", style = MaterialTheme.typography.labelLarge)
                WalkTypeSelector(current = walkType, onSelected = { walkType = it })

                // Resolve steps to save: prefer explicit input, else preset
                val stepsToSave = stepInput.toIntOrNull() ?: selectedPreset ?: 0
                Button(
                    onClick = {
                        if (stepsToSave > 0) {
                            viewModel.addSteps(stepsToSave, walkType)
                            stepInput = ""
                            selectedPreset = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    enabled = stepsToSave > 0
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Steps", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ---- Settings: stride, goal, sensor, reset ----
        Text("Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Stride length", style = MaterialTheme.typography.labelLarge)
                StridePresetSelector(
                    current = StridePreset.fromKey(state.stride.preset),
                    onSelected = { p ->
                        viewModel.setStride(p.meters)
                        if (p == StridePreset.CUSTOM) showStrideDialog = true
                    }
                )
                AssistChip(
                    onClick = { showStrideDialog = true; customStride = state.stride.strideMeters.toString() },
                    label = { Text("Stride ${state.stride.strideMeters} m") },
                    modifier = Modifier.height(48.dp)
                )

                AssistChip(
                    onClick = { showGoalDialog = true; goalInput = state.goal.toString() },
                    label = { Text("Goal ${state.goal} steps") },
                    modifier = Modifier.height(48.dp)
                )

                AssistChip(
                    onClick = { viewModel.resetToday() },
                    label = { Text("Reset today's steps") },
                    modifier = Modifier.height(48.dp)
                )

                // Sensor honesty: gated, clearly marked unverified
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Step sensor", style = MaterialTheme.typography.labelLarge)
                        Text(
                            when (sensorStatus) {
                                StepSensorController.Status.ACTIVE_UNVERIFIED ->
                                    "Active · unverified (manual entry is primary)"
                                StepSensorController.Status.PERMISSION_DENIED ->
                                    "Permission not granted"
                                StepSensorController.Status.UNAVAILABLE ->
                                    "Sensor unavailable on this device"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val activity = context as? android.app.Activity
                            val blocked = askedPermission && activity != null &&
                                !ActivityCompat.shouldShowRequestPermissionRationale(
                                    activity, Manifest.permission.ACTIVITY_RECOGNITION
                                )
                            if (blocked) {
                                // "Don't ask again": the system dialog won't show, so open Settings.
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                )
                            } else {
                                permissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                            }
                        },
                        enabled = sensorStatus == StepSensorController.Status.PERMISSION_DENIED,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            when (sensorStatus) {
                                StepSensorController.Status.ACTIVE_UNVERIFIED -> "On"
                                StepSensorController.Status.UNAVAILABLE -> "N/A"
                                else -> "Enable"
                            }
                        )
                    }
                }
            }
        }

        // ---- Today's steps log ----
        Text("Today's Steps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val todays = state.entries
        if (todays.isEmpty()) {
            StepEmptyState()
        } else {
            todays.forEach { entry ->
                StepRow(entry = entry, onDelete = { viewModel.removeEntry(entry.id) })
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    // ---------- Goal dialog ----------
    if (showGoalDialog) {
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Daily Step Goal") },
            text = {
                TextField(
                    value = goalInput,
                    onValueChange = { goalInput = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("Goal (steps)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    goalInput.toIntOrNull()?.let { if (it in 100..100000) viewModel.setGoal(it) }
                    showGoalDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showGoalDialog = false }) { Text("Cancel") } }
        )
    }

    // ---------- Custom stride dialog ----------
    if (showStrideDialog) {
        AlertDialog(
            onDismissRequest = { showStrideDialog = false },
            title = { Text("Custom Stride") },
            text = {
                TextField(
                    value = customStride,
                    onValueChange = { customStride = it.filter { c -> c.isDigit() || c == '.' }.take(4) },
                    label = { Text("Stride (m)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    customStride.toDoubleOrNull()?.let { m ->
                        if (m in 0.30..1.50) { viewModel.setStride(m); showStrideDialog = false }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showStrideDialog = false }) { Text("Cancel") } }
        )
    }
}
