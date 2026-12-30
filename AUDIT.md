# AUDIT FASE 0 — HERMES: CHATBOT → AGENT

Tanggal audit: 30 Desember 2026, mulai sekitar 10:16 WITA  
Status gerbang: **BLOCKED — kredensial Jerouter tidak tersedia di VM**  
Keputusan sesuai `MASTERPROMPT.md`: **STOP sebelum Fase 1** sampai dukungan `tools` terbukti dengan API key yang sah.

> Hasil penting: `tool_calls = null` pada tes VM **bukan bukti Jerouter/model tidak mendukung tools**. Empat request ditolak HTTP 401 `missing_api_key` sebelum model diproses. Karena itu status dukungan tools masih **UNKNOWN**, bukan `UNSUPPORTED`.

## 1. Ringkasan temuan

1. Masterprompt disimpan persis sebagai `~/workspace/hermes-compose/MASTERPROMPT.md` (10.310 byte saat ditulis).
2. Asumsi versi di masterprompt sudah tertinggal:
   - APK lokal bukan v9.2, melainkan **Hermes 15.2, versionCode 55**.
   - Room bukan skema awal; database saat ini **versi 8** dengan 15 tabel.
   - APK sudah punya parser `delta.tool_calls`, perakit tool-call streaming, probe dukungan tools, registry/validasi, dan loop tool terbatas untuk `web_fetch` maksimum 4 putaran.
   - Backend 8766 bukan FastAPI/container dan bukan lagi server one-shot “Tanya Upin”. Backend saat ini Python stdlib `ThreadingHTTPServer` dengan 15 endpoint kapabilitas/MCP.
3. **Mismatch P0:** APK “Tanya Upin” memanggil `POST /upin/chat` dan `GET /upin/reply/<job_id>`, tetapi backend 8766 saat ini membalas **404** untuk keduanya. Jadi jalur Tanya Upin lama tidak kompatibel dengan backend yang sekarang hidup.
4. Endpoint target masterprompt `POST /run`, `POST /approve`, dan `POST /cancel` juga belum ada; ketiganya terverifikasi **404**.
5. Backend awalnya tidak merespons saat audit dimulai. Layanan dipulihkan dengan `start.sh` yang sudah ada. Setelah itu:
   - `GET /health` → HTTP 200, versi backend 1.1.0, 15 tool, bind `127.0.0.1:8766`.
   - `GET /tools` dengan token → HTTP 200.
   - `ss` membuktikan 8766 dan SearXNG 8888 hanya listen di loopback.
6. Docker tidak tersedia. `bwrap` tersedia di `/usr/bin/bwrap`. FastAPI, Uvicorn, OpenAI SDK, `ddgs`, HTTPX, dan Pydantic tidak terpasang di venv backend. Playwright terpasang dan Chromium dipakai backend saat ini, bertentangan dengan batas masterprompt “tanpa Chromium” bila batas itu dimaksudkan untuk seluruh backend, bukan hanya modul agent baru.
7. Jerouter `/models` bisa dibaca tanpa key dan memuat 40 model, tetapi metadata model tidak menyatakan dukungan tool/function calling. `/chat/completions` wajib API key.

## 2. Lokasi dan tree

### APK / repo Hermes

Path lokal terverifikasi:

```text
/home/hatch/workspace/hermes-compose
```

Folder ini **bukan git repository lokal** (`git status` gagal: bukan repository). Remote GitHub tidak bisa diverifikasi dari folder ini. Nama repo yang tercatat dalam konteks proyek adalah `saripkdi01-boop/hermes-compose`, bukan `sukiapps/hermes-compose` seperti asumsi masterprompt; verifikasi remote tetap perlu dilakukan dari GitHub sebelum commit/push.

Tree ringkas, tanpa output build:

```text
hermes-compose/
├── .github/workflows/build.yml
├── ARCHITECTURE.md
├── AUDIT.md
├── BLOCKED.md
├── DRAFT-UPGRADE-BERIKUTNYA.md
├── MASTERPROMPT.md
├── README.md
├── UPGRADE-20261230-REPORT.md
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       └── test/
├── build.gradle.kts
├── docs/
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── icon/
├── settings.gradle.kts
└── termux/
    └── zoro_bridge.py
```

Hitungan saat audit:

- 142 file Kotlin di `app/src/main`.
- 14 file Kotlin di `app/src/test`.
- Satu workflow GitHub: `.github/workflows/build.yml`.

### Backend VM 8766

Path lokal terverifikasi:

```text
/home/hatch/workspace/hermes-bridge-server
```

Backend terpisah dari repo APK. File inti:

```text
hermes-bridge-server/
├── README.md
├── server.py              # 505 baris
├── browser_runner.py      # 131 baris
├── mcp_stdio.py           # 27 baris
├── start.sh
├── hermes-bridge.service
├── data/memory.db
├── searxng/settings.yml
├── workspace/
├── jobs/
└── logs/
```

Token backend ada di file terpisah berizin 600; nilainya tidak dibaca untuk laporan ini dan tidak dicantumkan.

### Jembatan Termux 8765

APK v15.2 juga punya jalur berbeda:

- Server Termux di HP: `termux/zoro_bridge.py`, default port 8765.
- Hermes berlangganan SSE `/events` untuk auto-respon real-time.
- Ini **bukan** backend agent VM 8766 dan tidak boleh dicampur dalam desain Fase 1.

## 3. APK: bahasa, framework, versi

Sumber: `app/build.gradle.kts` dan `gradle/libs.versions.toml`.

| Item | Fakta |
|---|---|
| Namespace/applicationId | `id.sukiapps.hermes` |
| Version | `15.2`, versionCode `55` (`app/build.gradle.kts:16-17`) |
| compileSdk / targetSdk | 36 / 36 |
| minSdk | 30 |
| Bahasa/UI | Kotlin 2.0.21, Jetpack Compose, Material 3 |
| AGP / KSP | 8.7.3 / 2.0.21-1.0.25 |
| DI | Hilt 2.51.1 |
| Room | 2.6.1 |
| Network | Retrofit 2.11.0, OkHttp 4.12.0, kotlinx.serialization 1.7.3 |
| Coroutines | 1.8.1 |
| WorkManager | 2.9.0 |
| OCR | ML Kit Text Recognition 16.0.1, bundled/offline, ABI split |
| Java/Kotlin target | 17 |

Workflow CI lokal menjalankan `assembleRelease` dan `testReleaseUnitTest`, tetapi workflow masih memasang platform Android 34 sementara kode sekarang compile/target SDK 36. Ini risiko CI terpisah dan harus diperiksa sebelum mengandalkan CI untuk fase berikutnya.

## 4. Room: versi, tabel, migrasi

Sumber utama:

- `app/src/main/java/id/sukiapps/hermes/data/local/HermesDatabase.kt`
- `app/src/main/java/id/sukiapps/hermes/data/local/ConversationEntity.kt`
- `app/src/main/java/id/sukiapps/hermes/data/local/MessageEntity.kt`
- `app/src/main/java/id/sukiapps/hermes/data/local/AppEntities.kt`
- `app/src/main/java/id/sukiapps/hermes/data/local/ToolEntities.kt`
- `app/src/main/java/id/sukiapps/hermes/di/AppModule.kt`

Fakta:

- Nama file: `hermes_chat.db`.
- Versi database: **8** (`HermesDatabase.kt:52`).
- `exportSchema = false`.
- Migrasi terdaftar di `AppModule.kt:29-33`:
  - `MIGRATION_4_5`
  - `MIGRATION_5_7`
  - `MIGRATION_7_8`
- Tidak ditemukan `fallbackToDestructiveMigration` pada builder Room. Data user tidak di-drop oleh jalur migrasi yang terdaftar.
- Komentar di awal `HermesDatabase.kt` masih menyebut version 7; komentar itu basi dibanding anotasi version 8.

### Tabel saat ini

| Tabel | Kolom inti |
|---|---|
| `conversations` | `id`, `title`, `created_at`, `updated_at`, `pinned`, `archived`, `persona` |
| `messages` | `id`, `conv_id`, `role`, `content`, `created_at`, `attachment_path`, `replyToId`, `replyToExcerpt`; index `idx_messages_conv(conv_id,id)` |
| `goals` | `id`, `title`, `note`, `group_name`, `done`, `sort`, `created_at` |
| `feed_items` | `id`, `source`, `title`, `body`, `url`, `image_url`, `topic`, `created_at` |
| `feed_signals` | `id`, `topic`, `signal`, `created_at` |
| `ideas` | `id`, `title`, `body`, `source`, `created_at` |
| `artifacts` | `id`, `name`, `type`, `path`, `size`, `created_at` |
| `agent_activity` | `id`, `title`, `snippet`, `status`, `icon`, `ref_id`, `created_at` |
| `approvals` | `id`, `connector`, `action`, `detail`, `status`, `created_at` |
| `reminders` | `id`, `title`, `kind`, `date`, `time`, `done`, `source`, `created_at` |
| `identity_meta` | `file`, `edited_at` |
| `tools_local` | `name`, `description`, `path`, `created_at` |
| `tools_draft` | `id`, `name`, `payload_json`, `status`, `created_at` |
| `pending_actions` | `id`, `type`, `payload_json`, `status`, `created_at`, `decided_at` |
| `approval_trust` | `category`, `trust_until` |

Belum ada tabel khusus `agent_tool_calls` untuk menyimpan tool card per pesan/run seperti target Fase 3. Tabel `agent_activity`, `approvals`, `pending_actions`, dan `approval_trust` sudah ada, tetapi kontraknya berbeda dan tidak otomatis menggantikan tabel tool-call.

Implikasi Fase 3 bila gerbang dibuka:

- Migrasi berikutnya harus **8 → 9**, bukan dari versi lama di masterprompt.
- Tambah tabel tool-call secara aditif; jangan mengubah `messages` secara destruktif.
- Perlu keputusan relasi: `message_id` nullable atau wajib, karena tool card bisa muncul sebelum pesan assistant final tersimpan.
- Backup/restore harus diuji terhadap database versi 8 dan 9.

## 5. Parser SSE dan tool loop APK yang sudah ada

### SSE model/Jerouter

- `SseClient.kt:45` — kelas `SseClient`.
- `SseClient.kt:69` — `streamEvents(...)`.
- `SseClient.kt:100` — `produceOnce(...)`.
- `SseClient.kt:143` — membaca baris dengan `source.readUtf8Line()`.
- `SseClient.kt:150` — hanya memproses baris `data:`; baris `event:` saat ini diabaikan.
- `SseClient.kt:153` — mengambil delta teks.
- `SseClient.kt:158` — mengambil potongan tool call.
- `SseDecoder.kt:28` — `extractDelta(data)`.
- `SseDecoder.kt:40` — `extractToolCalls(data)`.
- `SseDecoder.kt` juga punya `ToolCallAssembler` untuk menggabungkan fragmentasi `id`, `name`, dan `arguments` per index, dengan batas argumen 16.384 karakter.

Artinya parser untuk OpenAI-compatible `delta.tool_calls` **sudah ada**. Yang belum ada adalah parser event bernama untuk kontrak backend baru:

```text
event: start | token | tool_call | tool_result | approval_request | approval_result | done
```

Parser Fase 3 harus ditambah tanpa merusak parser Jerouter yang sekarang.

### Probe dan loop tool di APK

- `ChatRemoteRepository.kt:96` — `probeToolSupport(model)`.
  - Mengirim satu tool dummy `ping`.
  - Memaksa `tool_choice` ke fungsi `ping`.
  - HTTP 400/404/422 → `UNSUPPORTED`.
  - Respons sukses yang mengandung `tool_calls` → `SUPPORTED`.
  - Respons sukses tanpa `tool_calls` → `UNSUPPORTED`.
  - Error lain/jaringan → `UNKNOWN`.
  - Hasil di-cache per model di `AppPrefs`.
- `ChatRemoteRepository.kt:163` — `chatStreamWithTools(...)`.
- Loop saat ini maksimum 4 putaran melalui `ToolLoopGuard`.
- Registry bawaan hanya berisi `web_fetch` read-only.
- Argumen divalidasi nama/tipe/wajib/ukuran sebelum eksekusi.
- Tool write/sensitif tidak dieksekusi oleh loop ini; hasil penolakan dikembalikan ke model.
- `SseClient.buildBody(...)` baru menyuntikkan definisi `web_fetch` ke parameter `tools`; belum menyuntikkan tujuh tool backend target.

Jadi Hermes bukan chatbot murni lagi. Celah utamanya adalah agent loop server-side dengan tool VM, approval streaming, state run/session, dan UI tool card persisten.

### SSE Jembatan Zoro

Jalur terpisah untuk pesan Termux:

- `BridgeClient.kt` berlangganan `GET /events?since=...` di port 8765.
- `Bridge.parseSseData(...)` hanya membaca baris `data:`.
- Foreground service menjaga auto-respon latar.
- WorkManager 15 menit hanya fallback.

Jalur ini tidak membuktikan backend agent 8766 dan tidak boleh dipakai sebagai bukti Fase 1.

## 6. Backend 8766: framework dan endpoint existing

### Runtime/framework

- Python 3.12.3.
- `server.py` memakai `http.server.ThreadingHTTPServer` dan `BaseHTTPRequestHandler`.
- Bukan FastAPI, bukan Uvicorn, bukan container.
- Bind hanya `127.0.0.1:8766`.
- Semua endpoint selain `GET /health` wajib Bearer token.
- State memory memakai SQLite `data/memory.db`.
- Filesystem tool dibatasi ke `workspace/` backend; traversal dan symlink keluar root ditolak menurut README dan implementasi.
- Exec/shell memakai batas spek HP: 1 GB/job, 1 core, timeout default 30 detik/maksimum 60 detik, output maksimum 256 KB.
- Sandbox exec saat ini bukan container dan bukan `bwrap`; README menyebut tmpdir per job, env bersih, penolakan path sensitif, dan batas jujur bahwa itu bukan isolasi kernel.
- `bwrap` tersedia di VM, jadi Fase 1 dapat memakai `bwrap` tanpa Docker bila desain disetujui.
- Docker tidak tersedia; acceptance masterprompt berbasis `docker stats` dan `docker compose` tidak bisa dijalankan apa adanya di VM ini.
- Playwright/Chromium tersedia dan dipakai `/browser/run` serta `render_js`. Batas “tanpa Chromium” perlu ditegaskan: modul agent baru tidak memakai Chromium, atau seluruh backend harus dipisah/dikurangi.

### Endpoint terverifikasi dari kode/README

| Method | Path | Fungsi |
|---|---|---|
| GET | `/health` | Status, versi, jumlah tool, komponen, batas |
| GET | `/tools` | Registry 15 tool + info MCP |
| POST | `/exec` | Eksekusi Python/Node/Bash dalam job terbatas |
| GET | `/fs/ls` | Daftar workspace |
| GET | `/fs/read` | Baca file workspace, maks 2 MB |
| POST | `/fs/write` | Tulis file workspace |
| POST | `/fs/mkdir` | Buat direktori workspace |
| POST | `/fs/delete` | Hapus dengan `confirm:true` |
| GET | `/search` | SearXNG lokal, fallback Bing/DuckDuckGo |
| POST | `/fetch` | Fetch/crawl halaman, opsi render JS |
| POST | `/crawl` | Crawl terbatas, robots.txt, dedupe |
| POST | `/browser/run` | Playwright Chromium headless |
| POST | `/mcp` | MCP JSON-RPC initialize/tools/list/tools/call |
| GET | `/mcp/sse` | Event endpoint MCP |
| POST | `/memory` | Simpan memory SQLite |
| GET | `/memory/recall` | Cari memory |
| POST | `/shell/plan` | Buat rencana shell + approval token |
| POST | `/shell/exec` | Eksekusi rencana shell yang disetujui |

### Endpoint target yang belum ada

Tes langsung dengan token backend yang sah, tanpa menampilkan token:

| Method | Path | Hasil |
|---|---|---|
| POST | `/upin/chat` | HTTP 404 `endpoint tidak dikenal` |
| GET | `/upin/reply/audit-nonexistent` | HTTP 404 `endpoint tidak dikenal` |
| POST | `/run` | HTTP 404 `endpoint tidak dikenal` |
| POST | `/approve` | HTTP 404 `endpoint tidak dikenal` |
| POST | `/cancel` | HTTP 404 `endpoint tidak dikenal` |

## 7. Cara “Tanya Upin” memanggil backend sekarang

Alur APK:

1. User memilih **Tanya Upin** dari menu lampiran/input.
2. `ChatViewModel.askUpin(...)` di `ChatViewModel.kt:359` meminta PermissionGate.
3. `ChatViewModel.kt:394` memanggil `upin.sendMessage(q)`.
4. `UpinConnector.kt:95-99` mengirim:
   - `POST http://127.0.0.1:8766/upin/chat`
   - Header `Authorization: Bearer <secret dari KeyVault>`
   - Body `{"message":"..."}`
   - OkHttp `Proxy.NO_PROXY` agar loopback tidak masuk VPN/proxy sistem.
5. APK mengharapkan respons `{"job_id":"..."}`.
6. `ChatViewModel.pollUpinAnswer(...)` di `ChatViewModel.kt:420` melakukan polling.
7. `UpinConnector.kt:125-127` memanggil `GET /upin/reply/<job_id>`.
8. APK mengharapkan `{status, answer}`; status dinormalisasi lowercase.
9. Polling dibatalkan saat user mengirim pesan lain atau keluar layar chat.

Masalahnya: backend 8766 yang sekarang hidup tidak menyediakan dua endpoint itu. Karena itu, sebelum atau bersama Fase 1 harus diputuskan salah satu:

- Pulihkan kompatibilitas `/upin/chat` + `/upin/reply/<id>` sebagai mode one-shot lama; atau
- Ganti UI “Tanya Upin” menjadi klien `/run` streaming dan nyatakan mode lama diganti; atau
- Pertahankan keduanya selama masa transisi dengan feature flag.

Masterprompt mensyaratkan backward compatible dan `AGENT_ENABLED=0` berperilaku one-shot seperti sekarang. Dengan keadaan aktual, syarat itu belum terpenuhi karena one-shot lama sudah 404.

## 8. Tes function calling Jerouter

### Konfigurasi yang ditemukan

- Base URL default APK: `https://je.jerouter.web.id/v1` (`Prefs.kt:54`).
- Model agent/coding preset: `deepseek-1214-unrestricted`.
- Model cepat preset: `sensenova-6.9-flash-unrestricted`.
- Alternatif preset: `deepseek-unrestricted`, `sensenova-6.8-flash-lite-unrestricted`.
- Tidak ada env Jerouter/OpenAI/API key yang tersedia untuk proses audit di VM. Nama env diperiksa tanpa menampilkan nilai.
- Tidak ada file `.env`/konfigurasi Jerouter di repo APK atau folder backend.
- API key Suki direncanakan berada di KeyVault Hermes di HP; key tidak boleh dikirim lewat chat.

### `/models`

Request tanpa key ke `GET https://je.jerouter.web.id/v1/models`:

- HTTP 200.
- 40 model.
- Kedua model preset ditemukan.
- Metadata hanya menyebut modalitas/vision/context; tidak ada field tool/function calling.
- Tidak ada model yang metadata-nya menyebut `tool`, `function_call`, atau `function calling`.

Metadata kosong tidak membuktikan dukungan atau penolakan.

### `/chat/completions` dengan `tools`

Payload mengikuti masterprompt: pesan `cek isi /etc/hostname`, satu tool `sh` dengan argumen wajib `cmd`, non-streaming. Dua mode diuji untuk tiap model preset: `tool_choice` otomatis dan dipaksa ke `sh`.

| Model | Mode | HTTP | Waktu | `tool_calls` | Error |
|---|---|---:|---:|---|---|
| `deepseek-1214-unrestricted` | auto | 401 | 1,60 dtk | `null` | `missing_api_key` |
| `deepseek-1214-unrestricted` | forced | 401 | 1,16 dtk | `null` | `missing_api_key` |
| `sensenova-6.9-flash-unrestricted` | auto | 401 | 1,14 dtk | `null` | `missing_api_key` |
| `sensenova-6.9-flash-unrestricted` | forced | 401 | 1,49 dtk | `null` | `missing_api_key` |

Kesimpulan yang sah:

- **Belum terverifikasi** apakah Jerouter meneruskan parameter `tools`.
- **Belum terverifikasi** apakah kedua model preset mengembalikan `tool_calls`.
- **Belum terverifikasi** apakah streaming `delta.tool_calls` utuh.
- Tidak boleh menyimpulkan model tidak mendukung tools dari HTTP 401.

## 9. Perbedaan target masterprompt vs keadaan aktual

| Target masterprompt | Keadaan aktual | Dampak |
|---|---|---|
| APK v9.2 | APK 15.2 / versionCode 55 | Audit dan migrasi harus memakai baseline baru |
| Repo `sukiapps/hermes-compose` | Folder lokal bukan git; konteks proyek menyebut `saripkdi01-boop/hermes-compose` | Remote/branch harus diverifikasi sebelum commit |
| Backend FastAPI 1 container | Python stdlib ThreadingHTTPServer, tanpa Docker | Pilih tambah modul ke server existing atau pasang stack baru; acceptance Docker tidak berlaku apa adanya |
| Search `ddgs` | SearXNG lokal + fallback Bing/DuckDuckGo; `ddgs` tidak terpasang | Pakai search existing lebih hemat atau pasang `ddgs` khusus agent |
| Tanpa Chromium | Backend existing memakai Playwright/Chromium | Tegaskan batas hanya modul agent atau pisahkan layanan |
| Sandbox `bwrap` | `bwrap` ada, tetapi exec existing belum memakainya | Fase 1 bisa memakai bwrap untuk `sh` agent |
| APK parser SSE + 1 tabel + 2 dialog | Parser tool delta, registry, probe, approval tables sudah ada | Fase 3 lebih kecil, tetapi tetap perlu event parser, tabel tool-call, tool card, approval UI |
| One-shot lama tetap jalan | `/upin/chat` dan `/upin/reply` 404 | Backward compatibility harus dipulihkan atau diganti secara eksplisit |
| Commit per fase | Folder APK bukan git; backend terpisah | Strategi repo/commit harus ditetapkan sebelum Fase 1 |
| Bagian Fase 3–7 masterprompt | Beberapa bagian garbled/terpotong | Kontrak SSE/HTTP/SQL harus dilengkapi sebelum implementasi |

## 10. Risiko dan keputusan sebelum Fase 1

1. **Kredensial model di backend.** Agent loop server-side membutuhkan API key Jerouter di VM atau mekanisme delegasi yang aman. Key di KeyVault HP tidak otomatis tersedia untuk backend. Jangan kirim key lewat chat dan jangan hard-code.
2. **Probe dulu.** Dukungan tools harus dibuktikan pada model yang benar-benar akan dipakai, termasuk streaming fragmentasi `delta.tool_calls`, bukan hanya non-streaming.
3. **Kontrak yang garbled.** Masterprompt bagian SSE/HTTP/SQL Fase 3–5 tidak utuh. Kontrak final harus ditulis ulang sebelum kode Fase 1 agar APK dan backend tidak dibangun di atas tebakan.
4. **Approval.** Regex destruktif saja tidak cukup sebagai batas keamanan shell. `bwrap`, workspace terbatas, timeout, process-group kill, dan approval untuk aksi berisiko harus menjadi lapisan bersama.
5. **State.** Backend existing punya SQLite memory, tetapi belum punya tabel session/message/tool_call agent. Skema state harus dipisah dari memory umum.
6. **Kompatibilitas.** `/upin/chat` lama harus dipulihkan atau UI diganti secara sadar; jangan biarkan tombol yang selalu 404.
7. **Repo.** Folder lokal bukan git. Commit per fase tidak bisa dilakukan sampai tree/remote/branch yang benar ditetapkan dan perubahan existing dilindungi.
8. **CI.** Workflow masih memasang Android platform 34 untuk proyek SDK 36; verifikasi CI sebelum merge.

## 11. Acceptance Fase 0

- [x] Repo APK ditemukan dan path dicatat.
- [x] Backend 8766 ditemukan dan path dicatat.
- [x] Tree repo dicatat.
- [x] Bahasa/framework/versi APK dan backend dicatat.
- [x] Endpoint backend existing dicatat.
- [x] Skema Room dan versi DB dicatat.
- [x] File/baris parser SSE dicatat.
- [x] Cara Tanya Upin memanggil backend dicatat.
- [x] Tes function calling dijalankan sejauh kredensial yang tersedia.
- [ ] Dukungan `tools` Jerouter terbukti dengan API key sah.
- [ ] Keputusan lanjut Fase 1.

Status akhir Fase 0: **BLOCKED**. Lihat `BLOCKED.md` untuk cara membuka gerbang.
