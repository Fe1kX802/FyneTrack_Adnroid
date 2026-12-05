pluginManagement {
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
