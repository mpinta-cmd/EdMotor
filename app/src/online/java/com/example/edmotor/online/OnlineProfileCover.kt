package com.example.edmotor.online

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.edmotor.ui.theme.AzulNitro
import com.example.edmotor.ui.theme.AzulNitroClaro
import com.example.edmotor.ui.theme.AzulNitroOscuro
import com.example.edmotor.ui.theme.EdMotorHeroAmber
import com.example.edmotor.ui.theme.EdMotorHeroNavy

@Composable
internal fun OnlineProfileCover(
    displayName: String,
    avatar: ByteArray?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    birthday: Boolean = false,
    avatarContentDescription: String? = null,
    cover: ByteArray? = null,
    onAvatarClick: (() -> Unit)? = null,
    avatarActionLabel: String = "Cambiar foto de perfil",
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val panelColor = colors.surfaceContainerLow
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = panelColor,
        contentColor = colors.onSurface
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(174.dp), contentAlignment = Alignment.BottomCenter) {
                ProfileCoverArtwork(
                    cover = cover,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(122.dp)
                )
                Box(
                    Modifier.size(102.dp).background(panelColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    val avatarLabel = avatarContentDescription?.takeIf { avatar != null }
                    OnlineProfileAvatar(
                        displayName = displayName,
                        avatar = avatar,
                        modifier = Modifier.size(92.dp).then(
                            if (avatarLabel == null) Modifier
                            else Modifier.semantics { contentDescription = avatarLabel }
                        ),
                        birthday = birthday
                    )
                    if (onAvatarClick != null) {
                        // Botón de cámara sobre la foto, como en las apps comerciales.
                        Surface(
                            onClick = onAvatarClick,
                            shape = CircleShape,
                            color = colors.primary,
                            contentColor = colors.onPrimary,
                            border = BorderStroke(3.dp, panelColor),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(36.dp)
                                .semantics { contentDescription = avatarActionLabel }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = displayName,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                if (content != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = content
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileCoverArtwork(cover: ByteArray?, modifier: Modifier) {
    val photo = remember(cover) {
        cover?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    Box(
        modifier.clipToBounds()
            .background(Brush.horizontalGradient(listOf(EdMotorHeroNavy, AzulNitroOscuro, AzulNitro)))
    ) {
        if (photo != null) {
            Image(
                bitmap = photo,
                contentDescription = "Portada del perfil",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)))
                )
            )
            return@Box
        }
        Canvas(Modifier.fillMaxSize()) {
            val ribbon = Path().apply {
                moveTo(size.width * 0.55f, size.height)
                lineTo(size.width * 0.84f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width * 0.72f, size.height)
                close()
            }
            drawPath(ribbon, AzulNitroClaro.copy(alpha = 0.16f))
            for (index in 0..2) {
                val inset = index * size.height * 0.11f
                val line = Path().apply {
                    moveTo(-size.width * 0.04f, size.height * 0.85f + inset)
                    lineTo(size.width * 0.23f, size.height * 0.85f + inset)
                    lineTo(size.width * 0.49f, size.height * 0.36f + inset)
                    lineTo(size.width * 0.76f, size.height * 0.36f + inset)
                    lineTo(size.width * 1.05f, -size.height * 0.14f + inset)
                }
                drawPath(
                    path = line,
                    color = if (index == 1) EdMotorHeroAmber.copy(alpha = 0.58f)
                        else AzulNitroClaro.copy(alpha = 0.42f),
                    style = Stroke(width = if (index == 1) 1.5.dp.toPx() else 1.dp.toPx())
                )
            }
        }
    }
}
