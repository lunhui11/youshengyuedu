package com.example.voicebook.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.OpenableColumns
import com.example.voicebook.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LibraryRepository(private val context: Context) {
    private val db = Db(context)
    private val readingCache=ReadingAnalysisCache(java.io.File(context.cacheDir,"reading-analysis-v1.json"))

    fun analysis(id:Long):AnalysisResult {
        val base=readingCache.get(id) { RuleBasedAnalyzer().analyze(content(id),emptyMap()) }
        val overrides=profiles(id)
        if(overrides.isEmpty()) return base
        val characters=base.characters.map { overrides[it.detectedName] ?: it } +
            overrides.filterKeys { key -> base.characters.none { it.detectedName==key } }.values
        return base.copy(characters=characters.distinctBy { it.name })
    }

    suspend fun import(uri: Uri): Result<Book> = withContext(Dispatchers.IO) { runCatching {
        // Re-selecting a URI must not replace its row and erase position/character mappings.
        val existing = db.readableDatabase.rawQuery(
            "SELECT id,title,uri,encoding,size,position FROM books WHERE uri=?", arrayOf(uri.toString())
        ).use { c -> if (c.moveToFirst()) Book(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4),c.getInt(5)) else null }
        if (existing != null) return@runCatching existing
        val cr = context.contentResolver
        val meta = if(uri.scheme=="file") java.io.File(uri.path.orEmpty()).let { it.name to it.length() } else cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) Pair(c.getString(0) ?: "未命名.txt", if (c.isNull(1)) -1L else c.getLong(1)) else Pair("未命名.txt", -1L)
        } ?: Pair("未命名.txt", -1L)
        require(meta.second < 0 || meta.second <= TextDecoder.MAX_BYTES) { "文件超过 20 MB；MVP 为避免内存压力暂不导入，请先拆分文件。" }
        val bytes = cr.openInputStream(uri)?.use { input -> input.readBytesLimited(TextDecoder.MAX_BYTES) } ?: error("无法打开文件")
        val decoded = TextDecoder.decode(bytes)
        val title = meta.first.replace(Regex("\\.txt$",RegexOption.IGNORE_CASE),"")
        val values = ContentValues().apply { put("title", title); put("uri", uri.toString()); put("encoding", decoded.charset); put("size", bytes.size); put("content", decoded.text); put("position", 0) }
        val id = db.writableDatabase.insertWithOnConflict("books", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        Book(id, title, uri.toString(), decoded.charset, bytes.size.toLong())
    } }

    fun books(): List<Book> = db.readableDatabase.rawQuery("SELECT id,title,uri,encoding,size,position FROM books ORDER BY id DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(Book(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4), c.getInt(5))) }
    }
    fun content(id: Long): String = db.readableDatabase.rawQuery("SELECT content FROM books WHERE id=?", arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.getString(0) else "" }
    fun savePosition(id: Long, position: Int) { db.writableDatabase.execSQL("UPDATE books SET position=? WHERE id=?", arrayOf<Any>(position, id)) }
    fun profiles(bookId: Long): Map<String, CharacterProfile> = db.readableDatabase.rawQuery("SELECT detected_name,name,gender,confidence,evidence,voice,manual FROM characters WHERE book_id=?", arrayOf(bookId.toString())).use { c ->
        buildMap { while(c.moveToNext()) put(c.getString(0), CharacterProfile(c.getString(1), Gender.valueOf(c.getString(2)), c.getFloat(3), c.getString(4).split("｜").filter(String::isNotBlank), c.getString(5), c.getInt(6)==1,c.getString(0))) }
    }
    fun saveProfile(bookId: Long, p: CharacterProfile) {
        val v = ContentValues().apply { put("book_id",bookId);put("detected_name",p.detectedName);put("name",p.name);put("gender",p.gender.name);put("confidence",p.confidence);put("evidence",p.evidence.joinToString("｜"));put("voice",p.voiceName);put("manual",if(p.manual)1 else 0) }
        db.writableDatabase.insertWithOnConflict("characters", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun java.io.InputStream.readBytesLimited(max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024); var total = 0L
        while (true) { val n = read(buf); if (n < 0) break; total += n; require(total <= max) { "文件超过 20 MB" }; out.write(buf,0,n) }
        return out.toByteArray()
    }

    private class Db(ctx: Context): SQLiteOpenHelper(ctx,"voicebook.db",null,1) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE books(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,uri TEXT UNIQUE NOT NULL,encoding TEXT NOT NULL,size INTEGER NOT NULL,content TEXT NOT NULL,position INTEGER NOT NULL DEFAULT 0)")
            d.execSQL("CREATE TABLE characters(book_id INTEGER NOT NULL,detected_name TEXT NOT NULL,name TEXT NOT NULL,gender TEXT NOT NULL,confidence REAL NOT NULL,evidence TEXT NOT NULL,voice TEXT,manual INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(book_id,detected_name))")
        }
        override fun onUpgrade(d: SQLiteDatabase, old: Int, new: Int) = Unit
    }
}
