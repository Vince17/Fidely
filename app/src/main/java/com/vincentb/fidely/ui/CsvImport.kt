package com.vincentb.fidely.ui

import android.content.res.Resources
import android.net.Uri
import com.vincentb.fidely.CardsApp
import com.vincentb.fidely.R
import com.vincentb.fidely.data.CardsCsv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Selon l'appli d'origine, un CSV peut être déclaré en texte, en CSV ou en binaire. */
val CSV_IMPORT_MIME_TYPES = arrayOf(
    "text/*",
    "application/csv",
    "application/vnd.ms-excel",
    "application/octet-stream"
)

/** Lit le CSV pointé par [uri] et importe ses cartes ; renvoie le message à afficher. */
suspend fun importCsv(app: CardsApp, uri: Uri): DataMessage {
    val rows = runCatching {
        withContext(Dispatchers.IO) {
            val bytes = app.contentResolver.openInputStream(uri)
                ?.use { it.readBytes() } ?: error("Flux indisponible")
            CardsCsv.read(decode(bytes))
        }
    }.getOrNull()
    return when {
        rows == null -> DataMessage.ImportFailed
        rows.isEmpty() -> DataMessage.ImportEmpty
        else -> DataMessage.Imported(app.repository.importCsv(rows))
    }
}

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
