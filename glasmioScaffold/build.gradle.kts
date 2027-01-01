plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "io.github.neoruaa.glasmio.scaffold"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { minSdk = 31 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
dependencies {
    api(project(":glasmioUi"))
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api("androidx.compose.foundation:foundation:1.12.1")
    api(libs.androidx.compose.material3)
    api("androidx.navigation3:navigation3-runtime:1.2.0")
    api("androidx.navigationevent:navigationevent-compose:1.1.2")
    api("top.yukonga.miuix.kmp:miuix-navigation3-ui-android:0.9.3")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.3")
    implementation("androidx.activity:activity-compose:1.13.0")
    testImplementation(libs.junit)
}