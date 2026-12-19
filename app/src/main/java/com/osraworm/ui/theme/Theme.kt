package com.osraworm.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val OsraGreen = Color(0xFF2E7D5B)
private val OsraGreenDark = Color(0xFF7FC8A9)
private val LightColors = lightColorScheme(primary = OsraGreen, secondary = Color(0xFF44576D))
private val DarkColors = darkColorScheme(primary = OsraGreenDark, secondary = Color(0xFF9BB2C4))

@Composable
fun OsraWormTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
