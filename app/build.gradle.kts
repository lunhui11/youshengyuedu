plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.voicebook"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.example.voicebook"
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "0.6.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    androidResources { noCompress += listOf("onnx", "bin") }
}

dependencies {
    // Keep this line on the last stable AndroidX generation that supports compileSdk 36.
    // Compose 1.12 / Core 1.19 / Lifecycle 2.11 require compileSdk 37.
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.activity:activity-compose:1.12.3")
    implementation("androidx.compose.ui:ui:1.11.3")
    implementation("androidx.compose.ui:ui-tooling-preview:1.11.3")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.navigation:navigation-compose:2.9.6")
    implementation("androidx.media:media:1.7.1")
    // 1.23.2 can SIGILL in SME dispatch on SM8850 / Android 16 (upstream #27884).
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.25.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    debugImplementation("androidx.compose.ui:ui-tooling:1.11.3")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    // Desktop native runtime allows JVM tests to execute the same bundled ONNX model.
    val localDesktopOrt = providers.gradleProperty("onnxDesktopJar")
    if (localDesktopOrt.isPresent) testRuntimeOnly(files(localDesktopOrt.get()))
    else testRuntimeOnly("com.microsoft.onnxruntime:onnxruntime:1.25.1")
}
