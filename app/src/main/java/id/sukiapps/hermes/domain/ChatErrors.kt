package id.sukiapps.hermes.domain

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Klasifikasi error chat (upgrade 30 Des 2026). Murni Kotlin.
 *
 * Tujuan: status akurat ke user, retry HANYA untuk error yang layak
 * (jaringan/timeout/429/5xx sebelum token terkirim), dan pesan error
 * tidak pernah membocorkan secret (Bearer/token/API key disensor).
 */
enum class ChatErrorKind {
    AUTH, RATE_LIMIT, NOT_FOUND, TIMEOUT, NETWORK, SERVER,
    INVALID_RESPONSE, CANCELLED, UNKNOWN
}

data class ChatError(
    val kind: ChatErrorKind,
    val userMessage: String,
    /** Layak retry otomatis (tetap dibatasi jumlah percobaan). */
    val retryable: Boolean
)

object ChatErrors {

    /** Sensor pola secret dari teks apa pun sebelum tampil/log. */
    fun sanitize(raw: String?): String {
        var s = raw.orEmpty()
        s = s.replace(Regex("(?i)Bearer\\s+[A-Za-z0-9._\\-]{8,}"), "Bearer ***")
        s = s.replace(Regex("(?i)(api[_-]?key|token|secret|password)\\s*[:=]\\s*\\S+"), "$1=***")
        s = s.replace(Regex("\\bsk-[A-Za-z0-9_\\-]{10,}\\b"), "sk-***")
        return s.take(300)
    }

    fun fromHttp(code: Int, body: String?): ChatError = when (code) {
        401, 403 -> ChatError(
            ChatErrorKind.AUTH,
            "API key salah, kedaluwarsa, atau tidak berizin ($code). Perbarui di Pengaturan.",
            retryable = false
        )
        404 -> ChatError(
            ChatErrorKind.NOT_FOUND,
            "Model tidak tersedia (404). Pilih model lain.",
            retryable = false
        )
        429 -> ChatError(
            ChatErrorKind.RATE_LIMIT,
            "Batas request tercapai (429). Coba lagi sebentar.",
            retryable = true
        )
        408, 504 -> ChatError(
            ChatErrorKind.TIMEOUT,
            "Model timeout ($code). Coba lagi atau pilih model lebih cepat.",
            retryable = true
        )
        in 500..599 -> ChatError(
            ChatErrorKind.SERVER,
            "Server bermasalah (HTTP $code). Coba lagi sebentar.",
            retryable = true
        )
        else -> ChatError(
            ChatErrorKind.UNKNOWN,
            "Server menolak (HTTP $code)" +
                sanitize(body).takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty() + ".",
            retryable = false
        )
    }

    fun fromThrowable(e: Throwable): ChatError = when (e) {
        is AIHttpException -> ChatError(
            ChatErrorKind.UNKNOWN, sanitize(e.message), retryable = false
        )
        is SocketTimeoutException -> ChatError(
            ChatErrorKind.TIMEOUT, "Koneksi timeout. Coba lagi.", retryable = true
        )
        is UnknownHostException -> ChatError(
            ChatErrorKind.NETWORK,
            "Tidak ada koneksi internet. Periksa jaringan lalu coba lagi.",
            retryable = true
        )
        is IOException -> ChatError(
            ChatErrorKind.NETWORK,
            "Koneksi terputus. Periksa jaringan lalu coba lagi.",
            retryable = true
        )
        else -> ChatError(
            ChatErrorKind.UNKNOWN,
            sanitize(e.message).ifBlank { "Terjadi kesalahan tak dikenal." },
            retryable = false
        )
    }
}
