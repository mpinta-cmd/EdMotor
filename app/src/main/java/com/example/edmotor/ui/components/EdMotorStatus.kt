package com.example.edmotor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class EdMotorStatusTone { SUCCESS, WARNING, INFO, ERROR, NEUTRAL }

@Composable
internal fun edMotorStatusColors(tone: EdMotorStatusTone): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .35f
    return when (tone) {
        EdMotorStatusTone.SUCCESS -> if (dark) {
            Color(0xFF153D34) to Color(0xFF9FE2CB)
        } else {
            Color(0xFFDBF2E8) to Color(0xFF155744)
        }
        EdMotorStatusTone.WARNING -> if (dark) {
            Color(0xFF472F16) to Color(0xFFFFD492)
        } else {
            Color(0xFFFFEFD8) to Color(0xFF754407)
        }
        EdMotorStatusTone.INFO -> colors.primaryContainer to colors.onPrimaryContainer
        EdMotorStatusTone.ERROR -> colors.errorContainer to colors.onErrorContainer
        EdMotorStatusTone.NEUTRAL -> colors.surfaceContainerHigh to colors.onSurfaceVariant
    }
}

@Composable
internal fun EdMotorStatus(
    label: String,
    tone: EdMotorStatusTone,
    modifier: Modifier = Modifier
) {
    val (container, foreground) = edMotorStatusColors(tone)
    Surface(modifier = modifier, shape = CircleShape, color = container, contentColor = foreground) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).background(foreground, CircleShape))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
