@file:OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)

package com.healthindia360.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.ExerciseRoutine
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.Focus
import com.healthindia360.app.data.HydrationPoint
import com.healthindia360.app.data.HydrationType
import com.healthindia360.app.data.Intensity
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.data.WaterEntry
import com.healthindia360.app.data.WellnessPillar
import com.healthindia360.app.python.InsightsBridge
import com.healthindia360.app.sensor.StepSensorController
import com.healthindia360.app.ui.BentoSheet
import com.healthindia360.app.ui.ExerciseDetailSheet
import com.healthindia360.app.ui.ExerciseViewModel
import com.healthindia360.app.ui.HealthIndia360BentoScreen
import com.healthindia360.app.ui.InsightsSimulatorSheet
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.MedicineBillsPharmacySheet
import com.healthindia360.app.ui.MedicineOcrSheet
import com.healthindia360.app.ui.MedicineRemindersSheet
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.SleepDetailSheet
import com.healthindia360.app.ui.SleepViewModel
import com.healthindia360.app.ui.StepsDetailSheet
import com.healthindia360.app.ui.StepsViewModel
import com.healthindia360.app.ui.StreakDetailSheet
import com.healthindia360.app.ui.WaterDetailSheet
import com.healthindia360.app.ui.WaterTrackerViewModel
import com.healthindia360.app.ui.theme.HealthIndia360Theme
import com.projectdown.stack.adaptive.DownAdaptiveRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val waterViewModel: WaterTrackerViewModel by viewModels()
    private val stepsViewModel: StepsViewModel by viewModels()
    private val exerciseViewModel: ExerciseViewModel by viewModels()
    private val sleepViewModel: SleepViewModel by viewModels()
    private val insightsViewModel: InsightsViewModel by viewModels()
    private val medicineViewModel: MedicineViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            DownAdaptiveRoot(
                widthSizeClass = windowSizeClass.widthSizeClass,
                optimizer = (application as HealthIndia360App).downOptimizer
            ) {
                HealthIndia360Theme {
                    HealthIndia360Root(
                        waterViewModel = waterViewModel,
                        stepsViewModel = stepsViewModel,
                        exerciseViewModel = exerciseViewModel,
                        sleepViewModel = sleepViewModel,
                        insightsViewModel = insightsViewModel,
                        medicineViewModel = medicineViewModel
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
        insightsViewModel.onAppResumed()
    }
}

@Composable
private fun HealthIndia360Root(
    waterViewModel: WaterTrackerViewModel,
    stepsViewModel: StepsViewModel,
    exerciseViewModel: ExerciseViewModel,
    sleepViewModel: SleepViewModel,
    insightsViewModel: InsightsViewModel,
    medicineViewModel: MedicineViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val waterState by waterViewModel.state.collectAsStateWithLifecycle()
    val stepsState by stepsViewModel.state.collectAsStateWithLifecycle()
    val exerciseState by exerciseViewModel.state.collectAsStateWithLifecycle()
    val sleepState by sleepViewModel.state.collectAsStateWithLifecycle()
    val insightsState by insightsViewModel.state.collectAsStateWithLifecycle()
    val medicineState by medicineViewModel.state.collectAsStateWithLifecycle()

    var activeSheet by rememberSaveable { mutableStateOf(BentoSheet.NONE) }
    var demoLoaded by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = activeSheet != BentoSheet.NONE) {
        activeSheet = BentoSheet.NONE
    }

    // Keep the top 360° Pulse Ring, center AI tile, and 7-day streak synced immediately on any mutation
    LaunchedEffect(
        waterState.summary,
        stepsState.summary,
        exerciseState.summary,
        sleepState.summary
    ) {
        insightsViewModel.refreshLocal()
    }

    // Gate on-device ML Kit / AICore exclusively to when the user opens the 360° Insights sheet
    LaunchedEffect(activeSheet) {
        val isInsightsOpen = activeSheet == BentoSheet.INSIGHTS
        insightsViewModel.setTabActive(isInsightsOpen)
        if (isInsightsOpen) {
            insightsViewModel.refresh()
        }
    }

    // Hardware Step Sensor Controller (gated & battery-safe)
    val sensorController = remember(context) {
        val sleepRepo = SleepRepository(context.applicationContext)
        StepSensorController(
            context = context,
            onSteps = { delta -> stepsViewModel.addSensorSteps(delta) },
            quietWindow = { sleepRepo.quietWindow() }
        )
    }
    val sensorStatus by sensorController.status.collectAsStateWithLifecycle()
    var askedSensorPermission by rememberSaveable { mutableStateOf(false) }
    val sensorPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        askedSensorPermission = true
        if (granted) sensorController.start()
    }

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

    HealthIndia360BentoScreen(
        waterState = waterState,
        stepsState = stepsState,
        exerciseState = exerciseState,
        sleepState = sleepState,
        insightsState = insightsState,
        medicineState = medicineState,
        demoLoaded = demoLoaded,
        onLoadDemo = {
            scope.launch {
                withContext(Dispatchers.IO) {
                    seedDemoDayData(context.applicationContext)
                }
                medicineViewModel.loadDemoData()
                waterViewModel.refresh()
                stepsViewModel.refresh()
                exerciseViewModel.refresh()
                sleepViewModel.refresh()
                insightsViewModel.refreshLocal()
                demoLoaded = true
            }
        },
        onQuickAddWater = {
            waterViewModel.addOneOff(TimeUtil.nowTime(), 250)
        },
        onQuickAddSteps = {
            stepsViewModel.addSteps(1000, WalkType.BRISK)
        },
        onQuickMarkNextDose = {
            medicineViewModel.markNextDoseTaken()
        },
        onOpenSheet = { sheet -> activeSheet = sheet }
    )

    when (activeSheet) {
        BentoSheet.NONE -> Unit

        BentoSheet.WATER -> WaterDetailSheet(
            state = waterState,
            onDismiss = { activeSheet = BentoSheet.NONE },
            onAddOneOff = { time, ml -> waterViewModel.addOneOff(time, ml) },
            onAddHourlySchedule = { start, end, interval, ml ->
                waterViewModel.addHourlySchedule(start, end, interval, ml)
            },
            onToggleDrunk = { id -> waterViewModel.toggleDrunk(id) },
            onRemoveEntry = { id -> waterViewModel.removeEntry(id) },
            onSetGoal = { goal -> waterViewModel.setGoal(goal) }
        )

        BentoSheet.STEPS -> StepsDetailSheet(
            state = stepsState,
            sensorStatus = sensorStatus,
            onRequestSensorPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val activity = context as? android.app.Activity
                    val blocked = askedSensorPermission && activity != null &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(
                            activity, Manifest.permission.ACTIVITY_RECOGNITION
                        )
                    if (blocked) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                        )
                    } else {
                        sensorPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                    }
                } else {
                    sensorController.start()
                }
            },
            onDismiss = { activeSheet = BentoSheet.NONE },
            onAddSteps = { count, walkType -> stepsViewModel.addSteps(count, walkType) },
            onRemoveEntry = { id -> stepsViewModel.removeEntry(id) },
            onResetToday = { stepsViewModel.resetToday() },
            onSetGoal = { goal -> stepsViewModel.setGoal(goal) },
            onSetStride = { strideM -> stepsViewModel.setStride(strideM) }
        )

        BentoSheet.EXERCISE -> ExerciseDetailSheet(
            state = exerciseState,
            onDismiss = { activeSheet = BentoSheet.NONE },
            onLogExercise = { type, mins, dist, intensity, focus, notes, custom ->
                exerciseViewModel.logExercise(type, mins, dist, intensity, focus, notes, custom)
            },
            onRunRoutine = { routine -> exerciseViewModel.runRoutine(routine) },
            onCreateRoutine = { name, type, mins, dist, custom, points ->
                exerciseViewModel.createRoutine(name, type, mins, dist, custom, points)
            },
            onRemoveEntry = { id -> exerciseViewModel.removeEntry(id) },
            onRemoveRoutine = { id -> exerciseViewModel.removeRoutine(id) }
        )

        BentoSheet.SLEEP -> SleepDetailSheet(
            state = sleepState,
            onDismiss = { activeSheet = BentoSheet.NONE },
            onLogPreset = { hours -> sleepViewModel.logPreset(hours) },
            onLogEntry = { bedtime, wake, quality, note ->
                sleepViewModel.logEntry(bedtime, wake, quality, note = note)
            },
            onRemoveEntry = { id -> sleepViewModel.removeEntry(id) },
            onUndoRemove = { sleepViewModel.undoRemove() },
            onSetGoalHours = { hours -> sleepViewModel.setGoalHours(hours) },
            onSetRemindersEnabled = { enabled -> sleepViewModel.setRemindersEnabled(enabled) }
        )

        BentoSheet.INSIGHTS -> InsightsSimulatorSheet(
            state = insightsState,
            onDismiss = { activeSheet = BentoSheet.NONE },
            onForceRefresh = { insightsViewModel.forceRefresh() },
            onOpenPillarSheet = { pillar ->
                activeSheet = when (pillar) {
                    WellnessPillar.WATER -> BentoSheet.WATER
                    WellnessPillar.STEPS -> BentoSheet.STEPS
                    WellnessPillar.EXERCISE -> BentoSheet.EXERCISE
                    WellnessPillar.SLEEP -> BentoSheet.SLEEP
                }
            }
        )

        BentoSheet.STREAK -> StreakDetailSheet(
            sevenDayBalance = insightsState.sevenDayBalance,
            onDismiss = { activeSheet = BentoSheet.NONE }
        )

        BentoSheet.OCR -> MedicineOcrSheet(
            state = medicineState,
            onDismiss = { activeSheet = BentoSheet.NONE },
            onSampleStrip = { medicineViewModel.loadSampleStrip() },
            onOcrTextDetected = { raw -> medicineViewModel.onOcrTextDetected(raw) },
            onDraftChange = { name, dosage, expiry ->
                medicineViewModel.updateDraft(name, dosage, expiry)
            },
            onSaveMedicine = { name, dosage, expiry, addReminder, slot ->
                medicineViewModel.saveScannedMedicine(name, dosage, expiry, addReminder, slot)
            },
            onDeleteScan = { id -> medicineViewModel.removeScannedMedicine(id) }
        )

        BentoSheet.REMINDERS -> MedicineRemindersSheet(
            state = medicineState,
            onDismiss = { activeSheet = BentoSheet.NONE },
            onToggleTaken = { id -> medicineViewModel.toggleReminderTaken(id) },
            onAddReminder = { name, dosage, slot ->
                medicineViewModel.addReminder(name, dosage, slot)
            },
            onDeleteReminder = { id -> medicineViewModel.removeReminder(id) }
        )

        BentoSheet.BILLS -> MedicineBillsPharmacySheet(
            state = medicineState,
            onDismiss = { activeSheet = BentoSheet.NONE },
            onAddBill = { store, amount, notes ->
                medicineViewModel.addBill(store, amount, notes)
            },
            onDeleteBill = { id -> medicineViewModel.removeBill(id) }
        )
    }
}

private fun seedDemoDayData(context: Context) {
    val today = TimeUtil.todayStr()
    val todayDate = runCatching { LocalDate.parse(today) }.getOrElse { LocalDate.now() }

    val waterRepo = Repository(context)
    val stepsRepo = StepsRepository(context)
    val exerciseRepo = ExerciseRepository(context)
    val sleepRepo = SleepRepository(context)

    // 1. Water: 1,750 ml / 2,000 ml today + past 6 days for streak
    val baseWater = waterRepo.getEntries().filterNot { it.id.startsWith("demo_") }.toMutableList()
    baseWater += WaterEntry("demo_w_today_1", "07:30", 250, today, WaterEntry.EntryType.ONE_OFF, true, null)
    baseWater += WaterEntry("demo_w_today_2", "10:15", 750, today, WaterEntry.EntryType.ONE_OFF, true, null)
    baseWater += WaterEntry("demo_w_today_3", "13:00", 300, today, WaterEntry.EntryType.ONE_OFF, true, null)
    baseWater += WaterEntry("demo_w_today_4", "16:30", 450, today, WaterEntry.EntryType.ONE_OFF, true, null)
    for (offset in 1..6) {
        val d = todayDate.minusDays(offset.toLong()).toString()
        val ml = if (offset % 2 == 0) 2000 else 1500
        baseWater += WaterEntry("demo_w_hist_$offset", "12:00", ml, d, WaterEntry.EntryType.ONE_OFF, true, null)
    }
    waterRepo.saveEntries(baseWater)

    // 2. Steps: 7,850 / 10,000 steps today + past 6 days
    val baseSteps = stepsRepo.getEntries().filterNot { it.id.startsWith("demo_") }.toMutableList()
    baseSteps += StepEntry("demo_s_today_1", 5200, today, WalkType.BRISK, "07:10", StepEntry.EntryType.ONE_OFF)
    baseSteps += StepEntry("demo_s_today_2", 2650, today, WalkType.CASUAL, "14:20", StepEntry.EntryType.ONE_OFF)
    for (offset in 1..6) {
        val d = todayDate.minusDays(offset.toLong()).toString()
        val count = if (offset == 3) 4800 else 8200
        baseSteps += StepEntry("demo_s_hist_$offset", count, d, WalkType.BRISK, "08:00", StepEntry.EntryType.ONE_OFF)
    }
    stepsRepo.saveEntries(baseSteps)

    // 3. Exercise: Surya Namaskar + Brisk Walk + saved routine
    val baseExercises = exerciseRepo.getEntries().filterNot { it.id.startsWith("demo_") }.toMutableList()
    baseExercises += ExerciseEntry(
        id = "demo_e_today_1",
        exerciseType = ExerciseType.YOGA,
        minutes = 20,
        date = today,
        time = "06:45",
        intensity = Intensity.MODERATE,
        focus = Focus.FLEXIBILITY,
        customName = "Surya Namaskar",
        type = ExerciseEntry.EntryType.ROUTINE,
        routineId = "demo_rt_surya"
    )
    baseExercises += ExerciseEntry(
        id = "demo_e_today_2",
        exerciseType = ExerciseType.WALKING,
        minutes = 25,
        date = today,
        time = "17:45",
        distanceM = 2100.0,
        intensity = Intensity.MODERATE,
        focus = Focus.CARDIO,
        customName = "Evening Walk",
        type = ExerciseEntry.EntryType.ONE_OFF
    )
    for (offset in 1..6) {
        val d = todayDate.minusDays(offset.toLong()).toString()
        val mins = if (offset % 3 == 0) 15 else 30
        baseExercises += ExerciseEntry(
            id = "demo_e_hist_$offset",
            exerciseType = ExerciseType.YOGA,
            minutes = mins,
            date = d,
            time = "07:00",
            customName = "Surya Namaskar"
        )
    }
    exerciseRepo.saveEntries(baseExercises)

    val baseRoutines = exerciseRepo.getRoutines().filterNot { it.id.startsWith("demo_") }.toMutableList()
    baseRoutines += ExerciseRoutine(
        id = "demo_rt_surya",
        name = "Morning Surya Namaskar",
        exerciseType = ExerciseType.YOGA,
        targetMinutes = 20,
        customName = "Surya Namaskar",
        hydrationPoints = listOf(HydrationPoint(HydrationType.AFTER, amountMl = 250)),
        createdAt = today
    )
    exerciseRepo.saveRoutines(baseRoutines)

    // 4. Sleep: 7.5 hr today + past 6 nights
    val sleepEntries = sleepRepo.getEntries().filterNot { it.id.startsWith("demo_") }.toMutableList()
    val nowMs = System.currentTimeMillis()
    for (offset in 0..6) {
        val d = todayDate.minusDays(offset.toLong()).toString()
        val wake = if (offset % 2 == 0) "06:30" else "07:00"
        val mins = if (offset % 2 == 0) 450 else 480
        sleepEntries += SleepEntry(
            id = "demo_sl_$offset",
            dateKey = d,
            bedtime = "23:00",
            wakeTime = wake,
            durationMinutes = mins,
            qualityRating = 4,
            entryType = SleepEntry.EntryType.ONE_OFF,
            note = "Restful recovery",
            updatedAtEpochMs = nowMs - offset * 1000L
        )
    }
    sleepRepo.mergeEntries(sleepEntries)

    ViewCache.clear()
    InsightsBridge.clearPythonCache()
}
