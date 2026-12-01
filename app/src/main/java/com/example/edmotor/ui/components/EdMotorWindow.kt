package com.example.edmotor.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

@Composable
internal fun isEdMotorWideWindow(): Boolean {
    val window = LocalConfiguration.current
    return window.screenWidthDp >= 600 && window.screenWidthDp > window.screenHeightDp
}
