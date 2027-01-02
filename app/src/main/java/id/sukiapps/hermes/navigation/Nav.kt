package id.sukiapps.hermes.navigation

object Nav {
    const val ONBOARDING = "onboarding"
    const val KEYSETUP = "keysetup"
    const val CHAT = "chat"
    const val SETTINGS = "settings"
    const val SOUL = "soul"
    const val AKTIVITAS = "aktivitas"
    const val MINTA_FITUR = "minta_fitur"
    const val AUDIT = "audit"

    // v10: 5 tab utama (bottom nav).
    const val KABAR = "kabar"
    const val IDE = "ide"
    const val SASARAN = "sasaran"
    const val APPS = "apps"

    // v10: Layar Agen (modal full-screen dari avatar top bar).
    const val AGENT = "agent"

    // v10: sub-layar pengaturan.
    const val MODEL_API = "model_api"
    const val CONNECTORS = "connectors"
    const val DATA_CONTROL = "data_control"
    const val APPEARANCE = "appearance"
    const val APP_LOCK = "app_lock"
    const val REFERRAL = "referral"
    const val DEVICE = "device"
    const val HELP = "help"
    const val LEGAL = "legal"
    const val ACCOUNT = "account"
    const val REPORT = "report"
    const val UPDATE = "update"
    const val NOTIFICATIONS = "notifications"
    const val WALLET = "wallet"
    const val ARCHIVED = "archived_chats"
    const val AGENT_HUB = "agent_hub"
    // code78: Multiagent + Jaringan Hermes.
    const val MULTIAGENT = "multiagent"
    // code87: Jaringan Agent (multi-account/agent/cron).
    const val JARINGAN = "jaringan_agent"
    const val CODE88 = "code88_mesh"
    const val ENGINE = "engine"
    // v7.5: Dukung Hermes — Traktir Kopi.
    const val SUPPORT = "support"

    /** Route yang menampilkan bottom nav 5 tab. */
    val TABS = listOf(CHAT, KABAR, IDE, SASARAN, APPS)
}
