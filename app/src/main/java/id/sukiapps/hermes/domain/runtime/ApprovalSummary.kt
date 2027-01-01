package id.sukiapps.hermes.domain.runtime

/**
 * Code80 — ringkasan izin manusiawi. Dialog code79 menampilkan judul
 * membingungkan ("Izinkan Hermes code72?"), label Inggris "Action",
 * dan tumpahan kode mentah terpotong. Ringkasan dulu: aksi apa,
 * target apa, baca/tulis/jaringan, kenapa; detail teknis dilipat.
 */
data class ApprovalSummary(
    val title: String,
    val action: String,
    val target: String,
    val kind: String,
    val explanation: String
)

object ApprovalSummarizer {
    fun summarize(type: String, detail: String): ApprovalSummary {
        val firstLine = detail.lineSequence().firstOrNull().orEmpty().trim()
        // shell_run: "Jalankan shell_run?\ncat path/AndroidManifest.xml"
        val shellCmd = detail.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.matches(Regex("^(cat|ls|pwd|echo|wc|head|tail|grep|find)\\b.*")) }
        if (shellCmd != null) {
            val verb = shellCmd.substringBefore(' ')
            val arg = shellCmd.substringAfter(' ', "").trim()
            val file = arg.substringAfterLast('/').ifBlank { arg }
            val (title, action) = when (verb) {
                "cat", "head", "tail" ->
                    "Izinkan membaca $file?" to "Membaca file"
                "ls", "find" -> "Izinkan melihat daftar file?" to "Melihat daftar file"
                "grep" -> "Izinkan mencari teks di file?" to "Mencari teks"
                "wc" -> "Izinkan menghitung isi file?" to "Menghitung isi file"
                else -> "Izinkan perintah baca sandbox?" to "Perintah baca"
            }
            return ApprovalSummary(
                title = title, action = action,
                target = shortPath(arg.ifBlank { verb }),
                kind = "Baca saja",
                explanation = "Perintah allowlist sandbox ($verb), tidak " +
                    "menulis, tidak menghapus, tidak ke jaringan."
            )
        }
        if (type.contains("Python", ignoreCase = true)) {
            val scan = detail.contains("os.walk") || detail.contains("scan")
            return ApprovalSummary(
                title = if (scan) "Izinkan memindai source di sandbox?"
                else "Izinkan menjalankan Python di sandbox?",
                action = if (scan) "Memindai file source" else "Menjalankan kode Python",
                target = extractSandboxPath(detail) ?: "Folder sandbox Hermes",
                kind = "Baca saja / sandbox",
                explanation = "Kode jalan di sandbox Hermes dengan batas " +
                    "waktu. Detail kode bisa dibuka di bawah sebelum memutuskan."
            )
        }
        val target = extractSandboxPath(detail)
            ?: firstLine.substringAfter(':', "").trim().take(80)
                .ifBlank { type }
        return ApprovalSummary(
            title = "Izinkan $type?",
            action = type,
            target = shortPath(target),
            kind = when {
                detail.contains("http", ignoreCase = true) -> "Jaringan"
                else -> "Aksi sensitif"
            },
            explanation = firstLine.take(160).ifBlank {
                "Hermes meminta izin sebelum menjalankan aksi ini."
            }
        )
    }

    /** Path pendek: dua segmen terakhir, tanpa awalan /data/... panjang. */
    fun shortPath(path: String): String {
        val clean = path.trim().trim('"', '\'')
        if (clean.length <= 48) return clean
        val parts = clean.split('/').filter { it.isNotBlank() }
        return if (parts.size >= 2) "…/" + parts.takeLast(2).joinToString("/")
        else clean.take(48)
    }

    private fun extractSandboxPath(detail: String): String? {
        val m = Regex("""(/data/[^"'\s]+|[\w.-]+(?:/[\w.-]+){2,})""")
            .find(detail) ?: return null
        return shortPath(m.value)
    }
}
