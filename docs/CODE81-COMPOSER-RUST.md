# Code81 v21.7 — Mesin Composer Rust

Rust `hermes-core` kini memegang mesin composer; UI Kotlin tetap
premium code77/80. Fallback Kotlin perilaku sama bila native gagal
load; tes paritas memakai vektor yang sama di Cargo dan Kotlin.
Secret tidak masuk Rust.

## Rust (crate hermes-core)
- Parsing markdown ringan: span link, kode inline/blok, bold,
  @mention, /shortcut untuk highlight.
- Estimasi token real-time: ceil(karakter Unicode/4), dilabeli
  perkiraan di UI (bukan tokenizer model), plus kata/karakter.
- Ekspansi prompt shortcut /trigger dari tabel MultiAgentStore.
- Pencarian @agen/akun untuk broadcast/A2A (prefix lalu substring).
- Draft autosave atomik per percakapan: format ber-checksum SHA-256,
  Kotlin menulis temp lalu rename; draft korup ditolak, pulih
  setelah proses mati.
- Undo/redo riwayat edit (maks 50 entri).
- Metadata lampiran: peringatan besar >10MB, sangat besar
  >50MB (video >100MB) sebelum kirim.
- Indeks pencarian riwayat chat cepat (skor kemunculan kata).

## Kotlin
- Hitung token halus di atas kapsul composer, popup saran
  /shortcut dan @mention, draft dipulihkan saat buka chat,
  tombol Urungkan/Ulangi edit, peringatan ukuran di chip lampiran.
- Kirim/stop/mic/lampiran existing tidak berubah jalur.

## Batas jujur
- Estimasi token perkiraan, bukan hitungan provider.
- Native hanya arm64; ABI lain fallback Kotlin.
- Visual dan rasa ketik di Vivo Y27s belum teruji fisik; Kapten
  yang menilai setelah instal.
