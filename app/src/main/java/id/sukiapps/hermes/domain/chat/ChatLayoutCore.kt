package id.sukiapps.hermes.domain.chat

/** Aturan layout chat code82 — murni, teruji unit. */
object ChatLayoutCore {
    const val SEPARATOR_GAP_MS = 30 * 60_000L

    /**
     * Pemisah waktu hanya untuk jeda antar-percakapan. Pasangan
     * tanya(user) -> jawab(assistant) run yang dilanjutkan berjam-jam
     * kemudian TIDAK dipisah (screenshot 09.29: 03:27 vs 09:26).
     */
    fun shouldShowTimeSeparator(
        prevRole: String, role: String, prevAt: Long, at: Long
    ): Boolean {
        if (prevAt <= 0L || at <= 0L) return false
        if (at - prevAt <= SEPARATOR_GAP_MS) return false
        if (prevRole == "user" && role == "assistant") return false
        return true
    }

    /** Aksi speaker/copy disembunyikan selama run aktif untuk pesan
     *  assistant terakhir, termasuk pesan yang sudah tersimpan saat
     *  tool masih berjalan (jalur render yang lolos di code80/81). */
    fun actionsVisible(isStreaming: Boolean, role: String, isLastAssistant: Boolean): Boolean =
        !(isStreaming && role == "assistant" && isLastAssistant)
}
