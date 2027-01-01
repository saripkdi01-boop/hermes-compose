# Hermes code78 v21.4 — Multiagent + Jaringan Hermes + Notifikasi

code77 v21.3 memperbaiki bug visual screenshot Vivo Y27s dan
memodernkan ikon/label. code78 v21.4 merombak multiagent full-stack
dengan pola Kontak/Pesan/Profil seperti aplikasi multi-akun dan
layar Jaringan Hermes, identitas emas-obsidian Hermes, tanpa iklan
sponsor dan tanpa aset resmi pihak lain.

## Layar

Pengaturan → **Multiagent & Jaringan Hermes**, empat tab:

- **Kontak**: grup chat saya (member, avatar bertumpuk), akun per
  platform (badge platform, bar kuota persen, paket, reset mingguan,
  Extra sisa, kuota video), agen relay, Broadcast.
- **Pesan**: cari percakapan, filter chip platform, pin, badge belum
  dibaca, titik online, label platform, ringkasan kuota, inbox/outbox
  relay, urut terbaru.
- **Jaringan Hermes**: header agen utama + status aktivitas terakhir,
  baris lingkaran kontak (+ Hubungkan, agen, grup), feed Aktivitas
  (share file/space/goal/ide, waktu relatif, kartu file, menu),
  ketuk grup membuka percakapannya, ketuk kartu membuka tautan/file.
- **Profil**: dashboard kuota & sign-in, AI provider plugins jujur,
  Global Notebook Markdown CRUD, prompt shortcuts CRUD (ketik
  `/trigger` di chat), situs AI terisolasi, agen API/CLI CRUD,
  encrypted sync, status Local Built-in Brain jujur, grup multi-akun,
  1-Klik Broadcast, pengaturan/tampilan/update.

Sheet tambah: grup chat baru, akun Muse, akun Gemini/ChatGPT/dll,
situs AI terisolasi, agen API/CLI. Opsi yang belum didukung tidak
ditampilkan sebagai tombol mati.

## Database lokal durable

`filesDir/hermes-runtime/multiagent.json` (atomik, ikut backup
non-secret): akun platform, grup + member, pin, unread, kuota
(persen, Extra sisa, tanggal reset, kuota video), notebook, prompt
shortcuts, situs terisolasi, agen API/CLI, share, aktivitas jaringan,
kode undangan, status sync. Relay/A2A/akun/tim/inbox/outbox tetap di
`relay.json` code73 sehingga data code73–77 tidak hilang saat upgrade.

Secret tidak pernah masuk database: API key akun/agen, token sync,
dan secret enkripsi hanya di KeyVault.

## Backend relay + tools chat

Relay lokal durable: broadcast fan-out ke tim/grup terpilih, A2A
send/reply/ack, antrean QUEUED/SENT/ACKED/FAILED, retry maks 3,
idempotency, mode commander/paralel/review/relay-chain, hasil masuk
inbox, proses paralel per agen bila key tersedia, jujur QUEUED bila
key belum ada.

Tool chat berbagi state yang sama dengan UI: `account_list`,
`account_add`, `account_switch`, `agent_list`, `group_create`,
`group_list`, `broadcast`, `relay_broadcast`, `a2a_send`,
`a2a_inbox`, `a2a_ack`, `quota_status`, `quota_update`,
`notebook_list`, `notebook_save`, `notebook_delete`,
`shortcut_list`, `shortcut_save`, `shortcut_use`,
`isolated_site_list`, `isolated_site_add`, `api_agent_list`,
`api_agent_add`, `sync_status`, `activity_list`, `share_file`.
Aksi sensitif melewati PermissionGate.

Kontrak server relay eksternal (disiapkan, **belum live**):
`GET /health`, `POST /jobs`, `GET /jobs/{id}`, `POST /messages`,
`GET /messages?since=...`. APK tidak mengklaim server eksternal
berjalan sampai Kapten memasang endpoint sendiri.

## Kuota

Kuota platform diisi manual dari yang Kapten lihat di platform
(persen terpakai, Extra sisa, tanggal reset, kuota video, paket).
Hermes menghitung sisa dan memberi peringatan mendekati habis
(≥85%, eskalasi ≥95%). Angka yang tidak bisa dibaca tidak dikarang:
statusnya "belum diisi (manual)".

## Encrypted sync

Payload notebook/shortcut/konfigurasi non-secret dienkripsi AES-GCM
dengan kunci turunan SHA-256 dari secret KeyVault, lalu POST
`{version, payload}` ke endpoint https pilihan Kapten dengan Bearer
token KeyVault bila diisi. Tanpa endpoint/secret statusnya jujur
belum tersambung dan data lokal tetap jalan penuh.

## Batas keras

- Tanpa proxy pools per akun, tanpa cookie-import/session scraping,
  tanpa rotasi IP. Menu Proxy pools tidak ditampilkan.
- Login resmi oleh Kapten per akun; situs AI dibuka di WebView
  Hermes, Hermes tidak mengambil cookie/sesi. Catatan jujur: WebView
  Android berbagi storage proses aplikasi, jadi isolasi per akun
  tidak sekuat profil browser terpisah — gunakan label akun dan
  logout dari situs bila berganti akun.
- Jaringan Hermes adalah jaringan agen/perangkat Kapten sendiri
  (undang via kode `HERMES-...`, salin/bagikan). Ini **bukan** Muse
  Network resmi Meta dan tidak tersambung ke akun Muse orang lain
  dari dalam APK, karena tidak ada API resmi untuk itu.
- Local Built-in Brain: model lokal belum terpasang sebagai provider
  Hermes di HP; status ditampilkan jujur, agen memakai key API.

## Notifikasi

Channel terpisah: **Multiagent**, **Aktivitas jaringan**, **Kuota**,
**Izin**. Pemicu: balasan broadcast/A2A masuk inbox (banyak balasan
digabung satu ringkasan anti-spam), tugas tim selesai, share
file/space/goal/ide ke Kapten, kuota mendekati habis, relay FAILED
setelah retry habis, sync selesai/gagal, approval PermissionGate
menunggu. Ketuk notifikasi membuka tab terkait
(Kontak/Pesan/Jaringan/Profil). Badge belum dibaca sinkron dengan
database aktivitas. On/off per kategori + izin POST_NOTIFICATIONS
Android 13+ ada di Pengaturan → Notifikasi. Suara memakai
`hermes_premium` yang sudah ada bila tersedia.

## Cara pakai singkat

1. Pengaturan → Multiagent & Jaringan Hermes.
2. Kontak → atur kuota tiap akun (ikon tune), tambah akun/grup (+).
3. Broadcast dari Kontak/Pesan/Profil, atau tool chat `broadcast`.
4. Jaringan → Hubungkan untuk kode undangan; aktivitas tercatat
   otomatis saat broadcast/A2A/share.
5. Profil → notebook, shortcut `/audit`, situs AI, agen API, sync.
