package id.sukiapps.hermes.data.agent

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * File jiwa Hermes di filesDir/agent/: soul.md, memory.md, todo.md, agents.md,
 * plus features.md (manual fitur aplikasi, read-only, tidak diedit user).
 * Seed default disalin dari assets/agent/ saat pertama dibuka.
 * Semua fungsi suspend + I/O di Dispatchers.IO — aman dipanggil dari ViewModel.
 */
object AgentFiles {
    const val SOUL = "soul.md"
    const val MEMORY = "memory.md"
    const val TODO = "todo.md"
    const val AGENTS = "agents.md"
    const val IDENTITY = "identity.md"
    const val FEATURES = "features.md"
    // v11 F5: refleksi otomatis + laporan mingguan (ditulis ReflectionHelper,
    // dibaca tab Identitas Layar Agen — editor yang sama dengan soul.md).
    const val INSIGHTS = "insights.md"
    const val WEEKLY = "weekly.md"
    const val OPERATING_SYSTEM = "operating-system.md"
    const val POLICY = "policy.md"
    const val CODE = "code.md"
    const val SKILL = "SKILL.md"

    val ALL = listOf(
        SOUL, MEMORY, TODO, AGENTS, IDENTITY, FEATURES, INSIGHTS, WEEKLY,
        OPERATING_SYSTEM, POLICY, CODE, SKILL
    )

    /** Tanda tangan sinkronisasi: berubah bila file mana pun berubah. */
    fun signatureOf(entries: List<Triple<String, Long, Long>>): String =
        entries.sortedBy { it.first }
            .joinToString("|") { "${it.first}:${it.second}:${it.third}" }
            .hashCode().toString(16)

    fun signature(ctx: Context): String {
        val d = dir(ctx)
        val names = (ALL + (d.listFiles()
            ?.filter { it.name.endsWith(".md") }?.map { it.name }
            ?: emptyList())).distinct()
        return signatureOf(names.map { n ->
            val f = File(d, n)
            Triple(n, if (f.exists()) f.length() else -1L,
                if (f.exists()) f.lastModified() else 0L)
        })
    }

    /** Semua .md: yang dikenal (ada/belum) + temuan lain di folder. */
    fun listAll(ctx: Context): List<Pair<String, Boolean>> {
        val d = dir(ctx)
        val found = d.listFiles()?.filter { it.name.endsWith(".md") }
            ?.map { it.name } ?: emptyList()
        return (ALL + found).distinct().sorted()
            .map { it to File(d, it).exists() }
    }

    fun dir(ctx: Context): File = File(ctx.filesDir, "agent").apply { mkdirs() }

    suspend fun seedIfNeeded(ctx: Context) = withContext(Dispatchers.IO) {
        val d = dir(ctx)
        for (name in ALL) {
            val f = File(d, name)
            if (!f.exists()) {
                try {
                    ctx.assets.open("agent/$name").use { ins ->
                        f.outputStream().use { out -> ins.copyTo(out) }
                    }
                } catch (e: Exception) {
                    // Asset hilang (mis. build parsial) — buat file kosong, jangan crash.
                    runCatching { f.writeText("") }
                }
            }
        }
    }

    suspend fun read(ctx: Context, name: String): String = withContext(Dispatchers.IO) {
        require(name.endsWith(".md") && !name.contains("/")) { "unknown agent file: $name" }
        seedIfNeeded(ctx)
        // Anti force close file besar (benchmark memory.md 24 MB):
        // baca maksimum 500 KB pertama; sisanya lewat readChunk.
        readChunk(ctx, name, 0, MAX_EDIT_BYTES.toInt())
    }

    suspend fun write(ctx: Context, name: String, text: String) =
        withContext(Dispatchers.IO) {
            require(name.endsWith(".md") && !name.contains("/")) { "unknown agent file: $name" }
            seedIfNeeded(ctx)
            val target = File(dir(ctx), name)
            if (target.exists() && target.length() > 0) {
                val backupDir = File(dir(ctx), ".backup").apply { mkdirs() }
                runCatching {
                    target.copyTo(
                        File(backupDir, "$name.${System.currentTimeMillis()}.bak"),
                        overwrite = true
                    )
                }
            }
            val tmp = File(dir(ctx), "$name.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(target)) target.writeText(text)
        }

    const val MAX_EDIT_BYTES = 500_000L
    const val PREVIEW_BYTES = 200_000

    fun fileSize(ctx: Context, name: String): Long =
        File(dir(ctx), name).let { if (it.exists()) it.length() else 0L }

    /** Baca chunk aman file besar: tidak pernah memuat 24 MB ke UI. */
    suspend fun readChunk(
        ctx: Context, name: String, offset: Long = 0, maxBytes: Int = PREVIEW_BYTES
    ): String = withContext(Dispatchers.IO) {
        runCatching {
            val f = File(dir(ctx), name)
            if (!f.exists()) return@runCatching ""
            f.inputStream().use { ins ->
                ins.skip(offset)
                val buf = ByteArray(maxBytes)
                val read = ins.read(buf)
                if (read <= 0) "" else String(buf, 0, read, Charsets.UTF_8)
            }
        }.getOrDefault("")
    }

    /** Hapus dengan backup rollback di agent/.backup/. */
    suspend fun deleteWithBackup(ctx: Context, name: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val f = File(dir(ctx), name)
                if (!f.exists()) return@runCatching null
                val backupDir = File(dir(ctx), ".backup").apply { mkdirs() }
                val backup = File(backupDir,
                    "$name.${System.currentTimeMillis()}.bak")
                f.copyTo(backup, overwrite = true)
                f.delete()
                f.writeText("")
                backup.absolutePath
            }.getOrNull()
        }

    suspend fun restoreBackup(ctx: Context, backupPath: String, name: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                File(backupPath).copyTo(File(dir(ctx), name), overwrite = true)
                true
            }.getOrDefault(false)
        }

    /** Append satu blok ke memory.md (dipakai MemoryWriter). */
    suspend fun appendMemory(ctx: Context, block: String) =
        withContext(Dispatchers.IO) {
            seedIfNeeded(ctx)
            File(dir(ctx), MEMORY).appendText(block)
        }
}
