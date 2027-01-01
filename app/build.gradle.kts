plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val releaseStore = providers.environmentVariable("FYNE_RELEASE_KEYSTORE").orNull
val releaseStorePassword = providers.environmentVariable("FYNE_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("FYNE_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("FYNE_RELEASE_KEY_PASSWORD").orNull
val releaseSigningReady = listOf(releaseStore, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all { !it.isNullOrBlank() }
val privacyPolicyUrl = providers.environmentVariable("FYNE_PRIVACY_POLICY_URL").orNull.orEmpty()
require(privacyPolicyUrl.isEmpty() || (privacyPolicyUrl.startsWith("https://") && !privacyPolicyUrl.any { it.isWhitespace() || it == '"' || it == '\\' })) {
    "FYNE_PRIVACY_POLICY_URL must be an HTTPS URL"
}

android {
    namespace = "com.ife1kx.fynetrack"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "ru.ife1kx.fynetrack"
        minSdk = 26
        targetSdk = 37
        versionCode = 23500
        versionName = "2.3.5"
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"$privacyPolicyUrl\"")
    }

    signingConfigs {
        if (releaseSigningReady) create("production") {
            storeFile = file(requireNotNull(releaseStore))
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }
    buildTypes {
        release {
            if (releaseSigningReady) signingConfig = signingConfigs.getByName("production")
            // CI may assemble an unsigned candidate, but never a debug-signed release.
            isMinifyEnabled = false
        }
    }

    flavorDimensions += "runtime"
    productFlavors {
        create("standard") {
            dimension = "runtime"
            minSdk = 26
        }
        create("qwen") {
            dimension = "runtime"
            minSdk = 29
            ndk { abiFilters += "arm64-v8a" }
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}") }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    if (rootProject.findProject(":llama-kt") != null) add("qwenImplementation", project(":llama-kt"))
}

 
// The upstream llama.kt bootstrap rewrites GGML symbols to LM_GGML to avoid
// collisions with other native libraries. Check these headers before CMake
// starts; regenerate automatically when a local checkout contains stale or
// partially generated headers (a common source of opaque Clang errors).
val qwenNativeCppDir = rootProject.file("libs/llama.kt/llama-kt/src/main/cpp")
val qwenRequiredNativeSymbols = mapOf(
    "ggml.h" to listOf(
        "LM_GGML_ROPE_TYPE_NEOX",
        "lm_ggml_type",
        "lm_ggml_abort_callback"
    ),
    "ggml-backend.h" to listOf(
        "lm_ggml_backend_buffer_type_t",
        "lm_ggml_backend_dev_t",
        "lm_ggml_backend_sched_eval_callback"
    ),
    "ggml-cpu.h" to listOf("lm_ggml_threadpool_t"),
    "llama.h" to listOf("lm_ggml_backend_buffer_type_t")
)

val llamaRoot = rootProject.file("libs/llama.kt")
val qwenPin = "d3c306d60007a714d820cb50c76086bc07aec055"

fun qwenNativeSourcesAreReady(): Boolean =
    runCatching { File(llamaRoot, ".fynetrack-native-ready").readText().trim() == "$qwenPin:armv8-a:16k" }.getOrDefault(false) &&
    File(llamaRoot, "llama-kt/src/main/jniLibs/arm64-v8a/libOpenCL.so").let { it.isFile && it.length() > 0 } &&
    File(qwenNativeCppDir, "CMakeLists.txt").let { path ->
        path.isFile && runCatching { path.readText().contains("-march=armv8-a") && !path.readText().contains("+dotprod") && path.readText().contains("max-page-size=16384") }.getOrDefault(false)
    } &&
    qwenRequiredNativeSymbols.all { (fileName, symbols) ->
        val header = File(qwenNativeCppDir, fileName)
        header.isFile && runCatching {
            val content = header.readText()
            symbols.all { symbol -> content.contains(symbol) }
        }.getOrDefault(false)
    }

val prepareQwenNativeSources = tasks.register("prepareQwenNativeSources") {
    group = "build setup"
    description = "Checks and repairs generated llama.kt/GGML headers before the Qwen native build."
    onlyIf { !qwenNativeSourcesAreReady() }
    doLast {
        val setupScript = rootProject.file("scripts/setup-llama.sh")
        if (!setupScript.isFile) {
            throw GradleException("Missing native setup script: ${setupScript.absolutePath}")
        }
        logger.lifecycle("Qwen native headers are stale or incomplete; regenerating pinned llama.kt sources.")
        val exitCode = ProcessBuilder("bash", setupScript.absolutePath)
            .directory(rootProject.projectDir)
            .inheritIO()
            .start()
            .waitFor()
        if (exitCode != 0) {
            throw GradleException("llama.kt native setup failed with exit code $exitCode.")
        }
        if (!qwenNativeSourcesAreReady()) {
            throw GradleException("llama.kt setup completed, but required LM_GGML symbols are still missing.")
        }
    }
}

// Bind the source check to the actual externalNativeBuild tasks, not app preBuild:
// Gradle may otherwise run the CMake compile in parallel with source generation.
rootProject.findProject(":llama-kt")?.tasks?.configureEach {
    if (name.startsWith("configureCMake") || name.startsWith("buildCMake")) {
        dependsOn(prepareQwenNativeSources)
    }
}

// A Qwen APK must never silently become a standard APK due to an incomplete
// checkout. A standard-only Android Studio checkout remains supported.
val requireQwenDependency = tasks.register("requireQwenDependency") {
    doLast {
        if (rootProject.findProject(":llama-kt") == null) {
            throw GradleException("Qwen runtime not configured. Run bash scripts/setup-llama.sh, then Gradle Sync.")
        }
    }
}
tasks.configureEach {
    if (name.startsWith("preQwen") && name.endsWith("Build")) dependsOn(requireQwenDependency)
}

// Release signing is deliberately opt-in and never uses the debug key.
tasks.register("verifyProductionSigning") {
    doLast {
        check(releaseSigningReady && File(requireNotNull(releaseStore)).isFile) {
            "Set FYNE_RELEASE_KEYSTORE, FYNE_RELEASE_STORE_PASSWORD, FYNE_RELEASE_KEY_ALIAS and FYNE_RELEASE_KEY_PASSWORD."
        }
        check(privacyPolicyUrl.startsWith("https://")) {
            "Set FYNE_PRIVACY_POLICY_URL to the published HTTPS privacy policy."
        }
    }
}
