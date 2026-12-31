package com.healthindia360.app.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.ui.theme.HealthIndia360Theme
import com.healthindia360.app.ui.theme.HealthSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Per-instance Home-Screen Widget Configurator (`ACTION_APPWIDGET_CONFIGURE`).
 * Supports initial placement configuration as well as launcher re-configuration
 * (`reconfigurable|configuration_optional`) and live preview.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        // If user cancels before tapping Save, return RESULT_CANCELED cleanly.
        val cancelResult = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(Activity.RESULT_CANCELED, cancelResult)

        val resolvedKind = resolveWidgetKindForAppWidgetId(this, appWidgetId)
            ?: WidgetKind.fromKey(intent?.getStringExtra(EXTRA_WIDGET_KIND))

        val store = WidgetConfigStore(this)
        val initialConfig = store.getConfig(appWidgetId, resolvedKind)
        val templateOnly = appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID &&
            intent?.getBooleanExtra(EXTRA_TEMPLATE_MODE, false) == true

        val snapshot = loadExtendedWellnessWidgetSnapshot(this)

        setContent {
            HealthIndia360Theme {
                WidgetConfiguratorScreen(
                    widgetKind = resolvedKind,
                    initialConfig = initialConfig,
                    snapshot = snapshot,
                    isTemplateMode = templateOnly,
                    onCancel = { finish() },
                    onSave = { updated ->
                        store.saveConfig(appWidgetId, updated)
                    },
                    onApplyAndFinish = { updated ->
                        store.saveConfig(appWidgetId, updated)
                        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                            updateSpecificAppWidgetSuspend(applicationContext, appWidgetId)
                            val okIntent = Intent().putExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                appWidgetId
                            )
                            setResult(Activity.RESULT_OK, okIntent)
                        } else {
                            updateAllWellnessWidgetsSuspend(applicationContext)
                            setResult(Activity.RESULT_OK)
                        }
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_WIDGET_KIND = "extra_widget_kind"
        const val EXTRA_TEMPLATE_MODE = "extra_template_mode"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WidgetConfiguratorScreen(
    widgetKind: WidgetKind,
    initialConfig: WidgetStyleConfig,
    snapshot: ExtendedWellnessWidgetSnapshot,
    isTemplateMode: Boolean,
    onCancel: () -> Unit,
    onSave: (WidgetStyleConfig) -> Unit,
    onApplyAndFinish: suspend (WidgetStyleConfig) -> Unit
) {
    var config by remember(initialConfig) { mutableStateOf(initialConfig) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Customize ${widgetKind.displayName}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isTemplateMode) "Default preset for new widgets" else "Applies immediately on Home screen",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Cancel widget customization"
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = { config = WidgetStyleConfig.defaultForKind(widgetKind) },
                        modifier = Modifier.testTag("widget_config_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("Reset")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    Button(
                        onClick = {
                            if (saving) return@Button
                            saving = true
                            onSave(config)
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    onApplyAndFinish(config)
                                }
                            }
                        },
                        enabled = !saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("widget_config_save_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(if (saving) "Applying..." else "Apply to Home Widget")
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Lg)
            ) {
                // Live Widget Preview
                WidgetLivePreviewCard(
                    widgetKind = widgetKind,
                    config = config,
                    snapshot = snapshot
                )

                // Custom Title
                OutlinedTextField(
                    value = config.customTitle,
                    onValueChange = { next ->
                        config = config.copy(customTitle = next.take(28))
                    },
                    label = { Text("Custom widget title (optional)") },
                    placeholder = { Text(widgetKind.displayName) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("widget_config_title_input")
                )

                // Theme Style
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Text(
                        text = "Surface theme",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                    ) {
                        WidgetVisualTheme.entries.forEach { theme ->
                            FilterChip(
                                selected = config.theme == theme,
                                onClick = { config = config.copy(theme = theme) },
                                label = { Text(theme.label) },
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("widget_theme_${theme.key}")
                            )
                        }
                    }
                }

                // Accent Swatches
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Text(
                        text = "Accent color",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                    ) {
                        WidgetAccent.entries.forEach { accent ->
                            val selected = config.accent == accent
                            val swatchColor = Color(accent.lightPrimary)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                    .clickable { config = config.copy(accent = accent) }
                                    .padding(vertical = 10.dp)
                                    .testTag("widget_accent_${accent.key}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .then(
                                            if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "${accent.label} selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = accent.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Corner Shape
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Text(
                        text = "Corner geometry",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                    ) {
                        WidgetCornerStyle.entries.forEach { corner ->
                            FilterChip(
                                selected = config.cornerStyle == corner,
                                onClick = { config = config.copy(cornerStyle = corner) },
                                label = { Text(corner.label) },
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("widget_corner_${corner.key}")
                            )
                        }
                    }
                }

                // Metrics Selection (1..4)
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Text(
                        text = "Visible metrics (${config.metrics.size}/4)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                    ) {
                        WidgetMetricSlot.entries.forEach { slot ->
                            val selected = slot in config.metrics
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val updated = if (selected) {
                                        if (config.metrics.size > 1) config.metrics - slot else config.metrics
                                    } else {
                                        (config.metrics + slot).take(4)
                                    }
                                    config = config.copy(metrics = updated)
                                },
                                label = { Text(slot.label) },
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("widget_metric_${slot.key}")
                            )
                        }
                    }
                }

                // Quick Actions Dock (0..4)
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Text(
                        text = "Action routing & quick controls (${config.quickActions.size}/4)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                    ) {
                        WidgetQuickAction.entries.forEach { quickAction ->
                            val selected = quickAction in config.quickActions
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val updated = if (selected) {
                                        config.quickActions - quickAction
                                    } else {
                                        (config.quickActions + quickAction).take(4)
                                    }
                                    config = config.copy(quickActions = updated)
                                },
                                label = { Text(quickAction.label) },
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("widget_action_${quickAction.key}")
                            )
                        }
                    }
                }

                // Visual Toggles
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    ConfigSwitchRow(
                        title = "Show goal progress bars",
                        checked = config.showProgressBars,
                        onCheckedChange = { config = config.copy(showProgressBars = it) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ConfigSwitchRow(
                        title = "Show interactive action dock",
                        checked = config.showActionDock,
                        onCheckedChange = { config = config.copy(showActionDock = it) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ConfigSwitchRow(
                        title = "Show readiness badge in header",
                        checked = config.showHeaderBadge,
                        onCheckedChange = { config = config.copy(showHeaderBadge = it) }
                    )
                }

                Spacer(modifier = Modifier.height(HealthSpacing.Lg))
            }
        }
    }
}

@Composable
private fun ConfigSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = HealthSpacing.Lg, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun WidgetLivePreviewCard(
    widgetKind: WidgetKind,
    config: WidgetStyleConfig,
    snapshot: ExtendedWellnessWidgetSnapshot,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val accent = config.accent

    val rootBg = when (config.theme) {
        WidgetVisualTheme.DYNAMIC -> scheme.surfaceContainerHigh
        WidgetVisualTheme.AURORA -> if (isDark) Color(0xFF101920) else Color(accent.lightContainer).copy(alpha = 0.55f)
        WidgetVisualTheme.MIDNIGHT -> Color(0xFF0E141B)
        WidgetVisualTheme.CLINICAL -> if (isDark) Color(0xFF161D24) else Color(0xFFF9FBFD)
    }
    val cardBg = when (config.theme) {
        WidgetVisualTheme.DYNAMIC -> scheme.surfaceVariant
        WidgetVisualTheme.AURORA -> if (isDark) Color(0xFF1A2630) else Color.White
        WidgetVisualTheme.MIDNIGHT -> Color(0xFF18222D)
        WidgetVisualTheme.CLINICAL -> if (isDark) Color(0xFF202A34) else Color(0xFFEDF3F8)
    }
    val titleColor = when (config.theme) {
        WidgetVisualTheme.DYNAMIC -> scheme.onSurface
        WidgetVisualTheme.MIDNIGHT -> Color(0xFFF2F6FA)
        else -> if (isDark) Color(0xFFECF3F9) else Color(0xFF111C26)
    }
    val subColor = when (config.theme) {
        WidgetVisualTheme.DYNAMIC -> scheme.onSurfaceVariant
        WidgetVisualTheme.MIDNIGHT -> Color(0xFF9FB2C3)
        else -> if (isDark) Color(0xFFA7BAC9) else Color(0xFF495A69)
    }
    val accentPrimary = if (config.theme == WidgetVisualTheme.DYNAMIC) {
        scheme.primary
    } else if (config.theme == WidgetVisualTheme.MIDNIGHT || isDark) {
        Color(accent.darkPrimary)
    } else {
        Color(accent.lightPrimary)
    }
    val accentContainer = if (config.theme == WidgetVisualTheme.DYNAMIC) {
        scheme.primaryContainer
    } else if (config.theme == WidgetVisualTheme.MIDNIGHT || isDark) {
        Color(accent.darkContainer)
    } else {
        Color(accent.lightContainer)
    }
    val onAccentContainer = if (config.theme == WidgetVisualTheme.DYNAMIC) {
        scheme.onPrimaryContainer
    } else if (config.theme == WidgetVisualTheme.MIDNIGHT || isDark) {
        Color(accent.darkOnContainer)
    } else {
        Color(accent.lightOnContainer)
    }

    Surface(
        shape = RoundedCornerShape(config.cornerStyle.radiusDp.dp),
        color = rootBg,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                1.dp,
                scheme.outlineVariant.copy(alpha = 0.45f),
                RoundedCornerShape(config.cornerStyle.radiusDp.dp)
            )
            .testTag("widget_live_preview_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = config.effectiveTitle(widgetKind.displayName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (config.showHeaderBadge) {
                    Surface(
                        shape = CircleShape,
                        color = accentContainer
                    ) {
                        Text(
                            text = "${snapshot.readinessScore}/100",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = onAccentContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            val previewMetrics = config.metrics.take(4).chunked(2)
            previewMetrics.forEach { rowSlots ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowSlots.forEach { slot ->
                        val info = resolveMetricDisplay(slot, snapshot)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(config.cornerStyle.radiusDp.coerceAtMost(18).dp))
                                .background(cardBg)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = info.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = subColor,
                                maxLines = 1
                            )
                            Text(
                                text = info.primaryValue,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = titleColor,
                                maxLines = 1
                            )
                            if (config.showProgressBars) {
                                LinearProgressIndicator(
                                    progress = { info.progressRatio },
                                    color = accentPrimary,
                                    trackColor = accentContainer.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }
                    }
                }
            }

            if (config.showActionDock && config.quickActions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    config.quickActions.take(4).forEach { action ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(accentContainer)
                                .padding(horizontal = 6.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = action.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = onAccentContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
