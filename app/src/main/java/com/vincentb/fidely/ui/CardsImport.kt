package com.vincentb.fidely.ui

import android.content.res.Resources
import android.net.Uri
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.CardsArchive
import com.vincentb.fidely.data.CardsCsv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Archive ZIP ou CSV ; selon l'appli d'origine, le fichier peut être déclaré autrement (texte, binaire…). */
val IMPORT_MIME_TYPES = arrayOf(
    "application/zip",
    "application/x-zip-compressed",
    "text/*",
    "application/csv",
    "application/vnd.ms-excel",
    "application/octet-stream"
)

/** Lit l'export (ZIP ou CSV) pointé par [uri] et importe ses cartes ; renvoie le message à afficher. */
suspend fun importCards(app: CardsApp, uri: Uri): DataMessage = runCatching {
    val open = { app.contentResolver.openInputStream(uri) ?: error("Flux indisponible") }
    val (rows, isZip) = withContext(Dispatchers.IO) {
        val start = ByteArray(4)
        val isZip = open().use { it.read(start) == start.size } && CardsArchive.isZip(start)
        val csv = if (isZip) CardsArchive.readCsv(open()) else open().use { it.readBytes() }
        csv?.let { CardsCsv.read(decode(it)) }.orEmpty() to isZip
    }
    if (rows.isEmpty()) {
        DataMessage.ImportEmpty
    } else {
        DataMessage.Imported(app.repository.importCards(rows, open.takeIf { isZip }))
    }
}.getOrElse { DataMessage.ImportFailed }

/** UTF-8 si le fichier en est, sinon Windows-1252 (fichier réenregistré par Excel « CSV point-virgule »). */
private fun decode(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (e: CharacterCodingException) {
    String(bytes, Charset.forName("windows-1252"))
}

/** Texte du message d'export / import, pour une snackbar. */
fun DataMessage.text(res: Resources): String = when (this) {
    is DataMessage.Exported -> res.getQuantityString(R.plurals.export_done, count, count)

    DataMessage.ExportFailed -> res.getString(R.string.export_failed)

    is DataMessage.Imported -> res.getString(
        R.string.import_done,
        result.imported,
        result.duplicates,
        result.invalid
    )

    DataMessage.ImportFailed -> res.getString(R.string.import_failed)

    DataMessage.ImportEmpty -> res.getString(R.string.import_empty)
}
