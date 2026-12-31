import com.android.build.api.variant.FilterConfiguration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "mx.starsplayer.music"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "mx.starsplayer.music"
        minSdk = 31
        targetSdk = 37
        versionCode = providers.gradleProperty("stars.versionCode").get().toInt()
        versionName = providers.gradleProperty("stars.versionName").get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets {
        getByName("main") {
            val lyricSource = if (providers.gradleProperty("stars.lyricsEngine").orNull == "upstream")
                "src/lyricsUpstream/java" else "src/lyricsLegacy/java"
            java.srcDir(lyricSource)
            kotlin.srcDir(lyricSource)
        }
        getByName("main") { baselineProfiles.srcDir("src/main/baselineProfiles") }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("stars.isolatedPerfTest").orNull == "true") {
                applicationIdSuffix = ".perftest"
            }
        }
        release {
            optimization {
                enable = true
            }
            isShrinkResources = true
        }
    }
    if (providers.gradleProperty("stars.isolatedPerfTest").orNull == "true") {
        // This is only available for explicitly requested local performance checks.
        // Same R8 and resource shrink settings as production, but a separate package
        // and development signing key so installed signed releases remain untouched.
        buildTypes.create("perfRelease") {
            initWith(buildTypes.getByName("release"))
            matchingFallbacks += listOf("release")
            applicationIdSuffix = ".perftest"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            optimization {
                enable = true
            }
            isShrinkResources = true
        }
    }
    if (providers.gradleProperty("stars.isolatedPerfTest").orNull == "true") {
        buildTypes.create("perfUnoptimized") {
            initWith(buildTypes.getByName("perfRelease"))
            matchingFallbacks += listOf("release")
            optimization { enable = false }
            isShrinkResources = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            val abi = output.filters.find { it.filterType == FilterConfiguration.FilterType.ABI }?.identifier
            val architecture = abi ?: "universal"
            output.outputFileName.set(output.versionName.map { version -> "Stars Player-$version-$architecture.apk" })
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
    // Use the same overscroll engine as glasmio-scaffold for the native lyric list.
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
    testImplementation(libs.junit)
    // Supply an XML pull parser to the JVM-only TTML search tests.
    testImplementation("net.sf.kxml:kxml2:2.3.0")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
// Backdrop liquid glass effects





