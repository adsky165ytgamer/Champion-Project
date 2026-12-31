package com.healthindia360.app.ui.sections

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.healthindia360.app.data.HomeLayoutEngine
import com.healthindia360.app.data.HomeWidgetId
import com.healthindia360.app.data.HomeWidgetPlacement
import com.healthindia360.app.data.WidgetSizeTier
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.LocalIsDarkTheme
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.projectdown.stack.optimizer.AnimationBudget
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Active gesture preview for dragging or resizing one widget across the Home grid.
 */
private data class ActiveGridGesture(
    val id: HomeWidgetId,
    val isResizing: Boolean,
    val previewCol: Int,
    val previewRow: Int,
    val previewColSpan: Int,
    val previewRowSpan: Int,
    val dragOffsetX: Float = 0f,
    val dragOffsetY: Float = 0f,
    val resizeDeltaX: Float = 0f,
    val resizeDeltaY: Float = 0f
)

/**
 * Responsive 4-column free-form Home widget canvas with:
 * - Long-press (or explicit toggle) Edit Layout mode
 * - Subtle grid slot hints and live snap-target preview rectangle
 * - Smooth drag-and-drop repositioning with automatic collision shifting
 * - Corner resize handle shrinking widgets down to compact 1×1 square tiles up to 4×4
 * - Default-on tactile haptics on edit entry, pickup, cell/span snap, resize, and drop
 */
@Composable
fun HomeWidgetGridCanvas(
    placements: List<HomeWidgetPlacement>,
    editMode: Boolean,
    canHideMore: Boolean,
    animationBudget: AnimationBudget,
    onEnterEditMode: () -> Unit,
    onMoveWidget: (HomeWidgetId, Int, Int) -> Unit,
    onResizeWidget: (HomeWidgetId, Int, Int) -> Unit,
    onHideWidget: (HomeWidgetId) -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = HealthSpacing.Md,
    content: @Composable (placement: HomeWidgetPlacement, sizeTier: WidgetSizeTier, cellWidth: Dp, cellHeight: Dp) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    var activeGesture by remember { mutableStateOf<ActiveGridGesture?>(null) }

    val columns = HomeLayoutEngine.GRID_COLUMNS
    val trailingRows = if (editMode) 2 else 0
    val displayRows = remember(placements, activeGesture, editMode) {
        val base = HomeLayoutEngine.totalRows(placements, extraTrailingRows = trailingRows)
        val previewBottom = activeGesture?.let { it.previewRow + it.previewRowSpan + 1 } ?: 0
        max(base, previewBottom).coerceAtLeast(if (editMode) 4 else 1)
    }

    val dpSpring = if (animationBudget == AnimationBudget.NONE) {
        snap()
    } else {
        spring<Dp>(stiffness = 380f, dampingRatio = 0.84f)
    }
    val floatSpring = if (animationBudget == AnimationBudget.NONE) {
        snap()
    } else {
        spring<Float>(stiffness = 420f, dampingRatio = 0.86f)
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val cellWidth = ((maxWidth - gap * (columns - 1)) / columns).coerceAtLeast(60.dp)
        val cellHeight = if (editMode) {
            cellWidth.coerceIn(100.dp, 118.dp)
        } else {
            cellWidth.coerceIn(82.dp, 114.dp)
        }
        val gapPx = with(density) { gap.toPx() }
        val cellWidthPx = with(density) { cellWidth.toPx() }
        val cellHeightPx = with(density) { cellHeight.toPx() }
        val colStridePx = cellWidthPx + gapPx
        val rowStridePx = cellHeightPx + gapPx
        val totalHeight = cellHeight * displayRows + gap * (displayRows - 1).coerceAtLeast(0)
        val animatedCanvasHeight by animateDpAsState(
            targetValue = totalHeight,
            animationSpec = dpSpring,
            label = "homeGridCanvasHeight"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(animatedCanvasHeight)
                .testTag("home_widget_grid_canvas")
        ) {
            // Subtle background grid slot guides & snap-target preview while editing.
            val gridAlpha by animateFloatAsState(
                targetValue = if (editMode) 1f else 0f,
                animationSpec = floatSpring,
                label = "homeGridHintAlpha"
            )
            if (gridAlpha > 0.01f) {
                val cellOutlineColor = colors.outlineVariant.copy(
                    alpha = (if (isDark) 0.34f else 0.42f) * gridAlpha
                )
                val cellFillColor = colors.surfaceContainerHighest.copy(
                    alpha = (if (isDark) 0.22f else 0.32f) * gridAlpha
                )
                val previewFill = colors.primaryContainer.copy(alpha = (if (isDark) 0.36f else 0.48f) * gridAlpha)
                val previewStroke = colors.primary.copy(alpha = 0.85f * gridAlpha)
                val currentPreview = activeGesture

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val corner = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                    for (r in 0 until displayRows) {
                        for (c in 0 until columns) {
                            val left = c * colStridePx
                            val top = r * rowStridePx
                            drawRoundRect(
                                color = cellFillColor,
                                topLeft = Offset(left, top),
                                size = Size(cellWidthPx, cellHeightPx),
                                cornerRadius = corner
                            )
                            drawRoundRect(
                                color = cellOutlineColor,
                                topLeft = Offset(left, top),
                                size = Size(cellWidthPx, cellHeightPx),
                                cornerRadius = corner,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }

                    if (currentPreview != null) {
                        val pLeft = currentPreview.previewCol * colStridePx
                        val pTop = currentPreview.previewRow * rowStridePx
                        val pWidth = currentPreview.previewColSpan * cellWidthPx +
                            (currentPreview.previewColSpan - 1) * gapPx
                        val pHeight = currentPreview.previewRowSpan * cellHeightPx +
                            (currentPreview.previewRowSpan - 1) * gapPx
                        drawRoundRect(
                            color = previewFill,
                            topLeft = Offset(pLeft, pTop),
                            size = Size(pWidth, pHeight),
                            cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx())
                        )
                        drawRoundRect(
                            color = previewStroke,
                            topLeft = Offset(pLeft, pTop),
                            size = Size(pWidth, pHeight),
                            cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }

            placements.forEach { placement ->
                key(placement.id) {
                    val gesture = activeGesture?.takeIf { it.id == placement.id }
                    val isActive = gesture != null
                    val isResizing = gesture?.isResizing == true
                    val isDragging = gesture != null && !gesture.isResizing

                    val targetCol = gesture?.previewCol ?: placement.col
                    val targetRow = gesture?.previewRow ?: placement.row
                    val targetColSpan = gesture?.previewColSpan ?: placement.colSpan
                    val targetRowSpan = gesture?.previewRowSpan ?: placement.rowSpan

                    val targetX = (cellWidth + gap) * targetCol
                    val targetY = (cellHeight + gap) * targetRow
                    val targetW = cellWidth * targetColSpan + gap * (targetColSpan - 1)
                    val targetH = cellHeight * targetRowSpan + gap * (targetRowSpan - 1)

                    val animatedX by animateDpAsState(
                        targetValue = targetX,
                        animationSpec = dpSpring,
                        label = "widgetX_${placement.id.key}"
                    )
                    val animatedY by animateDpAsState(
                        targetValue = targetY,
                        animationSpec = dpSpring,
                        label = "widgetY_${placement.id.key}"
                    )
                    val animatedW by animateDpAsState(
                        targetValue = targetW,
                        animationSpec = dpSpring,
                        label = "widgetW_${placement.id.key}"
                    )
                    val animatedH by animateDpAsState(
                        targetValue = targetH,
                        animationSpec = dpSpring,
                        label = "widgetH_${placement.id.key}"
                    )

                    val activeScale by animateFloatAsState(
                        targetValue = when {
                            isActive -> 1.03f
                            editMode -> 0.985f
                            else -> 1f
                        },
                        animationSpec = floatSpring,
                        label = "widgetScale_${placement.id.key}"
                    )
                    val activeElevation by animateDpAsState(
                        targetValue = when {
                            isActive -> 16.dp
                            editMode -> 4.dp
                            else -> 0.dp
                        },
                        animationSpec = dpSpring,
                        label = "widgetElevation_${placement.id.key}"
                    )

                    val baseW = if (isResizing) {
                        with(density) {
                            (cellWidthPx * placement.colSpan + gapPx * (placement.colSpan - 1) + gesture.resizeDeltaX)
                                .coerceIn(cellWidthPx, cellWidthPx * columns + gapPx * (columns - 1))
                                .toDp()
                        }
                    } else {
                        animatedW
                    }
                    val baseH = if (isResizing) {
                        with(density) {
                            (cellHeightPx * placement.rowSpan + gapPx * (placement.rowSpan - 1) + gesture.resizeDeltaY)
                                .coerceIn(cellHeightPx, cellHeightPx * placement.id.maxRowSpan + gapPx * (placement.id.maxRowSpan - 1))
                                .toDp()
                        }
                    } else {
                        animatedH
                    }

                    val latestPlacement by rememberUpdatedState(placement)
                    val latestEditMode by rememberUpdatedState(editMode)
                    val latestMove by rememberUpdatedState(onMoveWidget)
                    val latestResize by rememberUpdatedState(onResizeWidget)
                    val latestEnterEdit by rememberUpdatedState(onEnterEditMode)

                    val displayTier = WidgetSizeTier.fromSpan(targetColSpan, targetRowSpan)
                    val cardCorner = if (displayTier == WidgetSizeTier.COMPACT_SQUARE) 22.dp else 24.dp

                    var localDragX by remember(placement.id) { mutableFloatStateOf(0f) }
                    var localDragY by remember(placement.id) { mutableFloatStateOf(0f) }

                    Box(
                        modifier = Modifier
                            .offset {
                                if (isDragging) {
                                    val originX = (placement.col * colStridePx).roundToInt()
                                    val originY = (placement.row * rowStridePx).roundToInt()
                                    IntOffset(
                                        x = (originX + localDragX).roundToInt(),
                                        y = (originY + localDragY).roundToInt()
                                    )
                                } else if (isResizing) {
                                    IntOffset(
                                        x = (placement.col * colStridePx).roundToInt(),
                                        y = (placement.row * rowStridePx).roundToInt()
                                    )
                                } else {
                                    IntOffset(
                                        x = animatedX.roundToPx(),
                                        y = animatedY.roundToPx()
                                    )
                                }
                            }
                            .width(baseW)
                            .height(baseH)
                            .zIndex(if (isActive) 10f else if (editMode) 2f else 0f)
                            .graphicsLayer {
                                scaleX = activeScale
                                scaleY = activeScale
                            }
                            .then(
                                if (activeElevation > 0.dp) {
                                    Modifier.shadow(
                                        elevation = activeElevation,
                                        shape = RoundedCornerShape(cardCorner),
                                        ambientColor = colors.scrim.copy(alpha = 0.24f),
                                        spotColor = colors.primary.copy(alpha = if (isActive) 0.36f else 0.14f)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("home_widget_${placement.id.key}")
                    ) {
                        // Single always-mounted pointerInput so flipping editMode on long-press never cancels the active drag.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(cardCorner))
                                .pointerInput(placement.id) {
                                    awaitEachGesture {
                                        val startedInEditMode = latestEditMode
                                        val initialPass = if (startedInEditMode) PointerEventPass.Initial else PointerEventPass.Main
                                        val down = awaitFirstDown(requireUnconsumed = false, pass = initialPass)
                                        var dragging = false
                                        var dragPointerId = down.id
                                        var committedMove: Triple<HomeWidgetId, Int, Int>? = null
                                        try {
                                            if (startedInEditMode) {
                                                // Block child clicks while in edit mode.
                                                down.consume()
                                                var slopX = 0f
                                                var slopY = 0f
                                                val touchSlop = viewConfiguration.touchSlop
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    val change = event.changes.firstOrNull { it.id == dragPointerId }
                                                        ?: break
                                                    if (!change.pressed) {
                                                        change.consume()
                                                        break
                                                    }
                                                    val delta = change.positionChange()
                                                    if (!dragging) {
                                                        slopX += delta.x
                                                        slopY += delta.y
                                                        if (hypot(slopX, slopY) > touchSlop) {
                                                            dragging = true
                                                            HealthHaptics.selectionTick(view, hapticsEnabled)
                                                            localDragX = slopX
                                                            localDragY = slopY
                                                            val p = latestPlacement
                                                            val nextCol = (p.col + (localDragX / colStridePx).roundToInt())
                                                                .coerceIn(0, columns - p.colSpan)
                                                            val nextRow = (p.row + (localDragY / rowStridePx).roundToInt())
                                                                .coerceAtLeast(0)
                                                            activeGesture = ActiveGridGesture(
                                                                id = p.id,
                                                                isResizing = false,
                                                                previewCol = nextCol,
                                                                previewRow = nextRow,
                                                                previewColSpan = p.colSpan,
                                                                previewRowSpan = p.rowSpan,
                                                                dragOffsetX = localDragX,
                                                                dragOffsetY = localDragY
                                                            )
                                                            change.consume()
                                                        }
                                                    } else {
                                                        val cur = activeGesture
                                                        if (cur != null && cur.id == latestPlacement.id && !cur.isResizing) {
                                                            change.consume()
                                                            localDragX += delta.x
                                                            localDragY += delta.y
                                                            val p = latestPlacement
                                                            val nextCol = (p.col + (localDragX / colStridePx).roundToInt())
                                                                .coerceIn(0, columns - p.colSpan)
                                                            val nextRow = (p.row + (localDragY / rowStridePx).roundToInt())
                                                                .coerceAtLeast(0)
                                                            if (nextCol != cur.previewCol || nextRow != cur.previewRow) {
                                                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                                            }
                                                            activeGesture = cur.copy(
                                                                previewCol = nextCol,
                                                                previewRow = nextRow,
                                                                dragOffsetX = localDragX,
                                                                dragOffsetY = localDragY
                                                            )
                                                        }
                                                    }
                                                }
                                            } else {
                                                val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                                                dragPointerId = longPress.id
                                                dragging = true
                                                longPress.consume()
                                                HealthHaptics.confirm(view, hapticsEnabled)
                                                latestEnterEdit()
                                                localDragX = 0f
                                                localDragY = 0f
                                                val pStart = latestPlacement
                                                activeGesture = ActiveGridGesture(
                                                    id = pStart.id,
                                                    isResizing = false,
                                                    previewCol = pStart.col,
                                                    previewRow = pStart.row,
                                                    previewColSpan = pStart.colSpan,
                                                    previewRowSpan = pStart.rowSpan
                                                )
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    val change = event.changes.firstOrNull { it.id == dragPointerId }
                                                        ?: break
                                                    if (!change.pressed) {
                                                        change.consume()
                                                        break
                                                    }
                                                    val cur = activeGesture
                                                    if (cur != null && cur.id == latestPlacement.id && !cur.isResizing) {
                                                        val delta = change.positionChange()
                                                        if (delta != Offset.Zero) {
                                                            change.consume()
                                                            localDragX += delta.x
                                                            localDragY += delta.y
                                                            val p = latestPlacement
                                                            val nextCol = (p.col + (localDragX / colStridePx).roundToInt())
                                                                .coerceIn(0, columns - p.colSpan)
                                                            val nextRow = (p.row + (localDragY / rowStridePx).roundToInt())
                                                                .coerceAtLeast(0)
                                                            if (nextCol != cur.previewCol || nextRow != cur.previewRow) {
                                                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                                            }
                                                            activeGesture = cur.copy(
                                                                previewCol = nextCol,
                                                                previewRow = nextRow,
                                                                dragOffsetX = localDragX,
                                                                dragOffsetY = localDragY
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (dragging) {
                                                val cur = activeGesture
                                                if (cur != null && cur.id == latestPlacement.id && !cur.isResizing) {
                                                    committedMove = Triple(cur.id, cur.previewCol, cur.previewRow)
                                                }
                                            }
                                        } finally {
                                            if (dragging) {
                                                val cur = activeGesture
                                                if (cur != null && cur.id == latestPlacement.id && !cur.isResizing) {
                                                    activeGesture = null
                                                }
                                                localDragX = 0f
                                                localDragY = 0f
                                            }
                                        }
                                        committedMove?.let { (id, col, row) ->
                                            HealthHaptics.confirm(view, hapticsEnabled)
                                            latestMove(id, col, row)
                                        }
                                    }
                                }
                        ) {
                            content(placement, displayTier, cellWidth, cellHeight)
                        }

                        // Edit-mode overlay: visual tint layer, span badge, hide button, and corner resize handle.
                        if (editMode) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(cardCorner))
                                    .background(
                                        if (isActive) colors.primary.copy(alpha = 0.08f)
                                        else colors.surface.copy(alpha = if (isDark) 0.08f else 0.06f)
                                    )
                            )

                            // Span pill floats above the tile while active to prevent colliding with hide/resize controls on 1×1 widgets.
                            if (isActive || (targetColSpan >= 2 && targetRowSpan >= 1)) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isActive) colors.primary else colors.surfaceContainerHighest.copy(alpha = 0.90f),
                                    contentColor = if (isActive) colors.onPrimary else colors.onSurface,
                                    shadowElevation = 2.dp,
                                    modifier = if (isActive) {
                                        Modifier
                                            .align(Alignment.TopCenter)
                                            .offset(y = (-24).dp)
                                    } else {
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp)
                                    }
                                ) {
                                    Text(
                                        text = "${targetColSpan}×${targetRowSpan}",
                                        style = TabularMonoStyle,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            // Hide widget control (48dp touch target with ripple indication)
                            if (canHideMore) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(HealthSpacing.TouchTarget)
                                        .clip(CircleShape)
                                        .clickable(
                                            role = Role.Button,
                                            onClick = {
                                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                                onHideWidget(placement.id)
                                            }
                                        )
                                        .semantics {
                                            contentDescription = "Hide ${placement.id.title} widget"
                                        }
                                        .testTag("home_widget_hide_${placement.id.key}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(colors.surfaceContainerHighest.copy(alpha = 0.94f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = null,
                                            tint = colors.onSurface,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }

                            // Corner resize handle (48dp draggable touch target)
                            var localResizeX by remember(placement.id) { mutableFloatStateOf(0f) }
                            var localResizeY by remember(placement.id) { mutableFloatStateOf(0f) }
                            val handleColor = if (isResizing) colors.primary else colors.onSurfaceVariant
                            Box(
                                contentAlignment = Alignment.BottomEnd,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(HealthSpacing.TouchTarget)
                                    .pointerInput(placement.id) {
                                        detectDragGestures(
                                            onDragStart = {
                                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                                localResizeX = 0f
                                                localResizeY = 0f
                                                val p = latestPlacement
                                                activeGesture = ActiveGridGesture(
                                                    id = p.id,
                                                    isResizing = true,
                                                    previewCol = p.col,
                                                    previewRow = p.row,
                                                    previewColSpan = p.colSpan,
                                                    previewRowSpan = p.rowSpan
                                                )
                                            },
                                            onDrag = { change, dragAmount ->
                                                val cur = activeGesture ?: return@detectDragGestures
                                                if (cur.id != latestPlacement.id || !cur.isResizing) return@detectDragGestures
                                                change.consume()
                                                localResizeX += dragAmount.x
                                                localResizeY += dragAmount.y
                                                val p = latestPlacement
                                                val maxCols = (columns - p.col).coerceAtLeast(1)
                                                val nextColSpan = (p.colSpan + (localResizeX / colStridePx).roundToInt())
                                                    .coerceIn(p.id.minColSpan, maxCols.coerceAtMost(p.id.maxColSpan))
                                                val nextRowSpan = (p.rowSpan + (localResizeY / rowStridePx).roundToInt())
                                                    .coerceIn(p.id.minRowSpan, p.id.maxRowSpan)
                                                if (nextColSpan != cur.previewColSpan || nextRowSpan != cur.previewRowSpan) {
                                                    HealthHaptics.selectionTick(view, hapticsEnabled)
                                                }
                                                activeGesture = cur.copy(
                                                    previewColSpan = nextColSpan,
                                                    previewRowSpan = nextRowSpan,
                                                    resizeDeltaX = localResizeX,
                                                    resizeDeltaY = localResizeY
                                                )
                                            },
                                            onDragEnd = {
                                                val cur = activeGesture
                                                activeGesture = null
                                                localResizeX = 0f
                                                localResizeY = 0f
                                                if (cur != null && cur.id == latestPlacement.id) {
                                                    HealthHaptics.confirm(view, hapticsEnabled)
                                                    latestResize(cur.id, cur.previewColSpan, cur.previewRowSpan)
                                                }
                                            },
                                            onDragCancel = {
                                                activeGesture = null
                                                localResizeX = 0f
                                                localResizeY = 0f
                                            }
                                        )
                                    }
                                    .semantics {
                                        contentDescription = "Resize ${placement.id.title} widget"
                                    }
                                    .testTag("home_widget_resize_${placement.id.key}")
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp)
                                ) {
                                    val w = size.width
                                    val h = size.height
                                    val r = 10.dp.toPx()
                                    val strokeW = if (isResizing) 4.dp.toPx() else 3.dp.toPx()
                                    val path = Path().apply {
                                        moveTo(w - r, h)
                                        quadraticTo(w, h, w, h - r)
                                    }
                                    drawPath(
                                        path = path,
                                        color = handleColor,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
