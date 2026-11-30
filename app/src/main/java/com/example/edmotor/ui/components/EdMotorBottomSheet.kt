package com.example.edmotor.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EdMotorBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    dismissEnabled: Boolean = true,
    scrollBody: Boolean = true,
    bodyHorizontalPadding: Dp = 22.dp,
    errorMessage: String? = null,
    centerContent: Boolean = false
) {
    val canDismiss by rememberUpdatedState(dismissEnabled)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || canDismiss }
    )
    val colors = MaterialTheme.colorScheme
    val wideWindow = isEdMotorWideWindow()
    val maximumHeight = (LocalConfiguration.current.screenHeightDp * if (wideWindow) 0.95f else 0.84f).dp
    val sectionSpacing = if (wideWindow) 8.dp else 16.dp
    val outerPadding = if (wideWindow) 16.dp else 22.dp

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = if (wideWindow) 720.dp else BottomSheetDefaults.SheetMaxWidth,
        sheetGesturesEnabled = dismissEnabled,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.surface,
        contentColor = colors.onSurface,
        dragHandle = {
            if (wideWindow) {
                Box(Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 5.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 30.dp, height = 3.dp).background(colors.outline, RoundedCornerShape(2.dp)))
                }
            } else {
                BottomSheetDefaults.DragHandle()
            }
        },
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = dismissEnabled,
            shouldDismissOnClickOutside = dismissEnabled
        )
    ) {
        // Keep the sheet's drag anchors relative to the full window.
        Column(
            Modifier.fillMaxWidth().heightIn(max = maximumHeight).padding(bottom = sectionSpacing),
            verticalArrangement = Arrangement.spacedBy(sectionSpacing)
        ) {
            if (icon != null || title != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = outerPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(
                        12.dp,
                        if (centerContent) Alignment.CenterHorizontally else Alignment.Start
                    )
                ) {
                    if (icon != null) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer
                        ) {
                            Box(Modifier.size(if (wideWindow) 32.dp else 40.dp), contentAlignment = Alignment.Center) { icon() }
                        }
                    }
                    if (title != null) {
                        val titleModifier = if (centerContent) Modifier else Modifier.weight(1f)
                        Box(titleModifier.semantics { heading() }) {
                            ProvideTextStyle(
                                MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = if (centerContent) TextAlign.Center else TextAlign.Unspecified
                                )
                            ) {
                                title()
                            }
                        }
                    }
                }
            }
            if (text != null) {
                val bodyScroll = if (scrollBody) Modifier.verticalScroll(rememberScrollState()) else Modifier
                Box(
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .padding(horizontal = bodyHorizontalPadding).then(bodyScroll)
                ) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium, text)
                    }
                }
            }
            if (dismissButton != null || confirmButton != null || errorMessage != null) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = outerPadding),
                    verticalArrangement = Arrangement.spacedBy(if (wideWindow) 4.dp else 8.dp)
                ) {
                    HorizontalDivider(color = colors.outlineVariant)
                    if (errorMessage != null) {
                        Text(
                            text = errorMessage,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                            color = colors.error,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = if (centerContent) TextAlign.Center else TextAlign.Unspecified
                        )
                    }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            8.dp,
                            if (centerContent) Alignment.CenterHorizontally else Alignment.End
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        dismissButton?.invoke()
                        confirmButton?.invoke()
                    }
                }
            }
        }
    }
}
