package com.example.edmotor.online

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.edmotor.model.OrderStatus

internal enum class OrderStepState { DONE, CURRENT, UPCOMING }

internal data class OrderTimelineStep(val label: String, val state: OrderStepState)

internal data class OrderTimeline(val steps: List<OrderTimelineStep>, val hint: String)

/**
 * Pasos visibles del pedido: recibido, listo (o confirmado) y entregado.
 * Un pedido cancelado no tiene línea de tiempo; la tarjeta muestra su estado aparte.
 */
internal fun orderTimeline(status: String, pickup: Boolean): OrderTimeline {
    val received = OrderTimelineStep("Pedido recibido", OrderStepState.DONE)
    val ready = if (pickup) "Listo para recoger" else "Confirmado"
    val delivered = "Entregado"
    return when (status) {
        OrderStatus.PENDING -> OrderTimeline(
            steps = listOf(
                received,
                OrderTimelineStep(if (pickup) "En preparación" else "Por confirmar", OrderStepState.CURRENT),
                OrderTimelineStep(delivered, OrderStepState.UPCOMING)
            ),
            hint = if (pickup) "El taller está preparando tu pedido." else "Esperando la confirmación del taller."
        )
        OrderStatus.CONFIRMED -> OrderTimeline(
            steps = listOf(
                received,
                OrderTimelineStep(ready, OrderStepState.DONE),
                OrderTimelineStep(delivered, OrderStepState.CURRENT)
            ),
            hint = if (pickup) "Ya puedes pasar a recogerlo y pagar en el taller." else "El taller confirmó tu pedido."
        )
        OrderStatus.COMPLETED -> OrderTimeline(
            steps = listOf(
                received,
                OrderTimelineStep(ready, OrderStepState.DONE),
                OrderTimelineStep(delivered, OrderStepState.DONE)
            ),
            hint = "Pedido entregado. ¡Gracias por tu compra!"
        )
        else -> OrderTimeline(
            steps = listOf(
                received,
                OrderTimelineStep("En revisión", OrderStepState.UPCOMING),
                OrderTimelineStep(delivered, OrderStepState.UPCOMING)
            ),
            hint = ""
        )
    }
}

private val NodeSize: Dp = 28.dp
private val LineThickness: Dp = 2.dp

@Composable
internal fun OnlineOrderTimeline(timeline: OrderTimeline, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val summary = timeline.steps.joinToString(". ") { step ->
        val state = when (step.state) {
            OrderStepState.DONE -> "completado"
            OrderStepState.CURRENT -> "en curso"
            OrderStepState.UPCOMING -> "pendiente"
        }
        "${step.label}, $state"
    }
    val description = "Progreso del pedido. $summary." + if (timeline.hint.isBlank()) "" else " ${timeline.hint}"
    val lastIndex = timeline.steps.lastIndex

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth()) {
            timeline.steps.forEachIndexed { index, step ->
                // El segmento de la izquierda se pinta si este paso ya se alcanzó;
                // el de la derecha, solo cuando este paso está completado.
                val leftReached = step.state != OrderStepState.UPCOMING
                val rightDone = step.state == OrderStepState.DONE
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(NodeSize)
                        .drawBehind {
                            val y = size.height / 2f
                            val centerX = size.width / 2f
                            val radius = NodeSize.toPx() / 2f
                            val thickness = LineThickness.toPx()
                            if (index > 0) {
                                drawLine(
                                    color = if (leftReached) colors.primary else colors.outlineVariant,
                                    start = Offset(0f, y),
                                    end = Offset(centerX - radius, y),
                                    strokeWidth = thickness,
                                    cap = StrokeCap.Round
                                )
                            }
                            if (index < lastIndex) {
                                drawLine(
                                    color = if (rightDone) colors.primary else colors.outlineVariant,
                                    start = Offset(centerX + radius, y),
                                    end = Offset(size.width, y),
                                    strokeWidth = thickness,
                                    cap = StrokeCap.Round
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    TimelineNode(step.state)
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            timeline.steps.forEach { step ->
                Text(
                    step.label,
                    modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    color = if (step.state == OrderStepState.UPCOMING) colors.onSurfaceVariant else colors.onSurface,
                    fontWeight = if (step.state == OrderStepState.UPCOMING) FontWeight.Normal else FontWeight.SemiBold
                )
            }
        }
        if (timeline.hint.isNotBlank()) {
            Text(
                timeline.hint,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TimelineNode(state: OrderStepState) {
    val colors = MaterialTheme.colorScheme
    when (state) {
        OrderStepState.DONE -> Box(
            Modifier.size(NodeSize).clip(CircleShape).background(colors.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colors.onPrimary
            )
        }
        OrderStepState.CURRENT -> {
            val pulse = rememberInfiniteTransition(label = "order-step-pulse")
            val scale by pulse.animateFloat(
                initialValue = 1f,
                targetValue = 1.7f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 1600), RepeatMode.Restart),
                label = "order-step-scale"
            )
            val haloAlpha by pulse.animateFloat(
                initialValue = 0.35f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 1600), RepeatMode.Restart),
                label = "order-step-alpha"
            )
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(NodeSize)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = haloAlpha
                        }
                        .clip(CircleShape)
                        .background(colors.primary)
                )
                Box(
                    Modifier
                        .size(NodeSize)
                        .clip(CircleShape)
                        .background(colors.primaryContainer)
                        .border(2.dp, colors.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(colors.primary))
                }
            }
        }
        OrderStepState.UPCOMING -> Box(
            Modifier
                .size(NodeSize)
                .clip(CircleShape)
                .background(colors.surface)
                .border(1.5.dp, colors.outlineVariant, CircleShape)
        )
    }
}
