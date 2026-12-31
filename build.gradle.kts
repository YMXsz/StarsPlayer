// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

subprojects {
    if (name != "glasmioIcons") {
        configurations.configureEach {
            resolutionStrategy.dependencySubstitution {
                substitute(module("io.github.neoruaa.glasmio:glasmio-icons:0.1.6")).using(project(":glasmioIcons"))
                // Build official 0.1.6 material source with the shared live HDR-observation fix.
                // -Pstars.calibratedGlass=true selects the preserved calibration source set.
                if (project.name != "glasmioGlass")
                    substitute(module("io.github.neoruaa.glasmio:glasmio-glass:0.1.6")).using(project(":glasmioGlass"))
            }
        }
    }
}

// Package both application IDs without changing either module's variants or signing.
val assembleBothRelease by tasks.registering(Sync::class) {
    group = "build"
    description = "Builds the standard and appApple Release APKs and collects them by application ID."
    dependsOn(":app:assembleRelease", ":appApple:assembleRelease")

    from(layout.projectDirectory.dir("app/build/outputs/apk/release")) {
        include("*.apk")
        into("mx.starsplayer.music")
    }
    from(layout.projectDirectory.dir("appApple/build/outputs/apk/release")) {
        include("*.apk")
        into("com.apple.android.music")
    }
    into(layout.buildDirectory.dir("outputs/apk/bothRelease"))
}

// Android Studio's APK action can invoke just the current module's assembleRelease.
// Finish either module's Release build by assembling and collecting both; Debug stays unchanged.
subprojects {
    if (name == "app" || name == "appApple") {
        plugins.withId("com.android.application") {
            tasks.matching { it.name == "assembleRelease" }.configureEach {
                finalizedBy(assembleBothRelease)
            }
        }
    }
}
