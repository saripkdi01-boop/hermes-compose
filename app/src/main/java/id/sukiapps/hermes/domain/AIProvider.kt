package id.sukiapps.hermes.domain

import kotlinx.coroutines.flow.Flow

/**
 * Kontrak provider AI — versi suspend/Flow dari legacy AIProvider (callback).
 * Implementasi: ChatRemoteRepository (Jerouter, OpenAI-compatible).
 */
interface AIProvider {
    /**
     * Daftar id model dari GET {base}/models.
     * @param force true = lewati cache 24 jam, selalu hit network.
     */
    suspend fun models(force: Boolean = false): List<String>

    /**
     * Validasi live: model bisa dipakai API key saat ini.
     * Implementasi: POST /chat/completions minimal (ping, max_tokens=1).
     * @throws AIHttpException dengan pesan Indonesia bila gagal.
     */
    suspend fun validateModel(model: String)

    /**
     * Chat streaming. Mengalirkan token incremental; selesai saat [DONE].
     * Pembatalan: batalkan coroutine pengoleksi (call HTTP ikut dibatalkan).
     */
    fun chatStream(request: ChatRequest): Flow<String>

    /**
     * Chat streaming dengan tool-loop read-only tervalidasi.
     * Default: tanpa tool (provider lama tetap kompatibel).
     * [onToolEvent]: (nama, fase RUNNING/SUCCESS/FAILED, sukses, ms,
     * ringkasan aman untuk UI).
     */
    fun chatStreamWithTools(
        request: ChatRequest,
        onToolEvent: (String, String, Boolean, Long, String) -> Unit =
            { _, _, _, _, _ -> }
    ): Flow<String> = chatStream(request)
}

/** Parameter satu request chat. */
data class ChatRequest(
    val model: String,
    val systemPrompt: String,
    val history: List<ChatMessage>,
    val prompt: String,
    val imageBase64s: List<String> = emptyList(),
    val temperature: Float? = null,
    val topP: Float? = null,
    val maxTokens: Int? = null,
    /**
     * v10 — "selected-context injection": blok konteks eksplisit untuk
     * balasan berkutipan (reply quote ala WhatsApp). Bila non-null,
     * disisipkan sebagai pesan role "user" TEPAT setelah system prompt
     * dan SEBELUM history — BUKAN full-history replay (hemat token:
     * hanya kutipan terpilih + potongan konteks sekitarnya yang dikirim).
     * null = perilaku lama (system + 20 terakhir + prompt).
     */
    val selectedContext: String? = null,
    /** low|medium|high bila provider mendukung; null = tidak dikirim. */
    val reasoningEffort: String? = null
)

/** Satu pesan riwayat untuk request. */
data class ChatMessage(
    val role: String, // "user" | "assistant" | "system"
    val content: String
)

/** Error HTTP yang sudah dipetakan ke pesan Indonesia. */
class AIHttpException(message: String) : Exception(message)
