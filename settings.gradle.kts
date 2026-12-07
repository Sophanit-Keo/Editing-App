pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        // google() is added together with the Android app module.
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
    }
}

rootProject.name = "EditingApp"

// Plain-Kotlin editing logic (timeline, sports scoring, stats, looks, project files).
// It has no Android dependencies, so it builds and tests on any JVM.
include(":core")
