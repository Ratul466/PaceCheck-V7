package com.me.focus

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** how long a task or factor must be held to count as done */
const val HOLD_MS = 800

/**
 * A card that fills with green while it is pressed and held. Letting go early drains the fill back
 * and nothing happens; holding for [HOLD_MS] calls [onComplete] once. Buttons inside the card still work normally.
 * Used for both tasks and factor cards.
 */
@Composable
fun HoldSurface(
    holdKey: Any,
    onComplete: () -> Unit,
    baseBorder: Color,
    modifier: Modifier = Modifier,
    hint: String = "Keep holding to mark this done.",
    content: @Composable ColumnScope.() -> Unit
) {
    val pace = LocalPaceColors.current
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val holding by remember { derivedStateOf { fill.value > 0.02f } }
    val finish by rememberUpdatedState(onComplete)
    val fillColor = pace.good.copy(alpha = 0.32f)
    val border by animateColorAsState(if (holding) pace.good else baseBorder, tween(200), label = "holdBorder")

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, border)
    ) {
        Box(
            Modifier.pointerInput(holdKey) {
                detectTapGestures(onPress = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val fillJob = scope.launch {
                        fill.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        finish()
                        fill.animateTo(0f, tween(250))
                    }
                    tryAwaitRelease()
                    // released (or scrolling took over the touch) before the fill finished: drain it back
                    if (fillJob.isActive && fill.value < 1f) {
                        fillJob.cancel()
                        scope.launch { fill.animateTo(0f, tween(220)) }
                    }
                })
            }
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        drawRect(fillColor, size = Size(size.width * fill.value, size.height))
                    }
            )
            Column(Modifier.padding(Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                content()
                if (holding) Caption(hint, pace.good)
            }
        }
    }
}
