pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // The wireless-install library core uses is published on JitPack only. Nothing else is taken from here.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.MuntashirAkon"); includeGroup("com.github.MuntashirAkon.spake2-java") }
        }
    }
}

rootProject.name = "ObsiTime"
include(":app")

// The part all Obsi apps share (github.com/Virus7976/obsi-core). GitHub builds use the copy pinned in core/.
// On a PC, OBSI_CORE names another core folder (a worker copy, say); else the folder next to this repo is
// used, so one edit reaches all apps.
include(":core")
val sharedCore = System.getenv("OBSI_CORE")?.takeIf { it.isNotBlank() }?.let { file(it) } ?: file("../obsi-core")
project(":core").projectDir =
    if (System.getenv("CI") == null && sharedCore.resolve("build.gradle.kts").exists()) sharedCore else file("core")
