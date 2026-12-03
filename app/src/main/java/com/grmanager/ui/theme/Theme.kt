package com.grmanager.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GrBackground = Color(0xFF111214)
val GrSurface = Color(0xFF1C1E21)
val GrSurfaceVariant = Color(0xFF26292E)
val GrAmber = Color(0xFFF59E0B)
val GrOnPrimary = Color(0xFF111214)
val GrTextPrimary = Color(0xFFF3F4F6)
val GrTextSecondary = Color(0xFF9CA3AF)
val GrError = Color(0xFFEF4444)

private val GrDarkColorScheme = darkColorScheme(
    primary = GrAmber,
    onPrimary = GrOnPrimary,
    secondary = GrAmber,
    onSecondary = GrOnPrimary,
    background = GrBackground,
    onBackground = GrTextPrimary,
    surface = GrSurface,
    onSurface = GrTextPrimary,
    surfaceVariant = GrSurfaceVariant,
    onSurfaceVariant = GrTextSecondary,
    error = GrError,
    onError = Color.White
)

@Composable
fun GrManagerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GrDarkColorScheme,
        typography = Typography(),
        content = content
    )
}
