plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "mx.starsplayer.music"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.apple.android.music"
        minSdk = 31
        targetSdk = 37
        versionCode = providers.gradleProperty("stars.versionCode").get().toInt()
        versionName = providers.gradleProperty("stars.versionName").get()
    }
    sourceSets {
        getByName("main") {
            val lyricSource = if (providers.gradleProperty("stars.lyricsEngine").orNull == "upstream")
                "../app/src/lyricsUpstream/java" else "../app/src/lyricsLegacy/java"
            java.srcDir(lyricSource)
            kotlin.srcDir(lyricSource)
        }
        getByName("main") {
            manifest.srcFile("../app/src/main/AndroidManifest.xml")
            java.srcDir("../app/src/main/java")
            kotlin.srcDir("../app/src/main/java")
            res.srcDirs("../app/src/main/res")
            assets.srcDirs("../app/src/main/assets")
            baselineProfiles.srcDir("../app/src/main/baselineProfiles")
        }
    }
    buildTypes {
        release {
            optimization {
                enable = true
            }
            isShrinkResources = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { compose = true }
}

androidComponents {
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            output.outputFileName.set(output.versionName.map { version -> "Stars Player Apple-$version-universal.apk" })
        }
    }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.10.1")
    implementation("io.github.anilbeesetti:nextlib-media3ext:1.10.1-0.13.0")
    implementation("io.github.neoruaa.glasmio:glasmio-scaffold:0.1.6") {
        exclude(group = "io.github.neoruaa.glasmio", module = "glasmio-ui")
    }
    implementation(project(":glasmioUi"))
    // appApple compiles the same lyric UI and loader sources as :app.
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.3")
    implementation(project(":lyrics"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
}
