package com.healthindia360.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.ui.theme.BentoTileShape
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.LocalBentoColors
import java.util.Locale

enum class BentoSheet {
    NONE,
    WATER,
    STEPS,
    EXERCISE,
    SLEEP,
    INSIGHTS,
    STREAK,
    OCR,
    REMINDERS,
    BILLS
}

@Composable
fun HealthIndia360BentoScreen(
    waterState: UiState,
    stepsState: StepsUiState,
    exerciseState: ExerciseUiState,
    sleepState: SleepUiState,
    insightsState: InsightsUiState,
    medicineState: MedicineUiState,
    demoLoaded: Boolean,
    onLoadDemo: () -> Unit,
    onQuickAddWater: () -> Unit,
    onQuickAddSteps: () -> Unit,
    onQuickMarkNextDose: () -> Unit,
    onOpenSheet: (BentoSheet) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HeroCommandBar(
                    readinessScore = insightsState.report.readinessScore,
                    statusLabel = insightsState.report.statusLabel,
                    demoLoaded = demoLoaded,
                    onLoadDemo = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLoadDemo()
                    },
                    onOpenInsights = { onOpenSheet(BentoSheet.INSIGHTS) }
                )

                // ===============================================================
                // Row 1 — Core Physical Fitness
                // ===============================================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // [1,1] Water
                    WaterBentoTile(
                        state = waterState,
                        onOpen = { onOpenSheet(BentoSheet.WATER) },
                        onQuickAdd = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onQuickAddWater()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    // [1,2] Steps
                    StepsBentoTile(
                        state = stepsState,
                        onOpen = { onOpenSheet(BentoSheet.STEPS) },
                        onQuickAdd = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onQuickAddSteps()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    // [1,3] Exercise
                    ExerciseBentoTile(
                        state = exerciseState,
                        onOpen = { onOpenSheet(BentoSheet.EXERCISE) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }

                // ===============================================================
                // Row 2 — Recovery & Intelligence
                // ===============================================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // [2,1] Sleep
                    SleepBentoTile(
                        state = sleepState,
                        onOpen = { onOpenSheet(BentoSheet.SLEEP) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    // [2,2] 360 AI Insights & What-If Coach (Center Hero Tile)
                    CenterAiInsightsBentoTile(
                        state = insightsState,
                        onOpen = { onOpenSheet(BentoSheet.INSIGHTS) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    // [2,3] 7-Day Streak & Momentum
                    StreakBentoTile(
                        sevenDayBalance = insightsState.sevenDayBalance,
                        onOpen = { onOpenSheet(BentoSheet.STREAK) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }

                // ===============================================================
                // Row 3 — Complete Medicine Suite
                // ===============================================================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // [3,1] OCR Strip & Prescription Scanner
                    OcrScannerBentoTile(
                        state = medicineState,
                        onOpen = { onOpenSheet(BentoSheet.OCR) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    // [3,2] Medicine Reminders
                    MedicineRemindersBentoTile(
                        state = medicineState,
                        onOpen = { onOpenSheet(BentoSheet.REMINDERS) },
                        onMarkTaken = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onQuickMarkNextDose()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    // [3,3] Medicine Bills & Pharmacy
                    PharmacyBillsBentoTile(
                        state = medicineState,
                        onOpen = { onOpenSheet(BentoSheet.BILLS) },
                        onLaunchPharmacyMap = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            launchNearbyPharmacy(context)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }

                // Subtle local-first privacy footer strip
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "100% On-Device Privacy · Zero Cloud Health Uploads",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "Tap any tile",
                            style = MaterialTheme.typography.labelMedium,
                            color = bento.fitnessAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

// ===========================================================================
// Top Hero Command Bar
// ===========================================================================

@Composable
private fun HeroCommandBar(
    readinessScore: Int,
    statusLabel: String,
    demoLoaded: Boolean,
    onLoadDemo: () -> Unit,
    onOpenInsights: () -> Unit
) {
    val bento = LocalBentoColors.current
    val animatedScore by animateIntAsState(
        targetValue = readinessScore,
        animationSpec = tween(durationMillis = 480),
        label = "hero_score"
    )
    val animatedRatio by animateFloatAsState(
        targetValue = (readinessScore / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "hero_ring_ratio"
    )

    val pulseTransition = rememberInfiniteTransition(label = "pulse_ring")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.20f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Surface(
        shape = HeroShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = bento.fitnessContainer,
                        contentColor = bento.onFitnessContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(bento.fitnessAccent)
                            )
                            Text(
                                "360° LIVE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    "HealthIndia360",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    onClick = onLoadDemo,
                    shape = RoundedCornerShape(50),
                    color = if (demoLoaded) bento.fitnessContainer else bento.energyContainer,
                    contentColor = if (demoLoaded) bento.onFitnessContainer else bento.onEnergyContainer,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("load_demo_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            if (demoLoaded) Icons.Rounded.Check else Icons.Rounded.Star,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            if (demoLoaded) "Demo Loaded" else "Load Demo",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Animated 360 Wellness Pulse Ring
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenInsights)
                    .testTag("hero_pulse_ring"),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                val primaryRing = bento.fitnessAccent
                val secondaryRing = bento.medicineAccent
                val energyRing = bento.energyAccent

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 7.dp.toPx()
                    val pulseStrokePx = 3.dp.toPx()
                    val inset = strokePx / 2f + 4.dp.toPx()
                    val arcSize = Size(size.width - inset * 2, size.height - inset * 2)

                    drawCircle(
                        color = primaryRing.copy(alpha = pulseAlpha),
                        radius = size.minDimension / 2f - 2.dp.toPx(),
                        style = Stroke(width = pulseStrokePx)
                    )

                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    if (animatedRatio > 0f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(primaryRing, secondaryRing, energyRing, primaryRing)
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * animatedRatio,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "$animatedScore",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "SCORE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ===========================================================================
// Reusable Tactile Bento Tile Shell
// ===========================================================================

@Composable
private fun BentoTileCard(
    containerColor: Color,
    borderColor: Color? = null,
    borderBrush: Brush? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "bento_press_scale"
    )

    val borderModifier = when {
        borderBrush != null -> Modifier.border(1.8.dp, borderBrush, BentoTileShape)
        borderColor != null -> Modifier.border(1.dp, borderColor, BentoTileShape)
        else -> Modifier
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = BentoTileShape,
        color = containerColor,
        modifier = modifier
            .heightIn(min = 172.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(borderModifier)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(11.dp),
            content = content
        )
    }
}

@Composable
private fun TileTopLabel(
    iconRes: Int,
    title: String,
    accent: Color,
    textColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = title,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TileActionPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingCheck: Boolean = false,
    leadingAdd: Boolean = false,
    leadingPlace: Boolean = false
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingAdd) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(2.dp))
            } else if (leadingCheck) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(2.dp))
            } else if (leadingPlace) {
                Icon(Icons.Rounded.Place, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(2.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ===========================================================================
// Row 1 Tiles — Core Physical Fitness
// ===========================================================================

@Composable
private fun WaterBentoTile(
    state: UiState,
    onOpen: () -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current
    val ratio by animateFloatAsState(
        targetValue = (state.summary.progressPercent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "water_ring"
    )

    BentoTileCard(
        containerColor = bento.fitnessContainer,
        borderColor = bento.fitnessAccent.copy(alpha = 0.25f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_water")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_nav_water, "Water", bento.fitnessAccent, bento.onFitnessContainer)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                    val track = bento.onFitnessContainer.copy(alpha = 0.16f)
                    val accent = bento.fitnessAccent
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val s = 4.dp.toPx()
                        drawArc(track, -90f, 360f, false, style = Stroke(s, cap = StrokeCap.Round))
                        drawArc(accent, -90f, 360f * ratio, false, style = Stroke(s, cap = StrokeCap.Round))
                    }
                    Text(
                        "${(ratio * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = bento.onFitnessContainer
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "${state.summary.totalMl}",
                        style = MaterialTheme.typography.titleLarge,
                        color = bento.onFitnessContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "/ ${state.goalMl} ml",
                        style = MaterialTheme.typography.labelSmall,
                        color = bento.onFitnessContainer.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            TileActionPill(
                label = "250 ml",
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                contentColor = bento.fitnessAccent,
                leadingAdd = true,
                onClick = onQuickAdd,
                modifier = Modifier.testTag("quick_add_water_btn")
            )
        }
    }
}

@Composable
private fun StepsBentoTile(
    state: StepsUiState,
    onOpen: () -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current
    val ratio = (state.summary.progressPercent / 100f).coerceIn(0f, 1f)

    BentoTileCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        borderColor = bento.fitnessAccent.copy(alpha = 0.25f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_steps")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_nav_steps, "Steps", bento.fitnessAccent, MaterialTheme.colorScheme.onSurface)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${state.summary.totalSteps}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    String.format(Locale.US, "%.1f km · %d%%", state.summary.distanceKm, state.summary.progressPercent.toInt()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // Segmented 5-step progress bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    repeat(5) { idx ->
                        val active = ratio >= (idx + 1) * 0.2f || (idx == 0 && ratio > 0f)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (active) bento.fitnessAccent
                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                        )
                    }
                }
            }

            TileActionPill(
                label = "1,000",
                containerColor = bento.fitnessContainer,
                contentColor = bento.onFitnessContainer,
                leadingAdd = true,
                onClick = onQuickAdd,
                modifier = Modifier.testTag("quick_add_steps_btn")
            )
        }
    }
}

@Composable
private fun ExerciseBentoTile(
    state: ExerciseUiState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current
    val lastRoutine = state.entries.lastOrNull()?.let { entry ->
        entry.customName.ifBlank { entry.exerciseType.label.substringBefore(" /") }
    } ?: "Surya Namaskar"

    BentoTileCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        borderColor = bento.fitnessAccent.copy(alpha = 0.25f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_exercise")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_nav_exercise, "Exercise", bento.fitnessAccent, MaterialTheme.colorScheme.onSurface)

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "${state.summary.totalMinutes} min",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${state.summary.exerciseCount} sessions · ${state.routines.size} routines",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                color = bento.fitnessContainer,
                contentColor = bento.onFitnessContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    lastRoutine,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                )
            }
        }
    }
}

// ===========================================================================
// Row 2 Tiles — Recovery & Intelligence
// ===========================================================================

@Composable
private fun SleepBentoTile(
    state: SleepUiState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current
    val hoursText = SleepMath.formatHours(state.summary.roundedHalfHours)

    BentoTileCard(
        containerColor = bento.energyContainer,
        borderColor = bento.energyAccent.copy(alpha = 0.28f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_sleep")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_nav_sleep, "Sleep", bento.energyAccent, bento.onEnergyContainer)

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "$hoursText hr",
                    style = MaterialTheme.typography.titleLarge,
                    color = bento.onEnergyContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    state.summary.consistencyLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = bento.onEnergyContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Bed ${state.typicalBedtime ?: "23:00"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = bento.energyAccent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun CenterAiInsightsBentoTile(
    state: InsightsUiState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current
    val gradientBorder = remember(bento) {
        Brush.linearGradient(
            colors = listOf(bento.fitnessAccent, bento.medicineAccent, bento.energyAccent)
        )
    }

    BentoTileCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        borderBrush = gradientBorder,
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_insights")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_nav_insights),
                    contentDescription = "360 AI Insights",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        "360° AI",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${state.report.readinessScore}/100",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1
                )
                Text(
                    state.report.headline,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "What-If Coach",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun StreakBentoTile(
    sevenDayBalance: List<DayBalancePoint>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current
    val activeDays = sevenDayBalance.count { it.activePillars > 0 }
    val consistencyPct = if (sevenDayBalance.isEmpty()) 0 else {
        val avg = sevenDayBalance.map {
            (it.waterRatio + it.stepsRatio + it.exerciseRatio + it.sleepRatio) / 4f
        }.average()
        (avg * 100).toInt().coerceIn(0, 100)
    }

    BentoTileCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        borderColor = bento.energyAccent.copy(alpha = 0.25f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_streak")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_bento_streak, "Streak", bento.energyAccent, MaterialTheme.colorScheme.onSurface)

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "$consistencyPct%",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    "$activeDays/7 days active",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 7-bar momentum visualizer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                val bars = if (sevenDayBalance.size == 7) {
                    sevenDayBalance.map { ((it.waterRatio + it.stepsRatio + it.exerciseRatio + it.sleepRatio) / 4f).coerceIn(0.15f, 1f) }
                } else {
                    List(7) { 0.15f }
                }
                bars.forEach { h ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(h)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                if (h > 0.2f) bento.energyAccent
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                    )
                }
            }
        }
    }
}

// ===========================================================================
// Row 3 Tiles — Complete Medicine Suite
// ===========================================================================

@Composable
private fun OcrScannerBentoTile(
    state: MedicineUiState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current

    BentoTileCard(
        containerColor = bento.medicineContainer,
        borderColor = bento.medicineAccent.copy(alpha = 0.28f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_ocr")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_bento_ocr, "OCR Scan", bento.medicineAccent, bento.onMedicineContainer)

            // Stylized crisp viewfinder graphic
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                val frameColor = bento.medicineAccent
                Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    val corner = 8.dp.toPx()
                    val stroke = 2.dp.toPx()
                    // Top-left
                    drawLine(frameColor, Offset(0f, corner), Offset(0f, 0f), stroke)
                    drawLine(frameColor, Offset(0f, 0f), Offset(corner, 0f), stroke)
                    // Top-right
                    drawLine(frameColor, Offset(size.width - corner, 0f), Offset(size.width, 0f), stroke)
                    drawLine(frameColor, Offset(size.width, 0f), Offset(size.width, corner), stroke)
                    // Bottom-left
                    drawLine(frameColor, Offset(0f, size.height - corner), Offset(0f, size.height), stroke)
                    drawLine(frameColor, Offset(0f, size.height), Offset(corner, size.height), stroke)
                    // Bottom-right
                    drawLine(frameColor, Offset(size.width - corner, size.height), Offset(size.width, size.height), stroke)
                    drawLine(frameColor, Offset(size.width, size.height - corner), Offset(size.width, size.height), stroke)
                }
                Text(
                    "${state.scannedMedicines.size} saved",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = bento.onMedicineContainer
                )
            }

            Surface(
                color = bento.medicineAccent,
                contentColor = Color.White,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Scan Strip",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun MedicineRemindersBentoTile(
    state: MedicineUiState,
    onOpen: () -> Unit,
    onMarkTaken: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current
    val next = state.nextDueReminder

    BentoTileCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        borderColor = bento.medicineAccent.copy(alpha = 0.25f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_reminders")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_bento_pill, "Medicines", bento.medicineAccent, MaterialTheme.colorScheme.onSurface)

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    next?.timeLabel ?: if (state.reminders.isEmpty()) "None" else "All Done",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    next?.medicineName ?: "${state.remainingDosesToday} left today",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (next != null) {
                TileActionPill(
                    label = "Mark Taken",
                    containerColor = bento.medicineContainer,
                    contentColor = bento.onMedicineContainer,
                    leadingCheck = true,
                    onClick = onMarkTaken,
                    modifier = Modifier.testTag("quick_mark_dose_btn")
                )
            } else {
                TileActionPill(
                    label = "Schedule",
                    containerColor = bento.medicineContainer,
                    contentColor = bento.onMedicineContainer,
                    onClick = onOpen
                )
            }
        }
    }
}

@Composable
private fun PharmacyBillsBentoTile(
    state: MedicineUiState,
    onOpen: () -> Unit,
    onLaunchPharmacyMap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bento = LocalBentoColors.current

    BentoTileCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        borderColor = bento.medicineAccent.copy(alpha = 0.25f),
        onClick = onOpen,
        modifier = modifier.testTag("bento_tile_bills")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            TileTopLabel(R.drawable.ic_bento_pharmacy, "Bills", bento.medicineAccent, MaterialTheme.colorScheme.onSurface)

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "INR ${state.monthlySpendInr}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${state.bills.size} bills logged",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            TileActionPill(
                label = "Pharmacy",
                containerColor = bento.medicineContainer,
                contentColor = bento.onMedicineContainer,
                leadingPlace = true,
                onClick = onLaunchPharmacyMap,
                modifier = Modifier.testTag("quick_pharmacy_map_btn")
            )
        }
    }
}
