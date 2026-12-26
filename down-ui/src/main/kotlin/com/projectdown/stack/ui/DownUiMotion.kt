@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.projectdown.stack.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Transitions driven directly by the official Material 3 Expressive [MotionScheme.expressive],
 * while honoring Project Down's [AnimationBudget] from `:down-optimizer`.
 */
object DownMotion {
    const val PRESS_SCALE_TARGET = 0.965f

    private val expressiveScheme: MotionScheme = MotionScheme.expressive()

    fun <S> sectionTransform(
        budget: AnimationBudget,
        forward: Boolean = true
    ): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(110)) togetherWith fadeOut(tween(90))
        AnimationBudget.FULL -> {
            val shift: (Int) -> Int = { if (forward) it / 16 else -it / 16 }
            (fadeIn(expressiveScheme.defaultEffectsSpec()) +
                scaleIn(
                    initialScale = 0.975f,
                    animationSpec = expressiveScheme.defaultSpatialSpec()
                ) +
                slideInHorizontally(
                    animationSpec = expressiveScheme.defaultSpatialSpec(),
                    initialOffsetX = shift
                )) togetherWith
                (fadeOut(expressiveScheme.fastEffectsSpec()) +
                    scaleOut(targetScale = 0.985f, animationSpec = expressiveScheme.fastSpatialSpec()))
        }
    }

    fun <S> workspaceTransform(
        budget: AnimationBudget,
        forward: Boolean = true
    ): ContentTransform = sectionTransform<S>(budget = budget, forward = forward)

    fun topLevelTransform(
        budget: AnimationBudget,
        scope: AnimatedContentTransitionScope<Int>
    ): ContentTransform = sectionTransform<Int>(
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
            (fadeIn(expressiveScheme.defaultEffectsSpec()) +
                slideInHorizontally(expressiveScheme.fastSpatialSpec(), enterShift)) togetherWith
                (fadeOut(expressiveScheme.fastEffectsSpec()) +
                    slideOutHorizontally(expressiveScheme.fastSpatialSpec(), exitShift))
        }
    }

    fun titleTransform(budget: AnimationBudget): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(90)) togetherWith fadeOut(tween(80))
        AnimationBudget.FULL ->
            (fadeIn(expressiveScheme.fastEffectsSpec()) +
                slideInVertically(expressiveScheme.fastSpatialSpec()) { it / 5 }) togetherWith
                (fadeOut(expressiveScheme.fastEffectsSpec()) +
                    slideOutVertically(expressiveScheme.fastSpatialSpec()) { -it / 5 })
    }

    fun <T> fastSpatialSpec() = expressiveScheme.fastSpatialSpec<T>()
    fun <T> defaultSpatialSpec() = expressiveScheme.defaultSpatialSpec<T>()
    fun <T> fastEffectsSpec() = expressiveScheme.fastEffectsSpec<T>()
    fun <T> defaultEffectsSpec() = expressiveScheme.defaultEffectsSpec<T>()
    fun <T> pressSpring() = expressiveScheme.fastSpatialSpec<T>()
}
