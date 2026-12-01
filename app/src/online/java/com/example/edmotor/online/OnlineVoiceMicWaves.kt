package com.example.edmotor.online

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
internal fun OnlineVoiceMicWaves(level: State<Float>, modifier: Modifier = Modifier) {
    val strength = animateFloatAsState(
        targetValue = level.value.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 360f),
        label = "Voice level"
    )
    val breathing = rememberInfiniteTransition(label = "Listening pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Listening pulse"
    )
    val microphoneColor = MaterialTheme.colorScheme.error

    Canvas(modifier.size(44.dp)) {
        val voice = strength.value.coerceIn(0f, 1f)
        val idle = breathing.value * (1f - voice)
        val radius = size.minDimension / 2f
        val innerRadius = radius * (0.64f + 0.14f * voice + 0.04f * idle)
        val outerRadius = radius * (0.77f + 0.18f * voice + 0.08f * idle)
        val stroke = Stroke(width = 1.dp.toPx())

        drawCircle(
            color = microphoneColor.copy(alpha = 0.08f + 0.09f * voice),
            radius = innerRadius
        )
        drawCircle(
            color = microphoneColor.copy(alpha = 0.28f + 0.23f * voice),
            radius = innerRadius,
            style = stroke
        )
        drawCircle(
            color = microphoneColor.copy(alpha = 0.12f + 0.19f * voice + 0.08f * idle),
            radius = outerRadius,
            style = stroke
        )
    }
}
