package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCompatibilityTest {
    @Test
    fun androidApiAndAbiGateTheLocalRuntime() {
        assertFalse(LocalQwenEngine.isSupportedDevice(28, arrayOf("arm64-v8a")))
        assertFalse(LocalQwenEngine.isSupportedDevice(29, arrayOf("armeabi-v7a")))
        assertTrue(LocalQwenEngine.isSupportedDevice(29, arrayOf("arm64-v8a")))
        assertTrue(LocalQwenEngine.isSupportedDevice(33, arrayOf("arm64-v8a", "armeabi-v7a")))
    }

    @Test
    fun redmiNote12sRuntimeRequirementsAreSupported() {
        // Redmi Note 12S: Android 13 / API 33 and 64-bit ARM.
        assertTrue(LocalQwenEngine.isSupportedDevice(33, arrayOf("arm64-v8a")))
        assertEquals(
            "Stable",
            LauncherIconManager.resolveAlias(
                AppSettings(),
                systemDark = false,
                manufacturer = "Xiaomi",
                brand = "Redmi"
            )
        )
    }

    @Test
    fun xiaomiFamilyUsesStableLauncherOnKnownVendorBrands() {
        assertTrue(LauncherIconManager.usesStableLauncher("Xiaomi", "Redmi"))
        assertTrue(LauncherIconManager.usesStableLauncher("Xiaomi", "POCO"))
        assertTrue(LauncherIconManager.usesStableLauncher("POCO", "POCO"))
        assertFalse(LauncherIconManager.usesStableLauncher("samsung", "Samsung"))
        assertFalse(LauncherIconManager.usesStableLauncher("Google", "Pixel"))
    }

    @Test
    fun inferenceRequiresFourGiBTotalAndOneGiBAvailableRam() {
        val gib = 1024L * 1024L * 1024L
        assertTrue(LocalQwenEngine.hasMemoryHeadroom(6L * gib, 2L * gib, false))
        assertFalse(LocalQwenEngine.hasMemoryHeadroom(3L * gib, 2L * gib, false))
        assertFalse(LocalQwenEngine.hasMemoryHeadroom(6L * gib, gib - 1, false))
        assertFalse(LocalQwenEngine.hasMemoryHeadroom(6L * gib, 2L * gib, true))
    }
}