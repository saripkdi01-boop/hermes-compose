package id.sukiapps.hermes.domain.memory

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import kotlin.math.sqrt

/**
 * Code87: memori lokal SQLite FTS5 + pencarian vektor lokal.
 * FTS5 untuk kata persis, vektor hash-ngram (128 dim, cosine) untuk
 * kemiripan makna kasar tanpa model eksternal/jaringan. Semua lokal.
 */
class MemorySearch(context: Context) {
    private val db: SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(
        File(context.filesDir, "hermes-runtime/memory-search.db")
            .apply { parentFile?.mkdirs() }, null
    )

    init {
        db.execSQL(
            "CREATE VIRTUAL TABLE IF NOT EXISTS memory_fts " +
                "USING fts5(title, body)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS memory_vec " +
                "(id INTEGER PRIMARY KEY, title TEXT, body TEXT, vec TEXT)"
        )
    }

    fun index(title: String, body: String) {
        db.execSQL("INSERT INTO memory_fts(title, body) VALUES(?, ?)",
            arrayOf(title, body))
        db.execSQL("INSERT INTO memory_vec(title, body, vec) VALUES(?, ?, ?)",
            arrayOf(title, body, embed("$title $body").joinToString(",")))
    }

    data class Hit(val title: String, val snippet: String, val score: Double)

    fun search(query: String, limit: Int = 8): List<Hit> {
        val hits = LinkedHashMap<String, Hit>()
        // FTS5: kata persis, peringkat bm25.
        runCatching {
            val ftsQuery = query.split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .joinToString(" OR ") { "\"${it.replace("\"", "")}\"" }
            if (ftsQuery.isNotBlank()) {
                db.rawQuery(
                    "SELECT title, snippet(memory_fts, 1, '[', ']', '…', 12), " +
                        "bm25(memory_fts) FROM memory_fts " +
                        "WHERE memory_fts MATCH ? ORDER BY bm25(memory_fts) LIMIT ?",
                    arrayOf(ftsQuery, limit.toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        hits[c.getString(0)] = Hit(
                            c.getString(0), c.getString(1),
                            1.0 / (1.0 + kotlin.math.abs(c.getDouble(2)))
                        )
                    }
                }
            }
        }
        // Vektor lokal: cosine embedding hash-ngram.
        val qv = embed(query)
        db.rawQuery("SELECT title, body, vec FROM memory_vec", null).use { c ->
            while (c.moveToNext()) {
                val vec = c.getString(2).split(",")
                    .mapNotNull { it.toDoubleOrNull() }.toDoubleArray()
                val score = cosine(qv, vec)
                if (score > 0.15) {
                    val title = c.getString(0)
                    val old = hits[title]
                    if (old == null || score > old.score) {
                        hits[title] = Hit(title, c.getString(1).take(160), score)
                    }
                }
            }
        }
        return hits.values.sortedByDescending { it.score }.take(limit)
    }

    companion object {
        const val DIM = 128
        fun embed(text: String): DoubleArray {
            val vec = DoubleArray(DIM)
            val tokens = text.lowercase().split(Regex("[^a-z0-9]+"))
                .filter { it.length > 2 }
            for (token in tokens) {
                vec[(token.hashCode() and Int.MAX_VALUE) % DIM] += 1.0
                // trigram karakter untuk kemiripan ejaan.
                for (i in 0..token.length - 3) {
                    val tri = token.substring(i, i + 3)
                    vec[(tri.hashCode() and Int.MAX_VALUE) % DIM] += 0.5
                }
            }
            val norm = sqrt(vec.sumOf { it * it })
            if (norm > 0) for (i in vec.indices) vec[i] /= norm
            return vec
        }
        fun cosine(a: DoubleArray, b: DoubleArray): Double {
            var dot = 0.0
            for (i in 0 until minOf(a.size, b.size)) dot += a[i] * b[i]
            return dot
        }
    }
}
