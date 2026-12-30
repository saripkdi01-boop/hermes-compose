package id.sukiapps.hermes.data.local

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.domain.Persona
import id.sukiapps.hermes.domain.PersonaPreset
import id.sukiapps.hermes.domain.Prefs
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Akses SharedPreferences "hermes_chat" — key KONTRAK dari legacy.
 * Semua I/O prefs ringan (XML kecil); pemanggilan berat dibungkus
 * Dispatchers.IO oleh pemanggil bila perlu.
 */
@Singleton
class AppPrefs @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString(Prefs.KEY_BASE_URL, Prefs.DEFAULT_BASE)
            ?: Prefs.DEFAULT_BASE
        set(v) = prefs.edit().putString(Prefs.KEY_BASE_URL, v).apply()

    var model: String
        get() = prefs.getString(Prefs.KEY_MODEL, "")?.ifBlank { Prefs.MODEL_AGENT }
            ?: Prefs.MODEL_AGENT
        set(v) = prefs.edit().putString(Prefs.KEY_MODEL, v).apply()

    /** Status dukungan tool calling per base URL + model. */
    fun toolSupport(model: String): String =
        decodeToolSupport(prefs.getString(Prefs.KEY_TOOL_SUPPORT, "") ?: "", baseUrl, model)

    fun setToolSupport(model: String, status: String) {
        val raw = prefs.getString(Prefs.KEY_TOOL_SUPPORT, "") ?: ""
        prefs.edit().putString(
            Prefs.KEY_TOOL_SUPPORT,
            encodeToolSupport(raw, baseUrl, model, status)
        ).apply()
    }

    companion object {
        fun toolSupportKey(baseUrl: String, model: String): String =
            baseUrl.trim().trimEnd('/').lowercase() + "|" + model.trim()

        fun decodeToolSupport(raw: String, baseUrl: String, model: String): String {
            val key = toolSupportKey(baseUrl, model)
            return raw.split(";").firstNotNullOfOrNull { part ->
                val kv = part.split("=", limit = 2)
                if (kv.size == 2 && kv[0] == key) kv[1] else null
            } ?: "UNKNOWN"
        }

        fun encodeToolSupport(raw: String, baseUrl: String, model: String, status: String): String {
            val map = raw.split(";").filter { it.contains("=") }
                .associate { it.substringBefore("=") to it.substringAfter("=") }
                .toMutableMap()
            map[toolSupportKey(baseUrl, model)] = status
            return map.entries.joinToString(";") { "${it.key}=${it.value}" }
        }
    }

    var persona: String
        get() = prefs.getString(Prefs.KEY_PERSONA, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_PERSONA, v).apply()

    var temperature: Float
        get() = try {
            prefs.getFloat(Prefs.KEY_TEMPERATURE, Prefs.DEFAULT_TEMPERATURE)
        } catch (e: Exception) { Prefs.DEFAULT_TEMPERATURE }
        set(v) = prefs.edit().putFloat(Prefs.KEY_TEMPERATURE, v).apply()

    var topP: Float
        get() = try {
            prefs.getFloat(Prefs.KEY_TOP_P, Prefs.DEFAULT_TOP_P)
        } catch (e: Exception) { Prefs.DEFAULT_TOP_P }
        set(v) = prefs.edit().putFloat(Prefs.KEY_TOP_P, v).apply()

    var maxTokens: Int
        get() = try { prefs.getInt(Prefs.KEY_MAX_TOKENS, 0) } catch (e: Exception) { 0 }
        set(v) = prefs.edit().putInt(Prefs.KEY_MAX_TOKENS, v).apply()

    /**
     * v10: mode tema tri-state. "dark" | "light" | "system".
     * Migrasi: baca KEY_THEME legacy bila KEY_THEME_MODE belum ada.
     */
    var themeMode: String
        get() = prefs.getString(
            Prefs.KEY_THEME_MODE,
            prefs.getString(Prefs.KEY_THEME, "dark") ?: "dark"
        ) ?: "dark"
        set(v) = prefs.edit().putString(Prefs.KEY_THEME_MODE, v).apply()

    /** Kompatibilitas: pemanggil lama (bool) dipetakan ke themeMode. */
    var themeDark: Boolean
        get() = themeMode != "light"
        set(v) {
            themeMode = if (v) "dark" else "light"
        }

    /** v10: kunci aplikasi (PIN 4-6 digit, disimpan sebagai SHA-256 hex). */
    var appLockEnabled: Boolean
        get() = prefs.getBoolean(Prefs.KEY_APP_LOCK_ENABLED, false)
        set(v) = prefs.edit().putBoolean(Prefs.KEY_APP_LOCK_ENABLED, v).apply()

    fun setAppLockPin(pin: String) {
        prefs.edit().putString(Prefs.KEY_APP_LOCK_PIN, sha256Hex(pin)).apply()
    }

    fun verifyAppLockPin(pin: String): Boolean {
        val saved = prefs.getString(Prefs.KEY_APP_LOCK_PIN, null) ?: return false
        return saved == sha256Hex(pin)
    }

    fun hasAppLockPin(): Boolean =
        prefs.getString(Prefs.KEY_APP_LOCK_PIN, null) != null

    /** v10: kode referral milik user — dibuat sekali, disimpan lokal. */
    var referralCode: String
        get() {
            var c = prefs.getString(Prefs.KEY_REFERRAL_CODE, null)
            if (c.isNullOrBlank()) {
                c = "SUKI-" + (1..6).map {
                    "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random()
                }.joinToString("")
                prefs.edit().putString(Prefs.KEY_REFERRAL_CODE, c).apply()
            }
            return c
        }
        set(v) = prefs.edit().putString(Prefs.KEY_REFERRAL_CODE, v).apply()

    /** v10: kode yang ditukarkan (catatan lokal; bonus butuh server). */
    var redeemedCode: String
        get() = prefs.getString(Prefs.KEY_REDEEMED_CODE, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_REDEEMED_CODE, v).apply()

    /** v10: "Bantu sempurnakan model AI" (Kontrol data). Default true. */
    var improveModel: Boolean
        get() = prefs.getBoolean(Prefs.KEY_IMPROVE_MODEL, true)
        set(v) = prefs.edit().putBoolean(Prefs.KEY_IMPROVE_MODEL, v).apply()

    /** v10: master notifikasi. Default true. */
    var notifMaster: Boolean
        get() = prefs.getBoolean(Prefs.KEY_NOTIF_MASTER, true)
        set(v) = prefs.edit().putBoolean(Prefs.KEY_NOTIF_MASTER, v).apply()

    /** v11 F4: brief pagi harian 07:00. Default true. */
    var briefPagi: Boolean
        get() = prefs.getBoolean(Prefs.KEY_BRIEF_PAGI, true)
        set(v) = prefs.edit().putBoolean(Prefs.KEY_BRIEF_PAGI, v).apply()

    /** v10: identitas agen (tab Identitas di Layar Agen). */
    var identityName: String
        get() = prefs.getString(Prefs.KEY_IDENTITY_NAME, "Hermes") ?: "Hermes"
        set(v) = prefs.edit().putString(Prefs.KEY_IDENTITY_NAME, v).apply()

    var identityStatus: String
        get() = prefs.getString(Prefs.KEY_IDENTITY_STATUS, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_IDENTITY_STATUS, v).apply()

    var identityBio: String
        get() = prefs.getString(Prefs.KEY_IDENTITY_BIO, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_IDENTITY_BIO, v).apply()

    /** v10: path file avatar custom (kosong = avatar bawaan). */
    var avatarPath: String
        get() = prefs.getString(Prefs.KEY_AVATAR_PATH, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_AVATAR_PATH, v).apply()

    private fun sha256Hex(s: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    var onboarded: Boolean
        get() = prefs.getBoolean(Prefs.KEY_ONBOARDED, false)
        set(v) = prefs.edit().putBoolean(Prefs.KEY_ONBOARDED, v).apply()

    /** v9.2: direktori project Telegram Serverless (prefs biasa, bukan secret). */
    var serverlessDir: String
        get() = prefs.getString(Prefs.KEY_SERVERLESS_DIR, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_SERVERLESS_DIR, v).apply()

    /** v9.4: base URL konektor Upin (prefs biasa, bukan secret). */
    var upinUrl: String
        get() = prefs.getString(Prefs.KEY_UPIN_URL, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_UPIN_URL, v).apply()

    /**
     * v7.5: tautan dukungan Traktir Kopi milik Suki. Kosong = belum
     * diatur. Validasi HTTPS di SupportCore sebelum disimpan/dibuka.
     */
    var supportUrl: String
        get() = prefs.getString(Prefs.KEY_SUPPORT_URL, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_SUPPORT_URL, v.trim()).apply()

    var telegramCommunityUrl: String
        get() = prefs.getString(Prefs.KEY_TELEGRAM_COMMUNITY_URL, "") ?: ""
        set(v) = prefs.edit()
            .putString(Prefs.KEY_TELEGRAM_COMMUNITY_URL, v.trim()).apply()

    var telegramDeveloperUrl: String
        get() = prefs.getString(Prefs.KEY_TELEGRAM_DEVELOPER_URL, "") ?: ""
        set(v) = prefs.edit()
            .putString(Prefs.KEY_TELEGRAM_DEVELOPER_URL, v.trim()).apply()

    var websiteUrl: String
        get() = prefs.getString(Prefs.KEY_WEBSITE_URL, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_WEBSITE_URL, v.trim()).apply()

    var discordUrl: String
        get() = prefs.getString(Prefs.KEY_DISCORD_URL, "") ?: ""
        set(v) = prefs.edit().putString(Prefs.KEY_DISCORD_URL, v.trim()).apply()

    /** Upgrade 30 Des 2026: saklar notifikasi (master + kategori). */
    val notifEnabled: Boolean get() = notifMaster

    var notifExec: Boolean
        get() = prefs.getBoolean(Prefs.KEY_NOTIF_EXEC, true)
        set(v) = prefs.edit().putBoolean(Prefs.KEY_NOTIF_EXEC, v).apply()

    var notifApproval: Boolean
        get() = prefs.getBoolean(Prefs.KEY_NOTIF_APPROVAL, true)
        set(v) = prefs.edit().putBoolean(Prefs.KEY_NOTIF_APPROVAL, v).apply()

    /**
     * Batas context window model (token) untuk ContextEngine.
     * 0/belum diatur = default konservatif; dibatasi 4096..1.000.000
     * agar nilai rusak tidak membuat request mustahil.
     */
    var contextWindow: Int
        get() = try {
            prefs.getInt(Prefs.KEY_CONTEXT_WINDOW, 0)
                .takeIf { it > 0 }?.coerceIn(4_096, 1_000_000) ?: 32_768
        } catch (e: Exception) { 32_768 }
        set(v) = prefs.edit().putInt(Prefs.KEY_CONTEXT_WINDOW, v).apply()

    var currentConvId: Long
        get() = prefs.getLong(Prefs.KEY_CURRENT_CONV, -1L)
        set(v) = prefs.edit().putLong(Prefs.KEY_CURRENT_CONV, v).apply()

    fun personaPresets(): List<PersonaPreset> =
        Persona.parse(prefs.getString(Prefs.KEY_PERSONA_PRESETS, ""))

    fun savePersonaPresets(list: List<PersonaPreset>) =
        prefs.edit().putString(Prefs.KEY_PERSONA_PRESETS, Persona.toJson(list)).apply()

    /** Cache daftar model 24 jam (perbaikan v7.1). */
    fun cachedModels(): List<String>? {
        val at = prefs.getLong(Prefs.KEY_MODELS_CACHE_AT, 0L)
        if (at <= 0L || System.currentTimeMillis() - at > Prefs.MODELS_CACHE_TTL_MS) return null
        val raw = prefs.getString(Prefs.KEY_MODELS_CACHE, "") ?: ""
        if (raw.isBlank()) return null
        return raw.split("\n").filter { it.isNotBlank() }
    }

    fun saveModelsCache(models: List<String>) {
        prefs.edit()
            .putString(Prefs.KEY_MODELS_CACHE, models.joinToString("\n"))
            .putLong(Prefs.KEY_MODELS_CACHE_AT, System.currentTimeMillis())
            .apply()
    }

    /** Semua prefs untuk backup — KECUALI api_key & api_key_enc_v1 (kontrak). */
    fun exportForBackup(): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for ((k, v) in prefs.all) {
            if (k == Prefs.KEY_API_PLAINTEXT || k == Prefs.KEY_API_ENC) continue
            out[k] = v
        }
        return out
    }

    /** Restore prefs dari backup (tidak menyentuh API key). */
    fun importFromBackup(map: Map<String, Any?>) {
        val e = prefs.edit()
        for ((k, v) in map) {
            if (k == Prefs.KEY_API_PLAINTEXT || k == Prefs.KEY_API_ENC) continue
            when (v) {
                is String -> e.putString(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is Double -> e.putFloat(k, v.toFloat())
                else -> e.putString(k, v?.toString())
            }
        }
        e.apply()
    }
}
