package com.vincentb.fidely.ui

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vincentb.fidely.BuildConfig
import com.vincentb.fidely.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SOURCE_URL = "https://github.com/Vince17/Fidely"
private const val RELEASES_URL = "$SOURCE_URL/releases"
private const val BRANDFETCH_URL = "https://brandfetch.com"

/** Licences dont le texte complet est embarqué : il reste lisible hors ligne, comme elles le demandent. */
enum class LicenseText(@StringRes val title: Int, @RawRes val text: Int) {
    GPL_3(R.string.license_gpl, R.raw.license_gpl_3_0),
    APACHE_2(R.string.license_apache, R.raw.license_apache_2_0),
    MIT(R.string.license_mit, R.raw.license_mit)
}

private class Library(val name: String, val author: String, val license: LicenseText)

/** À tenir à jour avec les dépendances de `app/build.gradle.kts`. */
private val LIBRARIES = listOf(
    Library("Android Jetpack (Compose, Room, CameraX, Glance…)", "Google", LicenseText.APACHE_2),
    Library("Kotlin, kotlinx", "JetBrains", LicenseText.APACHE_2),
    Library("ZXing", "ZXing authors", LicenseText.APACHE_2),
    Library("OkHttp, Okio", "Square", LicenseText.APACHE_2),
    Library("Coil", "Coil Contributors", LicenseText.APACHE_2),
    Library("Accompanist, Guava, Dagger", "Google", LicenseText.APACHE_2),
    Library("Checker Framework qualifiers", "Checker Framework developers", LicenseText.MIT)
)

private class Release(val version: String, val changes: List<String>)

/** Lit `R.raw.changelog`, généré depuis les commits Git par la tâche Gradle `generateChangelog`. */
private fun readReleases(resources: Resources): List<Release> {
    val releases = mutableListOf<Pair<String, MutableList<String>>>()
    resources.openRawResource(R.raw.changelog).bufferedReader().useLines { lines ->
        lines.forEach { line ->
            when {
                line.startsWith("# ") -> releases += line.drop(2) to mutableListOf()
                line.startsWith("- ") -> releases.last().second += line.drop(2)
            }
        }
    }
    return releases.map { (version, changes) -> Release(version, changes) }
}

/** Version, nouveautés, code source et licences de l'application. */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onChangelog: () -> Unit,
    onLicenses: () -> Unit,
    onLicenseText: (LicenseText) -> Unit
) {
    AboutScaffold(stringResource(R.string.about), onBack) { padding, openUrl ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painterResource(R.drawable.ic_fidely_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier
                    .padding(top = 24.dp, bottom = 16.dp)
                    .size(96.dp)
            )
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 32.dp)
            )

            RowGroup {
                AboutRow(
                    stringResource(R.string.whats_new),
                    stringResource(R.string.whats_new_hint),
                    icon = R.drawable.ic_whats_new,
                    onClick = onChangelog
                )
                AboutRow(
                    stringResource(R.string.source_code),
                    SOURCE_URL.removePrefix("https://"),
                    icon = R.drawable.ic_code,
                    external = true,
                    onClick = { openUrl(SOURCE_URL) }
                )
            }
            RowGroup(Modifier.padding(top = 12.dp)) {
                AboutRow(
                    stringResource(R.string.app_license),
                    stringResource(R.string.license_gpl),
                    icon = R.drawable.ic_license,
                    onClick = { onLicenseText(LicenseText.GPL_3) }
                )
                AboutRow(
                    stringResource(R.string.open_source_licenses),
                    stringResource(R.string.open_source_licenses_hint),
                    icon = R.drawable.ic_libraries,
                    onClick = onLicenses
                )
            }

            Text(
                stringResource(R.string.copyright),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 32.dp)
            )
        }
    }
}

/** Nouveautés, version par version. */
@Composable
fun ChangelogScreen(onBack: () -> Unit) {
    val resources = LocalResources.current
    val releases = remember(resources) { readReleases(resources) }
    AboutScaffold(stringResource(R.string.whats_new), onBack) { padding, openUrl ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            items(releases) { release ->
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.version, release.version),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    release.changes.forEach { change ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("•", style = MaterialTheme.typography.bodyMedium)
                            Text(change, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item {
                HorizontalDivider(Modifier.padding(top = 8.dp))
                AboutRow(
                    stringResource(R.string.all_releases),
                    stringResource(R.string.on_github),
                    external = true,
                    onClick = { openUrl(RELEASES_URL) }
                )
            }
        }
    }
}

/** Bibliothèques embarquées et services utilisés ; toucher une bibliothèque affiche sa licence. */
@Composable
fun LicensesScreen(onBack: () -> Unit, onLicenseText: (LicenseText) -> Unit) {
    AboutScaffold(stringResource(R.string.open_source_licenses), onBack) { padding, openUrl ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            items(LIBRARIES) { library ->
                AboutRow(
                    library.name,
                    "${library.author} · ${stringResource(library.license.title)}",
                    onClick = { onLicenseText(library.license) }
                )
            }
            item {
                HorizontalDivider(Modifier.padding(top = 8.dp))
                Text(
                    stringResource(R.string.online_services),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
                )
                AboutRow(
                    "Brandfetch",
                    stringResource(R.string.brandfetch_hint),
                    external = true,
                    onClick = { openUrl(BRANDFETCH_URL) }
                )
            }
        }
    }
}

/** Texte complet d'une licence, paragraphe par paragraphe (la GPL est trop longue pour un seul bloc). */
@Composable
fun LicenseTextScreen(license: LicenseText, onBack: () -> Unit) {
    val resources = LocalResources.current
    val paragraphs by produceState(emptyList<String>(), license) {
        value = withContext(Dispatchers.IO) {
            resources.openRawResource(license.text).bufferedReader().use { it.readText() }
                .split(Regex("\n\\s*\n"))
                // Les retours à la ligne d'origine (80 colonnes) seraient illisibles sur un téléphone.
                .map { paragraph -> paragraph.lines().joinToString(" ") { it.trim() }.trim() }
                .filter { it.isNotEmpty() }
        }
    }
    AboutScaffold(stringResource(license.title), onBack) { padding, _ ->
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                items(paragraphs) {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

/** Barre de titre avec retour ; fournit au contenu l'ouverture d'un lien, avec message s'il n'y a pas de navigateur. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (padding: PaddingValues, openUrl: (String) -> Unit) -> Unit
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val noBrowser = stringResource(R.string.no_browser)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        content(padding) { url ->
            runCatching { uriHandler.openUri(url) }
                .onFailure { scope.launch { snackbar.showSnackbar(noBrowser) } }
        }
    }
}

@Composable
private fun RowGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(vertical = 8.dp), content = content)
    }
}

/** Ligne cliquable : flèche vers une autre page de l'application, ou icône de lien externe ([external]). */
@Composable
private fun AboutRow(
    title: String,
    supporting: String,
    onClick: () -> Unit,
    @DrawableRes icon: Int? = null,
    external: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (external) {
            Icon(
                painterResource(R.drawable.ic_open_in_new),
                contentDescription = stringResource(R.string.opens_browser),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
