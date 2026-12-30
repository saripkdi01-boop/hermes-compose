# Baseline Hermes — 18 Oktober 2026

Fakta repo `hermes-compose` hari ini. Bukan target, bukan rencana.

## Platform

Android native 100% (bukan WebView). Kotlin 2.0.21, Jetpack Compose +
Material 3. minSdk 30, targetSdk 34, compileSdk 34.
Perangkat uji utama: Oppo A76 (Android 11), Oppo A5s.

## Arsitektur

- DI: Hilt 2.51.1. Navigasi: Navigation Compose, route terpusat
  (`navigation/Nav.kt`, `MainActivity.kt`).
- Chat: `ui/chat` — ChatScreen, ChatViewModel, InputBar, MessageBubble,
  MarkdownText, CodeBlock, TypingIndicator. Assistant tampil flat tanpa
  bubble + ikon sparkle (tema Warm Muse).
- API model: Retrofit + OkHttp; streaming SSE via SseClient ke
  `/chat/completions` kompatibel OpenAI (Jerouter); DTO di `Dto.kt`;
  kontrak internal `AIProvider` di domain.
- Database: Room 2.6.1, `hermes_chat.db` versi 8, migrasi eksplisit
  (preseden MIGRATION_5_7). DAO per domain: chat, tool, approval, goal,
  feed, reminder, artifact, idea.
- Keamanan lokal: KeyVault + KeyCipher (Android Keystore); PermissionGate
  HIGH/MEDIUM/LOW; AuditLog ke `audit.jsonl` (maks 500 entri).
- Khas Hermes: Agent Soul (soul/memory/todo sebagai file), konektor manual
  (GitHub, Telegram, Termux, WebFetch, Upin via bridge VM), antrean
  persetujuan, ritual pagi & refleksi, TTS, WorkManager pengingat.

## Celah menuju pengalaman setara ChatGPT

1. Polish visual: animasi pesan masuk, rasa "hidup" saat streaming, kartu
   saran di state kosong, composer lebih ekspresif.
2. Perilaku chat lanjutan: edit pesan + cabang, regenerate konsisten,
   lampiran gambar/file rapi, stop-generasi andal di semua jalur.
3. Keamanan transport: temuan audit yang diparkir — lalu lintas cleartext
   dan cakupan header Authorization, tutup sebelum distribusi luas.
4. Uji migrasi otomatis dan uji perilaku streaming yang belum sistematis.
