package id.sukiapps.hermes.data.agenthub

import android.content.Context
import id.sukiapps.hermes.domain.memory.MemoryDoc
import id.sukiapps.hermes.domain.memory.MemoryV2
import id.sukiapps.hermes.domain.phase23.ArtifactDoc
import id.sukiapps.hermes.domain.phase23.ProjectWorkspace
import id.sukiapps.hermes.domain.phase23.RagChunk
import id.sukiapps.hermes.domain.phase23.TraceEvent
import id.sukiapps.hermes.domain.skills.SkillCatalog
import id.sukiapps.hermes.domain.skills.SkillDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Penyimpanan lokal Agent Hub (putaran 2): semua di filesDir/agenthub/,
 * tanpa mengubah skema Room (data chat lama aman, tidak ada migrasi).
 * Secret TIDAK disimpan di sini — hanya di KeyVault.
 */
object AgentHubStore {
    fun dir(ctx: Context): File = File(ctx.filesDir, "agenthub").apply { mkdirs() }
    private fun file(ctx: Context, name: String) = File(dir(ctx), name)

    // ---------- Skills: filesDir/agenthub/skills/<nama>.md ----------
    fun skillsDir(ctx: Context): File = File(dir(ctx), "skills").apply { mkdirs() }

    fun listSkills(ctx: Context): List<SkillDocument> =
        skillsDir(ctx).listFiles { f -> f.extension == "md" }
            ?.mapNotNull { f -> SkillCatalog.parse(runCatching { f.readText() }.getOrDefault("")) }
            ?.sortedBy { it.meta.name } ?: emptyList()

    fun saveSkill(ctx: Context, markdown: String): SkillDocument? {
        val doc = SkillCatalog.parse(markdown) ?: return null
        File(skillsDir(ctx), "${doc.meta.name}.md").writeText(markdown)
        return doc
    }

    fun deleteSkill(ctx: Context, name: String) {
        File(skillsDir(ctx), "$name.md").delete()
    }

    // ---------- Memory v2: agenthub/memory-v2.md ----------
    fun readMemory(ctx: Context): MemoryDoc {
        val f = file(ctx, "memory-v2.md")
        if (!f.exists()) {
            // Seed dari memory.md lama bila ada (tidak menghapus yang lama).
            val legacy = File(ctx.filesDir, "agent/memory.md")
            val seed = if (legacy.exists()) legacy.readText() else ""
            val doc = MemoryV2.parse(seed)
            writeMemory(ctx, doc)
            return doc
        }
        return MemoryV2.parse(f.readText())
    }

    fun writeMemory(ctx: Context, doc: MemoryDoc) {
        file(ctx, "memory-v2.md").writeText(MemoryV2.render(doc))
    }

    // ---------- Projects: projects.json ----------
    fun listProjects(ctx: Context): List<ProjectWorkspace> {
        val f = file(ctx, "projects.json")
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ProjectWorkspace(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    instructions = o.optString("instructions"),
                    conversationIds = o.optJSONArray("convs")?.let { a ->
                        (0 until a.length()).map { a.getLong(it) }.toSet()
                    } ?: emptySet()
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveProjects(ctx: Context, projects: List<ProjectWorkspace>) {
        val arr = JSONArray()
        projects.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id); put("name", p.name)
                put("instructions", p.instructions)
                put("convs", JSONArray(p.conversationIds.toList()))
            })
        }
        file(ctx, "projects.json").writeText(arr.toString())
    }

    fun activeProjectId(ctx: Context): String =
        file(ctx, "active-project.txt").let {
            if (it.exists()) it.readText().trim() else ""
        }

    fun setActiveProject(ctx: Context, id: String) =
        file(ctx, "active-project.txt").writeText(id)

    fun activeProjectBlock(ctx: Context): String {
        val id = activeProjectId(ctx)
        if (id.isBlank()) return ""
        return listProjects(ctx).firstOrNull { it.id == id }?.systemBlock().orEmpty()
    }

    // ---------- Canvas: canvas.json ----------
    fun listCanvas(ctx: Context): List<ArtifactDoc> {
        val f = file(ctx, "canvas.json")
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val vers = o.optJSONArray("versions") ?: JSONArray()
                ArtifactDoc(
                    id = o.optString("id"), title = o.optString("title"),
                    kind = o.optString("kind", "dokumen"),
                    versions = (0 until vers.length()).map { vers.getString(it) }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveCanvas(ctx: Context, docs: List<ArtifactDoc>) {
        val arr = JSONArray()
        docs.forEach { d ->
            arr.put(JSONObject().apply {
                put("id", d.id); put("title", d.title); put("kind", d.kind)
                put("versions", JSONArray(d.versions))
            })
        }
        file(ctx, "canvas.json").writeText(arr.toString())
    }

    // ---------- RAG dokumen: rag.json (chunk teks; embedding opsional) ----------
    fun listRagChunks(ctx: Context): List<RagChunk> {
        val f = file(ctx, "rag.json")
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val emb = o.optJSONArray("emb")?.let { a ->
                    FloatArray(a.length()) { j -> a.optDouble(j).toFloat() }
                }
                RagChunk(o.optString("id"), o.optString("source"),
                    o.optString("text"), emb)
            }
        }.getOrDefault(emptyList())
    }

    fun saveRagChunks(ctx: Context, chunks: List<RagChunk>) {
        val arr = JSONArray()
        chunks.take(2_000).forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id); put("source", c.source); put("text", c.text)
                c.embedding?.let { e ->
                    put("emb", JSONArray(e.map { it.toDouble() }))
                }
            })
        }
        file(ctx, "rag.json").writeText(arr.toString())
    }

    // ---------- MCP server allowlist: mcp.json (tanpa token) ----------
    data class McpEntry(val name: String, val url: String)

    fun listMcp(ctx: Context): List<McpEntry> {
        val f = file(ctx, "mcp.json")
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                McpEntry(o.optString("name"), o.optString("url"))
            }
        }.getOrDefault(emptyList())
    }

    fun saveMcp(ctx: Context, entries: List<McpEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply { put("name", e.name); put("url", e.url) })
        }
        file(ctx, "mcp.json").writeText(arr.toString())
    }

    // ---------- Konfigurasi provider (endpoint saja; key di KeyVault) ----------
    fun providerConfig(ctx: Context): JSONObject {
        val f = file(ctx, "providers.json")
        return if (f.exists()) runCatching { JSONObject(f.readText()) }
            .getOrDefault(JSONObject()) else JSONObject()
    }

    fun saveProviderConfig(ctx: Context, cfg: JSONObject) =
        file(ctx, "providers.json").writeText(cfg.toString())

    // ---------- Trace: trace.jsonl ----------
    fun appendTrace(ctx: Context, e: TraceEvent) {
        runCatching {
            file(ctx, "trace.jsonl").appendText(
                JSONObject().apply {
                    put("at", e.at); put("kind", e.kind)
                    put("detail", e.detail.take(300))
                    put("durationMs", e.durationMs); put("ok", e.ok)
                }.toString() + "\n"
            )
        }
    }

    fun readTrace(ctx: Context, limit: Int = 200): List<TraceEvent> {
        val f = file(ctx, "trace.jsonl")
        if (!f.exists()) return emptyList()
        return f.readLines().takeLast(limit).mapNotNull { line ->
            runCatching {
                val o = JSONObject(line)
                TraceEvent(
                    o.optLong("at"), o.optString("kind"), o.optString("detail"),
                    o.optLong("durationMs"), o.optBoolean("ok", true)
                )
            }.getOrNull()
        }
    }

    // ---------- Sandbox workspace ----------
    fun sandboxDir(ctx: Context): File =
        File(dir(ctx), "sandbox").apply { mkdirs() }

    // ---------- Konteks tertunda untuk chat berikutnya ----------
    fun setPendingContext(ctx: Context, text: String) =
        file(ctx, "pending-context.txt").writeText(text.take(12_000))

    fun takePendingContext(ctx: Context): String {
        val f = file(ctx, "pending-context.txt")
        if (!f.exists()) return ""
        val t = f.readText().trim()
        f.delete()
        return t
    }
}
