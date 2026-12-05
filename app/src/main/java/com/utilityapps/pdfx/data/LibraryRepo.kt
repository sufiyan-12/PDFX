package com.utilityapps.pdfx.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LibFile(
    val path: String, // file path or content:// uri string; the key everywhere
    val name: String,
    val folder: String,
    val size: Long,
    val modified: Long,
    val opened: Long,
    val favorite: Boolean,
    val inLibrary: Boolean,
)

enum class LibSort(val sql: String) {
    DATE("opened DESC, modified DESC"), OLDEST("opened ASC, modified ASC"), MODIFIED("modified DESC"),
    NAME("name COLLATE NOCASE ASC"), NAME_DESC("name COLLATE NOCASE DESC"), SIZE("size DESC"), SIZE_ASC("size ASC")
}

/** FTS4 MATCH expression: every word becomes a prefix term; null if nothing searchable. */
fun ftsQuery(q: String): String? =
    q.split(Regex("\\s+")).map { it.filter(Char::isLetterOrDigit) }.filter { it.isNotEmpty() }
        .joinToString(" ") { "$it*" }.ifEmpty { null }

// shortcut: plain SQLite instead of Room (no KSP needed with AGP 9); same FTS4 schema, move to Room later if wanted.
private class Db(c: Context) : SQLiteOpenHelper(c, "library.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE files(path TEXT PRIMARY KEY, name TEXT NOT NULL, folder TEXT NOT NULL DEFAULT '', size INTEGER NOT NULL DEFAULT 0, modified INTEGER NOT NULL DEFAULT 0, opened INTEGER NOT NULL DEFAULT 0, favorite INTEGER NOT NULL DEFAULT 0, inLibrary INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE VIRTUAL TABLE file_fts USING fts4(path, body, notindexed=path)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
}

class LibraryRepo(context: Context) {
    private val app = context.applicationContext
    private val db by lazy { Db(app).writableDatabase }
    val libraryDir: File get() = File(app.filesDir, "library").also { it.mkdirs() }

    private suspend fun <T> io(b: () -> T) = withContext(Dispatchers.IO) { b() }

    /** Upsert; opened=true marks it as a recent. Pass inLibrary=true for files the app created. */
    suspend fun record(path: String, name: String, size: Long = 0, inLibrary: Boolean = false, opened: Boolean = true) = io {
        val now = System.currentTimeMillis()
        db.execSQL("INSERT OR IGNORE INTO files(path,name) VALUES(?,?)", arrayOf(path, name))
        db.update("files", ContentValues().apply {
            put("name", name); put("size", size); put("modified", now)
            if (opened) put("opened", now)
            if (inLibrary) put("inLibrary", 1)
        }, "path=?", arrayOf(path))
    }

    /** For A5/K3: store OCR/extracted text so search finds the file by content. Call record() first. */
    suspend fun indexText(path: String, text: String) = io {
        db.beginTransaction()
        try {
            db.delete("file_fts", "path=?", arrayOf(path))
            db.insert("file_fts", null, ContentValues().apply { put("path", path); put("body", text) })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** Blank query = all. Otherwise matches name or indexed content. */
    suspend fun list(query: String = "", sort: LibSort = LibSort.DATE, favoritesOnly: Boolean = false,
                     folder: String? = null, libraryOnly: Boolean = false, recentsOnly: Boolean = false, limit: Int = 500): List<LibFile> = io {
        val where = mutableListOf("1=1"); val args = mutableListOf<String>()
        if (query.isNotBlank()) {
            val fts = ftsQuery(query)
            where += "(name LIKE ? ESCAPE '\\'" + (if (fts != null) " OR path IN (SELECT path FROM file_fts WHERE file_fts MATCH ?))" else ")")
            args += "%" + query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            if (fts != null) args += fts
        }
        if (favoritesOnly) where += "favorite=1"
        if (libraryOnly) where += "inLibrary=1"
        if (recentsOnly) where += "opened>0"
        if (folder != null) { where += "folder=?"; args += folder }
        db.rawQuery("SELECT path,name,folder,size,modified,opened,favorite,inLibrary FROM files WHERE ${where.joinToString(" AND ")} ORDER BY ${sort.sql} LIMIT $limit", args.toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(LibFile(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4), c.getLong(5), c.getInt(6) == 1, c.getInt(7) == 1)) }
        }
    }

    suspend fun folders(): List<String> = io {
        db.rawQuery("SELECT DISTINCT folder FROM files WHERE folder<>'' ORDER BY folder", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    suspend fun setFavorite(path: String, fav: Boolean) = io {
        db.update("files", ContentValues().apply { put("favorite", if (fav) 1 else 0) }, "path=?", arrayOf(path))
    }

    suspend fun moveToFolder(path: String, folder: String) = io {
        db.update("files", ContentValues().apply { put("folder", folder.trim()) }, "path=?", arrayOf(path))
    }

    /** Library files are renamed on disk too (path changes); other entries only change their label. False on clash/failure. */
    suspend fun rename(file: LibFile, newName: String): Boolean = io {
        val n = newName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (n.isEmpty()) return@io false
        if (!file.inLibrary) return@io db.update("files", ContentValues().apply { put("name", n) }, "path=?", arrayOf(file.path)) > 0
        val src = File(file.path); val dst = File(src.parentFile, n)
        if (dst.exists() || !src.renameTo(dst)) return@io false
        db.update("files", ContentValues().apply { put("path", dst.path); put("name", n) }, "path=?", arrayOf(file.path))
        db.execSQL("UPDATE file_fts SET path=? WHERE path=?", arrayOf(dst.path, file.path))
        true
    }

    /** Removes the index entry; deletes bytes only for app-library files (never other apps' documents). */
    suspend fun delete(file: LibFile) = io {
        if (file.inLibrary) File(file.path).delete()
        db.delete("files", "path=?", arrayOf(file.path)); db.delete("file_fts", "path=?", arrayOf(file.path))
    }
}
