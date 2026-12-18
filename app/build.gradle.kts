import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Guard Firebase Gradle plugin so local/offline builds without google-services.json
// never fail while live builds activate automatically once configured.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val versionPropsFile = project.file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.exists()) {
        versionPropsFile.inputStream().use { load(it) }
    }
}
val currentBuildCount = versionProps.getProperty("VERSION_CODE")?.trim()?.toIntOrNull() ?: 17
val isApkBuildTask = gradle.startParameter.taskNames.any { task ->
    val lower = task.lowercase()
    lower.contains("assemble") || lower.contains("package") || lower.contains("install")
}
val resolvedVersionCode = if (isApkBuildTask) {
    (currentBuildCount + 1).also { nextCode ->
        versionProps.setProperty("VERSION_CODE", nextCode.toString())
        versionPropsFile.outputStream().use {
            versionProps.store(it, "Tracks cumulative APK build count (versionCode)")
        }
    }
} else {
    currentBuildCount
}

val resolvedVersionName =
    "${1 + (resolvedVersionCode / 100)}.${(resolvedVersionCode / 10) % 10}.${resolvedVersionCode % 10}"

android {
    namespace = "com.aponai.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aponai.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("mdl", "fst", "int", "stats", "dubm", "ie", "mat", "conf")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Firebase Foundation (Auth Google-Only, Firestore, App Check) & Android Credential Manager
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-appcheck-playintegrity")
    debugImplementation("com.google.firebase:firebase-appcheck-debug")

    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation("net.java.dev.jna:jna:5.18.1@aar")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}
