# Hermes code74 — Design/Coding/Test Lab

versionCode 74, versionName 21.0, applicationId id.sukiapps.hermes.
Adaptasi arsitektur UI/UX + Coding Lab (Ollama/Qwen, Penpot MCP,
OpenCode, Playwright MCP) untuk APK Hermes: **Hermes di HP sebagai
komandan, backend sebagai bengkel.** Stack laptop tidak dimasukkan
ke APK.

## Yang langsung aktif

- Konektor → **Design/Coding/Test Lab**, tab Design/Coding/Test,
  state yang sama dengan tool chat dan relay code73.
- Project workspace durable `filesDir/hermes-runtime/lab.json`
  (ikut backup non-secret): project default langsung ada, tambah
  project, terisolasi per akun aktif, brief/artifact/job tersimpan,
  tahan tutup-buka aplikasi.
- Design Lab: buat brief/PRD (model bila API key ada; kerangka
  deterministik berlabel jujur bila tidak) tersimpan sebagai
  artifact; pilih screenshot → analisis (model vision bila tersedia;
  selain itu metadata gambar nyata + checklist, temuan visual tidak
  dikarang).
- Coding/Test/Design job: `penpot_task` / `code_task` / `ui_test`
  membuat job durable QUEUED/RUNNING/DONE/FAILED, anti-dobel
  idempotency, retry maks 3, PermissionGate HIGH. Backend offline
  = antre jujur tidak hilang; backend online = POST job, hasil
  masuk inbox relay + artifact report.
- Backend node: label + base URL + token hanya di KeyVault
  (`lab_backend_<akun>_token`, UI status tersimpan/belum).
  Tombol **Cek Kesehatan + Sinkron Job** memanggil health lalu
  mengirim semua job antre.
- Model router per peran persisten per akun: ux-researcher/designer/
  reviewer/tester `qwen3.5:4b`, coder `qwen2.5-coder:7b`,
  autocomplete `qwen2.5-coder:1.5b`, embedding `bge-m3`.
  Bisa diubah dari panel Lab.
- Peran tim Lab (ux-researcher, designer, coder/coding, reviewer,
  tester) didaftarkan ke tim aktif saat Lab dibuka; tombol alur tim
  memakai relay mode relay brief→desain→kode→review→tes.

## Tool chat

- `design_brief` (instruction) — HIGH/WRITE gate.
- `design_analyze` (note?, image_path? di sandbox) — gate.
- `penpot_task` / `code_task` (task), `ui_test` (task?/url?) — HIGH gate.
- `model_status`, `project_status` — read-only.

Contoh chat: "buat brief aplikasi kasir UMKM", "kirim tugas Penpot
board dashboard", "code_task buat Sidebar.tsx", "ui_test
https://contoh.id", "model_status", "project_status".

## Kontrak backend bengkel (tahap berikutnya di sisi server)

Hermes mengharapkan backend bridge (laptop RTX/VPS/Instabox,
localhost/Tailscale/HTTPS terautentikasi, jangan expose terbuka):

- `GET /health` (fallback `GET /api/health`) dengan header
  `Authorization: Bearer <token>` bila token diisi.
  Respons 2xx JSON, opsional `{"models":["qwen3.5:4b",...]}`.
- `POST /jobs` JSON:
  `{"id","type":"penpot|code|test","role","model","project_id",
  "team_id","payload","idempotency_key"}` + Bearer token.
  Respons 2xx JSON `{"result":"..."}` (atau `message`) = job DONE,
  hasil jadi artifact + pesan inbox relay. Non-2xx/gagal jaringan =
  retry antre maks 3 lalu FAILED dengan error tercatat.

Backend yang menjalankan Ollama/Penpot MCP/OpenCode/Playwright MCP
adalah tahap 2; APK code74 sudah siap mengantre dan menyinkron.

## Batas jujur

- Penpot/OpenCode/Playwright/Ollama model besar TIDAK jalan di HP;
  tanpa backend online job hanya antre durable.
- Brief tanpa API key adalah kerangka deterministik, bukan AI.
- Analisis screenshot tanpa model vision tidak mengarang temuan.
- Tes fisik Vivo Y27s code74 belum dilakukan.
- Tidak merge/commit/push/deploy pada rilis lokal ini.
