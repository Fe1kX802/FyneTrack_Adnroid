package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun redmiNote12FamilyAndroidApiLevelsSupportQwenOnArm64() {
        // Redmi Note 12 family variants ship with Android 12+ and 64-bit ARM.
        (29..37).forEach { api ->
            assertTrue(
                "Qwen runtime should accept Android API $api on ARM64",
                LocalQwenEngine.isSupportedDevice(api, arrayOf("arm64-v8a"))
            )
        }
        assertFalse(LocalQwenEngine.isSupportedDevice(28, arrayOf("arm64-v8a")))
        assertFalse(LocalQwenEngine.isSupportedDevice(33, arrayOf("armeabi-v7a")))
    }

    @Test
    fun redmiAndPocoUseStableLauncherEntryPoint() {
        listOf(
            "Xiaomi" to "Redmi",
            "Redmi" to "Redmi",
            "Xiaomi" to "POCO",
            "POCO" to "POCO"
        ).forEach { (manufacturer, brand) ->
            assertEquals(
                "Stable",
                LauncherIconManager.resolveAlias(
                    AppSettings(),
                    systemDark = false,
                    manufacturer = manufacturer,
                    brand = brand
                )
            )
        }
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
    fun inferenceAllowsFourGbDevicesWithOneGiBAvailableRam() {
        val gib = 1024L * 1024L * 1024L
        assertTrue(LocalQwenEngine.hasMemoryHeadroom(3L * gib, 2L * gib, false))
        assertTrue(LocalQwenEngine.hasMemoryHeadroom(6L * gib, 2L * gib, false))
        assertFalse(LocalQwenEngine.hasMemoryHeadroom(3L * gib - 1, 2L * gib, false))
        assertFalse(LocalQwenEngine.hasMemoryHeadroom(6L * gib, gib - 1, false))
        assertFalse(LocalQwenEngine.hasMemoryHeadroom(6L * gib, 2L * gib, true))
    }
    @Test
    fun llamaLoadArgumentsProvideAllRequiredPrimitiveValues() {
        val args = LocalQwenEngine.llamaLoadArguments("model.gguf")
        assertEquals(13, args.size)
        assertEquals("model.gguf", args[0])
        assertEquals(2048, args[2])
        assertEquals(0, args[10])
        assertEquals(1600, LocalQwenEngine.maxPromptTokens())
        assertTrue(args[10] is Int)
    }

    @Test
    fun llamaKtReflectionContractMatchesPinnedRuntimeWhenPresent() {
        val engineClass = runCatching {
            Class.forName("com.tensai.llamakt.LlamaEngine", false, javaClass.classLoader)
        }.getOrElse {
            if (BuildConfig.FLAVOR == "qwen") {
                throw IllegalStateException("Qwen flavor must include the pinned llama.kt runtime", it)
            }
            return
        }

        val load = engineClass.methods.firstOrNull { it.name == "load" && it.parameterCount == 13 }
        assertNotNull(load)
        val loadMethod = requireNotNull(load)
        val args = LocalQwenEngine.llamaLoadArguments("model.gguf")
        assertEquals(loadMethod.parameterCount, args.size)

        val wrappers = mapOf(
            Int::class.javaPrimitiveType to Int::class.javaObjectType,
            Boolean::class.javaPrimitiveType to Boolean::class.javaObjectType,
            Float::class.javaPrimitiveType to Float::class.javaObjectType,
            Long::class.javaPrimitiveType to Long::class.javaObjectType
        )
        loadMethod.parameterTypes.forEachIndexed { index, parameterType ->
            val argument = args[index]
            if (argument == null) {
                assertFalse("Argument $index cannot be null", parameterType.isPrimitive)
            } else {
                val expectedType = wrappers[parameterType] ?: parameterType
                assertTrue(
                    "Argument $index must match ${parameterType.name}",
                    expectedType.isAssignableFrom(argument.javaClass)
                )
            }
        }

        val progressClass = Class.forName("com.tensai.llamakt.LoadProgressCallback", false, javaClass.classLoader)
        assertEquals(progressClass, loadMethod.parameterTypes[4])
        assertEquals(Boolean::class.javaPrimitiveType, progressClass.getMethod("onProgress", Float::class.javaPrimitiveType!!).returnType)
        assertNotNull(engineClass.getMethod("interrupt"))
        assertNotNull(engineClass.getMethod("resetInterrupt"))

        val messageClass = Class.forName("com.tensai.llamakt.ChatMessage", false, engineClass.classLoader)
        assertNotNull(LocalQwenEngine.createChatMessage(messageClass, "test prompt"))

        val samplingClass = Class.forName("com.tensai.llamakt.SamplingParams", false, engineClass.classLoader)
        assertTrue(samplingClass.constructors.any { it.parameterCount == 10 })
        val format = engineClass.methods.firstOrNull { it.name == "formatChat" && it.parameterCount == 2 }
        assertNotNull(format)
        assertEquals(String::class.java, requireNotNull(format).returnType)
        val completion = engineClass.methods.firstOrNull { it.name == "completion" && it.parameterCount == 4 }
        assertNotNull(completion)
        assertEquals(Int::class.javaPrimitiveType, requireNotNull(completion).returnType)
        assertEquals(String::class.java, completion.parameterTypes[0])
        assertEquals("com.tensai.llamakt.SamplingParams", completion.parameterTypes[1].name)
        assertEquals("com.tensai.llamakt.TokenCallback", completion.parameterTypes[2].name)

        val tokenize = engineClass.methods.firstOrNull {
            it.name == "tokenize" && it.parameterCount == 1 && it.parameterTypes[0] == String::class.java
        }
        assertNotNull(tokenize)
        assertEquals(IntArray::class.java, requireNotNull(tokenize).returnType)

        val callbackClass = Class.forName("com.tensai.llamakt.TokenCallback", false, engineClass.classLoader)
        assertTrue(callbackClass.isInterface)
        assertTrue(callbackClass.methods.any { it.name == "onToken" && it.parameterCount == 1 })
    }

}