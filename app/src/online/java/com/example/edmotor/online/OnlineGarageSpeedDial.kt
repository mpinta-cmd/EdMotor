package com.example.edmotor.online

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Una acción del menú flotante de Mi Garaje. */
internal data class GarageDialAction(
    val label: String,
    val icon: ImageVector,
    val badge: Long = 0,
    val highlighted: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/**
 * Botón redondo "+" de Mi Garaje. Al tocarlo, despliega hacia arriba
 * círculos con las acciones principales de la pestaña, cada uno con su
 * etiqueta, y oscurece el fondo. Tocar fuera, el botón "×" o Atrás lo cierra.
 *
 * Debe ir dentro de un Box que ocupe toda la pantalla de contenido.
 */
@Composable
internal fun GarageSpeedDial(
    actions: List<GarageDialAction>,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 135f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "Garage dial rotation"
    )

    BackHandler(enabled = expanded) { expanded = false }

    Box(modifier.fillMaxSize()) {
        // Fondo oscurecido que cierra el menú al tocarlo.
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Cerrar menú"
                    ) { expanded = false }
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.End
        ) {
            // Las acciones se muestran de arriba hacia abajo; la última queda junto al "+".
            actions.forEachIndexed { index, action ->
                val fromBottom = actions.lastIndex - index
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(tween(160, delayMillis = fromBottom * 35)) +
                        scaleIn(
                            initialScale = 0.4f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) +
                        slideInVertically(tween(220, delayMillis = fromBottom * 35)) { it / 2 },
                    exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.6f) +
                        slideOutVertically(tween(140)) { it / 3 }
                ) {
                    // El espacio va dentro de cada acción para que el "+" no se mueva al cerrar.
                    Box(Modifier.padding(bottom = 14.dp)) {
                        GarageDialItem(action) {
                            expanded = false
                            action.onClick()
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = { expanded = !expanded },
                shape = CircleShape,
                containerColor = if (expanded) colors.surfaceContainerHighest else colors.primary,
                contentColor = if (expanded) colors.onSurface else colors.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp, pressedElevation = 4.dp),
                modifier = Modifier
                    .size(62.dp)
                    .semantics {
                        contentDescription = "Acciones de Mi garaje"
                        stateDescription = if (expanded) "Abierto" else "Cerrado"
                    }
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(30.dp).rotate(rotation)
                )
            }
        }
    }
}

@Composable
private fun GarageDialItem(action: GarageDialAction, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        // El círculo queda centrado bajo el "+" (62 dp) aunque mida 50 dp.
        modifier = Modifier.padding(end = 6.dp)
    ) {
        Surface(
            onClick = onClick,
            enabled = action.enabled,
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
        ) {
            Text(
                action.label,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
        Box {
            Surface(
                onClick = onClick,
                enabled = action.enabled,
                shape = CircleShape,
                color = if (action.highlighted) colors.primary else colors.secondaryContainer,
                contentColor = if (action.highlighted) colors.onPrimary else colors.onSecondaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(50.dp)
                    .semantics { contentDescription = action.label }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(action.icon, contentDescription = null, modifier = Modifier.size(24.dp))
                }
            }
            if (action.badge > 0) {
                Surface(
                    shape = CircleShape,
                    color = colors.error,
                    contentColor = colors.onError,
                    border = BorderStroke(2.dp, colors.surface),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-4).dp)
                ) {
                    Text(
                        if (action.badge > 99) "99+" else action.badge.toString(),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
