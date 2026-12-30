package com.debtledger.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import com.debtledger.app.data.local.AppDatabase
import com.debtledger.app.data.local.BackupSettings
import com.debtledger.app.data.local.BackupSettingsDao
import com.debtledger.app.data.local.DB_VERSION
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class BackupService @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val db: AppDatabase,
    private val dao: BackupSettingsDao,
) {
    private val dbName = "debt_ledger.db"
    private val maxTotalBytes = 800L * 1024 * 1024
    private val maxEntries = 20_000

    fun backupDir(): File = (ctx.getExternalFilesDir("backups") ?: File(ctx.filesDir, "backups")).apply { mkdirs() }

    fun checkpoint() {
        runCatching { db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() } }
            .onFailure { Log.w("BackupService", "wal checkpoint failed", it) }
    }

    suspend fun createBackup(): File = withContext(Dispatchers.IO) {
        checkpoint()
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US))
        val out = File(backupDir(), "backup_$stamp.zip")
        ZipOutputStream(FileOutputStream(out).buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(dbName))
            ctx.getDatabasePath(dbName).inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            File(ctx.filesDir, "receipts").listFiles()?.forEach { f ->
                if (f.isFile) {
                    zip.putNextEntry(ZipEntry("receipts/" + f.name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        out
    }

    suspend fun runNow(): File {
        val file = createBackup()
        val s = dao.get() ?: BackupSettings()
        prune(s.maxBackups)
        dao.upsert(s.copy(lastBackupAt = System.currentTimeMillis()))
        return file
    }

    suspend fun runScheduled() {
        val s = dao.get() ?: return
        if (s.enabled) runNow()
    }

    fun prune(max: Int) {
        backupDir().listFiles { f -> f.extension == "zip" }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(max.coerceAtLeast(1))
            ?.forEach { it.delete() }
    }

    /** يتحقق من أن الملف قاعدة SQLite سليمة وتحوي جداول التطبيق وإصدارها غير أحدث من الحالي. */
    private fun validateDb(file: File) {
        val sdb = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        try {
            sdb.rawQuery("PRAGMA integrity_check", null).use { c ->
                if (!c.moveToFirst() || c.getString(0) != "ok") throw IllegalArgumentException("integrity check failed")
            }
            val tables = mutableSetOf<String>()
            sdb.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                while (c.moveToNext()) tables.add(c.getString(0))
            }
            if (!tables.containsAll(listOf("parties", "transactions", "currencies", "app_settings"))) {
                throw IllegalArgumentException("missing tables")
            }
            if (sdb.version > DB_VERSION) throw IllegalArgumentException("database is newer than the app")
        } finally {
            sdb.close()
        }
    }

    private fun copyLimited(input: InputStream, out: OutputStream, budget: LongArray) {
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            budget[0] -= n.toLong()
            if (budget[0] < 0) throw IOException("backup is too large")
            out.write(buf, 0, n)
        }
    }

    /** يستبدل ملف القاعدة بعد التحقق؛ تُنسخ نسخة أمان أولًا ويُجهَّز الملف الجديد قبل حذف القديم. */
    private suspend fun swapDatabase(newDb: File) {
        createBackup()
        db.close()
        val dbFile = ctx.getDatabasePath(dbName)
        val staged = File(dbFile.path + ".new")
        newDb.copyTo(staged, overwrite = true)
        listOf(dbFile, File(dbFile.path + "-wal"), File(dbFile.path + "-shm"), File(dbFile.path + "-journal"))
            .forEach { it.delete() }
        if (!staged.renameTo(dbFile)) {
            staged.copyTo(dbFile, overwrite = true)
            staged.delete()
        }
    }

    suspend fun restore(uri: Uri) = withContext(Dispatchers.IO) {
        val tmp = File(ctx.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var hasDb = false
        var entries = 0
        val budget = longArrayOf(maxTotalBytes)
        val stream = ctx.contentResolver.openInputStream(uri) ?: throw IOException("cannot open")
        stream.use { input ->
            ZipInputStream(input).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    if (++entries > maxEntries) throw IOException("too many entries")
                    val name = entry.name
                    val target = when {
                        name == dbName -> { hasDb = true; File(tmp, dbName) }
                        name.startsWith("receipts/") && !entry.isDirectory -> File(tmp, "receipts/" + File(name).name)
                        else -> null
                    }
                    if (target != null) {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { copyLimited(zip, it, budget) }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        val newDb = File(tmp, dbName)
        if (!hasDb) throw IllegalArgumentException("no database in backup")
        validateDb(newDb)
        swapDatabase(newDb)
        val receipts = File(ctx.filesDir, "receipts")
        val stagedReceipts = File(ctx.filesDir, "receipts.new")
        stagedReceipts.deleteRecursively()
        val source = File(tmp, "receipts")
        if (source.exists()) source.copyRecursively(stagedReceipts, overwrite = true) else stagedReceipts.mkdirs()
        receipts.deleteRecursively()
        if (!stagedReceipts.renameTo(receipts)) stagedReceipts.copyRecursively(receipts, overwrite = true)
        tmp.deleteRecursively()
    }

    suspend fun restoreRawDb(uri: Uri) = withContext(Dispatchers.IO) {
        val tmp = File(ctx.cacheDir, "restore_db").apply { deleteRecursively(); mkdirs() }
        val file = File(tmp, dbName)
        val stream = ctx.contentResolver.openInputStream(uri) ?: throw IOException("cannot open")
        val budget = longArrayOf(maxTotalBytes)
        stream.use { input -> FileOutputStream(file).use { copyLimited(input, it, budget) } }
        validateDb(file)
        swapDatabase(file)
        tmp.deleteRecursively()
    }

    suspend fun dbCopy(): File = withContext(Dispatchers.IO) {
        checkpoint()
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        File(dir, dbName).also { ctx.getDatabasePath(dbName).copyTo(it, overwrite = true) }
    }
}
