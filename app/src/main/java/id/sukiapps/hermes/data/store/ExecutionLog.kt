package id.sukiapps.hermes.data.store

import id.sukiapps.hermes.domain.ChatErrors

/**
 * Log eksekusi dalam memori (dipulihkan 30 Des 2026 — tree lokal
 * kehilangan paket ini sementara ChatViewModel mereferensikannya).
 *
 * Sengaja TIDAK menulis ke disk: prompt/respons user tidak boleh
 * menumpuk di file log. Entri dibatasi [MAX_ENTRIES], detail
 * disensor secret-nya dan dipotong.
 */
object ExecutionLog {

    data class Entry(
        val at: Long,
        val kind: String,
        val title: String,
        val detail: String,
        val status: String
    )

    private const val MAX_ENTRIES = 200
    private val entries = ArrayDeque<Entry>()

    @Synchronized
    fun log(kind: String, title: String, detail: String, status: String) {
        entries.addLast(
            Entry(
                at = System.currentTimeMillis(),
                kind = kind.take(32),
                title = ChatErrors.sanitize(title).take(120),
                detail = ChatErrors.sanitize(detail).take(200),
                status = status.take(16)
            )
        )
        while (entries.size > MAX_ENTRIES) entries.removeFirst()
    }

    @Synchronized
    fun snapshot(): List<Entry> = entries.toList()

    @Synchronized
    fun clear() = entries.clear()
}
