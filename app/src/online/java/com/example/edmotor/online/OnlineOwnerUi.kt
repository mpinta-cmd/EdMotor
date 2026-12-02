package com.example.edmotor.online

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edmotor.ui.components.edMotorStatusColors
import com.example.edmotor.ui.components.EdMotorStatusTone
import com.example.edmotor.ui.theme.AzulNitro
import com.example.edmotor.ui.theme.AzulNitroOscuro
import com.example.edmotor.ui.theme.EdMotorHeroNavy

/** Etiqueta sobre la foto del repuesto con el estado del stock (verde, ámbar o rojo). */
@Composable
internal fun OwnerStockBadge(stock: Int, modifier: Modifier = Modifier) {
    val (tone, label) = when {
        stock <= 0 -> EdMotorStatusTone.ERROR to "Agotado"
        stock <= 3 -> EdMotorStatusTone.WARNING to "Stock bajo"
        else -> EdMotorStatusTone.SUCCESS to "En stock"
    }
    val (container, foreground) = edMotorStatusColors(tone)
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = container.copy(alpha = .94f),
        contentColor = foreground
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).background(foreground, CircleShape))
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}

/** Control tipo píldora para subir o bajar existencias desde la tarjeta del inventario. */
@Composable
internal fun OwnerInventoryStepper(
    name: String,
    stock: Int,
    canAdd: Boolean,
    canRemove: Boolean,
    onAdd: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = colors.surfaceContainerHighest,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRemove()
                },
                enabled = canRemove,
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colors.surface,
                    contentColor = colors.onSurface
                )
            ) {
                Icon(Icons.Outlined.Remove, contentDescription = "Disminuir stock de $name", modifier = Modifier.size(20.dp))
            }
            Column(
                modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = "Existencias: $stock" },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    stock.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (stock <= 0) colors.error else colors.onSurface,
                    maxLines = 1
                )
                Text(
                    if (stock == 1) "unidad" else "unidades",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAdd()
                },
                enabled = canAdd,
                modifier = Modifier.size(40.dp),
                shape = CircleShape
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Aumentar stock de $name", modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Botón flotante del inventario: se muestra extendido arriba y se encoge a "+" al bajar. */
@Composable
internal fun OwnerAddProductFab(
    visible: Boolean,
    expanded: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = scaleIn() + fadeIn(),
        exit = scaleOut() + fadeOut()
    ) {
        ExtendedFloatingActionButton(
            text = { Text("Agregar repuesto", fontWeight = FontWeight.SemiBold) },
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            onClick = { if (enabled) onClick() },
            expanded = expanded,
            shape = CircleShape,
            containerColor = if (enabled) colors.primary else colors.surfaceContainerHighest,
            contentColor = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
            modifier = Modifier.heightIn(min = 60.dp)
        )
    }
}

/** Portada del panel "Taller" con el conteo de clientes y vehículos. */
@Composable
internal fun OwnerWorkshopHeader(
    title: String,
    subtitle: String,
    stats: List<Pair<String, String>>,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    OwnerHeroCard(
        title = title,
        subtitle = subtitle,
        stats = stats,
        icon = icon,
        modifier = modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 10.dp)
    )
}

/** Tarjeta azul degradada del dueño: icono, título, subtítulo y hasta tres cifras. */
@Composable
internal fun OwnerHeroCard(
    title: String,
    subtitle: String,
    stats: List<Pair<String, String>>,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = EdMotorHeroNavy,
        contentColor = Color.White
    ) {
        Box(Modifier.background(Brush.linearGradient(listOf(EdMotorHeroNavy, AzulNitroOscuro, AzulNitro)))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            title,
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = .8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (stats.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        stats.forEach { (value, label) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = .12f),
                                contentColor = Color.White,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = .18f))
                            ) {
                                Column(
                                    Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
                                        .semantics(mergeDescendants = true) {},
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = .8f),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Encabezado de cada cliente en el panel del taller: inicial, nombre y cuántos vehículos tiene. */
@Composable
internal fun OwnerClientHeader(name: String, vehicleCount: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val initials = name.split(" ").filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.first().uppercase() }.ifBlank { "C" }
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).background(Brush.linearGradient(listOf(AzulNitro, AzulNitroOscuro)), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(initials, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (vehicleCount == 1) "1 vehículo registrado" else "$vehicleCount vehículos registrados",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant
            )
        }
    }
}
