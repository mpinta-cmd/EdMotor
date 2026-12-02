package com.example.edmotor.online

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Botón redondo flotante del carrito.
 *
 * Aparece con una animación de escala solo cuando el carrito tiene unidades,
 * muestra la cantidad en una burbuja y da un pequeño "salto" cada vez que
 * se agrega o se quita un repuesto.
 */
@Composable
internal fun OnlineCartFab(
    visible: Boolean,
    cartCount: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = scaleIn(
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        ) + fadeIn(),
        exit = scaleOut(targetScale = 0.6f) + fadeOut()
    ) {
        val bump = remember { Animatable(1f) }
        LaunchedEffect(cartCount) {
            if (cartCount > 0) {
                bump.snapTo(1.14f)
                bump.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                )
            }
        }

        val colors = MaterialTheme.colorScheme
        val label = when (cartCount) {
            1L -> "Abrir carrito, 1 unidad"
            else -> "Abrir carrito, $cartCount unidades"
        }

        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = bump.value
                scaleY = bump.value
            }
        ) {
            FloatingActionButton(
                onClick = onClick,
                shape = CircleShape,
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 8.dp,
                    pressedElevation = 4.dp
                ),
                modifier = Modifier
                    .size(62.dp)
                    .semantics { contentDescription = label }
            ) {
                Icon(
                    Icons.Filled.ShoppingCart,
                    contentDescription = null,
                    modifier = Modifier.size(27.dp)
                )
            }

            Surface(
                shape = CircleShape,
                color = colors.error,
                contentColor = colors.onError,
                border = BorderStroke(2.dp, colors.surface),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
            ) {
                Box(
                    modifier = Modifier.size(if (cartCount > 9) 26.dp else 22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (cartCount > 99) "99+" else cartCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
