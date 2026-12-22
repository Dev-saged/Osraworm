// compose-ui-motion-managed
package com.example.app.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

fun Modifier.staggeredEntrance(index: Int, enabled: Boolean = true): Modifier = composed {
    val motion = rememberMotionEnabled() && enabled
    val progress = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motion) {
            delay(index.coerceIn(0, MotionSpecs.MaxStaggerItems) * MotionSpecs.StaggerMs.toLong())
            progress.animateTo(1f, MotionSpecs.enter<Float>())
        }
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}
