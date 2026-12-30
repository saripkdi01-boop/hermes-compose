package id.sukiapps.hermes.domain.bridge

/** Jembatan Zoro <-> Hermes via Termux (logika murni, teruji). */
object Bridge {
    const val DEFAULT_PORT = 8765
    const val TOKEN_SECRET = "bridge_token"
    const val MAX_TEXT = 8000
    // Sandbox spek HP (Vivo Y27s): jangan bebani HP.
    const val SANDBOX_MEMORY_MB = 1024
    const val SANDBOX_CPU_SECONDS = 10
    const val SANDBOX_TIMEOUT_SECONDS = 20
    const val SANDBOX_OUTPUT_KB = 64
    const val SANDBOX_LIMITS_TEXT =
        "Batas sandbox spek HP: memori maks 1 GB/job, CPU maks 10 detik, " +
        "timeout 20 detik, output maks 64 KB."

    data class Message(
        val id: String, val direction: String, // "ke_zoro" | "dari_zoro"
        val text: String, val at: Long, val status: String
    )

    data class Health(
        val serverUp: Boolean, val gatewayConnected: Boolean,
        val queued: Int, val detail: String
    )

    fun validPort(p: Int) = p in 1024..65535
    fun baseUrl(port: Int) = "http://127.0.0.1:$port"

    /** Status jujur: server hidup != tersambung ke Zoro. */
    fun statusText(h: Health?): String = when {
        h == null -> "Belum dicek. Tekan Cek sehat."
        !h.serverUp -> "Server Termux TIDAK jalan: ${h.detail}"
        h.gatewayConnected -> "Tersambung ke Zoro (gateway terbukti). Antrean: ${h.queued}."
        else -> "Server jalan, antrean lokal ${h.queued} — belum tersambung ke Zoro " +
            "(gateway Tailscale/SSH belum terbukti)."
    }

    fun startCommand(port: Int) =
        "cd ~/hermes-bridge && BRIDGE_PORT=$port nohup python zoro_bridge.py " +
            "> bridge.log 2>&1 & echo jembatan-dinyalakan"
    fun stopCommand() = "pkill -f zoro_bridge.py; echo jembatan-dimati"

    /** Mode balasan jujur: real-time SSE vs cadangan WorkManager. */
    fun modeText(realtime: Boolean, serviceOn: Boolean): String = when {
        realtime && serviceOn ->
            "Auto-respon REAL-TIME aktif (SSE + layanan latar): balasan Zoro masuk seketika."
        realtime ->
            "Auto-respon REAL-TIME aktif (SSE saat layar ini terbuka): balasan masuk seketika."
        else ->
            "Real-time belum tersambung — cadangan polling WorkManager 15 menit " +
            "hanya saat aplikasi mati/terputus."
    }

    /** Backoff reconnect SSE: 1,2,4,8,16 lalu mentok 30 detik. */
    fun backoffMs(attempt: Int): Long =
        (1000L shl attempt.coerceIn(0, 5)).coerceAtMost(30_000L)

    /** Parse satu baris data SSE -> Message; null bila bukan data valid. */
    fun parseSseData(line: String): Message? {
        if (!line.startsWith("data:")) return null
        val json = line.removePrefix("data:").trim()
        if (json.isEmpty()) return null
        return runCatching {
            val o = org.json.JSONObject(json)
            Message(o.optString("id"), o.optString("direction"),
                o.optString("text"), o.optLong("at"), o.optString("status"))
        }.getOrNull()?.takeIf { it.id.isNotBlank() }
    }

    /** Gabung pesan masuk tanpa duplikat id, urut waktu. */
    fun merge(current: List<Message>, incoming: Message): List<Message> =
        if (current.any { it.id == incoming.id }) current
        else (current + incoming).sortedBy { it.at }

    /** Balasan baru = dari_zoro dengan id belum pernah dilihat. */
    fun newReplies(messages: List<Message>, seenIds: Set<String>): List<Message> =
        messages.filter { it.direction == "dari_zoro" && it.id !in seenIds }

    fun validateText(text: String): String? = when {
        text.isBlank() -> "Pesan kosong."
        text.length > MAX_TEXT -> "Pesan terlalu panjang (maks $MAX_TEXT karakter)."
        else -> null
    }
}
