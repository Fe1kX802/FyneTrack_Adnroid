package com.ife1kx.fynetrack

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object LauncherIconManager {
    private val aliases = listOf("Stable", "Orange", "Blue", "Purple", "Green", "Pink", "Cyan", "Light", "Dark")

    internal fun usesStableLauncher(manufacturer: String, brand: String): Boolean {
        val identity = "$manufacturer $brand".lowercase()
        return listOf("xiaomi", "redmi", "poco").any(identity::contains)
    }

    internal fun resolveAlias(
        settings: AppSettings,
        systemDark: Boolean,
        manufacturer: String = "",
        brand: String = ""
    ): String {
        if (usesStableLauncher(manufacturer, brand)) return "Stable"
        return when (settings.iconColorMode) {
            IconColorMode.LIGHT -> "Light"
            IconColorMode.DARK -> "Dark"
            IconColorMode.AUTOMATIC -> if (systemDark) "Dark" else "Light"
            IconColorMode.GRADIENT -> if (settings.gradientPreset == GradientPreset.SOLID) {
                if (systemDark) "Dark" else "Light"
            } else {
                settings.gradientPreset.name.lowercase().replaceFirstChar { it.uppercase() }
            }
        }
    }

    // The applicationId is ru.ife1kx.fynetrack, but aliases are declared
    // under the Kotlin namespace. ComponentName needs BOTH distinct values.
    internal fun aliasClassName(alias: String): String = "com.ife1kx.fynetrack.Launcher$alias"

    fun update(context: Context, settings: AppSettings, systemDark: Boolean) {
        val selected = resolveAlias(settings, systemDark, Build.MANUFACTURER, Build.BRAND)
        val packageManager = context.packageManager
        fun component(alias: String) = ComponentName(context.packageName, aliasClassName(alias))
        try {
            // Enable the new alias first. If anything fails, preserve at
            // least one launcher rather than crashing on Activity.onStop.
            packageManager.setComponentEnabledSetting(
                component(selected),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            aliases.filterNot { it == selected }.forEach { alias ->
                packageManager.setComponentEnabledSetting(
                    component(alias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        } catch (error: IllegalArgumentException) {
            DeveloperConsole.record("ERROR", "Launcher", "Could not update launcher alias (${error::class.java.simpleName})")
        } catch (error: SecurityException) {
            DeveloperConsole.record("ERROR", "Launcher", "Launcher alias update rejected")
        }
    }
}
