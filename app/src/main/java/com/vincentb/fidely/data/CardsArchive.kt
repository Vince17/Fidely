package com.vincentb.fidely.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Fichier d'export complet : un ZIP avec `cartes.csv` (voir [CardsCsv]) et les logos dans `logos/`.
 *
 * À la lecture, seuls les noms de fichiers comptent, pas les dossiers : l'archive peut avoir été décompressée puis
 * recréée. Ces noms ne servent jamais de chemin d'écriture, et la taille lue est bornée (fichier d'origine inconnue).
 */
object CardsArchive {
    private const val CSV_NAME = "cartes.csv"
    private const val LOGO_DIR = "logos/"
    private val ZIP_SIGNATURE = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4)
    private const val MAX_CSV_BYTES = 20 * 1024 * 1024
    private const val MAX_LOGO_BYTES = 10 * 1024 * 1024

    /** @param logos nom de chaque logo, et de quoi l'ouvrir */
    fun write(out: OutputStream, csv: String, logos: Map<String, () -> InputStream>) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(CSV_NAME))
            zip.write(csv.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            logos.forEach { (name, open) ->
                // Lu avant d'ouvrir l'entrée : un logo illisible ne laisse pas d'entrée vide dans l'archive.
                val bytes = open().use { it.readBytes() }
                zip.putNextEntry(ZipEntry(LOGO_DIR + name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    /** Vrai si [start], les 4 premiers octets du fichier, est la signature d'un ZIP ; son nom et son type déclaré ne sont pas fiables. */
    fun isZip(start: ByteArray): Boolean = start.contentEquals(ZIP_SIGNATURE)

    /** Contenu du CSV de l'archive, null s'il n'y en a pas. */
    fun readCsv(input: InputStream): ByteArray? {
        forEachFile(input) { name, zip ->
            if (name.endsWith(".csv", ignoreCase = true)) {
                return zip.readAtMost(MAX_CSV_BYTES) ?: error("CSV trop volumineux")
            }
        }
        return null
    }

    /** Lit les logos demandés, un par un pour ne pas tous les garder en mémoire. */
    fun readLogos(input: InputStream, wanted: Set<String>, onLogo: (name: String, bytes: ByteArray) -> Unit) {
        val left = wanted.toMutableSet()
        forEachFile(input) { name, zip ->
            if (left.remove(name)) zip.readAtMost(MAX_LOGO_BYTES)?.let { onLogo(name, it) }
            if (left.isEmpty()) return
        }
    }

    private inline fun forEachFile(input: InputStream, action: (name: String, zip: InputStream) -> Unit) {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                // « ._cartes.csv » : fichiers annexes ajoutés par macOS.
                if (!entry.isDirectory && !name.startsWith(".")) action(name, zip)
            }
        }
    }

    /** Contenu entier, ou null s'il dépasse [max] octets. */
    private fun InputStream.readAtMost(max: Int): ByteArray? {
        val result = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) return result.toByteArray()
            if (result.size() + count > max) return null
            result.write(buffer, 0, count)
        }
    }
}
