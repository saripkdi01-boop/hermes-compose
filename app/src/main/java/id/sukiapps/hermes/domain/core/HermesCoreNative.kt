package id.sukiapps.hermes.domain.core

/**
 * code79 v21.5 — Jembatan Kotlin ke Rust core (crate hermes-core,
 * JNI langsung; UniFFI dinilai lebih berat untuk modul pertama:
 * codegen + runtime tambahan, sementara permukaan API masih kecil
 * dan stabil — lihat docs/CODE79-KOTLIN-RUST.md).
 *
 * Modul Rust: relay/A2A state machine, logika kuota, enkripsi sync
 * AES-256-GCM. Bila native gagal load (ABI lain, .so rusak),
 * [available] false dan pemanggil fallback ke implementasi Kotlin
 * lama dengan perilaku sama — tidak crash. Secret tidak disimpan
 * di Rust, hanya lewat sebagai argumen sesaat dari KeyVault.
 */
object HermesCoreNative {

    val available: Boolean = try {
        System.loadLibrary("hermes_core")
        true
    } catch (t: Throwable) {
        false
    }

    fun version(): String =
        if (available) runCatching { nativeVersion() }.getOrDefault("kotlin-fallback")
        else "kotlin-fallback"

    // ---- Kuota ----
    fun quotaUsedPct(used: Long?, total: Long?): Int? {
        if (used == null || total == null) return null
        if (available) {
            val r = runCatching { nativeQuotaUsedPct(used, total) }.getOrNull()
            if (r != null) return if (r < 0) null else r
        }
        if (total <= 0) return null
        return ((used.coerceIn(0, total) * 100) / total).toInt()
    }

    fun quotaRemainingPct(usedPct: Int?): Int? {
        if (usedPct == null) return null
        if (available) {
            val r = runCatching { nativeQuotaRemainingPct(usedPct) }.getOrNull()
            if (r != null) return if (r < 0) null else r
        }
        return (100 - usedPct).coerceIn(0, 100)
    }

    fun quotaNearLimit(usedPct: Int?): Boolean {
        val pct = usedPct ?: return false
        if (available) {
            runCatching { nativeQuotaNearLimit(pct) }.getOrNull()?.let { return it }
        }
        return pct >= 85
    }

    fun quotaShouldNotify(previousPct: Int?, newPct: Int?): Boolean {
        if (newPct == null) return false
        if (available) {
            runCatching { nativeQuotaShouldNotify(previousPct ?: -1, newPct) }
                .getOrNull()?.let { return it }
        }
        if (newPct < 85) return false
        return previousPct == null || previousPct < 85 ||
            (newPct >= 95 && previousPct < 95)
    }

    // ---- Relay/A2A state machine ----
    // Kode status: 0 QUEUED, 1 SENT, 2 ACKED, 3 FAILED.
    // Event: 0 dispatch, 1 ack, 2 fail (attempts sudah naik).
    fun relayNextStatus(current: Int, event: Int, attempts: Int): Int {
        if (available) {
            runCatching { nativeRelayNextStatus(current, event, attempts) }
                .getOrNull()?.let { return it }
        }
        if (current == 2 || current == 3) return current
        return when (event) {
            0 -> 1
            1 -> 2
            2 -> if (attempts >= 3) 3 else 0
            else -> current
        }
    }

    fun relayIdempotencyKey(from: String, to: String, topic: String, body: String): String? {
        if (!available) return null
        return runCatching { nativeRelayIdempotencyKey(from, to, topic, body) }.getOrNull()
    }

    // ---- Enkripsi sync ----
    fun syncEncrypt(plain: String, secret: String): String? {
        if (!available) return null
        return runCatching { nativeSyncEncrypt(plain, secret) }.getOrNull()
    }

    fun syncDecrypt(payload: String, secret: String): String? {
        if (!available) return null
        return runCatching { nativeSyncDecrypt(payload, secret) }.getOrNull()
    }

    @JvmStatic private external fun nativeVersion(): String
    @JvmStatic private external fun nativeQuotaUsedPct(used: Long, total: Long): Int
    @JvmStatic private external fun nativeQuotaRemainingPct(usedPct: Int): Int
    @JvmStatic private external fun nativeQuotaNearLimit(usedPct: Int): Boolean
    @JvmStatic private external fun nativeQuotaShouldNotify(previousPct: Int, newPct: Int): Boolean
    @JvmStatic private external fun nativeRelayNextStatus(current: Int, event: Int, attempts: Int): Int
    @JvmStatic private external fun nativeRelayIdempotencyKey(
        from: String, to: String, topic: String, body: String
    ): String
    @JvmStatic private external fun nativeSyncEncrypt(plain: String, secret: String): String?
    @JvmStatic private external fun nativeSyncDecrypt(payload: String, secret: String): String?

    // ---- Composer engine (code81) ----
    fun composerStats(text: String): String? =
        if (available) runCatching { nativeComposerStats(text) }.getOrNull() else null
    fun composerSpans(text: String): String? =
        if (available) runCatching { nativeComposerSpans(text) }.getOrNull() else null
    fun composerExpand(text: String, table: String): String? =
        if (available) runCatching { nativeComposerExpand(text, table) }.getOrNull() else null
    fun composerMentions(query: String, names: String): String? =
        if (available) runCatching { nativeComposerMentions(query, names) }.getOrNull() else null
    fun composerHistorySearch(query: String, corpus: String): String? =
        if (available) runCatching { nativeComposerHistorySearch(query, corpus) }.getOrNull() else null
    fun composerDraftEncode(text: String): String? =
        if (available) runCatching { nativeComposerDraftEncode(text) }.getOrNull() else null
    fun composerDraftDecode(payload: String): String? =
        if (available) runCatching { nativeComposerDraftDecode(payload) }.getOrNull() else null
    fun composerAttachmentWarning(size: Long, kind: String): Int? =
        if (available) runCatching { nativeComposerAttachmentWarning(size, kind) }.getOrNull() else null
    fun composerHistoryOp(state: String, op: Int, value: String): String? =
        if (available) runCatching { nativeComposerHistoryOp(state, op, value) }.getOrNull() else null

    @JvmStatic private external fun nativeComposerStats(text: String): String
    @JvmStatic private external fun nativeComposerSpans(text: String): String
    @JvmStatic private external fun nativeComposerExpand(text: String, table: String): String
    @JvmStatic private external fun nativeComposerMentions(query: String, names: String): String
    @JvmStatic private external fun nativeComposerHistorySearch(query: String, corpus: String): String
    @JvmStatic private external fun nativeComposerDraftEncode(text: String): String
    @JvmStatic private external fun nativeComposerDraftDecode(payload: String): String?
    @JvmStatic private external fun nativeComposerAttachmentWarning(size: Long, kind: String): Int
    @JvmStatic private external fun nativeComposerHistoryOp(state: String, op: Int, value: String): String
    @JvmStatic private external fun nativeRiskClassify(action: String): Int
    @JvmStatic private external fun nativeShellStageRisk(cmd: String): Int
    @JvmStatic private external fun nativeBackupPack(plain: String, secret: String): String?
    @JvmStatic private external fun nativeBackupUnpack(payload: String, secret: String): String?
    @JvmStatic private external fun nativeDbMigrate(raw: String): String?

    // ---- Code83 enam sektor ----
    fun riskClassify(action: String): Int {
        if (available) runCatching { nativeRiskClassify(action) }.getOrNull()?.let { return it }
        val a = action.lowercase()
        if (listOf("hapus","delete","secret","token","keystore","password","deploy","push","merge","shell","exec","python").any { a.contains(it) }) return 2
        if (listOf("jaringan","http","browser","unduh","kirim","send","broadcast").any { a.contains(it) }) return 1
        return 0
    }
    /** Code84 risiko tahap shell; fallback Kotlin paritas shell_stage_risk Rust. */
    fun shellStageRisk(cmd: String): Int {
        if (available) runCatching { nativeShellStageRisk(cmd) }.getOrNull()?.let { return it }
        return id.sukiapps.hermes.domain.runtime.ShellEngine.stageRisk(cmd)
    }
    fun backupPack(plain: String, secret: String): String? =
        if (available) runCatching { nativeBackupPack(plain, secret) }.getOrNull() else null
    fun backupUnpack(payload: String, secret: String): String? =
        if (available) runCatching { nativeBackupUnpack(payload, secret) }.getOrNull() else null
    fun dbMigrate(raw: String): String? =
        if (available) runCatching { nativeDbMigrate(raw) }.getOrNull() else null

    // ---- Code86 antrean/sela: Rust validasi, Kotlin fallback paritas ----
    // .so lama tanpa simbol baru -> null -> fallback, tidak crash.
    fun promptQueueClassify(text: String): Int? =
        if (available) runCatching { nativePromptQueueClassify(text) }
            .getOrNull()?.takeIf { it in 0..4 } else null
    fun promptQueueCanTransition(from: Int, to: Int): Boolean? =
        if (available) runCatching { nativePromptQueueCanTransition(from, to) }
            .getOrNull() else null

    @JvmStatic private external fun nativePromptQueueClassify(text: String): Int
    @JvmStatic private external fun nativePromptQueueCanTransition(
        from: Int, to: Int
    ): Boolean
}
