package com.naxa.core.offline

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Exports the local Room database and its WAL sidecars; no network request is made. */
object LocalDatabaseExport {
    suspend fun createArchive(context: Context, database: KioskoOfflineDatabase): File = withContext(Dispatchers.IO) {
        val db = context.getDatabasePath(KioskoOfflineDatabase.FILE_NAME)
        require(db.isFile) { "LOCAL_DATABASE_NOT_FOUND" }
        database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { /* consume checkpoint result */ }
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
            .withZone(ZoneId.of("Africa/Douala")).format(Instant.now())
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val archive = File(directory, "kiosko_local_data_$stamp.zip")
        ZipOutputStream(FileOutputStream(archive)).use { zip ->
            listOf(db, File(db.path + "-wal"), File(db.path + "-shm"))
                .filter { it.isFile && it.length() > 0L }
                .forEach { file ->
                    zip.putNextEntry(ZipEntry(file.name))
                    FileInputStream(file).use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                }
            zip.putNextEntry(ZipEntry("EXPORT_NOTICE.txt"))
            zip.write(("Export local volontaire — ${stamp}\n" +
                "Cette archive contient les données conservées sur cet appareil.\n" +
                "Elle n'a pas été transmise à Kiosko ni à un serveur. Protégez ce fichier.\n")
                .toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        archive
    }

    fun share(context: Context, archive: File) {
        require(archive.isFile)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.kiosko_export", archive)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(send, context.getString(com.naxa.core.R.string.local_export_title)))
    }
}
