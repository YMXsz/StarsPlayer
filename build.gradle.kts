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

// Collect both Release flavors from the single :app module.
val assembleBothRelease by tasks.registering(Sync::class) {
    group = "build"
    description = "Builds the standard Release APKs and the arm64-v8a Apple companion APK."
    dependsOn(":app:assembleStandardRelease", ":app:assembleAppleRelease")

    from(layout.projectDirectory.dir("app/build/outputs/apk/standard/release")) {
        include("Stars Player-*.apk")
        into("mx.starsplayer.music")
    }
    from(layout.projectDirectory.dir("app/build/outputs/apk/apple/release")) {
        include("Stars Player Apple-*-arm64-v8a.apk")
        into("com.apple.android.music")
    }
    into(layout.buildDirectory.dir("outputs/apk/bothRelease"))
}

// A normal Release build (including Android Studio's standard flavor) also
// produces the companion Apple APK. Debug and performance builds stay standard-only.
project(":app") {
    plugins.withId("com.android.application") {
        tasks.matching { it.name == "assembleRelease" || it.name == "assembleStandardRelease" }.configureEach {
            finalizedBy(assembleBothRelease)
        }
    }
}
