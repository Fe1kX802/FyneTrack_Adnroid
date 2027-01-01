package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherIconManagerTest {
    @Test
    fun aliasUsesManifestNamespaceNotApplicationId() {
        assertEquals("com.ife1kx.fynetrack.LauncherStable", LauncherIconManager.aliasClassName("Stable"))
        assertEquals("com.ife1kx.fynetrack.LauncherLight", LauncherIconManager.aliasClassName("Light"))
    }

    @Test
    fun automaticModeFollowsSystemTheme() {
        assertEquals("Light", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.AUTOMATIC), false))
        assertEquals("Dark", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.AUTOMATIC), true))
    }

    @Test
    fun explicitModesIgnoreSystemTheme() {
        assertEquals("Light", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.LIGHT), true))
        assertEquals("Dark", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.DARK), false))
    }

    @Test
    fun gradientModeSelectsMatchingAlias() {
        assertEquals("Orange", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.ORANGE), false))
        assertEquals("Blue", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.BLUE), false))
        assertEquals("Purple", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.PURPLE), false))
        assertEquals("Green", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.GREEN), false))
        assertEquals("Pink", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.PINK), false))
        assertEquals("Cyan", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.CYAN), false))
    }

    @Test
    fun solidGradientUsesSystemTheme() {
        assertEquals("Light", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.SOLID), false))
        assertEquals("Dark", LauncherIconManager.resolveAlias(AppSettings(iconColorMode = IconColorMode.GRADIENT, gradientPreset = GradientPreset.SOLID), true))
    }
}
