# Hermes code79 v21.5 — Kotlin + Rust bertahap

## Arsitektur

- **Kotlin tetap**: UI Compose, notifikasi, WebView, KeyVault,
  Android lifecycle, database JSON lokal, tool chat, jaringan HTTP.
- **Rust core** (`rust/hermes-core`, crate `hermes-core`):
  modul logika murni yang bisa dipakai ulang di server relay nanti.
- **Jembatan: JNI langsung** (`HermesCoreNative`), bukan UniFFI.
  Alasan jujur: permukaan API modul pertama kecil dan stabil
  (9 fungsi), UniFFI menambah codegen + runtime Kotlin tambahan dan
  langkah build baru di VM; JNI manual cukup, teruji, dan fallback
  jelas. UniFFI dipertimbangkan ulang bila API Rust membesar
  (database engine/parser) dan tipe kompleks mulai banyak.
- **Fallback jujur**: bila `libhermes_core.so` gagal load (ABI lain,
  file rusak), `HermesCoreNative.available=false` dan semua pemanggil
  memakai implementasi Kotlin lama dengan perilaku sama. Tidak crash.
- **Secret**: tidak pernah disimpan di Rust. Secret sync hanya lewat
  sebagai argumen sesaat dari KeyVault untuk enkripsi/dekripsi.

## Modul yang benar-benar jalan di Rust (arm64)

1. **Relay/A2A state machine**: QUEUED/SENT/ACKED/FAILED, dispatch/
   ack/fail, retry maks 3, status terminal tidak berubah,
   idempotency key deterministik SHA-256. Dipakai `RelayBus`
   markSent/ack/markFailed.
2. **Logika kuota**: persen terpakai/sisa, mendekati habis ≥85%,
   pemicu notifikasi menyeberang 85/95. Dipakai `QuotaCalc` dan
   `NotifGrouping.shouldNotifyQuota`.
3. **Enkripsi sync AES-256-GCM**: format persis Kotlin lama
   `base64(iv).base64(ciphertext+tag)`, kunci SHA-256(secret
   KeyVault), IV acak getrandom. Dipakai `SyncCrypto` lebih dulu,
   fallback JCA Kotlin.

Masih Kotlin: semua UI, database multiagent/relay JSON, HTTP/model,
tool handler, notifikasi, WebView, KeyVault, backup.

## Paritas Kotlin vs Rust

- `cargo test` hermes-core: kuota, state machine, idempotency,
  sync roundtrip + vektor Kotlin/JCA yang sama.
- Unit test Kotlin `V79RustCoreTest`: nilai kuota/state machine yang
  sama, vektor sync yang sama terbaca, fallback tidak crash.
- Vektor bersama: payload AES-GCM format SyncCrypto dengan secret
  uji harus menghasilkan plaintext yang sama di kedua sisi.

## Build native

Toolchain VM: rustup stable + target `aarch64-linux-android`,
linker NDK 27.2 `aarch64-linux-android30-clang` (minSdk 30),
profile release LTO + strip. Hasil `libhermes_core.so` arm64
disalin ke `app/src/main/jniLibs/arm64-v8a/`.

```bash
export PATH=$HOME/.cargo/bin:$PATH
cd rust/hermes-core
cargo test --release
cargo build --release --target aarch64-linux-android
llvm-strip -o ../../app/src/main/jniLibs/arm64-v8a/libhermes_core.so \
  target/aarch64-linux-android/release/libhermes_core.so
```

Konfigurasi linker: `rust/.cargo/config.toml`. Target hanya arm64
(Vivo Y27s); ABI x86_64 memakai fallback Kotlin.

## Rencana modul berikutnya (bertahap, per modul + tes paritas)

1. Database engine lokal (query/migrasi multiagent+relay) di Rust,
   Kotlin tetap pemilik file/backup.
2. Parser (Markdown notebook, shortcut, ringkasan tool) di Rust.
3. Server relay eksternal memakai crate yang sama (state machine,
   idempotency, enkripsi) — kontrak health/jobs/messages code78.
4. Evaluasi UniFFI bila permukaan API membesar.

Setiap modul: tes paritas dulu, fallback Kotlin tetap ada sampai
terbukti di perangkat fisik, ukuran APK diukur tiap rilis.
