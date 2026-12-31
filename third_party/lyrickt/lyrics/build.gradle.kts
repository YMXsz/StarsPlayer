plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.zennmn.lyrickt"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    buildFeatures { buildConfig = true }
    defaultConfig {
        buildConfigField("boolean", "LYRIC_FRAME_PROBE", (providers.gradleProperty("stars.lyricFrameProbe").orNull == "true").toString())
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("com.google.budoux:budoux:0.10.5")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.core:core-ktx:1.15.0")
    api("androidx.recyclerview:recyclerview:1.3.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
}
