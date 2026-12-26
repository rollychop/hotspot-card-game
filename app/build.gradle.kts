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

android {
    namespace = "app.pattaparty"
    compileSdk = 36
    defaultConfig {
        applicationId = "in.klabs.pattaparty"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "1.9"
    }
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

dependencies { implementation(project(":core")) }
