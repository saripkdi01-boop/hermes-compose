# Hermes code73 — Relay + Broadcast + A2A

versionCode 73, versionName 20.9, applicationId id.sukiapps.hermes.

Konsep grup/broadcast/relay multi-agent terinspirasi
ldjx7/multi-agent-account-manager (Apache-2.0); implementasi ditulis
ulang native Kotlin untuk Hermes. Hanya agent sah milik sendiri.
Tidak ada cookie-import, rotasi proxy, atau pengakalan limit/ban.

## Arsitektur

- `domain/relay/RelayBus.kt` — bus lokal durable satu file
  `filesDir/hermes-runtime/relay.json` (tulis atomik tmp+rename,
  ikut backup non-secret code69, tanpa kredensial).
- Agent terdaftar: `hermes-main` (commander), `riset`, `coding`,
  `browser`. Registry bisa ditambah via `RelayBus.register`.
- Pesan: id, idempotency key (anti-dobel), group id broadcast,
  from/to/topic/body/timestamp, status QUEUED/SENT/ACKED/FAILED,
  attempts (retry maks 3 lalu FAILED), replyTo.
- Eksekusi: pesan ke agent lokal diproses model paralel konteks
  terpisah per peran, rem 1200 token/agent, balasan masuk inbox
  hermes-main dan pesan asal jadi ACKED. Tanpa API key model,
  pesan tetap QUEUED durable — tidak diklaim terkirim.

## Tool chat

- `relay_broadcast` (body, topic?) — broadcast semua agent, HIGH gate.
- `a2a_send` (to, body, topic?) — satu agent, HIGH gate.
- `a2a_inbox` (limit?) — agent + inbox/outbox + status, read-only.
- `a2a_ack` (id) — tandai diterima, gate.

## UI

Konektor → Relay/A2A: daftar agent, form broadcast, inbox/outbox
+ status, bus yang sama dengan tool chat (bukan mock).

## Batas jujur

- Relay antar-perangkat/server eksternal belum live; ini bus lokal
  satu HP. Backend relay adalah tahap berikutnya.
- Agent riset/coding/browser adalah peran model konteks terpisah,
  bukan aplikasi/akun eksternal terpisah.
- Tes fisik Vivo Y27s belum dilakukan untuk code73.

## Multi-account Muse AI

- Profil akun sah milik sendiri: label, email/username tampilan,
  peran, aktif/nonaktif, kuota + reset **manual** (label jujur,
  bukan scraping cookie/session Muse).
- Akun default "Akun Utama" + tim/agent default langsung aktif
  setelah pasang; tambah akun membuat tim+agent sendiri, bisa
  dipindah/dihapus dari panel (akun aktif tidak bisa dihapus).
- Isolasi per accountId: agent registry, tim, inbox/outbox relay,
  kuota/status. Broadcast/A2A hanya ke agent akun aktif.
- API key per akun hanya di KeyVault terenkripsi
  (`muse_account_<id>_api_key`), dipakai saat agent akun itu
  memproses pesan; UI hanya status tersimpan/belum, nilai tidak
  pernah ditampilkan, tidak masuk file relay/backup/log.
- Tool: `account_list` read-only, `account_switch` HIGH gate.
- Batas: ini profil terisolasi, bukan login otomatis ke Muse,
  bukan pengakalan kuota. Sesi chat utama Hermes masih global
  (belum per akun); yang terisolasi agent/tim/inbox/kuota/key.

## Kerjasama tim agent

- Tim aktif per akun berisi anggota riset/coding/browser dengan
  peran+status; isolasi pesan per tim + per akun.
- Tool `team_task` + tombol UI, semua nyata di bus yang sama:
  - commander: baris tugas dibagi ke anggota, jalan paralel.
  - paralel: broadcast tugas sama ke semua anggota.
  - review: hasil anggota pertama diteruskan ke reviewer.
  - relay: berantai, hasil agent A jadi input agent B.
- Hasil gabungan balik ke inbox agent utama; status
  QUEUED/SENT/ACKED/FAILED jujur, tanpa API key tetap QUEUED.
- Batas: kerjasama antar-agent lokal + akun sah Kapten.
  Antar-orang/perangkat lewat relay server eksternal = tahap
  berikutnya, belum diklaim live.
