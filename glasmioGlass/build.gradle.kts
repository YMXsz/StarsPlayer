plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "io.github.neoruaa.glasmio.glass"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
    }
    // Common upstream sources and one mutually-exclusive material source set.
    sourceSets.getByName("main").kotlin.srcDir(
        if (providers.gradleProperty("stars.calibratedGlass").orNull == "true")
            "src/calibrated/java" else "src/stock/java"
    )
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
dependencies {
    testImplementation(libs.junit)
    api("io.github.neoruaa.glasmio:glasmio-core:0.1.6")
    api("io.github.neoruaa.glasmio:glasmio-icons:0.1.6")
    api("io.github.kyant0:shapes:1.2.1")
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api("androidx.compose.foundation:foundation:1.12.1")
    api(libs.androidx.compose.material3)
}