package id.sukiapps.hermes.domain.runtime

/**
 * Code80 — watchdog run chat. Bug Vivo 1 Jan 2027: run audit 03.27
 * masih tampil "Bekerja… Menyusun jawaban Putaran 2/500" pukul 08.58.
 * Akar: stream tanpa heartbeat/batas waktu; flow yang macet membuat
 * isStreaming hidup selamanya. Run tanpa aktivitas (token/tool event)
 * lebih dari [STALE_MS] dinyatakan Terhenti secara jujur.
 */
object RunWatchdog {
    /** 15 menit: tool legit terlama (Python) berbatas 10 menit. */
    const val STALE_MS: Long = 15 * 60_000L

    fun isStale(lastActivityAt: Long, now: Long): Boolean =
        lastActivityAt > 0L && now - lastActivityAt > STALE_MS

    /**
     * Heartbeat persisten ditemukan saat proses baru mulai: job stream
     * lama pasti mati (upgrade/restart), jadi run itu Terhenti —
     * berapa pun umurnya, tidak boleh tampil Bekerja lagi.
     */
    fun recoveredNotice(startedAt: Long, lastActivityAt: Long, now: Long): String? {
        if (startedAt <= 0L) return null
        val menit = ((now - maxOf(startedAt, lastActivityAt)).coerceAtLeast(0L) / 60_000L)
        return if (menit >= 1L) {
            "Run sebelumnya terhenti (aplikasi dimulai ulang, " +
                "$menit menit lalu). Jawaban parsial tersimpan bila ada."
        } else {
            "Run sebelumnya terhenti karena aplikasi dimulai ulang. " +
                "Jawaban parsial tersimpan bila ada."
        }
    }

    fun staleNotice(): String =
        "Run terhenti: tidak ada aktivitas lebih dari 15 menit. " +
            "Jawaban parsial tersimpan bila ada."
}
