package com.example.edmotor.online

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import kotlin.math.roundToInt

@Composable
internal fun OnlineCatalogSlidingBar(
    hiddenFraction: State<Float>,
    atTop: Boolean,
    onExpandedHeightChanged: (Int) -> Unit,
    content: @Composable () -> Unit
) {
    val accessibilityHidden by remember(hiddenFraction) {
        derivedStateOf { hiddenFraction.value >= 0.98f }
    }
    val semantics = if (accessibilityHidden) {
        Modifier.clearAndSetSemantics { hideFromAccessibility() }
    } else {
        Modifier
    }
    val insets = if (atTop) Modifier else Modifier.navigationBarsPadding()
    Layout(
        content = { Box(Modifier.onSizeChanged { onExpandedHeightChanged(it.height) }) { content() } },
        modifier = insets.clipToBounds().then(semantics)
    ) { measurables, constraints ->
        val bar = measurables.single().measure(constraints.copy(minHeight = 0))
        val fraction = hiddenFraction.value.coerceIn(0f, 1f)
        val visibleHeight = (bar.height * (1f - fraction)).roundToInt()
        val visibleWidth = if (visibleHeight == 0) constraints.minWidth else bar.width
        layout(visibleWidth, visibleHeight) {
            if (visibleHeight > 0) {
                val offsetY = if (atTop) visibleHeight - bar.height else 0
                bar.placeRelativeWithLayer(0, offsetY) { alpha = 1f - fraction * 0.25f }
            }
        }
    }
}
