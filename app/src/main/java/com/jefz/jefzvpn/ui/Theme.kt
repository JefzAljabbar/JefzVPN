package com.jefz.jefzvpn.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class AppTheme { DARK, LIGHT, GLASS }

val LocalGlass = compositionLocalOf { false }

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF2DD4A7), onPrimary = Color(0xFF00382B),
    primaryContainer = Color(0xFF0E5B4B), onPrimaryContainer = Color(0xFFB7F5E3),
    tertiary = Color(0xFFFFC857),
    background = Color(0xFF0B1210), onBackground = Color(0xFFE2EAE6),
    surface = Color(0xFF111A17), onSurface = Color(0xFFE2EAE6),
    surfaceVariant = Color(0xFF1B2723), onSurfaceVariant = Color(0xFFB4C4BD),
    outline = Color(0xFF7D8F88),
    error = Color(0xFFFF6B6B), errorContainer = Color(0xFF5A1E1E), onErrorContainer = Color(0xFFFFD6D6)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0E7C66), onPrimary = Color.White,
    primaryContainer = Color(0xFFBFF3E2), onPrimaryContainer = Color(0xFF00382B),
    tertiary = Color(0xFF8A5A00),
    background = Color(0xFFF4FAF7), onBackground = Color(0xFF101A17),
    surface = Color.White, onSurface = Color(0xFF101A17),
    surfaceVariant = Color(0xFFDDE8E3), onSurfaceVariant = Color(0xFF3F4F49),
    outline = Color(0xFF6E7F78),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B)
)

// Kaca/air: latar gradasi biru-tosca, permukaan putih transparan. (Blur sungguhan butuh Android 12+.)
private val GlassScheme = darkColorScheme(
    primary = Color(0xFF8FF0FF), onPrimary = Color(0xFF002F38),
    primaryContainer = Color(0x3DFFFFFF), onPrimaryContainer = Color.White,
    tertiary = Color(0xFFFFE08A),
    background = Color.Transparent, onBackground = Color.White,
    surface = Color(0xF2102C42), onSurface = Color.White,
    surfaceVariant = Color(0x24FFFFFF), onSurfaceVariant = Color(0xCCFFFFFF),
    outline = Color(0x99FFFFFF),
    error = Color(0xFFFF9A9A), errorContainer = Color(0x55FF5C5C), onErrorContainer = Color.White
)

@Composable
fun JefzTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val scheme = when (theme) {
        AppTheme.DARK -> DarkScheme
        AppTheme.LIGHT -> LightScheme
        AppTheme.GLASS -> GlassScheme
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        window.statusBarColor = if (theme == AppTheme.GLASS) 0xFF071B2E.toInt() else scheme.background.toArgb()
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = theme == AppTheme.LIGHT
    }
    val bg = if (theme == AppTheme.GLASS) {
        Modifier
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF071B2E), Color(0xFF0B4F6C), Color(0xFF14808F), Color(0xFF0A3558))
                )
            )
            .drawBehind {
                val r = size.width * 0.9f
                val a = Offset(size.width * 0.1f, size.height * 0.12f)
                val b = Offset(size.width * 0.9f, size.height * 0.85f)
                drawCircle(Brush.radialGradient(listOf(Color(0x5547E3FF), Color.Transparent), a, r), r, a)
                drawCircle(Brush.radialGradient(listOf(Color(0x4430C9B5), Color.Transparent), b, r), r, b)
            }
    } else {
        Modifier.background(scheme.background)
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalGlass provides (theme == AppTheme.GLASS)) {
            Box(Modifier.fillMaxSize().then(bg)) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                    contentColor = scheme.onBackground,
                    content = content
                )
            }
        }
    }
}
