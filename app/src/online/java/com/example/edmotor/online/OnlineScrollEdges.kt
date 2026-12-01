package com.example.edmotor.online

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

/**
 * Desvanece los bordes superior e inferior de un contenedor desplazable.
 * Así el contenido que entra o sale de la vista no se corta con una línea dura.
 */
internal fun Modifier.fadingScrollEdges(top: Dp, bottom: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val topFade = top.toPx().coerceIn(0f, size.height / 2f)
        val bottomFade = bottom.toPx().coerceIn(0f, size.height / 2f)
        if (topFade > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = 0f,
                    endY = topFade
                ),
                size = Size(size.width, topFade),
                blendMode = BlendMode.DstIn
            )
        }
        if (bottomFade > 0f) {
            val fadeStart = size.height - bottomFade
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startY = fadeStart,
                    endY = size.height
                ),
                topLeft = Offset(0f, fadeStart),
                size = Size(size.width, bottomFade),
                blendMode = BlendMode.DstIn
            )
        }
    }
