package com.naxa.core.offline

import android.content.Context
import android.database.sqlite.SQLiteDatabase as AndroidSQLiteDatabase
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import net.zetetic.database.sqlcipher.SQLiteDatabase as SQLCipherDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Creates a SQLCipher key protected by a non-exportable Android Keystore AES-GCM key.
 * The SQLCipher passphrase is persisted only as authenticated ciphertext in app-private
 * preferences; the clear passphrase is retained in memory for the lifetime of this process.
 */
internal object EncryptedDatabaseSupport {
    private const val PREFERENCES = "kiosko_database_key_v1"
    private const val KEY_ALIAS = "com.naxa.kiosko.database-key.v1"
    private const val IV_KEY = "iv"
    private const val CIPHERTEXT_KEY = "ciphertext"
    private const val TEMP_SUFFIX = ".cipher-migration.tmp"
    private const val BACKUP_SUFFIX = ".plaintext-backup"
    private const val SQLITE_HEADER = "SQLite format 3\u0000"

    @Volatile
    private var processPassphrase: ByteArray? = null

    @Synchronized
    fun openHelperFactory(context: Context, databaseFile: File): SupportOpenHelperFactory {
        System.loadLibrary("sqlcipher")
        val backup = File(databaseFile.path + BACKUP_SUFFIX)
        val temporary = File(databaseFile.path + TEMP_SUFFIX)

        val requiresExistingKey = databaseFile.exists() &&
            databaseFile.length() > 0L && !hasPlainSqliteHeader(databaseFile)
        val passphrase = loadOrCreatePassphrase(context, allowCreate = !requiresExistingKey)
        recoverInterruptedMigration(databaseFile, backup, temporary, passphrase)

        if (databaseFile.exists() && databaseFile.length() > 0L) {
            if (hasPlainSqliteHeader(databaseFile)) {
                migratePlaintextDatabase(databaseFile, backup, temporary, passphrase)
            } else {
                verifyEncryptedDatabase(databaseFile, passphrase)
                if (backup.exists() && !backup.delete()) {
                    error("Unable to remove the previous plaintext database backup")
                }
            }
        }

        return SupportOpenHelperFactory(passphrase)
    }

    private fun loadOrCreatePassphrase(context: Context, allowCreate: Boolean): ByteArray {
        processPassphrase?.let { return it }
        val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val encodedIv = preferences.getString(IV_KEY, null)
        val encodedCiphertext = preferences.getString(CIPHERTEXT_KEY, null)

        val passphraseHex = when {
            encodedIv != null && encodedCiphertext != null -> {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    getOrCreateKeystoreKey(),
                    GCMParameterSpec(128, Base64.decode(encodedIv, Base64.NO_WRAP)),
                )
                val rawKey = cipher.doFinal(Base64.decode(encodedCiphertext, Base64.NO_WRAP))
                try {
                    rawKey.joinToString("") { "%02x".format(it.toInt() and 0xff) }
                } finally {
                    rawKey.fill(0)
                }
            }
            encodedIv == null && encodedCiphertext == null && allowCreate -> {
                val rawKey = ByteArray(32).also(SecureRandom()::nextBytes)
                try {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey())
                    val sealed = cipher.doFinal(rawKey)
                    val saved = preferences.edit()
                        .putString(IV_KEY, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                        .putString(CIPHERTEXT_KEY, Base64.encodeToString(sealed, Base64.NO_WRAP))
                        .commit()
                    check(saved) { "Unable to persist the encrypted database key" }
                    rawKey.joinToString("") { "%02x".format(it.toInt() and 0xff) }
                } finally {
                    rawKey.fill(0)
                }
            }
            else -> error("The encrypted database key is missing or incomplete; refusing to replace it")
        }

        return passphraseHex.toByteArray(Charsets.UTF_8).also { processPassphrase = it }
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun recoverInterruptedMigration(database: File, backup: File, temporary: File, passphrase: ByteArray) {
        if (!database.exists() && backup.exists()) {
            if (temporary.exists() && runCatching { verifyEncryptedDatabase(temporary, passphrase) }.isSuccess) {
                check(temporary.renameTo(database)) { "Unable to complete encrypted database recovery" }
                check(backup.delete()) { "Unable to remove the previous plaintext database backup" }
                deleteSidecars(database)
                return
            }
            temporary.delete()
            check(backup.renameTo(database)) { "Unable to restore the original database after interrupted migration" }
        }
        if (database.exists() && !hasPlainSqliteHeader(database)) {
            verifyEncryptedDatabase(database, passphrase)
            if (backup.exists()) check(backup.delete()) {
                "Unable to remove the previous plaintext database backup"
            }
            temporary.delete()
            deleteSidecars(backup)
        }
    }

    private fun migratePlaintextDatabase(database: File, backup: File, temporary: File, passphrase: ByteArray) {
        check(!backup.exists()) {
            "A plaintext backup already exists; refusing to overwrite it during database migration"
        }
        if (temporary.exists()) check(temporary.delete()) { "Unable to clear an incomplete encrypted database" }

        checkpointPlaintextDatabase(database)
        val passphraseText = String(passphrase, Charsets.UTF_8)
        val plain = SQLCipherDatabase.openDatabase(
            database.absolutePath,
            "",
            null,
            SQLCipherDatabase.OPEN_READWRITE,
            null,
        )
        try {
            val escapedPath = temporary.absolutePath.replace("'", "''")
            val escapedKey = passphraseText.replace("'", "''")
            plain.execSQL("ATTACH DATABASE '$escapedPath' AS encrypted KEY '$escapedKey'")
            plain.rawQuery("SELECT sqlcipher_export('encrypted')", null).use { cursor ->
                check(cursor.moveToFirst()) { "SQLCipher export did not return a result" }
            }
            plain.execSQL("DETACH DATABASE encrypted")
        } finally {
            plain.close()
        }

        verifyEncryptedDatabase(temporary, passphrase)
        deleteSidecars(database)
        deleteSidecars(temporary)

        check(database.renameTo(backup)) { "Unable to stage the original plaintext database" }
        if (!temporary.renameTo(database)) {
            backup.renameTo(database)
            error("Unable to replace the plaintext database with its encrypted copy")
        }

        verifyEncryptedDatabase(database, passphrase)
        check(backup.delete()) { "Encrypted database is ready, but the plaintext backup could not be removed" }
        deleteSidecars(backup)
    }

    private fun checkpointPlaintextDatabase(database: File) {
        val plain = AndroidSQLiteDatabase.openDatabase(
            database.absolutePath,
            null,
            AndroidSQLiteDatabase.OPEN_READWRITE,
        )
        try {
            plain.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { cursor ->
                if (cursor.moveToFirst()) {
                    check(cursor.getInt(0) == 0) { "Unable to checkpoint the existing plaintext database" }
                }
            }
        } finally {
            plain.close()
        }
    }

    private fun verifyEncryptedDatabase(database: File, passphrase: ByteArray) {
        val cipherDb = SQLCipherDatabase.openDatabase(
            database.absolutePath,
            passphrase,
            null,
            SQLCipherDatabase.OPEN_READWRITE,
            null,
        )
        try {
            cipherDb.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok") {
                    "Encrypted database integrity check failed"
                }
            }
            cipherDb.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name='room_master_table'",
                null,
            ).use { cursor ->
                check(cursor.moveToFirst()) { "Encrypted database is missing Room metadata" }
            }
        } finally {
            cipherDb.close()
        }
    }

    private fun hasPlainSqliteHeader(database: File): Boolean {
        if (!database.isFile || database.length() < SQLITE_HEADER.length) return false
        val header = ByteArray(SQLITE_HEADER.length)
        FileInputStream(database).use { input ->
            var offset = 0
            while (offset < header.size) {
                val read = input.read(header, offset, header.size - offset)
                if (read < 0) return false
                offset += read
            }
        }
        return String(header, Charsets.US_ASCII) == SQLITE_HEADER
    }

    private fun deleteSidecars(file: File) {
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            val sidecar = File(file.path + suffix)
            if (sidecar.exists()) check(sidecar.delete()) { "Unable to remove database sidecar: $suffix" }
        }
    }
}
