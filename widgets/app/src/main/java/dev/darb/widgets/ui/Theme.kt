package dev.darb.widgets.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Screen and group colours, One UI's way: a soft page with brighter rounded groups on it. */
data class Surfaces(val page: Color, val group: Color)

val LocalSurfaces = staticCompositionLocalOf { Surfaces(Color(0xFFF4F4F6), Color.White) }

/** The phone's own colours (Material You, which One UI's colour palette sets) and its font. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme: ColorScheme = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(ctx)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    val surfaces = if (dark) Surfaces(scheme.surface, scheme.surfaceContainerHigh)
    else Surfaces(scheme.surfaceContainer, scheme.surfaceContainerLowest)
    androidx.compose.runtime.CompositionLocalProvider(LocalSurfaces provides surfaces) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
