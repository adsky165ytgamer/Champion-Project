package com.healthindia360.app.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Material 3 Expressive motion scheme contract.
 * Spatial springs allow crisp tactile overshoot; effects springs stay critically damped.
 */
@Immutable
data class HealthMotionScheme(
    val fastSpatialDamping: Float = 0.78f,
    val fastSpatialStiffness: Float = 620f,
    val defaultSpatialDamping: Float = 0.80f,
    val defaultSpatialStiffness: Float = 380f,
    val slowSpatialDamping: Float = 0.86f,
    val slowSpatialStiffness: Float = 240f,
    val defaultEffectsStiffness: Float = 420f
) {
    fun <T> fastSpatial() = spring<T>(
        dampingRatio = fastSpatialDamping,
        stiffness = fastSpatialStiffness
    )

    fun <T> defaultSpatial() = spring<T>(
        dampingRatio = defaultSpatialDamping,
        stiffness = defaultSpatialStiffness
    )

    fun <T> slowSpatial() = spring<T>(
        dampingRatio = slowSpatialDamping,
        stiffness = slowSpatialStiffness
    )

    fun <T> defaultEffects() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = defaultEffectsStiffness
    )

    fun sidebarWidthSpring() = spring<Dp>(
        dampingRatio = 0.82f,
        stiffness = 360f
    )

    companion object {
        val Expressive = HealthMotionScheme()
    }
}

val LocalHealthMotionScheme = staticCompositionLocalOf { HealthMotionScheme.Expressive }

/**
 * Transition helpers honoring Project Down Stack's [AnimationBudget].
 */
object AppMotion {

    fun <S> workspaceTransform(
        budget: AnimationBudget,
        forward: Boolean = true
    ): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(110)) togetherWith fadeOut(tween(90))
        AnimationBudget.FULL -> {
            val shift: (Int) -> Int = { if (forward) it / 16 else -it / 16 }
            (fadeIn(HealthMotionScheme.Expressive.defaultEffects()) +
                scaleIn(
                    initialScale = 0.965f,
                    animationSpec = HealthMotionScheme.Expressive.defaultSpatial()
                ) +
                slideInHorizontally(
                    animationSpec = HealthMotionScheme.Expressive.defaultSpatial(),
                    initialOffsetX = shift
                )) togetherWith
                (fadeOut(tween(120)) +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(120)))
        }
    }

    fun topLevelTransform(
        budget: AnimationBudget,
        scope: AnimatedContentTransitionScope<Int>
    ): ContentTransform = workspaceTransform<Int>(
        budget = budget,
        forward = scope.targetState >= scope.initialState
    )

    fun subTabTransform(
        budget: AnimationBudget,
        scope: AnimatedContentTransitionScope<Int>
    ): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(90)) togetherWith fadeOut(tween(80))
        AnimationBudget.FULL -> {
            val forward = scope.targetState >= scope.initialState
            val enterShift: (Int) -> Int = { w -> if (forward) w / 10 else -w / 10 }
            val exitShift: (Int) -> Int = { w -> if (forward) -w / 12 else w / 12 }
            (fadeIn(HealthMotionScheme.Expressive.defaultEffects()) +
                slideInHorizontally(HealthMotionScheme.Expressive.fastSpatial(), enterShift)) togetherWith
                (fadeOut(tween(110)) + slideOutHorizontally(tween(110), exitShift))
        }
    }

    fun titleTransform(budget: AnimationBudget): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(90)) togetherWith fadeOut(tween(80))
        AnimationBudget.FULL ->
            (fadeIn(tween(160)) + slideInVertically(HealthMotionScheme.Expressive.fastSpatial()) { it / 5 }) togetherWith
                (fadeOut(tween(100)) + slideOutVertically(tween(100)) { -it / 5 })
    }

    fun <T> fastSpatialSpec() = HealthMotionScheme.Expressive.fastSpatial<T>()

    fun <T> pressSpring() = HealthMotionScheme.Expressive.fastSpatial<T>()

    const val PRESS_SCALE_TARGET = 0.94f
}
