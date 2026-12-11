
package com.cosmotrinity.cosmonavigator.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = CosmicPrimary,
    secondary = CosmicSecondary,
    tertiary = CosmicAccent,
    background = CosmicBackground,
    surface = CosmicSurface,
    surfaceVariant = CosmicSurfaceVariant,
    onPrimary = Color.White,
    onBackground = CosmicTextPrimary,
    onSurface = CosmicTextPrimary,
    onSurfaceVariant = CosmicTextSecondary
)

@Composable
fun CosmoNavigatorTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    // Always use Dark Mode, regardless of system settings.
    val colorScheme = DarkColorScheme

    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity

            activity?.window?.let { window ->

                // Dark navy system bars
                window.statusBarColor =
                    Color(0xFF0B1020).toArgb()

                window.navigationBarColor =
                    Color(0xFF0B1020).toArgb()

                // Keep system icons white and visible
                WindowCompat.getInsetsController(
                    window,
                    view
                ).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
