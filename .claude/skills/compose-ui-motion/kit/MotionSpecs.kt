// compose-ui-motion-managed
package com.example.app.ui.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

object MotionSpecs {
    const val PressMs = 120
    const val StaggerMs = 40
    const val MaxMs = 500
    const val MaxStaggerItems = 12

    fun <T> enter(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

    fun <T> soft(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessLow)

    fun <T> press(): FiniteAnimationSpec<T> = tween(PressMs)
}
