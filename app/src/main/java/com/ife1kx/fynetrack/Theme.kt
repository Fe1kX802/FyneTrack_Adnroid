package com.ife1kx.fynetrack

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalFyneDark = staticCompositionLocalOf { false }

private fun color(hex: Long) = Color(hex)

data class Palette(val light: List<Color>, val dark: List<Color>, val accent: Color)
fun palette(preset: GradientPreset) = when (preset) {
    GradientPreset.ORANGE -> Palette(listOf(color(0xFFFFD0A8), color(0xFFFFE1C9), color(0xFFF5E8E2)), listOf(color(0xFF783B1D), color(0xFF3D2A2A), color(0xFF20212A)), color(0xFFE98745))
    GradientPreset.BLUE -> Palette(listOf(color(0xFFB9DFFF), color(0xFFD9E9FF), color(0xFFEEF0F8)), listOf(color(0xFF244E75), color(0xFF27384F), color(0xFF20212A)), color(0xFF5799D5))
    GradientPreset.PURPLE -> Palette(listOf(color(0xFFDCC8FF), color(0xFFEADFFF), color(0xFFF2EAF7)), listOf(color(0xFF563A79), color(0xFF3B304F), color(0xFF20212A)), color(0xFF9974D3))
    GradientPreset.GREEN -> Palette(listOf(color(0xFFBDEAD0), color(0xFFD9F0E0), color(0xFFEDF1E8)), listOf(color(0xFF285E4A), color(0xFF2C403C), color(0xFF20212A)), color(0xFF58A982))
    GradientPreset.PINK -> Palette(listOf(color(0xFFFFC9DA), color(0xFFF7DCE8), color(0xFFF4EAF0)), listOf(color(0xFF713F60), color(0xFF463448), color(0xFF20212A)), color(0xFFD979A0))
    GradientPreset.CYAN -> Palette(listOf(color(0xFFB8EAF0), color(0xFFD8F0F1), color(0xFFEAF0F2)), listOf(color(0xFF245E68), color(0xFF2A414A), color(0xFF20212A)), color(0xFF4EAFB9))
    GradientPreset.SOLID -> Palette(listOf(Color.White), listOf(Color.Black), color(0xFF707070))
}

@Composable
fun FyneTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (theme) { AppTheme.AUTOMATIC -> systemDark; AppTheme.DARK -> true; AppTheme.LIGHT -> false }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalFyneDark provides dark) { MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), content = content) }
}

@Composable
fun FyneBackground(preset: GradientPreset, modifier: Modifier = Modifier) {
    val dark = LocalFyneDark.current
    val colors = if (preset == GradientPreset.SOLID) listOf(if (dark) Color.Black else Color.White) else if (dark) palette(preset).dark else palette(preset).light
    val backgroundModifier = if (preset == GradientPreset.SOLID) modifier.background(colors.first()) else modifier.background(Brush.linearGradient(colors))
    Box(backgroundModifier) {
        if (preset != GradientPreset.SOLID) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 110.dp, y = (-105).dp)
                        .size(260.dp).blur(75.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                        .background(palette(preset).accent.copy(alpha = if (dark) .15f else .20f), CircleShape)
                )
                Box(
                    Modifier.align(Alignment.BottomStart).offset(x = (-100).dp, y = 100.dp)
                        .size(240.dp).blur(85.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                        .background(palette(preset).accent.copy(alpha = if (dark) .12f else .16f), CircleShape)
                )
            }
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color.Transparent,
    elevated: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val dark = LocalFyneDark.current
    // Android approximation of SwiftUI's regularMaterial: a soft translucent
    // surface, a restrained highlight and a thin luminous edge.
    val base = if (dark) Color(0xFF17191F).copy(alpha = .58f) else Color.White.copy(alpha = .48f)
    Box(
        modifier
            .shadow(
                elevation = if (elevated) 18.dp else 0.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) .20f else .075f),
                spotColor = Color.Black.copy(alpha = if (dark) .20f else .075f)
            )
            .clip(shape)
            .background(base.compositeOver(tint.copy(alpha = if (dark) .075f else .045f)), shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) .12f else .52f),
                        Color.White.copy(alpha = if (dark) .045f else .20f),
                        Color.Transparent,
                        Color.Black.copy(alpha = if (dark) .12f else .035f)
                    )
                ),
                shape
            )
            .border(
                0.9.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) .28f else .78f),
                        Color.White.copy(alpha = if (dark) .10f else .34f),
                        Color.White.copy(alpha = if (dark) .06f else .18f)
                    )
                ),
                shape
            ),
        content = content
    )
}
