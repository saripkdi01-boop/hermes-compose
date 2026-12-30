package id.sukiapps.hermes.domain.support

import java.net.URI

/**
 * v7.5/v7.6 — Dukung Hermes / Traktir Kopi.
 *
 * Logika murni (tanpa Android) agar bisa diuji unit: teks kartu,
 * validasi tautan dukungan, state permanen/override, teks bagikan.
 * v7.6: tautan permanen bawaan Sukidev aktif sejak instalasi baru;
 * Suki tetap bisa mengganti override lokal atau reset ke permanen.
 * Tanpa paywall: fitur Hermes tidak pernah dikunci dukungan.
 */
object SupportCore {

    const val TITLE = "Dukung Hermes ☕"
    const val BODY =
        "Traktir kopi untuk developer-nya. Hermes tetap gratis, " +
            "dukunganmu membantu server, riset, dan pengembangan " +
            "fitur berikutnya."
    const val BUTTON = "Traktir Kopi"
    const val SUBTEXT =
        "Sekali traktir, tanpa langganan. Terima kasih sudah ikut " +
            "membangun Hermes."
    const val NOT_CONFIGURED = "Tautan dukungan belum diatur"
    const val NOT_CONFIGURED_HINT =
        "Atur tautan Buy Me a Coffee, Ko-fi, Trakteer, Saweria, " +
            "atau QRIS milikmu di Pengaturan → Dukung Hermes."
    const val CONFIGURE_BUTTON = "Atur tautan dukungan"
    /** Tautan permanen bawaan aplikasi (keputusan Suki 30 Des 2026). */
    const val DEFAULT_URL = "https://saweria.co/Sukidev"
    const val DEFAULT_LABEL = "Tautan permanen: saweria.co/Sukidev"
    const val COMPACT_BODY =
        "Hermes tetap gratis. Traktir kopi seikhlasnya untuk " +
            "server, riset & fitur berikutnya."
    const val COMPACT_SUBTEXT = "Hermes gratis · traktir seikhlasnya"
    const val COMMUNITY_BUTTON = "Gabung Komunitas"
    const val DEVELOPER_BUTTON = "Chat Developer"
    const val WEBSITE_BUTTON = "Website SukiApps"
    const val DISCORD_BUTTON = "Discord Sunny-go"
    const val DISCORD_NOT_CONFIGURED = "Tautan Discord belum diatur"
    const val DEFAULT_DISCORD_URL = "https://discord.gg/Rmqaunb2cF"
    const val TELEGRAM_NOT_CONFIGURED = "Tautan Telegram belum diatur"
    const val DEFAULT_WEBSITE_URL = "https://sukiapps.web.id"
    const val COPY_BUTTON = "Salin tautan"
    const val SHARE_BUTTON = "Bagikan"

    /** Platform yang disebut sebagai contoh; tautan tetap bebas HTTPS. */
    val PLATFORM_HINTS = listOf(
        "Buy Me a Coffee", "Ko-fi", "Trakteer", "Saweria", "QRIS"
    )

    sealed interface UrlCheck {
        /** Tautan valid; [url] sudah dinormalisasi (trim). */
        data class Valid(val url: String, val host: String) : UrlCheck

        /** Tautan ditolak; [reason] siap tampil ke user. */
        data class Invalid(val reason: String) : UrlCheck
    }

    /**
     * Validasi tautan dukungan: wajib HTTPS, host nyata berdomain,
     * tanpa kredensial tertanam, tanpa spasi. Skema lain (http,
     * javascript, intent, file, data) ditolak.
     */
    fun validateUrl(raw: String): UrlCheck {
        val url = raw.trim()
        if (url.isEmpty()) {
            return UrlCheck.Invalid("Tautan masih kosong.")
        }
        if (url.any { it.isWhitespace() }) {
            return UrlCheck.Invalid("Tautan tidak boleh mengandung spasi.")
        }
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            return UrlCheck.Invalid("Format tautan tidak valid.")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https") {
            return UrlCheck.Invalid(
                "Tautan harus diawali https:// agar aman dibuka."
            )
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return UrlCheck.Invalid(
                "Tautan tidak boleh mengandung nama pengguna/kata sandi."
            )
        }
        val host = uri.host?.lowercase()
        if (host.isNullOrBlank() || !host.contains('.') ||
            host.startsWith('.') || host.endsWith('.') ||
            host.contains("..")
        ) {
            return UrlCheck.Invalid(
                "Nama situs pada tautan tidak valid."
            )
        }
        // Host IP literal ditolak: tautan dukungan harus domain
        // platform yang bisa dikenali user sebelum membayar.
        if (host.all { it.isDigit() || it == '.' }) {
            return UrlCheck.Invalid(
                "Gunakan tautan domain platform dukungan, bukan alamat IP."
            )
        }
        return UrlCheck.Valid(url, host)
    }

    /** State kartu: permanen bawaan atau override lokal Suki. */
    sealed interface State {
        data object NotConfigured : State
        data class Configured(
            val url: String,
            val host: String,
            val isDefault: Boolean = false
        ) : State
    }

    /** URL efektif: override valid menang, selain itu permanen. */
    fun effectiveUrl(savedUrl: String?): String =
        (stateOf(savedUrl) as State.Configured).url

    fun isOverride(savedUrl: String?): Boolean {
        val raw = savedUrl?.trim().orEmpty()
        if (raw.isEmpty() || raw == DEFAULT_URL) return false
        return validateUrl(raw) is UrlCheck.Valid
    }

    fun stateOf(savedUrl: String?): State {
        val raw = savedUrl?.trim().orEmpty()
        if (raw.isNotEmpty()) {
            val check = validateUrl(raw)
            if (check is UrlCheck.Valid) {
                return State.Configured(
                    check.url, check.host,
                    isDefault = check.url == DEFAULT_URL
                )
            }
            // Override lama/rusak tidak dibuka paksa: jatuh ke permanen.
        }
        val d = validateUrl(DEFAULT_URL) as UrlCheck.Valid
        return State.Configured(d.url, d.host, isDefault = true)
    }

    /** Label status singkat untuk kartu/baris pengaturan. */
    fun statusLabel(state: State): String = when (state) {
        is State.NotConfigured -> NOT_CONFIGURED
        is State.Configured ->
            if (state.isDefault) DEFAULT_LABEL
            else "Tautan aktif: ${state.host}"
    }

    /** Teks bagikan; hanya bermakna bila tautan sudah diatur. */
    fun shareText(url: String): String =
        "$TITLE\n$BODY\n$SUBTEXT\n$url"

    /** Tautan Telegram wajib https://t.me/... (tanpa karangan). */
    fun validateTelegramUrl(raw: String): UrlCheck {
        val check = validateUrl(raw)
        if (check is UrlCheck.Invalid) return check
        val valid = check as UrlCheck.Valid
        if (valid.host != "t.me" && valid.host != "telegram.me") {
            return UrlCheck.Invalid("Tautan harus diawali https://t.me/")
        }
        val path = try { URI(valid.url).path.orEmpty() } catch (e: Exception) { "" }
        if (path.trim('/').isBlank()) {
            return UrlCheck.Invalid("Isi username/grup setelah https://t.me/")
        }
        return valid
    }

    fun telegramUrlOrNull(saved: String?): String? =
        (validateTelegramUrl(saved.orEmpty()) as? UrlCheck.Valid)?.url

    /** Website resmi bawaan; override HTTPS valid menang. */
    fun effectiveWebsiteUrl(saved: String?): String =
        (validateUrl(saved.orEmpty()) as? UrlCheck.Valid)?.url
            ?: DEFAULT_WEBSITE_URL

    fun validateDiscordUrl(raw: String): UrlCheck {
        val check = validateUrl(raw)
        if (check is UrlCheck.Invalid) return check
        val valid = check as UrlCheck.Valid
        val path = try { URI(valid.url).path.orEmpty() } catch (e: Exception) { "" }
        val ok = (valid.host == "discord.gg" && path.trim('/').isNotBlank()) ||
            ((valid.host == "discord.com" || valid.host == "www.discord.com") &&
                path.startsWith("/invite/") && path.removePrefix("/invite/").trim('/').isNotBlank())
        return if (ok) valid else UrlCheck.Invalid(
            "Tautan harus https://discord.gg/... atau https://discord.com/invite/..."
        )
    }

    fun discordUrlOrNull(saved: String?): String? =
        (validateDiscordUrl(saved.orEmpty()) as? UrlCheck.Valid)?.url
            ?: DEFAULT_DISCORD_URL

    /** Nama platform dari host bila dikenali, untuk label ramah. */
    fun platformName(host: String): String = when {
        host == "buymeacoffee.com" || host.endsWith(".buymeacoffee.com") ->
            "Buy Me a Coffee"
        host == "ko-fi.com" || host.endsWith(".ko-fi.com") -> "Ko-fi"
        host == "trakteer.id" || host.endsWith(".trakteer.id") -> "Trakteer"
        host == "saweria.co" || host.endsWith(".saweria.co") -> "Saweria"
        else -> host
    }
}
