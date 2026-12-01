package com.example.edmotor.online

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.security.MessageDigest

internal data class OnlineWorkshopMapPreviewState(
    val address: String? = null,
    val image: ByteArray? = null,
    val point: String? = null,
    val loading: Boolean = false,
    val approximate: Boolean = false
)

internal fun OnlineWorkshopMapPreviewState.destinationFor(address: String): String =
    point?.takeIf { this.address == address && !approximate } ?: address

internal fun workshopAddressDigest(address: String): String =
    MessageDigest.getInstance("SHA-256").digest(address.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun verifiedWorkshopMapPoint(value: String?): String? {
    val parts = value?.split(',')?.takeIf { it.size == 2 } ?: return null
    val latitude = parts[0].toDoubleOrNull() ?: return null
    val longitude = parts[1].toDoubleOrNull() ?: return null
    return value.takeIf { latitude in -90.0..90.0 && longitude in -180.0..180.0 }
}

@Composable
internal fun OnlineWorkshopMapPreview(
    address: String,
    preview: OnlineWorkshopMapPreviewState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onLoad: () -> Unit
) {
    var visible by remember(address) { mutableStateOf(false) }
    val current = preview.takeIf { it.address == address }
    val bitmap = remember(current?.image) {
        current?.image?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    val uriHandler = LocalUriHandler.current
    val dark = isSystemInDarkTheme()
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(address, visible) {
        if (visible) onLoad()
    }

    Box(
        modifier.fillMaxWidth().height(176.dp)
            .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                visible = bounds != Rect.Zero && bounds.height >= 64f && bounds.width > 0f
            }
            .clip(MaterialTheme.shapes.medium)
            .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.medium)
            .background(colors.surfaceContainerHighest)
            .clickable(
                onClickLabel = "Abrir ubicación en Google Maps",
                role = Role.Button,
                onClick = onOpen
            )
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Mapa de la ubicación del taller",
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                colorFilter = if (dark) darkMapFilter else null
            )
            Icon(
                Icons.Filled.Place,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center).offset(y = (-14).dp).size(43.dp),
                tint = Color(0xFFE44638)
            )
            Row(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.weight(1f)) {
                    if (current?.approximate == true) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = colors.surface.copy(alpha = 0.96f),
                            contentColor = colors.onSurface
                        ) {
                            Text(
                                "Ubicación aproximada",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = colors.surface.copy(alpha = 0.96f),
                    contentColor = colors.onSurface
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.padding(8.dp).size(18.dp)
                    )
                }
            }
            Text(
                "© OpenStreetMap contributors",
                modifier = Modifier.align(Alignment.BottomEnd)
                    .background(Color(0xE617202D))
                    .clickable(role = Role.Button) {
                        runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(Icons.Filled.Place, contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
                Text(
                    if (current?.loading == true) "Cargando mapa…" else "Abrir en Google Maps",
                    textAlign = TextAlign.Center,
                    color = colors.onSurface,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

private val darkMapFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.64f, 0f, 0f, 0f, 194f,
            0f, -0.64f, 0f, 0f, 204f,
            0f, 0f, -0.64f, 0f, 216f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)
