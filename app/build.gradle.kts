import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Datos de firma: desde keystore.properties (en tu computador) o variables de entorno (GitHub Actions).
val datosFirma = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun firma(clave: String): String? = datosFirma.getProperty(clave) ?: System.getenv(clave)

// Versión: GitHub Actions la entrega al publicar una versión nueva.
val codigoVersion = (project.findProperty("codigoVersion") as String?)?.toIntOrNull() ?: 1
val nombreVersion = (project.findProperty("nombreVersion") as String?) ?: "1.0"
// Dirección del archivo version.json con la última versión publicada (vacía = sin buscar APK nuevos).
val urlActualizaciones = (project.findProperty("urlActualizaciones") as String?) ?: ""

android {
    namespace = "cl.pagosaldia"
    compileSdk = 35

    defaultConfig {
        applicationId = "cl.pagosaldia"
        minSdk = 26
        targetSdk = 35
        versionCode = codigoVersion
        versionName = nombreVersion
        buildConfigField("String", "URL_ACTUALIZACIONES", "\"$urlActualizaciones\"")
    }

    // Clave de firma propia de la app. Siempre se firma con la misma clave para que
    // las versiones nuevas se instalen encima de la anterior SIN perder los datos,
    // y para que coincida con la huella SHA-1 registrada en Google Cloud.
    signingConfigs {
        create("propia") {
            storeFile = file(firma("FIRMA_ARCHIVO") ?: "pagosaldia.jks")
            storePassword = firma("FIRMA_CLAVE")
            keyAlias = firma("FIRMA_ALIAS") ?: "pagosaldia"
            keyPassword = firma("FIRMA_CLAVE")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("propia")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("propia")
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
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // Inicio de sesión con Google y permiso para Google Drive
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    // Respaldo automático en segundo plano
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // Bloqueo con huella o rostro
    implementation("androidx.biometric:biometric:1.1.0")
    // Detectar cuando la app pasa a segundo plano (para bloquearla)
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    // Aviso de actualización desde Google Play
    implementation("com.google.android.play:app-update-ktx:2.1.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
