import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.inject.Inject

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
        versionCode = 241
        versionName = "2.41"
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

/**
 * Écrit les nouveautés affichées dans l'application (`R.raw.changelog`) à partir de l'historique Git :
 *  - une version par tag `vX.YY`, plus la version en cours pour les commits qui suivent le dernier tag ;
 *  - une ligne par commit `Feat:`, `Fix:` ou `Color:` (titre seul) ; les autres préfixes sont ignorés ;
 *  - en anglais, la ligne `EN: …` du message de commit si elle existe, sinon le titre en français.
 */
abstract class GenerateChangelog : DefaultTask() {
    @get:Input
    abstract val currentVersion: Property<String>

    /** Tag de départ, non affiché : les messages antérieurs n'ont pas été écrits pour les utilisateurs. */
    @get:Input
    abstract val baseTag: Property<String>

    @get:Internal
    abstract val repository: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val execOperations: ExecOperations

    private class Change(val french: String, val english: String)

    @TaskAction
    fun generate() {
        val releases = readReleases()
        if (releases.isEmpty()) {
            logger.warn("Nouveautés vides : historique ou tags Git absents (dépôt cloné sans fetch-depth: 0 ?).")
        }
        write("raw", releases) { it.french }
        write("raw-en", releases) { it.english }
    }

    private fun readReleases(): Map<String, List<Change>> {
        val base = baseTag.get()
        val tags = git("tag", "--merged", "HEAD", "--list", "v*", "--sort=-v:refname").lines().map { it.trim() }
        if (base !in tags) return emptyMap()
        val shown = tags.takeWhile { it != base }
        val releases = linkedMapOf<String, List<Change>>()
        (listOf("HEAD") + shown).zip(shown + base) { end, start ->
            val version = if (end == "HEAD") currentVersion.get() else end.removePrefix("v")
            val messages = git("log", "--no-merges", "--format=%B%x1e", "$start..$end").split('\u001e')
            val changes = messages.mapNotNull(::parse)
            if (changes.isNotEmpty()) releases[version] = releases[version].orEmpty() + changes
        }
        return releases
    }

    private fun parse(message: String): Change? {
        val lines = message.trim().lines()
        val (type, title) = TITLE.matchEntire(lines.first())?.destructured ?: return null
        if (INTERNAL.containsMatchIn(title)) return null
        val english = lines.firstNotNullOfOrNull { ENGLISH.matchEntire(it)?.groupValues?.get(1) }
        // Un titre de Fix décrit souvent le bug : sans cette mention, il se lirait comme un défaut présent.
        if (type == "Fix") {
            return Change("Correction : ${sentence(title, false)}", "Fixed: ${sentence(english ?: title, false)}")
        }
        return Change(sentence(title), sentence(english ?: title))
    }

    /** Majuscule au début (sauf si [capitalize] est faux), point à la fin, sans le numéro d'issue. */
    private fun sentence(text: String, capitalize: Boolean = true): String {
        val clean = text.replace(ISSUE, "").trim().replaceFirstChar { if (capitalize) it.uppercase() else "$it" }
        return if (clean.last() in ".!?…") clean else "$clean."
    }

    private fun write(folder: String, releases: Map<String, List<Change>>, text: (Change) -> String) {
        val content = releases.entries.joinToString("") { (version, changes) ->
            "# $version\n" + changes.joinToString("") { "- ${text(it)}\n" }
        }
        outputDir.file("$folder/changelog.txt").get().asFile.apply { parentFile.mkdirs() }.writeText(content)
    }

    /** Sortie de la commande Git, vide en cas d'échec (Git absent, archive sans historique…). */
    private fun git(vararg args: String): String = runCatching {
        val out = ByteArrayOutputStream()
        val result = execOperations.exec {
            workingDir(repository)
            commandLine(listOf("git", "-c", "i18n.logOutputEncoding=UTF-8") + args)
            standardOutput = out
            errorOutput = ByteArrayOutputStream()
            isIgnoreExitValue = true
        }
        if (result.exitValue == 0) out.toString(Charsets.UTF_8) else ""
    }.getOrDefault("")

    private companion object {
        val TITLE = Regex("""\s*(Feat|Fix|Color)\s*:\s*(\S.*)""")
        val ENGLISH = Regex("""\s*EN\s*:\s*(\S.*)""")
        val INTERNAL = Regex("""\b(?:kt)?lint\b""", RegexOption.IGNORE_CASE)
        val ISSUE = Regex("""\s*\(#\d+\)""")
    }
}

val generateChangelog = tasks.register<GenerateChangelog>("generateChangelog") {
    currentVersion = android.defaultConfig.versionName.orEmpty()
    baseTag = "v1.26"
    repository = rootProject.layout.projectDirectory
    // Dépend de l'historique Git, que Gradle ne suit pas : relancée à chaque build (c'est instantané).
    outputs.upToDateWhen { false }
}

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(generateChangelog, GenerateChangelog::outputDir)
    }
}

dependencies {
    // AndroidX de base
    implementation("androidx.core:core-ktx:1.20.0")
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

    // Scan : caméra (la détection des codes est faite par ZXing, plus bas)
    implementation("androidx.camera:camera-core:1.7.0")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")

    // Lecture (scan) et génération des QR codes / codes-barres
    implementation("com.google.zxing:core:3.5.4")

    // Réseau (recherche de logos) et chargement d'images
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Couleur dominante des logos (fond de l'écran d'une carte)
    implementation("androidx.palette:palette-ktx:1.1.0")

    // Widget d'écran d'accueil
    implementation("androidx.glance:glance-appwidget:1.2.0")
}
