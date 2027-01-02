//! Hermes core (Rust) — code79 v21.5, migrasi bertahap dari Kotlin.
//!
//! Modul pertama yang benar-benar jalan di Rust:
//! 1. Mesin relay/A2A state machine (QUEUED/SENT/ACKED/FAILED,
//!    retry maks 3, idempotency key deterministik).
//! 2. Logika kuota (persen terpakai/sisa, mendekati habis,
//!    pemicu notifikasi) — paritas dengan QuotaCalc/NotifGrouping.
//! 3. Enkripsi sync AES-256-GCM payload, format persis Kotlin
//!    SyncCrypto: base64(iv) + "." + base64(ciphertext+tag),
//!    kunci = SHA-256(secret KeyVault). Secret tidak pernah
//!    disimpan di Rust; hanya lewat sebagai argumen sesaat.
//!
//! Kotlin tetap UI Compose/notifikasi/WebView/KeyVault/Android.
//! Bila native gagal load, Kotlin fallback ke implementasi lama
//! (perilaku sama, dibuktikan tes paritas vektor yang sama).

use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Key, Nonce};
use base64::{engine::general_purpose::STANDARD, Engine as _};
use sha2::{Digest, Sha256};

// ---------- Kuota (paritas QuotaCalc + NotifGrouping) ----------

/// Persen terpakai 0..100; -1 bila tidak diketahui (jujur).
pub fn quota_used_pct(used: i64, total: i64) -> i32 {
    if used < 0 || total <= 0 {
        return -1;
    }
    ((used.clamp(0, total) * 100) / total) as i32
}

/// Sisa persen; -1 bila tidak diketahui.
pub fn quota_remaining_pct(used_pct: i32) -> i32 {
    if used_pct < 0 {
        -1
    } else {
        (100 - used_pct).clamp(0, 100)
    }
}

pub fn quota_near_limit(used_pct: i32) -> bool {
    used_pct >= 85
}

/// Pemicu notifikasi kuota: menyeberang 85, atau menyeberang 95.
pub fn quota_should_notify(previous_pct: i32, new_pct: i32) -> bool {
    if new_pct < 85 {
        return false;
    }
    previous_pct < 85 || (new_pct >= 95 && previous_pct < 95)
}

// ---------- Relay/A2A state machine ----------

pub const RELAY_QUEUED: i32 = 0;
pub const RELAY_SENT: i32 = 1;
pub const RELAY_ACKED: i32 = 2;
pub const RELAY_FAILED: i32 = 3;
pub const RELAY_MAX_ATTEMPTS: i32 = 3;

pub const EVENT_DISPATCH: i32 = 0; // QUEUED -> SENT
pub const EVENT_ACK: i32 = 1; // SENT/QUEUED -> ACKED
pub const EVENT_FAIL: i32 = 2; // gagal kirim/proses, attempts sudah naik

/// Transisi status relay. ACKED/FAILED terminal (tidak berubah).
/// EVENT_FAIL: attempts >= 3 -> FAILED, selain itu kembali QUEUED.
pub fn relay_next_status(current: i32, event: i32, attempts: i32) -> i32 {
    if current == RELAY_ACKED || current == RELAY_FAILED {
        return current;
    }
    match event {
        EVENT_DISPATCH => RELAY_SENT,
        EVENT_ACK => RELAY_ACKED,
        EVENT_FAIL => {
            if attempts >= RELAY_MAX_ATTEMPTS {
                RELAY_FAILED
            } else {
                RELAY_QUEUED
            }
        }
        _ => current,
    }
}

pub fn relay_should_retry(status: i32, attempts: i32) -> bool {
    status == RELAY_QUEUED && attempts < RELAY_MAX_ATTEMPTS
}

/// Idempotency key deterministik dari isi pesan (anti-dobel).
pub fn relay_idempotency_key(from: &str, to: &str, topic: &str, body: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(from.as_bytes());
    hasher.update(b"\n");
    hasher.update(to.as_bytes());
    hasher.update(b"\n");
    hasher.update(topic.as_bytes());
    hasher.update(b"\n");
    hasher.update(body.as_bytes());
    let digest = hasher.finalize();
    digest[..16].iter().map(|b| format!("{b:02x}")).collect()
}

// ---------- Enkripsi sync AES-256-GCM (paritas SyncCrypto) ----------

fn sync_key(secret: &str) -> [u8; 32] {
    let digest = Sha256::digest(secret.as_bytes());
    let mut key = [0u8; 32];
    key.copy_from_slice(&digest);
    key
}

pub fn sync_encrypt(plain: &str, secret: &str) -> Result<String, String> {
    if secret.is_empty() {
        return Err("Secret sync kosong.".to_string());
    }
    let key = sync_key(secret);
    let cipher = Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(&key));
    let mut iv = [0u8; 12];
    getrandom::getrandom(&mut iv).map_err(|e| e.to_string())?;
    let ciphertext = cipher
        .encrypt(Nonce::from_slice(&iv), plain.as_bytes())
        .map_err(|e| e.to_string())?;
    Ok(format!(
        "{}.{}",
        STANDARD.encode(iv),
        STANDARD.encode(ciphertext)
    ))
}

pub fn sync_decrypt(payload: &str, secret: &str) -> Result<String, String> {
    let (iv_b64, ct_b64) = payload
        .split_once('.')
        .ok_or_else(|| "Payload sync tidak valid.".to_string())?;
    let iv = STANDARD.decode(iv_b64).map_err(|e| e.to_string())?;
    let ciphertext = STANDARD.decode(ct_b64).map_err(|e| e.to_string())?;
    if iv.len() != 12 {
        return Err("Payload sync tidak valid.".to_string());
    }
    let key = sync_key(secret);
    let cipher = Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(&key));
    let plain = cipher
        .decrypt(Nonce::from_slice(&iv), ciphertext.as_ref())
        .map_err(|e| e.to_string())?;
    String::from_utf8(plain).map_err(|e| e.to_string())
}

pub fn core_version() -> &'static str {
    "hermes-core 21.13-code87 (rust)"
}

// ---------- JNI (Kotlin: HermesCoreNative) ----------

#[cfg(target_os = "android")]
mod jni_bridge {
    use super::*;
    use jni::objects::{JClass, JString};
    use jni::sys::{jboolean, jint, jlong, jstring};
    use jni::JNIEnv;

    fn to_jstring(env: &mut JNIEnv, value: &str) -> jstring {
        env.new_string(value)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    }

    fn from_jstring(env: &mut JNIEnv, value: &JString) -> String {
        env.get_string(value)
            .map(|s| s.to_string_lossy().into_owned())
            .unwrap_or_default()
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeVersion(
        mut env: JNIEnv,
        _class: JClass,
    ) -> jstring {
        to_jstring(&mut env, core_version())
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeQuotaUsedPct(
        _env: JNIEnv,
        _class: JClass,
        used: jlong,
        total: jlong,
    ) -> jint {
        quota_used_pct(used, total)
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeQuotaRemainingPct(
        _env: JNIEnv,
        _class: JClass,
        used_pct: jint,
    ) -> jint {
        quota_remaining_pct(used_pct)
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeQuotaNearLimit(
        _env: JNIEnv,
        _class: JClass,
        used_pct: jint,
    ) -> jboolean {
        quota_near_limit(used_pct) as jboolean
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeQuotaShouldNotify(
        _env: JNIEnv,
        _class: JClass,
        previous_pct: jint,
        new_pct: jint,
    ) -> jboolean {
        quota_should_notify(previous_pct, new_pct) as jboolean
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeRelayNextStatus(
        _env: JNIEnv,
        _class: JClass,
        current: jint,
        event: jint,
        attempts: jint,
    ) -> jint {
        relay_next_status(current, event, attempts)
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeRelayIdempotencyKey(
        mut env: JNIEnv,
        _class: JClass,
        from: JString,
        to: JString,
        topic: JString,
        body: JString,
    ) -> jstring {
        let key = relay_idempotency_key(
            &from_jstring(&mut env, &from),
            &from_jstring(&mut env, &to),
            &from_jstring(&mut env, &topic),
            &from_jstring(&mut env, &body),
        );
        to_jstring(&mut env, &key)
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeSyncEncrypt(
        mut env: JNIEnv,
        _class: JClass,
        plain: JString,
        secret: JString,
    ) -> jstring {
        let plain = from_jstring(&mut env, &plain);
        let secret = from_jstring(&mut env, &secret);
        match sync_encrypt(&plain, &secret) {
            Ok(payload) => to_jstring(&mut env, &payload),
            Err(_) => std::ptr::null_mut(),
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeSyncDecrypt(
        mut env: JNIEnv,
        _class: JClass,
        payload: JString,
        secret: JString,
    ) -> jstring {
        let payload = from_jstring(&mut env, &payload);
        let secret = from_jstring(&mut env, &secret);
        match sync_decrypt(&payload, &secret) {
            Ok(plain) => to_jstring(&mut env, &plain),
            Err(_) => std::ptr::null_mut(),
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerStats(
        mut env: JNIEnv,
        _class: JClass,
        text: JString,
    ) -> jstring {
        let s = composer_stats(&from_jstring(&mut env, &text));
        to_jstring(&mut env, &s)
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerSpans(
        mut env: JNIEnv,
        _class: JClass,
        text: JString,
    ) -> jstring {
        let s = composer_spans(&from_jstring(&mut env, &text));
        to_jstring(&mut env, &s)
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerExpand(
        mut env: JNIEnv,
        _class: JClass,
        text: JString,
        table: JString,
    ) -> jstring {
        let text = from_jstring(&mut env, &text);
        let table = from_jstring(&mut env, &table);
        to_jstring(&mut env, &composer_expand_shortcut(&text, &table))
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerMentions(
        mut env: JNIEnv,
        _class: JClass,
        query: JString,
        names: JString,
    ) -> jstring {
        let q = from_jstring(&mut env, &query);
        let n = from_jstring(&mut env, &names);
        to_jstring(&mut env, &composer_search_mentions(&q, &n))
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerHistorySearch(
        mut env: JNIEnv,
        _class: JClass,
        query: JString,
        corpus: JString,
    ) -> jstring {
        let q = from_jstring(&mut env, &query);
        let c = from_jstring(&mut env, &corpus);
        to_jstring(&mut env, &composer_search_history(&q, &c))
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerDraftEncode(
        mut env: JNIEnv,
        _class: JClass,
        text: JString,
    ) -> jstring {
        let s = composer_draft_encode(&from_jstring(&mut env, &text));
        to_jstring(&mut env, &s)
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerDraftDecode(
        mut env: JNIEnv,
        _class: JClass,
        payload: JString,
    ) -> jstring {
        match composer_draft_decode(&from_jstring(&mut env, &payload)) {
            Some(text) => to_jstring(&mut env, &text),
            None => std::ptr::null_mut(),
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerAttachmentWarning(
        mut env: JNIEnv,
        _class: JClass,
        size: jlong,
        kind: JString,
    ) -> jint {
        composer_attachment_warning(size, &from_jstring(&mut env, &kind))
    }

    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeComposerHistoryOp(
        mut env: JNIEnv,
        _class: JClass,
        state: JString,
        op: jint,
        value: JString,
    ) -> jstring {
        let s = from_jstring(&mut env, &state);
        let v = from_jstring(&mut env, &value);
        to_jstring(&mut env, &composer_history_op(&s, op, &v))
    }
    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeRiskClassify(
        mut env: JNIEnv,
        _class: JClass,
        action: JString,
    ) -> jint {
        risk_classify(&from_jstring(&mut env, &action))
    }
    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeShellStageRisk(
        mut env: JNIEnv,
        _class: JClass,
        cmd: JString,
    ) -> jint {
        shell_stage_risk(&from_jstring(&mut env, &cmd))
    }
    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeBackupPack(
        mut env: JNIEnv,
        _class: JClass,
        plain: JString,
        secret: JString,
    ) -> jstring {
        let a = from_jstring(&mut env, &plain);
        let b = from_jstring(&mut env, &secret);
        match backup_pack(&a, &b) {
            Ok(v) => to_jstring(&mut env, &v),
            Err(_) => std::ptr::null_mut(),
        }
    }
    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeBackupUnpack(
        mut env: JNIEnv,
        _class: JClass,
        payload: JString,
        secret: JString,
    ) -> jstring {
        let a = from_jstring(&mut env, &payload);
        let b = from_jstring(&mut env, &secret);
        match backup_unpack(&a, &b) {
            Ok(v) => to_jstring(&mut env, &v),
            Err(_) => std::ptr::null_mut(),
        }
    }
    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativeDbMigrate(
        mut env: JNIEnv,
        _class: JClass,
        raw: JString,
    ) -> jstring {
        let a = from_jstring(&mut env, &raw);
        match db_migrate(&a) {
            Ok(v) => to_jstring(&mut env, &v),
            Err(_) => std::ptr::null_mut(),
        }
    }
    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativePromptQueueClassify(
        mut env: JNIEnv,
        _class: JClass,
        text: JString,
    ) -> jint {
        prompt_queue_classify(&from_jstring(&mut env, &text))
    }
    #[no_mangle]
    pub extern "system" fn Java_id_sukiapps_hermes_domain_core_HermesCoreNative_nativePromptQueueCanTransition(
        _env: JNIEnv,
        _class: JClass,
        from: jint,
        to: jint,
    ) -> jboolean {
        prompt_queue_can_transition(from, to) as jboolean
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn quota_parity() {
        assert_eq!(-1, quota_used_pct(-1, 100));
        assert_eq!(-1, quota_used_pct(10, 0));
        assert_eq!(25, quota_used_pct(25, 100));
        assert_eq!(100, quota_used_pct(150, 100));
        assert_eq!(10, quota_remaining_pct(90));
        assert_eq!(-1, quota_remaining_pct(-1));
        assert!(!quota_near_limit(84));
        assert!(quota_near_limit(85));
        assert!(quota_should_notify(80, 86));
        assert!(!quota_should_notify(90, 91));
        assert!(quota_should_notify(90, 96));
        assert!(!quota_should_notify(-1, 50));
        assert!(quota_should_notify(-1, 90));
    }

    #[test]
    fn relay_state_machine() {
        assert_eq!(
            RELAY_SENT,
            relay_next_status(RELAY_QUEUED, EVENT_DISPATCH, 1)
        );
        assert_eq!(RELAY_ACKED, relay_next_status(RELAY_SENT, EVENT_ACK, 1));
        assert_eq!(RELAY_QUEUED, relay_next_status(RELAY_SENT, EVENT_FAIL, 1));
        assert_eq!(RELAY_QUEUED, relay_next_status(RELAY_SENT, EVENT_FAIL, 2));
        assert_eq!(RELAY_FAILED, relay_next_status(RELAY_SENT, EVENT_FAIL, 3));
        // Terminal tidak berubah.
        assert_eq!(RELAY_ACKED, relay_next_status(RELAY_ACKED, EVENT_FAIL, 9));
        assert_eq!(RELAY_FAILED, relay_next_status(RELAY_FAILED, EVENT_ACK, 9));
        assert!(relay_should_retry(RELAY_QUEUED, 2));
        assert!(!relay_should_retry(RELAY_QUEUED, 3));
        assert!(!relay_should_retry(RELAY_SENT, 1));
    }

    #[test]
    fn relay_idempotency_deterministic() {
        let a = relay_idempotency_key("hermes-main", "riset", "audit", "halo");
        let b = relay_idempotency_key("hermes-main", "riset", "audit", "halo");
        let c = relay_idempotency_key("hermes-main", "riset", "audit", "halo2");
        assert_eq!(a, b);
        assert_ne!(a, c);
        assert_eq!(32, a.len());
    }

    #[test]
    fn sync_roundtrip_and_kotlin_vector() {
        let payload = sync_encrypt("catatan rahasia kerja", "secret-keyvault").unwrap();
        assert!(!payload.contains("catatan"));
        assert_eq!(
            "catatan rahasia kerja",
            sync_decrypt(&payload, "secret-keyvault").unwrap()
        );
        // Vektor yang sama diuji di Kotlin (V79 test): dibuat format
        // SyncCrypto Kotlin/JCA, harus terbaca Rust persis.
        let kotlin_vector = "AAECAwQFBgcICQoL.Lo+bnPFJNqDgb+ppAqgEKRRwOfgXxeLZAlzsmbrPBcY=";
        assert_eq!(
            "halo hermes rust",
            sync_decrypt(kotlin_vector, "secret-keyvault").unwrap()
        );
        assert!(sync_decrypt(kotlin_vector, "secret-salah").is_err());
        assert!(sync_encrypt("x", "").is_err());
    }
}

// ---------- Composer engine (code81 v21.7) ----------
// Estimasi token jujur: ceil(karakter Unicode / 4), metode sama di
// fallback Kotlin; dilabeli "perkiraan" di UI, bukan tokenizer model.

pub fn composer_estimate_tokens(text: &str) -> i32 {
    let chars = text.chars().count() as i64;
    if chars == 0 {
        0
    } else {
        ((chars + 3) / 4) as i32
    }
}

pub fn composer_word_count(text: &str) -> i32 {
    text.split_whitespace().count() as i32
}

/// "tokens|words|chars|links|code|mentions|shortcuts"
pub fn composer_stats(text: &str) -> String {
    let spans = composer_spans(text);
    let count = |kind: &str| spans.lines().filter(|l| l.ends_with(kind)).count();
    format!(
        "{}|{}|{}|{}|{}|{}|{}",
        composer_estimate_tokens(text),
        composer_word_count(text),
        text.chars().count(),
        count(":link"),
        count(":code"),
        count(":mention"),
        count(":shortcut"),
    )
}

/// Span highlight per baris "start:end:kind" (indeks karakter).
/// Kind: link, code (inline/blok), bold, mention, shortcut.
pub fn composer_spans(text: &str) -> String {
    let chars: Vec<char> = text.chars().collect();
    let mut out: Vec<String> = Vec::new();
    let mut i = 0usize;
    while i < chars.len() {
        let rest: String = chars[i..].iter().collect();
        if let Some(stripped) = rest.strip_prefix("```") {
            if let Some(end) = stripped.find("```") {
                let len = 3 + stripped[..end].chars().count() + 3;
                out.push(format!("{}:{}:code", i, i + len));
                i += len;
                continue;
            }
        }
        if chars[i] == '`' {
            if let Some(end) = rest[1..].find('`') {
                let len = end + 2;
                out.push(format!("{}:{}:code", i, i + len));
                i += len;
                continue;
            }
        }
        if let Some(stripped) = rest.strip_prefix("**") {
            if let Some(end) = stripped.find("**") {
                let len = 2 + stripped[..end].chars().count() + 2;
                out.push(format!("{}:{}:bold", i, i + len));
                i += len;
                continue;
            }
        }
        if rest.starts_with("http://") || rest.starts_with("https://") {
            let len = rest.chars().take_while(|c| !c.is_whitespace()).count();
            out.push(format!("{}:{}:link", i, i + len));
            i += len;
            continue;
        }
        let boundary = i == 0 || chars[i - 1].is_whitespace();
        if boundary && (chars[i] == '@' || chars[i] == '/') {
            let len = 1 + rest[1..]
                .chars()
                .take_while(|c| c.is_alphanumeric() || *c == '_' || *c == '-')
                .count();
            if len > 1 {
                let kind = if chars[i] == '@' {
                    "mention"
                } else {
                    "shortcut"
                };
                out.push(format!("{}:{}:{}", i, i + len, kind));
                i += len;
                continue;
            }
        }
        i += 1;
    }
    out.join("\n")
}

/// Tabel shortcut: baris "trigger\tbody" (body boleh \n literal ter-escape
/// sebagai \\n oleh Kotlin). Ekspansi hanya bila teks diawali /trigger.
pub fn composer_expand_shortcut(text: &str, table: &str) -> String {
    let trimmed = text.trim();
    if !trimmed.starts_with('/') {
        return text.to_string();
    }
    let mut parts = trimmed[1..].splitn(2, char::is_whitespace);
    let trigger = parts.next().unwrap_or("").to_lowercase();
    let rest = parts.next().unwrap_or("").trim();
    for line in table.lines() {
        if let Some((t, body)) = line.split_once('\t') {
            if t.eq_ignore_ascii_case(&trigger) {
                let body = body.replace("\\n", "\n");
                return if rest.is_empty() {
                    body
                } else {
                    format!("{body}\n\n{rest}")
                };
            }
        }
    }
    text.to_string()
}

/// Cari kandidat mention: query tanpa @, names dipisah koma.
/// Hasil koma, prefix-match dulu lalu substring, maks 8.
pub fn composer_search_mentions(query: &str, names_csv: &str) -> String {
    let q = query.trim().trim_start_matches('@').to_lowercase();
    let mut prefix: Vec<&str> = Vec::new();
    let mut substr: Vec<&str> = Vec::new();
    for name in names_csv
        .split(',')
        .map(str::trim)
        .filter(|n| !n.is_empty())
    {
        let low = name.to_lowercase();
        if q.is_empty() || low.starts_with(&q) {
            prefix.push(name);
        } else if low.contains(&q) {
            substr.push(name);
        }
    }
    prefix.extend(substr);
    prefix.truncate(8);
    prefix.join(",")
}

/// Indeks pencarian riwayat: corpus baris "id\tteks", hasil id koma
/// terurut skor (kemunculan kata query), maks 20.
pub fn composer_search_history(query: &str, corpus: &str) -> String {
    let words: Vec<String> = query
        .to_lowercase()
        .split_whitespace()
        .map(str::to_string)
        .collect();
    if words.is_empty() {
        return String::new();
    }
    let mut scored: Vec<(i64, &str)> = Vec::new();
    for line in corpus.lines() {
        if let Some((id, text)) = line.split_once('\t') {
            let low = text.to_lowercase();
            let score: i64 = words
                .iter()
                .map(|w| low.matches(w.as_str()).count() as i64)
                .sum();
            if score > 0 {
                scored.push((score, id));
            }
        }
    }
    scored.sort_by_key(|a| std::cmp::Reverse(a.0));
    scored.truncate(20);
    scored
        .iter()
        .map(|(_, id)| *id)
        .collect::<Vec<_>>()
        .join(",")
}

/// Draft atomik: "HERMESDRAFT1\n<sha256hex>\n<teks>". Kotlin menulis ke
/// file temp lalu rename; checksum menolak draft korup/setengah tulis.
pub fn composer_draft_encode(text: &str) -> String {
    let digest = Sha256::digest(text.as_bytes());
    let hex: String = digest.iter().map(|b| format!("{b:02x}")).collect();
    format!("HERMESDRAFT1\n{hex}\n{text}")
}

pub fn composer_draft_decode(payload: &str) -> Option<String> {
    let mut parts = payload.splitn(3, '\n');
    if parts.next()? != "HERMESDRAFT1" {
        return None;
    }
    let hex = parts.next()?;
    let text = parts.next()?;
    let digest = Sha256::digest(text.as_bytes());
    let actual: String = digest.iter().map(|b| format!("{b:02x}")).collect();
    if actual == hex {
        Some(text.to_string())
    } else {
        None
    }
}

/// 0 aman, 1 besar (>10MB), 2 sangat besar (>50MB, video >100MB).
pub fn composer_attachment_warning(size_bytes: i64, kind: &str) -> i32 {
    let mb = 1024 * 1024;
    let huge = if kind.eq_ignore_ascii_case("VIDEO") {
        100 * mb
    } else {
        50 * mb
    };
    if size_bytes > huge {
        2
    } else if size_bytes > 10 * mb {
        1
    } else {
        0
    }
}

/// Riwayat undo/redo ter-encode: entri dipisah \u{1f}, kepala
/// "index\u{1e}". Operasi: 0 push, 1 undo, 2 redo.
/// Hasil "index\u{1e}entri...|teks aktif" — Kotlin mirror persis.
pub fn composer_history_op(state: &str, op: i32, value: &str) -> String {
    let (index_str, entries_str) = state.split_once('\u{1e}').unwrap_or(("0", ""));
    let mut index: i64 = index_str.parse().unwrap_or(0);
    let mut entries: Vec<String> = if entries_str.is_empty() {
        Vec::new()
    } else {
        entries_str.split('\u{1f}').map(str::to_string).collect()
    };
    match op {
        0 => {
            entries.truncate((index + 1).max(0) as usize);
            if entries.last().map(String::as_str) != Some(value) {
                entries.push(value.to_string());
            }
            if entries.len() > 50 {
                entries.drain(0..entries.len() - 50);
            }
            index = entries.len() as i64 - 1;
        }
        1 => index = (index - 1).max(0),
        2 => index = (index + 1).min(entries.len() as i64 - 1).max(0),
        _ => {}
    }
    if entries.is_empty() {
        return "0\u{1e}|".to_string();
    }
    index = index.clamp(0, entries.len() as i64 - 1);
    format!(
        "{}\u{1e}{}|{}",
        index,
        entries.join("\u{1f}"),
        entries[index as usize]
    )
}

#[cfg(test)]
mod composer_tests {
    use super::*;

    #[test]
    fn composer_tokens_stats_spans() {
        assert_eq!(0, composer_estimate_tokens(""));
        assert_eq!(1, composer_estimate_tokens("halo"));
        assert_eq!(3, composer_estimate_tokens("halo dunia"));
        assert_eq!(2, composer_word_count("halo  dunia"));
        let s = composer_stats("cek https://x.id/a dan `kode` @zoro /audit **penting**");
        assert!(s.ends_with("|1|1|1|1"), "{s}");
        let spans = composer_spans("halo @zoro https://a.b/c");
        assert!(
            spans.contains(":mention") && spans.contains(":link"),
            "{spans}"
        );
    }

    #[test]
    fn composer_shortcut_mention_history() {
        let table = "audit\tLakukan audit.\\nDetail.";
        assert_eq!(
            "Lakukan audit.\nDetail.",
            composer_expand_shortcut("/audit", table)
        );
        assert_eq!(
            "Lakukan audit.\nDetail.\n\nrepo x",
            composer_expand_shortcut("/audit repo x", table)
        );
        assert_eq!("halo", composer_expand_shortcut("halo", table));
        assert_eq!(
            "Zoro,Zara",
            composer_search_mentions("z", "Zoro,Franky,Zara")
        );
        assert_eq!(
            "2,1",
            composer_search_history("audit repo", "1\taudit sekali\n2\taudit audit repo")
        );
    }

    #[test]
    fn composer_draft_and_attachment_and_history() {
        let enc = composer_draft_encode("draft rahasia kerja\nbaris2");
        assert_eq!(
            Some("draft rahasia kerja\nbaris2".to_string()),
            composer_draft_decode(&enc)
        );
        assert_eq!(None, composer_draft_decode(&enc.replace("kerja", "korup")));
        assert_eq!(0, composer_attachment_warning(1024, "IMAGE"));
        assert_eq!(1, composer_attachment_warning(11 * 1024 * 1024, "IMAGE"));
        assert_eq!(2, composer_attachment_warning(60 * 1024 * 1024, "IMAGE"));
        assert_eq!(1, composer_attachment_warning(60 * 1024 * 1024, "VIDEO"));
        let s1 = composer_history_op("", 0, "satu");
        let s2 = composer_history_op(s1.split('|').next().unwrap(), 0, "dua");
        let undo = composer_history_op(s2.split('|').next().unwrap(), 1, "");
        assert!(undo.ends_with("|satu"), "{undo}");
        let redo = composer_history_op(undo.split('|').next().unwrap(), 2, "");
        assert!(redo.ends_with("|dua"), "{redo}");
    }
}

// ---------- Code83: enam sektor ruang mesin ----------
// 1) Database engine: tulis atomik + fsync + checksum + WAL +
//    migrasi berversi snapshot/rollback (std-only, tanpa crate DB
//    eksternal agar .so tetap kecil; format file JSON lama utuh).
pub fn db_checksum(data: &[u8]) -> String {
    Sha256::digest(data)
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect()
}
pub fn db_encode(payload: &str) -> String {
    format!(
        "HERMESDB2\n{}\n{}",
        db_checksum(payload.as_bytes()),
        payload
    )
}
pub fn db_decode(raw: &str) -> Result<String, String> {
    let mut it = raw.splitn(3, '\n');
    if it.next() != Some("HERMESDB2") {
        return Err("header".into());
    }
    let sum = it.next().ok_or("checksum")?;
    let payload = it.next().ok_or("payload")?;
    if db_checksum(payload.as_bytes()) != sum {
        return Err("korup: checksum tidak cocok".into());
    }
    Ok(payload.to_string())
}
/// WAL: baris "seq\tchecksum\tpayload"; baris terakhir yang terpotong
/// crash di tengah tulis dibuang, yang utuh dipulihkan berurutan.
pub fn wal_append(existing: &str, seq: u64, payload: &str) -> String {
    format!(
        "{}{}\t{}\t{}\n",
        existing,
        seq,
        db_checksum(payload.as_bytes()),
        payload.replace('\n', "\\n")
    )
}
pub fn wal_recover(raw: &str) -> Vec<String> {
    let mut out = Vec::new();
    for line in raw.lines() {
        let parts: Vec<&str> = line.splitn(3, '\t').collect();
        if parts.len() != 3 {
            break;
        }
        let payload = parts[2].replace("\\n", "\n");
        if db_checksum(payload.as_bytes()) != parts[1] {
            break;
        }
        out.push(payload);
    }
    out
}
/// Migrasi format lama (JSON polos v1) -> v2 ber-checksum.
/// Gagal -> Err, pemanggil rollback ke snapshot; data lama utuh.
pub fn db_migrate(raw: &str) -> Result<String, String> {
    if raw.starts_with("HERMESDB2\n") {
        db_decode(raw)?;
        return Ok(raw.to_string());
    }
    if raw.trim().is_empty() {
        return Err("kosong".into());
    }
    Ok(db_encode(raw))
}
// 2) Parser jawaban + pencarian: span markdown memakai composer_spans,
//    indeks skor memakai composer_history_search (code81, diperluas label).
pub fn answer_outline(text: &str) -> Vec<String> {
    text.lines()
        .filter(|l| l.trim_start().starts_with('#'))
        .map(|l| l.trim().trim_start_matches('#').trim().to_string())
        .collect()
}
// 3) Mesin aturan risiko izin: 0 rendah, 1 sedang, 2 tinggi.
pub fn risk_classify(action: &str) -> i32 {
    let a = action.to_lowercase();
    let high = [
        "hapus",
        "delete",
        "rm ",
        "tulis",
        "write",
        "secret",
        "token",
        "keystore",
        "password",
        "kredensial",
        "bayar",
        "payment",
        "transfer",
        "deploy",
        "push",
        "merge",
        "shell",
        "exec",
        "python",
        "sql_raw",
        "drop table",
    ];
    if high.iter().any(|k| a.contains(k)) {
        return 2;
    }
    let mid = [
        "jaringan",
        "network",
        "http",
        "browser",
        "unduh",
        "download",
        "kirim",
        "send",
        "broadcast",
    ];
    if mid.iter().any(|k| a.contains(k)) {
        return 1;
    }
    0
}
// 4) Kripto-backup: kompresi RLE sederhana + enkripsi sync AES-GCM.
pub fn rle_compress(data: &[u8]) -> Vec<u8> {
    let mut out = Vec::new();
    let mut i = 0;
    while i < data.len() {
        let mut j = i + 1;
        while j < data.len() && data[j] == data[i] && j - i < 255 {
            j += 1;
        }
        out.push((j - i) as u8);
        out.push(data[i]);
        i = j;
    }
    out
}
pub fn rle_decompress(data: &[u8]) -> Result<Vec<u8>, String> {
    if data.len() % 2 != 0 {
        return Err("rle korup".into());
    }
    let mut out = Vec::new();
    for pair in data.chunks(2) {
        out.extend(std::iter::repeat_n(pair[1], pair[0] as usize));
    }
    Ok(out)
}
pub fn backup_pack(plain: &str, secret: &str) -> Result<String, String> {
    let packed = STANDARD.encode(rle_compress(plain.as_bytes()));
    sync_encrypt(&packed, secret)
}
pub fn backup_unpack(payload: &str, secret: &str) -> Result<String, String> {
    let packed = sync_decrypt(payload, secret)?;
    let bytes = STANDARD.decode(packed).map_err(|e| e.to_string())?;
    String::from_utf8(rle_decompress(&bytes)?).map_err(|e| e.to_string())
}
// 5) Relay client siap server: kontrak request/response JSON.
pub fn relay_request_json(from: &str, to: &str, topic: &str, body: &str) -> String {
    let esc = |s: &str| {
        s.replace('\\', "\\\\")
            .replace('"', "\\\"")
            .replace('\n', "\\n")
    };
    format!("{{\"v\":1,\"idempotency\":\"{}\",\"from\":\"{}\",\"to\":\"{}\",\"topic\":\"{}\",\"body\":\"{}\"}}",
        relay_idempotency_key(from, to, topic, body), esc(from), esc(to), esc(topic), esc(body))
}
pub fn relay_response_ok(raw: &str) -> bool {
    raw.contains("\"ok\":true") || raw.contains("\"status\":\"ACKED\"")
}
// 6) Lampiran: hash, cek magic, kompres teks.
pub fn attachment_hash(data: &[u8]) -> String {
    db_checksum(data)
}
pub fn attachment_kind(data: &[u8]) -> &'static str {
    if data.starts_with(&[0x89, b'P', b'N', b'G']) {
        "png"
    } else if data.starts_with(&[0xFF, 0xD8, 0xFF]) {
        "jpeg"
    } else if data.starts_with(b"%PDF") {
        "pdf"
    } else if data.starts_with(b"PK\x03\x04") {
        "zip"
    } else if std::str::from_utf8(data).is_ok() {
        "text"
    } else {
        "binary"
    }
}

#[cfg(test)]
mod tests83 {
    use super::*;
    #[test]
    fn db_roundtrip_dan_korup() {
        let e = db_encode("{\"a\":1}");
        assert_eq!("{\"a\":1}", db_decode(&e).unwrap());
        assert!(db_decode(&e.replace("\"a\":1", "\"a\":2")).is_err());
    }
    #[test]
    fn wal_crash_tengah_tulis() {
        let mut w = wal_append("", 1, "satu");
        w = wal_append(&w, 2, "dua");
        w.push_str("3\tdeadbeef\tterpot");
        assert_eq!(vec!["satu".to_string(), "dua".to_string()], wal_recover(&w));
    }
    #[test]
    fn migrasi_format_lama() {
        let m = db_migrate("{\"relay\":[]}").unwrap();
        assert_eq!("{\"relay\":[]}", db_decode(&m).unwrap());
        assert_eq!(m, db_migrate(&m).unwrap());
        assert!(db_migrate("").is_err());
    }
    #[test]
    fn risiko_dan_outline() {
        assert_eq!(0, risk_classify("baca file GitHub"));
        assert_eq!(1, risk_classify("kirim broadcast jaringan"));
        assert_eq!(2, risk_classify("hapus token secret"));
        assert_eq!(vec!["Judul".to_string()], answer_outline("# Judul\nisi"));
    }
    #[test]
    fn backup_pack_roundtrip() {
        let p = backup_pack("aaaaaaaaaaaaaaaaaaaa data", "kunci-keyvault").unwrap();
        assert!(!p.contains("data"));
        assert_eq!(
            "aaaaaaaaaaaaaaaaaaaa data",
            backup_unpack(&p, "kunci-keyvault").unwrap()
        );
        assert!(backup_unpack(&p, "salah").is_err());
    }
    #[test]
    fn relay_kontrak_dan_lampiran() {
        let r = relay_request_json("a", "b", "t", "halo \"x\"");
        assert!(r.contains("\\\"x\\\""));
        assert!(relay_response_ok("{\"ok\":true}"));
        assert_eq!("png", attachment_kind(&[0x89, b'P', b'N', b'G', 1]));
        assert_eq!(64, attachment_hash(b"abc").len());
    }
}

// Code84: risiko tahap shell allowlist. 0 baca/sesi, 1 tulis sandbox, 2 selain itu.
pub fn shell_stage_risk(cmd: &str) -> i32 {
    match cmd.trim() {
        "ls" | "cat" | "pwd" | "echo" | "wc" | "head" | "tail" | "grep" | "find" | "sort"
        | "uniq" | "cut" | "tr" | "rev" | "date" | "stat" | "du" | "basename" | "dirname"
        | "cd" | "export" | "unset" | "env" | "history" | "jobs" | "reset" => 0,
        "mkdir" | "touch" | "cp" | "mv" => 1,
        _ => 2,
    }
}
#[cfg(test)]
mod tests84 {
    use super::*;
    #[test]
    fn shell_risk_paritas() {
        assert_eq!(0, shell_stage_risk("grep"));
        assert_eq!(0, shell_stage_risk("cd"));
        assert_eq!(1, shell_stage_risk("mv"));
        assert_eq!(2, shell_stage_risk("rm"));
        assert_eq!(2, shell_stage_risk("curl"));
    }
}

// Code86: antrean/sela prompt. Rust hanya klasifikasi + validasi transisi;
// Kotlin memiliki file durable, lifecycle, PermissionGate, dan eksekusi.
// Kind: 0 NORMAL, 1 CONTEXT, 2 CORRECTION, 3 PRIORITY, 4 STOP.
// Status: 0 QUEUED, 1 RUNNING, 2 STEERING, 3 WAITING_APPROVAL,
// 4 PAUSED, 5 CANCELLED, 6 FAILED, 7 COMPLETED.
pub fn prompt_queue_classify(text: &str) -> i32 {
    let t = text.trim().to_lowercase();
    if t.is_empty() {
        return 0;
    }
    let stop = [
        "berhenti", "stop", "batalkan tugas", "cancel task", "hentikan",
        "udah stop", "stop dulu",
    ];
    if stop.iter().any(|p| {
        t == *p || t.starts_with(&format!("{p} ")) || t.starts_with(&format!("{p},"))
    }) {
        return 4;
    }
    let priority = [
        "prioritas", "urgent", "mendesak", "dahulukan", "kerjakan dulu",
        "segera", "penting banget",
    ];
    if priority.iter().any(|p| t.contains(p)) {
        return 3;
    }
    let correction = [
        "koreksi", "sela", "ralat", "bukan begitu", "bukan itu",
        "ubah arah", "ganti jadi", "jangan ", "seharusnya", "maksudku",
        "maksud saya", "tunggu dulu", "sebentar, ",
    ];
    if correction
        .iter()
        .any(|p| t.starts_with(p) || t.contains(&format!(" {p}")))
    {
        return 2;
    }
    let context = [
        "tambahan konteks", "konteks tambahan", "catatan:", "info tambahan",
        "sebagai konteks", "fyi",
    ];
    if context.iter().any(|p| t.starts_with(p) || t.contains(p)) {
        return 1;
    }
    0
}

pub fn prompt_queue_can_transition(from: i32, to: i32) -> bool {
    if from == to {
        return (0..=7).contains(&from);
    }
    match from {
        0 => matches!(to, 1 | 2 | 4 | 5 | 6),
        2 => matches!(to, 1 | 0 | 4 | 5 | 6),
        1 => matches!(to, 3 | 4 | 5 | 6 | 7 | 0),
        3 => matches!(to, 1 | 4 | 5 | 6),
        4 => matches!(to, 0 | 2 | 1 | 5 | 6),
        _ => false,
    }
}

/// Kunci ordering stabil: steering, prioritas, FIFO. Nilai lebih besar
/// didahulukan untuk dua komponen pertama; seq ditangani pemanggil ASC.
pub fn prompt_queue_rank(status: i32, priority: i32) -> i32 {
    (if status == 2 { 1_000 } else { 0 }) + priority.clamp(0, 100)
}

#[cfg(test)]
mod tests86 {
    use super::*;
    #[test]
    fn prompt_queue_klasifikasi_paritas() {
        assert_eq!(4, prompt_queue_classify("berhenti sekarang"));
        assert_eq!(4, prompt_queue_classify("stop"));
        assert_eq!(3, prompt_queue_classify("prioritas: kerjakan ini"));
        assert_eq!(2, prompt_queue_classify("koreksi, bukan begitu"));
        assert_eq!(2, prompt_queue_classify("jangan pakai cara lama"));
        assert_eq!(1, prompt_queue_classify("tambahan konteks: HP Vivo"));
        assert_eq!(0, prompt_queue_classify("buatkan ringkasan"));
        assert_eq!(0, prompt_queue_classify(""));
    }
    #[test]
    fn prompt_queue_transisi_terminal_dan_checkpoint() {
        assert!(prompt_queue_can_transition(0, 1));
        assert!(prompt_queue_can_transition(2, 1));
        assert!(prompt_queue_can_transition(1, 3));
        assert!(prompt_queue_can_transition(3, 1));
        assert!(prompt_queue_can_transition(1, 4));
        assert!(prompt_queue_can_transition(4, 0));
        assert!(!prompt_queue_can_transition(7, 1));
        assert!(!prompt_queue_can_transition(5, 0));
        assert!(!prompt_queue_can_transition(0, 7));
        assert!(prompt_queue_rank(2, 0) > prompt_queue_rank(0, 100));
    }
}
