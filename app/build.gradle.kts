import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

/**
 * Client ID Brandfetch (recherche de logos), lu dans local.properties (non versionné) :
 *   brandfetch.clientId=VOTRE_CLIENT_ID
 * Ou via la variable d'environnement BRANDFETCH_CLIENT_ID (ex. en intégration continue).
 */
val brandfetchClientId: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    props.getProperty("brandfetch.clientId")?.trim().takeUnless { it.isNullOrEmpty() }
        ?: System.getenv("BRANDFETCH_CLIENT_ID").orEmpty()
}

android {
    namespace = "com.example.cartes"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.cartes"
        minSdk = 26
        targetSdk = 35
        versionCode = 125
        versionName = "1.25"
        buildConfigField("String", "BRANDFETCH_CLIENT_ID", "\"$brandfetchClientId\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    // AndroidX de base
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    // Choix de la langue de l'application (y compris avant Android 13)
    implementation("androidx.appcompat:appcompat:1.7.0")

    // Compose
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // Base de données locale
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Scan (caméra + détection de codes)
    implementation("androidx.camera:camera-core:1.4.0")
    implementation("androidx.camera:camera-camera2:1.4.0")
    implementation("androidx.camera:camera-lifecycle:1.4.0")
    implementation("androidx.camera:camera-view:1.4.0")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    // Génération des QR codes / codes-barres à l'écran
    implementation("com.google.zxing:core:3.5.3")

    // Réseau (recherche de logos) et chargement d'images
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Couleur dominante des logos (fond de l'écran d'une carte)
    implementation("androidx.palette:palette-ktx:1.0.0")

    // Widget d'écran d'accueil
    implementation("androidx.glance:glance-appwidget:1.1.1")
}
