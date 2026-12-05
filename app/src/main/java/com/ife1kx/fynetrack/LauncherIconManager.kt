package com.ife1kx.fynetrack

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

object LauncherIconManager {
    private val aliases = listOf("Orange", "Blue", "Purple", "Green", "Pink", "Cyan", "Light", "Dark")
    fun update(context: Context, settings: AppSettings, systemDark: Boolean) {
        val name = when (settings.iconColorMode) {
            IconColorMode.LIGHT -> "Light"
            IconColorMode.DARK -> "Dark"
            IconColorMode.AUTOMATIC -> if (systemDark) "Dark" else "Light"
            IconColorMode.GRADIENT -> if (settings.gradientPreset == GradientPreset.SOLID) { if (systemDark) "Dark" else "Light" } else settings.gradientPreset.name.lowercase().replaceFirstChar { it.uppercase() }
        }
        val pm = context.packageManager
        pm.setComponentEnabledSetting(ComponentName(context, "${context.packageName}.Launcher$name"), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        aliases.filterNot { it == name }.forEach { alias ->
            pm.setComponentEnabledSetting(ComponentName(context, "${context.packageName}.Launcher$alias"), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
