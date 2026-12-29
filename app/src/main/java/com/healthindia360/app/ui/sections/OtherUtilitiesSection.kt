package com.healthindia360.app.ui.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.BiologicalSex
import com.healthindia360.app.data.BmiCalculator
import com.healthindia360.app.data.BmiCategory
import com.healthindia360.app.data.CalorieActivityLevel
import com.healthindia360.app.data.CalorieCalculator
import com.healthindia360.app.data.MeasurementSystem
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.ui.auroraMeshBackground
import java.text.NumberFormat
import java.util.Locale

/**
 * Dedicated "Other Utilities" section accessible from the Sections menu.
 * Kept strictly separate from Medications, Bills, and AI Insights.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OtherUtilitiesSection(
    animationBudget: AnimationBudget,
    bottomContentPadding: Dp = HealthSpacing.Xxl
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val intFormat = remember { NumberFormat.getIntegerInstance(Locale.getDefault()) }

    var unitSystem by rememberSaveable { mutableStateOf(MeasurementSystem.METRIC) }

    // BMI Calculator inputs
    var bmiHeightCmText by rememberSaveable { mutableStateOf("170") }
    var bmiWeightKgText by rememberSaveable { mutableStateOf("68") }
    var bmiHeightFeetText by rememberSaveable { mutableStateOf("5") }
    var bmiHeightInchesText by rememberSaveable { mutableStateOf("7") }
    var bmiWeightLbsText by rememberSaveable { mutableStateOf("150") }

    // Calorie Calculator inputs
    var calAgeText by rememberSaveable { mutableStateOf("28") }
    var calHeightCmText by rememberSaveable { mutableStateOf("170") }
    var calWeightKgText by rememberSaveable { mutableStateOf("68") }
    var calHeightFeetText by rememberSaveable { mutableStateOf("5") }
    var calHeightInchesText by rememberSaveable { mutableStateOf("7") }
    var calWeightLbsText by rememberSaveable { mutableStateOf("150") }
    var calSex by rememberSaveable { mutableStateOf(BiologicalSex.MALE) }
    var calActivity by rememberSaveable { mutableStateOf(CalorieActivityLevel.MODERATE) }

    val bmiResult = remember(
        unitSystem,
        bmiHeightCmText,
        bmiWeightKgText,
        bmiHeightFeetText,
        bmiHeightInchesText,
        bmiWeightLbsText
    ) {
        when (unitSystem) {
            MeasurementSystem.METRIC -> {
                val cm = bmiHeightCmText.toDoubleOrNull()
                val kg = bmiWeightKgText.toDoubleOrNull()
                if (cm != null && kg != null) BmiCalculator.calculateMetric(cm, kg) else null
            }
            MeasurementSystem.IMPERIAL -> {
                val ft = bmiHeightFeetText.toDoubleOrNull()
                val inches = bmiHeightInchesText.ifBlank { "0" }.toDoubleOrNull()
                val lbs = bmiWeightLbsText.toDoubleOrNull()
                if (ft != null && inches != null && lbs != null) {
                    BmiCalculator.calculateImperial(ft, inches, lbs)
                } else {
                    null
                }
            }
        }
    }

    val calorieResult = remember(
        unitSystem,
        calAgeText,
        calHeightCmText,
        calWeightKgText,
        calHeightFeetText,
        calHeightInchesText,
        calWeightLbsText,
        calSex,
        calActivity
    ) {
        val age = calAgeText.toIntOrNull()
        if (age == null) {
            null
        } else {
            when (unitSystem) {
                MeasurementSystem.METRIC -> {
                    val cm = calHeightCmText.toDoubleOrNull()
                    val kg = calWeightKgText.toDoubleOrNull()
                    if (cm != null && kg != null) {
                        CalorieCalculator.calculateMetric(age, cm, kg, calSex, calActivity)
                    } else {
                        null
                    }
                }
                MeasurementSystem.IMPERIAL -> {
                    val ft = calHeightFeetText.toDoubleOrNull()
                    val inches = calHeightInchesText.ifBlank { "0" }.toDoubleOrNull()
                    val lbs = calWeightLbsText.toDoubleOrNull()
                    if (ft != null && inches != null && lbs != null) {
                        CalorieCalculator.calculateImperial(age, ft, inches, lbs, calSex, calActivity)
                    } else {
                        null
                    }
                }
            }
        }
    }

    fun resetDefaults() {
        HealthHaptics.confirm(view, hapticsEnabled)
        unitSystem = MeasurementSystem.METRIC
        bmiHeightCmText = "170"
        bmiWeightKgText = "68"
        bmiHeightFeetText = "5"
        bmiHeightInchesText = "7"
        bmiWeightLbsText = "150"
        calAgeText = "28"
        calHeightCmText = "170"
        calWeightKgText = "68"
        calHeightFeetText = "5"
        calHeightInchesText = "7"
        calWeightLbsText = "150"
        calSex = BiologicalSex.MALE
        calActivity = CalorieActivityLevel.MODERATE
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(
                start = HealthSpacing.Lg,
                end = HealthSpacing.Lg,
                top = HealthSpacing.Md,
                bottom = bottomContentPadding + HealthSpacing.Xl
            )
            .testTag("other_utilities_screen"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Lg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
        ) {
            ScreenAuraHeader(
                title = stringResource(R.string.utilities_title),
                actionLabel = "Reset",
                actionAccent = colors.onSecondaryContainer,
                actionContainer = colors.secondaryContainer,
                onActionClick = ::resetDefaults,
                actionIconVector = Icons.Filled.Refresh,
                actionTestTag = "utilities_reset_button",
                auroraAccentA = colors.secondary,
                auroraAccentB = colors.primary,
                auroraAccentC = semantics.infoContainer,
                animationBudget = animationBudget
            )
            Text(
                text = stringResource(R.string.utilities_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HealthSpacing.Xs)
            )
        }

        // Unit selector shared cleanly across both calculators
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
                val options = listOf(
                    MeasurementSystem.METRIC to stringResource(R.string.utilities_unit_metric),
                    MeasurementSystem.IMPERIAL to stringResource(R.string.utilities_unit_imperial)
                )
                options.forEachIndexed { index, (system, label) ->
                    ToggleButton(
                        checked = unitSystem == system,
                        onCheckedChange = {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            unitSystem = system
                        },
                        colors = ToggleButtonDefaults.tonalToggleButtonColors(),
                        shapes = if (index == 0) {
                            ButtonGroupDefaults.connectedLeadingButtonShapes()
                        } else {
                            ButtonGroupDefaults.connectedTrailingButtonShapes()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .semantics { role = Role.RadioButton }
                            .testTag(
                                if (system == MeasurementSystem.METRIC) {
                                    "utilities_unit_metric"
                                } else {
                                    "utilities_unit_imperial"
                                }
                            )
                    ) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

        // 1. BMI Calculator Card
        Surface(
                shape = RoundedCornerShape(26.dp),
                color = colors.surfaceContainerLow,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .testTag("bmi_calculator_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    Text(
                        text = stringResource(R.string.bmi_calculator_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = stringResource(R.string.bmi_calculator_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )

                    if (unitSystem == MeasurementSystem.METRIC) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                        ) {
                            OutlinedTextField(
                                value = bmiHeightCmText,
                                onValueChange = { bmiHeightCmText = filterDecimalInput(it) },
                                label = { Text("Height (cm)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bmi_height_cm_input")
                            )
                            OutlinedTextField(
                                value = bmiWeightKgText,
                                onValueChange = { bmiWeightKgText = filterDecimalInput(it) },
                                label = { Text("Weight (kg)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bmi_weight_kg_input")
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                        ) {
                            OutlinedTextField(
                                value = bmiHeightFeetText,
                                onValueChange = { bmiHeightFeetText = filterDigitsInput(it) },
                                label = { Text("Feet") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bmi_height_ft_input")
                            )
                            OutlinedTextField(
                                value = bmiHeightInchesText,
                                onValueChange = { bmiHeightInchesText = filterDecimalInput(it) },
                                label = { Text("Inches") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bmi_height_in_input")
                            )
                            OutlinedTextField(
                                value = bmiWeightLbsText,
                                onValueChange = { bmiWeightLbsText = filterDecimalInput(it) },
                                label = { Text("Weight (lbs)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .testTag("bmi_weight_lbs_input")
                            )
                        }
                    }

                    val categoryTint: (BmiCategory) -> Pair<Color, Color> = { cat ->
                        when (cat) {
                            BmiCategory.UNDERWEIGHT -> semantics.infoContainer to semantics.onInfoContainer
                            BmiCategory.NORMAL -> semantics.positiveContainer to semantics.onPositiveContainer
                            BmiCategory.OVERWEIGHT -> semantics.cautionContainer to semantics.onCautionContainer
                            BmiCategory.OBESITY -> colors.errorContainer to colors.onErrorContainer
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .auroraMeshBackground(
                                accentA = colors.primary,
                                accentB = semantics.positive,
                                accentC = semantics.infoContainer,
                                shape = RoundedCornerShape(20.dp),
                                active = bmiResult != null,
                                intensity = 0.28f,
                                animationBudget = animationBudget
                            )
                            .padding(HealthSpacing.Lg)
                    ) {
                        if (bmiResult != null) {
                            val (badgeBg, badgeFg) = categoryTint(bmiResult.category)
                            Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "Estimated Body Mass Index",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.onSurfaceVariant
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.1f", bmiResult.bmi),
                                            style = MaterialTheme.typography.displaySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.onSurface,
                                            modifier = Modifier.testTag("bmi_result_value")
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = badgeBg,
                                        contentColor = badgeFg,
                                        modifier = Modifier.testTag("bmi_category_badge")
                                    ) {
                                        Text(
                                            text = bmiResult.category.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${bmiResult.category.summary} (${bmiResult.normalizedHeightCm} cm · ${bmiResult.normalizedWeightKg} kg)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        } else {
                            Text(
                                text = "Enter valid adult height (50–280 cm) and weight (15–400 kg) to calculate Body Mass Index.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.testTag("bmi_invalid_prompt")
                            )
                        }
                    }

                    // Standard WHO Category Bands
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceContainerLowest.copy(alpha = 0.72f))
                            .padding(HealthSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Standard Category Bands",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        BmiCategory.entries.forEach { category ->
                            val isActive = bmiResult?.category == category
                            val (bandBg, bandFg) = categoryTint(category)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isActive) bandBg.copy(alpha = 0.65f) else Color.Transparent)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("bmi_band_${category.name.lowercase(Locale.US)}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = category.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isActive) bandFg else colors.onSurface
                                )
                                Text(
                                    text = category.rangeLabel,
                                    style = TabularMonoStyle,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isActive) bandFg else colors.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.bmi_non_diagnostic_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.testTag("bmi_disclaimer")
                    )
                }
            }

        // 2. Calorie Calculator Card
        Surface(
                shape = RoundedCornerShape(26.dp),
                color = colors.surfaceContainerLow,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .testTag("calorie_calculator_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    Text(
                        text = stringResource(R.string.calorie_calculator_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = stringResource(R.string.calorie_calculator_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )

                    // Age & Sex row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = calAgeText,
                            onValueChange = { calAgeText = filterDigitsInput(it) },
                            label = { Text("Age (yrs)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("calorie_age_input")
                        )
                        Row(
                            modifier = Modifier.weight(1.3f),
                            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                        ) {
                            BiologicalSex.entries.forEachIndexed { idx, sex ->
                                ToggleButton(
                                    checked = calSex == sex,
                                    onCheckedChange = {
                                        HealthHaptics.selectionTick(view, hapticsEnabled)
                                        calSex = sex
                                    },
                                    colors = ToggleButtonDefaults.tonalToggleButtonColors(),
                                    shapes = if (idx == 0) {
                                        ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    } else {
                                        ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = HealthSpacing.TouchTarget)
                                        .semantics { role = Role.RadioButton }
                                        .testTag("calorie_sex_${sex.name.lowercase(Locale.US)}")
                                ) {
                                    Text(sex.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    // Height & Weight inputs
                    if (unitSystem == MeasurementSystem.METRIC) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                        ) {
                            OutlinedTextField(
                                value = calHeightCmText,
                                onValueChange = { calHeightCmText = filterDecimalInput(it) },
                                label = { Text("Height (cm)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calorie_height_cm_input")
                            )
                            OutlinedTextField(
                                value = calWeightKgText,
                                onValueChange = { calWeightKgText = filterDecimalInput(it) },
                                label = { Text("Weight (kg)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calorie_weight_kg_input")
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                        ) {
                            OutlinedTextField(
                                value = calHeightFeetText,
                                onValueChange = { calHeightFeetText = filterDigitsInput(it) },
                                label = { Text("Feet") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calorie_height_ft_input")
                            )
                            OutlinedTextField(
                                value = calHeightInchesText,
                                onValueChange = { calHeightInchesText = filterDecimalInput(it) },
                                label = { Text("Inches") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calorie_height_in_input")
                            )
                            OutlinedTextField(
                                value = calWeightLbsText,
                                onValueChange = { calWeightLbsText = filterDecimalInput(it) },
                                label = { Text("Weight (lbs)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .testTag("calorie_weight_lbs_input")
                            )
                        }
                    }

                    // Activity Level selector
                    Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)) {
                        Text(
                            text = "Activity Level",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            CalorieActivityLevel.entries.forEach { level ->
                                val selected = calActivity == level
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = HealthSpacing.TouchTarget)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) colors.secondaryContainer else colors.surfaceContainerLowest.copy(alpha = 0.72f)
                                        )
                                        .border(
                                            width = if (selected) 1.dp else 0.dp,
                                            color = if (selected) colors.secondary else Color.Transparent,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .expressivePress(
                                            animationBudget = animationBudget,
                                            role = Role.RadioButton,
                                            onClick = {
                                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                                calActivity = level
                                            }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("calorie_activity_${level.name.lowercase(Locale.US)}"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = level.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (selected) colors.onSecondaryContainer else colors.onSurface
                                        )
                                        Text(
                                            text = level.shortDescription,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (selected) colors.onSecondaryContainer.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "×${level.multiplier}",
                                        style = TabularMonoStyle,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Estimated Daily Calories Output
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .auroraMeshBackground(
                                accentA = colors.tertiary,
                                accentB = colors.secondary,
                                accentC = semantics.cautionContainer,
                                shape = RoundedCornerShape(20.dp),
                                active = calorieResult != null,
                                intensity = 0.28f,
                                animationBudget = animationBudget
                            )
                            .padding(HealthSpacing.Lg)
                    ) {
                        if (calorieResult != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                                Text(
                                    text = "Estimated Daily Calories",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant
                                )
                                Text(
                                    text = "${intFormat.format(calorieResult.maintenanceCalories)} kcal / day",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface,
                                    modifier = Modifier.testTag("calorie_result_value")
                                )
                                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.35f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    CalorieSubMetric(
                                        label = "Basal (BMR)",
                                        value = "${intFormat.format(calorieResult.bmrCalories)} kcal"
                                    )
                                    CalorieSubMetric(
                                        label = "Light deficit",
                                        value = "${intFormat.format(calorieResult.mildDeficitCalories)} kcal"
                                    )
                                    CalorieSubMetric(
                                        label = "Light surplus",
                                        value = "${intFormat.format(calorieResult.mildSurplusCalories)} kcal"
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Enter valid adult age (13–110), height, and weight to estimate daily calorie needs.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.testTag("calorie_invalid_prompt")
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.calorie_non_medical_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.testTag("calorie_disclaimer")
                    )
                }
            }
    }
}

@Composable
private fun CalorieSubMetric(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant
        )
        Text(
            text = value,
            style = TabularMonoStyle,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
    }
}

private fun filterDigitsInput(raw: String): String =
    raw.filter { it.isDigit() }.take(4)

private fun filterDecimalInput(raw: String): String {
    val cleaned = buildString {
        var dotSeen = false
        for (ch in raw) {
            when {
                ch.isDigit() -> append(ch)
                ch == '.' && !dotSeen -> {
                    dotSeen = true
                    append(ch)
                }
            }
        }
    }
    return cleaned.take(6)
}
