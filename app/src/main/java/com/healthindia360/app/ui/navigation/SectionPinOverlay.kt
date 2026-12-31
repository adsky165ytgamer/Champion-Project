package com.healthindia360.app.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.coroutines.launch

/**
 * Coordinates section icon anchor bounds within a host overlay container so a floating
 * pin indicator can spring smoothly between active sections.
 */
@Stable
class SectionPinRegistry {
    var containerOrigin: Offset by mutableStateOf(Offset.Zero)
        private set

    val anchors = mutableStateMapOf<String, Rect>()

    fun updateContainerOrigin(origin: Offset) {
        if (containerOrigin != origin) {
            containerOrigin = origin
        }
    }

    fun updateAnchor(routeId: String, boundsInRoot: Rect) {
        if (anchors[routeId] != boundsInRoot) {
            anchors[routeId] = boundsInRoot
        }
    }

    fun relativeAnchor(routeId: String): Rect? {
        val rect = anchors[routeId] ?: return null
        return rect.translate(-containerOrigin)
    }
}

@Composable
fun rememberSectionPinRegistry(): SectionPinRegistry = remember { SectionPinRegistry() }

fun Modifier.sectionPinAnchor(
    routeId: String,
    registry: SectionPinRegistry
): Modifier = onGloballyPositioned { coords ->
    if (coords.isAttached) {
        registry.updateAnchor(routeId, coords.boundsInRoot())
    }
}

fun Modifier.sectionPinContainer(
    registry: SectionPinRegistry
): Modifier = onGloballyPositioned { coords ->
    if (coords.isAttached) {
        registry.updateContainerOrigin(coords.positionInRoot())
    }
}

/**
 * Floating section pin overlay anchored via [SectionPinRegistry].
 * Hops and springs cleanly between active sections under [AnimationBudget.FULL],
 * throttles under [AnimationBudget.REDUCED], and snaps under [AnimationBudget.NONE].
 */
@Composable
fun DynamicSectionPinOverlay(
    activeRouteId: String,
    registry: SectionPinRegistry,
    animationBudget: AnimationBudget,
    modifier: Modifier = Modifier
) {
    val anchorRect = registry.relativeAnchor(activeRouteId) ?: return
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val badgeSize = 20.dp
    val badgeSizePx = with(density) { badgeSize.toPx() }

    val targetX = (anchorRect.right - badgeSizePx * 0.65f).coerceAtLeast(0f)
    val targetY = (anchorRect.top - badgeSizePx * 0.25f).coerceAtLeast(0f)

    val posSpec = when (animationBudget) {
        AnimationBudget.NONE -> snap<Float>()
        AnimationBudget.REDUCED -> tween(durationMillis = 140)
        AnimationBudget.FULL -> spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        )
    }

    val animatedX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = posSpec,
        label = "sectionPinX"
    )
    val animatedY by animateFloatAsState(
        targetValue = targetY,
        animationSpec = posSpec,
        label = "sectionPinY"
    )

    val hopScale = remember { Animatable(1f) }
    val hopRotation = remember { Animatable(-12f) }

    LaunchedEffect(activeRouteId, animationBudget) {
        when (animationBudget) {
            AnimationBudget.NONE -> {
                hopScale.snapTo(1f)
                hopRotation.snapTo(-12f)
            }
            AnimationBudget.REDUCED -> {
                hopScale.snapTo(1.1f)
                hopRotation.snapTo(-12f)
                hopScale.animateTo(1f, animationSpec = tween(120))
            }
            AnimationBudget.FULL -> {
                hopScale.snapTo(1.28f)
                hopRotation.snapTo(-26f)
                launch {
                    hopScale.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
                hopRotation.animateTo(
                    targetValue = -12f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
        }
    }

    Box(modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = colors.primary,
            contentColor = colors.onPrimary,
            border = BorderStroke(1.5.dp, colors.surfaceContainerLow),
            shadowElevation = 3.dp,
            modifier = Modifier
                .size(badgeSize)
                .graphicsLayer {
                    translationX = animatedX
                    translationY = animatedY
                    scaleX = hopScale.value
                    scaleY = hopScale.value
                    rotationZ = hopRotation.value
                }
                .testTag("dynamic_section_pin_overlay")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_push_pin),
                    contentDescription = "Pinned section",
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}
