package com.kzeo.dtrzmanager.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val KzeoDarkBg = Color(0xFF0B0E14)
val KzeoSurface = Color(0xFF141923)
val KzeoSurfaceVariant = Color(0xFF1E2534)
val KzeoCyan = Color(0xFF00E5FF)
val KzeoAmber = Color(0xFFFFB300)
val KzeoGreen = Color(0xFF00E676)
val KzeoRed = Color(0xFFFF5252)

private val KzeoColorScheme = darkColorScheme(
    primary = KzeoCyan,
    onPrimary = Color(0xFF002026),
    secondary = KzeoAmber,
    onSecondary = Color(0xFF261900),
    tertiary = KzeoGreen,
    background = KzeoDarkBg,
    onBackground = Color(0xFFE6EDF3),
    surface = KzeoSurface,
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = KzeoSurfaceVariant,
    onSurfaceVariant = Color(0xFF9BA7B4)
)

@Composable
fun KzeoDtrzTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KzeoColorScheme,
        content = content
    )
}
