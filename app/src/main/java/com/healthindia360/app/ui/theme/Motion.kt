package com.healthindia360.app.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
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
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Motion helpers tuned for HealthIndia360 (< 240ms transitions) that honor
 * [AnimationBudget] from Project Down Stack (:down-adaptive).
 */
object AppMotion {

    fun topLevelTransform(
        budget: AnimationBudget,
        scope: AnimatedContentTransitionScope<Int>
    ): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(110)) togetherWith fadeOut(tween(90))
        AnimationBudget.FULL -> {
            val from = scope.initialState
            val to = scope.targetState
            when {
                from == 0 && to != 0 -> {
                    // Forward zoom-glide from Bento tile into destination screen
                    (fadeIn(tween(210, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(210, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(210, easing = FastOutSlowInEasing)) { it / 18 }) togetherWith
                        (fadeOut(tween(130)) + scaleOut(targetScale = 0.98f, animationSpec = tween(130)))
                }
                from != 0 && to == 0 -> {
                    // Return glide back to Bento dashboard
                    (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 1.02f, animationSpec = tween(190, easing = FastOutSlowInEasing))) togetherWith
                        (fadeOut(tween(140)) +
                            slideOutVertically(tween(140, easing = FastOutSlowInEasing)) { it / 18 })
                }
                to > from -> {
                    (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { it / 12 }) togetherWith
                        (fadeOut(tween(130)) +
                            slideOutHorizontally(tween(130)) { -it / 14 })
                }
                else -> {
                    (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { -it / 12 }) togetherWith
                        (fadeOut(tween(130)) +
                            slideOutHorizontally(tween(130)) { it / 14 })
                }
            }
        }
    }

    fun subTabTransform(
        budget: AnimationBudget,
        scope: AnimatedContentTransitionScope<Int>
    ): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(90)) togetherWith fadeOut(tween(80))
        AnimationBudget.FULL -> {
            val forward = scope.targetState >= scope.initialState
            val enterShift: (Int) -> Int = { w -> if (forward) w / 8 else -w / 8 }
            val exitShift: (Int) -> Int = { w -> if (forward) -w / 10 else w / 10 }
            (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                slideInHorizontally(tween(180, easing = FastOutSlowInEasing), enterShift)) togetherWith
                (fadeOut(tween(130)) +
                    slideOutHorizontally(tween(130), exitShift))
        }
    }

    fun titleTransform(budget: AnimationBudget): ContentTransform = when (budget) {
        AnimationBudget.NONE -> EnterTransition.None togetherWith ExitTransition.None
        AnimationBudget.REDUCED -> fadeIn(tween(90)) togetherWith fadeOut(tween(80))
        AnimationBudget.FULL -> (fadeIn(tween(160)) + slideInVertically(tween(160)) { it / 4 }) togetherWith
            (fadeOut(tween(110)) + slideOutVertically(tween(110)) { -it / 4 })
    }

    fun <T> pressSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}
