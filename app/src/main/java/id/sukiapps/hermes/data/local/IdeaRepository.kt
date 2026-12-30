package id.sukiapps.hermes.data.local

import id.sukiapps.hermes.domain.AIProvider
import id.sukiapps.hermes.domain.ChatMessage
import id.sukiapps.hermes.domain.ChatRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Repository Ide. Generate memakai AIProvider (chat completions yang
 * sudah ada) dengan system prompt khusus; hasilnya di-parse dan disimpan
 * ke tabel ideas.
 */
@Singleton
class IdeaRepository @Inject constructor(
    private val dao: AppDao,
    private val ai: AIProvider,
    private val prefs: AppPrefs,
    private val chatRepo: ChatRepository
) {
    fun ideas(): Flow<List<IdeaEntity>> = dao.ideas()

    suspend fun addIdea(title: String, body: String, source: String = "manual"): Long {
        val t = title.trim()
        if (t.isEmpty()) return -1L
        return try {
            dao.insertIdea(
                IdeaEntity(title = t, body = body.trim(), source = source)
            )
        } catch (e: Exception) {
            -1L
        }
    }

    suspend fun deleteIdea(id: Long) {
        try {
            dao.deleteIdea(id)
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    /**
     * Generate 5 ide dari konteks obrolan terakhir via AI.
     * @return Result daftar ide yang tersimpan.
     */
    suspend fun generateFromChat(): Result<List<IdeaEntity>> =
        withContext(Dispatchers.IO) {
            try {
                val model = prefs.model
                if (model.isBlank()) {
                    return@withContext Result.failure(
                        Exception("Pilih model dulu di Pengaturan.")
                    )
                }
                val convId = prefs.currentConvId
                val context = if (convId > 0) {
                    chatRepo.lastMessages(convId, 10)
                        .joinToString("\n") { "[${it.role}]: ${it.content.take(400)}" }
                } else {
                    ""
                }
                if (context.isBlank()) {
                    return@withContext Result.failure(
                        Exception("Belum ada obrolan untuk dijadikan konteks.")
                    )
                }
                val req = ChatRequest(
                    model = model,
                    systemPrompt = "Kamu generator ide ringkas. Dari konteks obrolan berikut, " +
                        "hasilkan TEPAT 5 ide praktis. Format WAJIB:\n" +
                        "1. Judul ide — satu kalimat penjelasan.\n" +
                        "2. Judul ide — satu kalimat penjelasan.\n" +
                        "Hanya keluarkan 5 baris itu, tanpa pembuka/penutup.",
                    history = emptyList(),
                    prompt = "Konteks obrolan:\n$context",
                    maxTokens = 600
                )
                val sb = StringBuilder()
                ai.chatStream(req).collect { sb.append(it) }
                val ideas = parseIdeas(sb.toString())
                if (ideas.isEmpty()) {
                    return@withContext Result.failure(
                        Exception("AI tidak mengembalikan ide yang bisa di-parse.")
                    )
                }
                val saved = ideas.map { (title, body) ->
                    val id = dao.insertIdea(
                        IdeaEntity(title = title, body = body, source = "ai")
                    )
                    IdeaEntity(id, title, body, "ai")
                }
                Result.success(saved)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** Parse "1. Judul — penjelasan" → (judul, penjelasan). */
    internal fun parseIdeas(text: String): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        for (line in text.lines()) {
            val m = Regex("^\\d+[.)]\\s*(.+)$").find(line.trim()) ?: continue
            val rest = m.groupValues[1].trim()
            if (rest.isEmpty()) continue
            val parts = rest.split(Regex("\\s+[—–-]\\s+"), limit = 2)
            val title = parts[0].trim().take(120)
            val body = parts.getOrNull(1)?.trim().orEmpty()
            if (title.isNotEmpty()) out.add(title to body)
        }
        return out.take(5)
    }
}
