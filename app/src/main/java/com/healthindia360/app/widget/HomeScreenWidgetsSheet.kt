package com.healthindia360.app.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import com.healthindia360.app.ui.theme.HealthSpacing
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import kotlinx.coroutines.launch

/**
 * In-app Home-Screen Widget Studio allowing users to inspect all 4 resizable Glance widgets,
 * customize presets before adding, and pin widgets directly to the launcher home screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreenWidgetsSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { WidgetConfigStore(context) }
    val snapshot = remember(context) { loadExtendedWellnessWidgetSnapshot(context) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .downSingleSheetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl)
                .testTag("home_widgets_studio_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Home Screen Widgets",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "4 resizable widgets with custom themes, live quick actions & multi-route shortcuts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            WidgetKind.entries.forEach { kind ->
                val cfg = remember(kind) { store.getConfig(AppWidgetManager.INVALID_APPWIDGET_ID, kind) }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("widget_studio_card_${kind.key}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = kind.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = kind.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        WidgetLivePreviewCard(
                            widgetKind = kind,
                            config = cfg,
                            snapshot = snapshot
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cfgIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                                        putExtra(WidgetConfigActivity.EXTRA_WIDGET_KIND, kind.key)
                                        putExtra(WidgetConfigActivity.EXTRA_TEMPLATE_MODE, true)
                                    }
                                    context.startActivity(cfgIntent)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("widget_customize_${kind.key}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Customize")
                            }

                            Button(
                                onClick = {
                                    scope.launch {
                                        val pinned = runCatching {
                                            val manager = GlanceAppWidgetManager(context)
                                            when (kind) {
                                                WidgetKind.CUSTOM_FOCUS -> manager.requestPinGlanceAppWidget(
                                                    receiver = CustomFocusWidgetReceiver::class.java,
                                                    preview = CustomFocusGlanceWidget()
                                                )
                                                WidgetKind.WELLNESS_HUB -> manager.requestPinGlanceAppWidget(
                                                    receiver = HealthSummaryWidgetReceiver::class.java,
                                                    preview = HealthSummaryGlanceWidget()
                                                )
                                                WidgetKind.FITNESS_LIVE -> manager.requestPinGlanceAppWidget(
                                                    receiver = HydrationStepsWidgetReceiver::class.java,
                                                    preview = HydrationStepsGlanceWidget()
                                                )
                                                WidgetKind.CARE_TOOLS -> manager.requestPinGlanceAppWidget(
                                                    receiver = CareToolsWidgetReceiver::class.java,
                                                    preview = CareToolsGlanceWidget()
                                                )
                                            }
                                        }.getOrDefault(false)
                                        statusMessage = if (pinned) {
                                            "Pin prompt sent to your launcher for ${kind.displayName}."
                                        } else {
                                            "Long-press your device home screen and choose Widgets -> HealthIndia360 to place ${kind.displayName}."
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("widget_pin_${kind.key}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Add to Home")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(HealthSpacing.Xs))
        }
    }
}
