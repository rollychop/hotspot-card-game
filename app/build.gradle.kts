import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signing details stay outside the repository. Without the file, release builds use the debug key.
val signing = Properties().apply {
    val f = rootProject.file(providers.gradleProperty("signingFile").getOrElse("signing.properties"))
    if (f.exists()) f.inputStream().use { load(it) }
}

// Firebase's settings stay outside the repository too. Without app/google-services.json the app builds and runs, but reports nothing.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

android {
    namespace = "app.pattaparty"
    compileSdk = 36
    defaultConfig {
        applicationId = "in.klabs.pattaparty"
        minSdk = 26
        targetSdk = 36
        versionCode = 16
        versionName = "1.15"
    }
    // The same app for two places. "direct" is the APK we share ourselves, which updates from GitHub Releases.
    // "play" is for Google Play, which only allows updates through Google Play.
    flavorDimensions += "store"
    productFlavors {
        create("direct") { dimension = "store"; isDefault = true }
        create("play") { dimension = "store" }
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        if (!signing.isEmpty) create("own") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("password")
            keyAlias = signing.getProperty("alias")
            keyPassword = signing.getProperty("password")
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("own") ?: signingConfigs.getByName("debug") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    packaging { resources.excludes += setOf("META-INF/INDEX.LIST", "META-INF/*.versions.properties", "META-INF/DEPENDENCIES") }
}
kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

dependencies {
    implementation(project(":core"))
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-messaging")
    "directImplementation"("androidx.core:core:1.16.0") // FileProvider, to hand the APK to Android's installer
    "playImplementation"("com.google.android.play:app-update:2.1.0")
    testImplementation(kotlin("test-junit"))
    testImplementation("org.json:json:20250517") // Android's own is only a stub in tests
}
