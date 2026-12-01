package com.example.edmotor.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.edmotor.ui.components.EdMotorBottomSheet
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun OnlineRatingPrompt(
    rating: OnlineRatingItem,
    pendingCount: Int,
    busy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onRate: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val editing = rating.myRating != null
    val deliveryDate = remember(rating.deliveredAtMillis) {
        DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("es-CO"))
            .format(Date(rating.deliveredAtMillis))
    }
    var selected by rememberSaveable(rating.productId, rating.deliveredAtMillis) {
        mutableIntStateOf(rating.myRating ?: 0)
    }

    EdMotorBottomSheet(
        onDismissRequest = onDismiss,
        dismissEnabled = !busy,
        title = { Text(if (editing) "Editar calificación" else "Califica este repuesto") },
        icon = { Icon(Icons.Outlined.StarBorder, contentDescription = null) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(rating.productName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Entregado el $deliveryDate",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (pendingCount > 1) {
                    Text("Te quedan $pendingCount repuestos por calificar.")
                }
                Text("Selecciona de 1 a 5 estrellas.")
                FlowRow(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    for (stars in 1..5) {
                        Box(
                            modifier = Modifier.size(48.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .selectable(
                                    selected = selected == stars,
                                    enabled = !busy,
                                    role = Role.RadioButton,
                                    onClick = { selected = stars }
                                )
                                .semantics {
                                    contentDescription = if (stars == 1) "1 estrella" else "$stars estrellas"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val filled = stars <= selected
                            Icon(
                                if (filled) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = null,
                                tint = if (filled) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onRate(selected) },
                enabled = !busy && selected in 1..5 && selected != rating.myRating
            ) {
                Text(
                    when {
                        busy -> "Guardando…"
                        editing -> "Guardar cambios"
                        else -> "Guardar calificación"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(if (editing) "Cancelar" else "Ahora no") }
        },
        errorMessage = errorMessage
    )
}
