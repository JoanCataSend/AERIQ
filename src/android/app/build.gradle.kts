// Fichero: build.gradle.kts
// Autor: Codigo Norte
// Descripción: Configuración de compilación del módulo de la app Android (SDK, dependencias y pruebas).
// Fecha: 2026-09-25
// Copyright (c) 2026 Codigo Norte
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services")
}

// Para probar el asistente con el Ollama de tu portátil (doc/asistente.md). Sale de local.properties, que no va a Git.
val asistenteLocal: String = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}.getProperty("asistente.local", "")

android {
    namespace = "com.aeriq.app"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.aeriq.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { buildConfig = true }

    buildTypes {
        debug { buildConfigField("String", "ASISTENTE_LOCAL", "\"$asistenteLocal\"") }
        release {
            buildConfigField("String", "ASISTENTE_LOCAL", "\"\"")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

}

dependencies {
    // Mapa nativo OpenStreetMap, sin clave de API (osmdroid 6.1.20).
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("androidx.biometric:biometric:1.1.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    implementation(platform("com.google.firebase:firebase-bom:35.1.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}
