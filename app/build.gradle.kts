import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

/**
 * Client ID Brandfetch (recherche de logos), lu dans local.properties (non versionné) :
 *   brandfetch.clientId=VOTRE_CLIENT_ID
 * Ou via la variable d'environnement BRANDFETCH_CLIENT_ID (ex. en intégration continue).
 */
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

/** Lit une valeur dans local.properties, sinon dans la variable d'environnement donnée. */
fun localOrEnv(propKey: String, envKey: String): String? =
    localProps.getProperty(propKey)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: System.getenv(envKey)?.trim().takeUnless { it.isNullOrEmpty() }

val brandfetchClientId: String = localOrEnv("brandfetch.clientId", "BRANDFETCH_CLIENT_ID").orEmpty()

/**
 * Signature de la version release (facultative) :
 *   local.properties : signing.storeFile, signing.storePassword, signing.keyAlias, signing.keyPassword
 *   ou variables d'environnement (GitHub Actions) : SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD,
 *   SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD.
 * Si absente, la release n'est pas signée par Gradle (l'assistant d'Android Studio reste utilisable).
 */
val signingStoreFile = localOrEnv("signing.storeFile", "SIGNING_STORE_FILE")
val signingStorePassword = localOrEnv("signing.storePassword", "SIGNING_STORE_PASSWORD")
val signingKeyAlias = localOrEnv("signing.keyAlias", "SIGNING_KEY_ALIAS")
val signingKeyPassword = localOrEnv("signing.keyPassword", "SIGNING_KEY_PASSWORD")
val hasSigning = listOf(signingStoreFile, signingStorePassword, signingKeyAlias, signingKeyPassword)
    .all { it != null }

android {
    namespace = "com.vincentb.fidely"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.vincentb.fidely"
        minSdk = 26
        targetSdk = 35
        versionCode = 128
        versionName = "1.28"
        buildConfigField("String", "BRANDFETCH_CLIENT_ID", "\"$brandfetchClientId\"")
    }

    signingConfigs {
        if (hasSigning) {
            create("release") {
                storeFile = rootProject.file(signingStoreFile!!)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        release {
            if (hasSigning) signingConfig = signingConfigs.getByName("release")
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
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Android Lint : bloquant sur les erreurs, rapports SARIF/HTML exploités par la CI.
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = true
        sarifReport = true
        htmlReport = true
        // Les mises à jour de versions sont gérées par Dependabot, pas par Lint.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // AndroidX de base
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    // Choix de la langue de l'application (y compris avant Android 13)
    implementation("androidx.appcompat:appcompat:1.8.0")

    // Compose
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // Base de données locale
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    // Scan (caméra + détection de codes)
    implementation("androidx.camera:camera-core:1.7.0")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    // Génération des QR codes / codes-barres à l'écran
    implementation("com.google.zxing:core:3.5.4")

    // Réseau (recherche de logos) et chargement d'images
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Couleur dominante des logos (fond de l'écran d'une carte)
    implementation("androidx.palette:palette-ktx:1.1.0")

    // Widget d'écran d'accueil
    implementation("androidx.glance:glance-appwidget:1.2.0")
}
