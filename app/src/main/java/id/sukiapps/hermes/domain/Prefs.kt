package id.sukiapps.hermes.domain

/**
 * Konstanta SharedPreferences — KONTRAK, jangan diubah.
 * File: "hermes_chat" (dipertahankan dari legacy Ui.PREFS).
 */
object Prefs {
    const val FILE = "hermes_chat"

    const val KEY_API_PLAINTEXT = "api_key"       // plaintext lama (migrasi)
    const val KEY_API_ENC = "api_key_enc_v1"      // ciphertext KeyVault
    const val KEY_BASE_URL = "base_url"
    const val KEY_MODEL = "model"
    const val KEY_PERSONA = "persona"
    const val KEY_CURRENT_CONV = "current_conv"
    const val KEY_TEMPERATURE = "temperature"     // float 0..2
    const val KEY_MAX_TOKENS = "max_tokens"       // int, 0 = unset
    const val KEY_TOP_P = "top_p"                // float 0..1
    const val KEY_THEME = "theme"                // "dark" | "light" (legacy)
    const val KEY_THEME_MODE = "theme_mode"      // v10: "dark" | "light" | "system"
    const val KEY_ONBOARDED = "onboarded"         // boolean

    // v10: kunci aplikasi (PIN), referral, privasi, identitas agen.
    const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"   // boolean
    const val KEY_APP_LOCK_PIN = "app_lock_pin_hash"      // SHA-256 hex
    const val KEY_REFERRAL_CODE = "referral_code"         // "SUKI-XXXXXX"
    const val KEY_REDEEMED_CODE = "redeemed_code"         // kode yang ditukarkan
    const val KEY_IMPROVE_MODEL = "improve_model"         // boolean, default true
    const val KEY_NOTIF_MASTER = "notif_master"           // boolean, default true
    const val KEY_BRIEF_PAGI = "brief_pagi"               // v11: boolean, default true
    const val KEY_IDENTITY_NAME = "identity_name"        // default "Hermes"
    const val KEY_IDENTITY_STATUS = "identity_status"     // status default agen
    const val KEY_IDENTITY_BIO = "identity_bio"          // bio 1 baris
    const val KEY_AVATAR_PATH = "avatar_path"            // path file avatar custom
    const val KEY_PERSONA_PRESETS = "persona_presets" // JSON [{"n":..,"t":..}]

    // Cache daftar model (internal, 24 jam — perbaikan v7.1).
    const val KEY_MODELS_CACHE = "models_cache"
    const val KEY_MODELS_CACHE_AT = "models_cache_at"

    // v9.2: direktori project Telegram Serverless di Termux (bukan secret).
    const val KEY_SERVERLESS_DIR = "serverless_dir"

    // v9.4: base URL konektor Upin (bukan secret; default loopback SSH forward).
    const val KEY_UPIN_URL = "upin_url"

    // Upgrade 30 Des 2026: notifikasi eksekusi/persetujuan + batas
    // konteks model (token). Default window konservatif 32768 —
    // konteks tidak pernah dianggap unlimited.
    // v7.5: tautan dukungan Traktir Kopi milik Suki (HTTPS, diatur
    // sendiri di Pengaturan; kosong = belum diatur, bukan secret).
    const val KEY_SUPPORT_URL = "support_url"
    const val KEY_TELEGRAM_COMMUNITY_URL = "telegram_community_url"
    const val KEY_TELEGRAM_DEVELOPER_URL = "telegram_developer_url"
    const val KEY_WEBSITE_URL = "website_url"
    const val KEY_DISCORD_URL = "discord_url"

    const val KEY_NOTIF_EXEC = "notif_exec"           // boolean, default true
    const val KEY_NOTIF_APPROVAL = "notif_approval"   // boolean, default true
    const val KEY_CONTEXT_WINDOW = "context_window"   // int token, 0 = default

    const val DEFAULT_BASE = "https://je.jerouter.web.id/v1"
    // Provider utama: Jerouter (OpenAI-compatible), keputusan Suki
    // 30 Des 2026. Preset hanya default — user bebas ganti dari /models.
    const val MODEL_AGENT = "deepseek-1214-unrestricted"
    const val MODEL_FAST = "sensenova-6.9-flash-unrestricted"
    const val MODEL_AGENT_ALT = "deepseek-unrestricted"
    const val MODEL_FAST_ALT = "sensenova-6.8-flash-lite-unrestricted"
    const val KEY_TOOL_SUPPORT = "tool_support_by_model" // model=STATUS;...
    const val DEFAULT_TEMPERATURE = 1.0f
    const val DEFAULT_TOP_P = 1.0f
    const val MODELS_CACHE_TTL_MS = 24L * 60 * 60 * 1000
}
