pluginManagement {
    // The Compose compiler plugin is published as a regular Kotlin Gradle
    // plugin module on Maven Central. Resolve it directly instead of relying
    // on the separate Plugin Portal marker artifact.
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "org.jetbrains.kotlin.plugin.compose") {
                useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${requested.version}")
            }
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "FyneTrack-Android"
include(":app")
if (file("libs/llama.kt/llama-kt").isDirectory) {
    include(":llama-kt")
    project(":llama-kt").projectDir = file("libs/llama.kt/llama-kt")
}
