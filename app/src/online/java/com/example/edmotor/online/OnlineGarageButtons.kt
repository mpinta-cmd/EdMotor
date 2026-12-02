package com.example.edmotor.online

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class GarageButtonStyle {
    /** Acción principal: fondo azul sólido. */
    PRIMARY,

    /** Acción frecuente: fondo azul suave con borde azul. */
    TONAL,

    /** Acción secundaria o para apagar algo: fondo neutro con borde. */
    NEUTRAL
}

/**
 * Botón de ancho completo para Mi Garaje: fondo, borde, ícono a la izquierda y
 * flecha a la derecha, para que se lea claramente como botón y no como texto.
 */
@Composable
internal fun GarageActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: GarageButtonStyle = GarageButtonStyle.TONAL
) {
    val colors = MaterialTheme.colorScheme
    val (container, content, border) = when (style) {
        GarageButtonStyle.PRIMARY -> Triple(colors.primary, colors.onPrimary, Color.Transparent)
        GarageButtonStyle.TONAL -> Triple(
            colors.primary.copy(alpha = 0.14f),
            colors.primary,
            colors.primary.copy(alpha = 0.55f)
        )
        GarageButtonStyle.NEUTRAL -> Triple(colors.surfaceContainerHigh, colors.onSurface, colors.outline)
    }
    val alpha = if (enabled) 1f else 0.45f
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = container.copy(alpha = container.alpha * alpha),
        contentColor = content.copy(alpha = alpha),
        border = if (border == Color.Transparent) null else BorderStroke(1.dp, border.copy(alpha = border.alpha * alpha)),
        shadowElevation = if (style == GarageButtonStyle.PRIMARY && enabled) 3.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button }
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
