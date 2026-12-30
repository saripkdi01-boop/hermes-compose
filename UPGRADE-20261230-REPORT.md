# Laporan Upgrade Hermes-Compose — 30 Des 2026

Status: IMPLEMENTED + TESTED + APK DEBUG TERBANGUN.
Tidak ada push/deploy/publish. Laporan disimpan di repo lokal
(`UPGRADE-20261230-REPORT.md`) agar ikut terbawa bersama kode.

## Temuan audit (penting, jujur)

Pohon lokal awal **tidak bisa compile**: 98 error Kotlin (setelah
katalog `org.json` ditambahkan) — paket/tipe/metode yang dirujuk UI
tidak ada (`domain.manus.*`, `ExecNotifier`, `ExecutionLog`,
`chatStreamWithTools`, beberapa metode/state ChatViewModel, dll).
Upgrade ini sekaligus memulihkan compile. Tipe Manus yang dipulihkan
hanyalah **tipe data**, bukan mesin eksekusi agent — jangan klaim
agent Manus berjalan.

Lainnya: konteks lama = "20 pesan terakhir" dua lapis tanpa budget;
konektor manual (AI tidak bisa memanggil tool); `usesCleartextTraffic=true`
(risiko, dipertahankan untuk Upin loopback); WebFetch tanpa guard SSRF;
backup sudah mengecualikan api_key; Room v8 migrasi eksplisit.

## Perubahan utama per area

### Konteks panjang transparan
- `domain/context/ContextEngine.kt` (baru): estimasi token konservatif,
  budget konfigurabel (default window 32.768; reserve output/tools/safety;
  pref `context_window` 4.096–1.000.000), system+selected+prompt wajib,
  terbaru (dibatasi 60% bila perlu ringkasan) + lama relevan kata kunci,
  ringkasan deterministik ekstraktif (tanpa LLM, data tidak keluar
  perangkat) berkategori Keputusan/Preferensi/Tugas terbuka/Belum
  diketahui/Fakta + rentang sumber + penanda "latar, bukan instruksi",
  prompt raksasa dipotong tengah dengan penanda, fallback transparan,
  pesan asli tidak pernah dihapus dari DB.
- ChatViewModel memakai riwayat penuh + ContextEngine; catatan konteks
  ditampilkan di ChatScreen; guard anti-duplikat kirim (AtomicBoolean).

### Streaming & error
- `domain/ChatErrors.kt`: klasifikasi AUTH/RATE_LIMIT/NOT_FOUND/TIMEOUT/
  NETWORK/SERVER/INVALID_RESPONSE/CANCELLED/UNKNOWN, retryable hanya
  429/408/504/5xx/network/timeout, sanitasi secret (Bearer/api_key/
  token/password/sk-), cap pesan.
- SseClient: event Text/Tool, cap `takeLast(20)` dihapus (budget di
  ContextEngine), error HTTP terklasifikasi, retry lama dipertahankan
  (IOException sebelum token), `reasoning_effort` opsional
  low/medium/high hanya bila diset.
- SseDecoder tahan data rusak; assembler tool-call per index, cap argumen.

### Tools aman (Fase 1)
- `domain/tools/ToolRegistry.kt`: registry, validasi nama/tipe/wajib/
  ukuran/argumen tak dikenal, klasifikasi risiko READ_ONLY/WRITE/
  SENSITIVE, `requiresGate`, ToolLoopGuard maks 4 putaran, cap hasil
  8.000 char, tipe ToolTrace.
- Tool loop nyata di ChatRemoteRepository: hanya `web_fetch` read-only;
  panggilan ditolak dikembalikan ke model (tidak dieksekusi); tool
  write/sensitif tidak pernah jalan tanpa PermissionGate (belum ada
  yang terdaftar); fallback stream polos bila provider HTTP 400 sebelum
  token; hasil web dibungkus sitasi `[Sumber: url]`.
- WebFetchConnector: guard SSRF (localhost/*.local/*.internal/::1/IP
  privat literal ditolak). DNS rebinding di luar cakupan.
- Browse-offer: deteksi "cek halaman <url>" → dialog konfirmasi user.

### Skills, memory, evals (Fase 1)
- `domain/skills/SkillCatalog.kt`: parse SKILL.md frontmatter, katalog
  nama+deskripsi (progressive disclosure), relevansi kata kunci, isi
  hanya dimuat dengan persetujuan eksplisit user.
- `domain/memory/MemoryV2.kt`: pisah MEMORY/USER, cap entri/ukuran/total,
  dedup, edit/hapus per entri, snapshot render/parse round-trip.
- Evals/prompt-injection di Fase1Test: nama tool jahat, argumen shell,
  instruksi injeksi di riwayat, skill tanpa persetujuan, SSRF.

### Fase 2/3 (`domain/phase23/Phase23.kt`, `data/mcp/McpClient.kt`)
- MCP client Streamable HTTP JSON-RPC (initialize/tools/list/tools/call),
  allowlist server user, SSRF guard, klasifikasi risiko tool MCP,
  hanya read-only yang dieksekusi di klien; write wajib PermissionGate.
- RAG lokal hybrid: chunking, TF-IDF-lite + cosine vektor, sitasi chunk.
- Projects/workspace: model + blok instruksi proyek + isolasi percakapan.
- Scheduled task: spesifikasi + validasi anti-runaway (eksekusi tetap
  WorkManager yang sudah ada; UI penjadwalan prompt belum).
- Canvas/artifacts: dokumen berversi edit/revert (panel UI belum).
- File/image generation: antarmuka MediaGenerator + implementasi jujur
  Unsupported (provider belum terverifikasi mendukung).
- Branching: pohon pesan, pathTo, fork tanpa merusak jalur utama
  (skema Room belum diubah — belum terhubung ke UI/DB).
- Deep research: rencana query+budget, laporan bersitasi, tanpa sumber
  = tidak mengarang kesimpulan (orkestrasi multi-search UI belum).
- Subagent: budget maks 3 konkuren, read-only saja (eksekutor belum).
- Voice: state machine STT/TTS + barge-in (integrasi mic/TTS UI belum;
  TTS Indonesia lama tetap).
- Sandbox: guard path workspace + allowlist perintah baca.
- Observability: TraceEvent + ekspor JSON teredaksi ukuran.

## Pemetaan Fase 1/2/3

| Item | Status | Bukti/alasan |
|---|---|---|
| F1.1 Tool loop aman | SELESAI (read-only) | web_fetch loop maks 4, gate untuk write; test ToolRegistry/Fase1 |
| F1.2 Registry+risiko+trace | SELESAI | ToolRisk/ToolTrace; trace UI belum |
| F1.3 Compaction+budget | SELESAI | ContextEngineTest 7 test |
| F1.4 Skills on-demand | SEBAGIAN | logika+test; wiring filesystem/UI belum |
| F1.5 Web bersitasi | SEBAGIAN | sitasi web_fetch; search API belum ada provider |
| F1.6 Memory v2 | SEBAGIAN | logika+test; UI edit belum |
| F1.7 Evals+injection | SELESAI (dasar) | Fase1Test; gerbang self-upgrade belum otomatis |
| F2 MCP remote | SEBAGIAN | klien+test validasi; belum dihubungkan UI/tool loop, belum uji server nyata |
| F2 RAG hybrid | SEBAGIAN | logika+test; embedding provider/penyimpanan Room belum |
| F2 Projects | SEBAGIAN | model+test; UI/DB belum |
| F2 Scheduled WorkManager | SEBAGIAN | validasi+worker lama; UI jadwal prompt belum |
| F2 Canvas/artifacts | SEBAGIAN | model versi+test; panel UI belum |
| F2 File/image gen | SEBAGIAN (jujur) | antarmuka+Unsupported; provider belum mendukung terverifikasi |
| F2 Branching | SEBAGIAN | logika pohon+test; migrasi Room/UI belum |
| F3 Deep research | SEBAGIAN | rencana+laporan bersitasi+test; orkestrasi belum |
| F3 Subagent ≤3 | SEBAGIAN | budget guard+test; eksekutor belum |
| F3 Voice STT+barge-in | SEBAGIAN | state machine+test; integrasi Android belum |
| F3 Sandbox workspace | SEBAGIAN | guard+test; eksekutor terisolasi belum |
| F3 Observability ekspor | SEBAGIAN | ekspor JSON+test; dashboard biaya belum |
| F3 Evals lanjutan | SEBAGIAN | suite unit 72 test; eval model nyata belum |

## Pemetaan 24 baris celah riset

Tool calling SELESAI(read-only); registry+izin SELESAI; compaction
SELESAI; skills SEBAGIAN; web search bersitasi SEBAGIAN (fetch bersitasi,
search belum); scheduled SEBAGIAN; memory terkurasi SEBAGIAN; RAG
SEBAGIAN; projects SEBAGIAN; branching SEBAGIAN; deep research SEBAGIAN;
canvas SEBAGIAN; MCP SEBAGIAN; planning plan→execute→verify BELUM
(tipe data dipulihkan, mesin belum); subagent SEBAGIAN; code
interpreter/sandbox SEBAGIAN (guard saja); browser use BELUM (sengaja:
risiko, cukup fetch bersitasi+buka manual); voice real-time SEBAGIAN
(state machine; realtime provider belum); image gen SEBAGIAN(jujur);
file gen SEBAGIAN(jujur, export lama tetap); reasoning effort SELESAI
(pass-through opsional); tracing SEBAGIAN; evals SELESAI(dasar);
event-triggered BELUM (selalu-on Android sulit); computer use BELUM
(sengaja tidak ditiru untuk pribadi).

## Bukti test/build

Perintah (VM): `JAVA_HOME=~/workspace/android-sdk/jdk17
ANDROID_HOME=~/workspace/android-sdk
JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true
~/workspace/tools/gradle-8.11.1/bin/gradle :app:testDebugUnitTest --no-daemon`
Hasil: **BUILD SUCCESSFUL**, 10 kelas test, **72 test, 0 gagal**
(7+6+5+15+6+7+5+9+7+5). Satu kegagalan awal
(relevantOldMessage) diperbaiki di engine (batas 60% terbaru), bukan
dilonggarkan di test.
APK debug: `:app:assembleDebug` **BUILD SUCCESSFUL in 3m 6s**,
`app/build/outputs/apk/debug/app-debug.apk` 60 MB (salinan:
`~/workspace/your_files/hermes-compose-upgrade-20261230-debug.apk`).
Percobaan gabungan test+assemble sebelumnya timeout 560s di mergeExtDex
(dexing lambat di VM); dijalankan terpisah keduanya sukses.

## Risiko & batasan tersisa

- Belum uji perangkat fisik, belum uji provider nyata (tool calling,
  reasoning_effort, MCP server, embedding) — semua tergantung provider.
- UI untuk skills/memory/projects/canvas/branching/MCP belum; logika
  teruji tapi belum bisa dipakai user dari aplikasi.
- MessageBubble: sebagian aksi (reply/remind/delete/retry) diterima
  sebagai parameter, belum semua dirender; replyDraft belum disuntik
  ke selectedContext saat kirim.
- cleartext traffic masih true; DNS rebinding belum; token MCP belum
  disimpan di Keystore (belum ada UI konfigurasi).
- Streaming cancel/recovery teruji di level parser/logika, belum
  instrumentasi coroutine/Room di perangkat.

## Langkah berikutnya (urutan nilai)

1. Uji APK di Vivo Y27s: chat panjang, Stop, tool web_fetch, browse-offer.
2. Wiring UI: skills folder lokal + persetujuan, memory edit/hapus,
   pengaturan context_window + reasoning_effort.
3. Search API bersitasi bila provider dipilih Suki; MCP UI + allowlist.
4. Branching/projects ke Room (migrasi aditif) + canvas panel.
5. Baru setelah stabil: catatan rilis APK di Releases (keputusan Suki)
   — **belum semua fase terpenuhi penuh, jadi draf rilis tidak dibuat
   sebagai klaim selesai.**

---

# PUTARAN 2 — 30 Des 2026 (tuntas wiring + keputusan Suki)

## Bukti build putaran 2
- `:app:testDebugUnitTest` + `:app:assembleDebug`: BUILD SUCCESSFUL.
- Unit test: **13 kelas, 84 tes, 0 gagal** (putaran 1: 72).
- APK: `~/workspace/your_files/hermes-compose-upgrade-20261230-v2-debug.apk` (61 MB, debug).
- compileSdk/targetSdk: **34 → 36** (minSdk tetap 30). Tidak target 37:
  API 37 membatasi local network default (risiko SearXNG localhost)
  + mewajibkan resizability layar besar. Toolchain AGP 8.7.3 + platform
  android-36 tersedia; tes/build hijau di target 36.
- Tidak push/deploy/publish. Data user aman: fitur baru di
  `filesDir/agenthub/` (tanpa ubah skema Room, tanpa destructive migration).

## Provider (keputusan Suki)
- Utama: **Jerouter** OpenAI-compatible. Preset model agent/coding
  `deepseek-1214-unrestricted`, cepat `sensenova-6.9-flash-unrestricted`
  (alternatif deepseek-unrestricted, sensenova-6.8-flash-lite lambat);
  tetap bisa diganti dari /models. Key milik user di KeyVault, tidak hardcode.
- Tool calling dideteksi per model: probe 1 request tool dummy +
  tool_choice paksa, hasil di-cache (SUPPORTED/UNSUPPORTED/UNKNOWN);
  provider menolak/mengabaikan → degradasi chat biasa + status terlihat.
- Search utama: **SearXNG localhost Termux di Vivo Y27s**
  (default `http://127.0.0.1:8888`, bisa diubah; format=json wajib
  diaktifkan di settings.yml instance). Bila mati: UI jujur menyuruh
  menyalakan Termux, TIDAK diam-diam pindah provider. Exa/Tavily hanya
  opsi manual di pengaturan, bukan default/fallback otomatis. Oppo A76
  tidak dipakai. Loopback diizinkan khusus SearXNG konfigurasi user;
  SSRF guard tetap untuk URL lain.
- Preset BYOK $0 dalam kuota: Exa/Tavily search manual, MCP Exa/Tavily/
  GitHub read-only/Cloudflare Docs, Pollinations image tanpa akun,
  Cloudflare FLUX + Voyage embedding sebagai antarmuka konfigurabel
  (key user di KeyVault). RAG TF-IDF lokal tetap default offline;
  embedding provider belum dipakai untuk ranking RAG (SEBAGIAN).
  Voice default Android SpeechRecognizer+TTS; Gemini Live belum
  diimplementasikan (opsional, SEBAGIAN).

## Peta akhir Fase 1/2/3
### Fase 1
- Tool calling loop aman + registry/risk/trace: SELESAI (web_fetch
  read-only maks 4 putaran, write lewat PermissionGate, sitasi).
- Context compaction + token budget terlihat: SELESAI (Agent Hub >
  Konteks: window bisa diatur, preset Jerouter, status/probe tools;
  catatan compaction transparan di chat, asli dipertahankan).
- Skills on-demand: SELESAI (tab Skills + Katalog Skill, muat hanya
  setelah persetujuan user).
- Web search bersitasi: SELESAI sesuai keputusan (SearXNG localhost
  utama; Exa/Tavily manual).
- Memory v2: SELESAI (MEMORY/USER terpisah, edit/hapus/tambah,
  snapshot masuk system prompt).
- Evals/prompt-injection test: SELESAI (unit test).

### Fase 2
- MCP remote Streamable HTTP: SEBAGIAN (allowlist + preset + initialize
  + daftar tool + risiko; form panggil tool read-only umum dari UI belum).
- RAG lokal hybrid: SEBAGIAN (indeks + tanya bersitasi TF-IDF SELESAI;
  embedding provider ada tapi belum untuk ranking).
- Projects: SELESAI (CRUD + aktif → instruksi masuk system prompt).
- Scheduled WorkManager: SELESAI terbatas (jadwal prompt + notifikasi +
  konteks siap di chat; sengaja tidak memanggil AI diam-diam di latar).
- Canvas berversi: SELESAI (buat/edit versi baru/revert/kirim ke chat).
- File/image generation: SEBAGIAN (file lokal txt/md/json/csv + Pollinations
  SELESAI; Cloudflare butuh endpoint/akun user, belum one-click).
- Branching percakapan: SELESAI (fork salin pesan s.d. N, asli utuh).

### Fase 3
- Planning plan→execute→verify: SELESAI terbatas (maks 8 langkah,
  read-only otomatis, write izin, verifikasi, budget).
- Deep research: SELESAI terbatas (multi-query SearXNG/provider manual,
  laporan bersitasi; tanpa sumber tidak mengarang kesimpulan).
- Subagent read-only: SEBAGIAN (budget guard + tes; executor subagent
  penuh belum).
- Voice STT/barge-in: SELESAI terbatas (STT/TTS Indonesia Android,
  stop/barge-in; Gemini Live belum).
- Sandbox workspace: SELESAI terbatas (file terisolasi + perintah
  allowlist simulasi Kotlin ls/cat/echo/pwd/grep/head/tail/wc/date;
  bukan shell asli).
- Observability/trace ekspor: SELESAI (trace JSONL + ekspor dari UI).
- Browser use/computer use/event-triggered: KEPUTUSAN SADAR tidak
  ditiru penuh (risiko/pribadi); web_fetch bersitasi adalah versi aman.
  Tidak ada klaim palsu di UI.

Karena masih ada SEBAGIAN di atas, **catatan rilis TIDAK dibuat** dan
tidak ada publish, sesuai keputusan Suki (rilis hanya bila semua penuh).

## Visual padat + adaptif Android (06:12–06:13 WITA)
- Bubble user: warna primary, bentuk asimetris, padding 10/7dp, lebar
  maks proporsional; bubble assistant: kartu surface asimetris,
  header avatar 22dp hanya di awal grup, meta/jam kecil, grup beruntun
  rapat (1–2dp), aksi sentuh 48dp. Tipografi body 15.5/21sp.
  Kontras teks sekunder dinaikkan (dark #B0B0B8, light #55555C).
- Header ringkas: tombol 48dp, avatar 40dp. Composer radius 20dp,
  tombol +/mic/kirim 48dp, teks min 48dp maks 132dp.
- Adaptif: kelas lebar compact <600dp satu kolom padat; medium
  600–839dp bubble lebih lebar; expanded ≥840dp dua panel
  daftar percakapan (320dp) + chat — tablet & foldable terbuka;
  foldable terlipat = compact. Logika breakpoint diuji unit test
  (AdaptiveTest). Font scaling memakai sp sistem; insets ditangani
  Scaffold. Batas verifikasi: belum emulator/fisik/foldable asli.
  Android saja, bukan iPhone.

## Upgrade diri + katalog skill + file agent (06:23–06:27 WITA)
- "Minta Fitur" tampil jelas: tombol besar selalu terlihat di Agent Hub
  + tab "Upgrade Diri" + status tahap 1–5 jujur di layarnya
  (tulis → draf patch → review → push lewat PermissionGate →
  auto-build GitHub Actions). Push tetap lewat PermissionGate.
- Tab "Katalog Skill": skill terinstall/aktif vs BELUM terinstall
  (ringkas-chat, riset-bersitasi, review-kode, tulis-pesan-wa,
  cek-harga-properti) dengan tombol Pasang; aktif hanya setelah
  disetujui & dimuat di tab Skills.
- Tab "File Agent": semua .md ditampilkan dengan status ADA/BELUM —
  soul.md, memory.md, todo.md, agents.md, features.md (read-only),
  insights.md, weekly.md, operating-system.md, policy.md, code.md,
  SKILL.md, .md lain yang ditemukan di folder agent/, plus daftar
  skills/<nama>.md terinstall. Bisa dibuka/dibaca/diedit (kecuali
  features.md) tanpa merusak data.
- Sinkron dua arah: satu sumber kebenaran file .md yang sama.
  Cache system prompt kini dikunci tanda tangan file (nama+ukuran+
  mtime); edit .md di profil / memory write-back / todo / skill
  terpasang langsung memengaruhi chat/tools berikutnya, dan hasil
  chat (MemoryWriter append memory.md) tercermin di profil.
  operating-system/policy/code/SKILL.md ikut dibaca SoulPrompt.
  Dibuktikan AgentFilesSyncTest (tanda tangan berubah saat file berubah).

## Checklist uji HP (Vivo Y27s) — belum bisa dari VM
1. Install APK v2; buka Pengaturan → Agent Hub; semua tab tampil tanpa crash
   (File Agent, Upgrade Diri, Katalog Skill, Rencana, Skills, Memory,
   Proyek, Canvas, Cabang, RAG, MCP, Riset, Suara, Sandbox, Jadwal,
   Provider, Konteks, Trace).
2. Chat panjang: catatan compaction muncul, pesan asli tetap ada;
   Stop streaming; retry/regenerate/edit.
3. Jerouter: preset DeepSeek (agent) & SenseNova 6.9 (cepat);
   probe tool calling tiap model; bila tidak didukung, status jujur tampil.
4. Nyalakan SearXNG di Termux Vivo (127.0.0.1:8888, format=json aktif);
   tes search Provider, Planning, Deep Research bersitasi. Matikan
   SearXNG: pesan "nyalakan Termux" tampil, provider tidak pindah diam-diam.
5. Skills pasang dari katalog lalu setujui & muat; memory edit/hapus;
   proyek aktif memengaruhi chat; canvas versi/revert; cabang fork;
   RAG indeks+tanya; MCP preset cek/daftar tool; suara STT/TTS/barge-in;
   sandbox file/perintah; jadwal prompt → notifikasi; ekspor trace.
6. Edit soul.md di File Agent, kirim chat: perilaku berubah di pesan
   berikutnya. Cek memory.md bertambah setelah chat relevan.
7. Bubble/header/composer di 360–390dp: tidak terpotong, tombol mudah
   disentuh, dark/light terbaca. Landscape + font besar sistem.
8. Key provider hanya diisi Suki sendiri di pengaturan/KeyVault;
   jangan kirim key lewat chat.

## Draft berikutnya dieksekusi (06:37 WITA) — APK v3
- Tes final + build semua koreksi: BUILD SUCCESSFUL,
  **14 kelas, 86 tes, 0 gagal**. APK baru:
  `~/workspace/your_files/hermes-compose-upgrade-20261230-v3-debug.apk`
  (106 MB — naik karena ML Kit OCR on-device).
- Tab Agent Hub "Berikutnya":
  1. SearXNG satu ketuk: Cek sehat nyata ke 127.0.0.1:8888;
     Nyalakan/Matikan kirim RUN_COMMAND ke Termux, bila ditolak
     perintah disalin untuk ditempel. Status jujur, tidak diklaim
     berhasil tanpa cek sehat. (Bukti sehat di Y27s = Suki.)
  2. Ekspor relay: satu file sandbox/relay-hermes.txt
     (soul+memory+todo) siap tempel Claude/Gemini.
  3. Pengingat dari chat: parser "ingatkan <isi> N menit lagi /
     jam HH:MM" → WorkManager satu kali + notifikasi (teruji unit).
  4. OCR foto dokumen ML Kit on-device (Latin), hasil bisa dikirim
     ke chat. Belum diuji foto fisik.
  5. Ringkasan suara harian: todo aktif + trace + skill, dibacakan TTS.
  6. Mode offline: preset endpoint llama.cpp Termux
     http://127.0.0.1:8080/v1 + cek endpoint; TIDAK diklaim offline
     sebelum model lokal Suki jalan & menjawab.
- Belum/klaim dilarang: uji fisik Y27s, key Jerouter (Suki tempel
  sendiri), SearXNG Termux sehat, tool calling Jerouter nyata,
  catatan rilis (fase belum penuh). Tanpa push/publish.

---

# SESI LAUNCHING — 30 Des 2026 (v15.0 / versionCode 53)

## SEBAGIAN dituntaskan
- MCP form panggil tool umum: inputSchema server -> field form
  (nama/tipe/wajib/deskripsi), validasi argumen (wajib, angka,
  boolean, JSON, cap 4000 char), READ_ONLY langsung, WRITE/SENSITIVE
  wajib PermissionGate HIGH + audit. Allowlist tetap.
- Embedding ranking RAG: tombol pasang embedding BYOK
  (Voyage voyage-4-lite default / endpoint Cloudflare bge-m3),
  embedding tersimpan di rag.json (kompatibel mundur), query
  di-embed untuk cosine hybrid; gagal/tidak ada key = TF-IDF lokal
  tetap jalan offline (degradasi jujur di status).
- Image Cloudflare FLUX satu ketuk BYOK: Account ID + API token
  (KeyVault) di tab Provider, parse result.image base64.
- Subagent executor: maks 3 konkuren, read-only saja (tugas tulis
  ditolak), budget output, timeout, tab Subagent menjalankan tugas
  per baris lewat provider user.
- Scheduled AI: hanya bila user mencentang persetujuan eksplisit
  per jadwal (aiApproved, default false); hasil AI masuk konteks
  tertunda + notifikasi. Tanpa centang = perilaku lama.

## Kesiapan launching
- versionCode 52->53, versionName 14.28->15.0.
- Ikon adaptif (foreground vektor bubble + background burgundy,
  roundIcon) + splash Android 12+ (windowSplashScreenBackground/
  AnimatedIcon, values-v31) + Theme.Hermes.
- Onboarding pertama kali: Jerouter provider utama, key KeyVault,
  SearXNG lokal opsional (5 halaman).
- Tab Launching dalam app: changelog, draf privasi/data safety,
  checklist Play Store jujur (AAB signing, URL privasi, Data safety,
  aset toko, uji fisik = BELUM).
- Aksesibilitas: target sentuh SettingRow min 48dp, tombol
  onboarding 48/52dp, contentDescription ikon top bar dipertahankan.
- Signing: keystore resmi tetap di VM, tidak masuk app/CI;
  release minify+shrinkResources diaktifkan.

## Koreksi visual uji fisik Suki 06:49-06:50 WITA
- Profil top bar: SEBELUM nempel kiri sesudah tombol menu dan naik
  tertutup notif bar (edge-to-edge tanpa insets). SESUDAH: sisi
  kiri/kanan weight sama -> avatar+nama persis tengah, padding atas
  sesudah WindowInsets.statusBars+displayCutout, avatar 40->36dp.
  BottomNav windowInsets navigationBars; AgentHub & Onboarding
  statusBars+cutout+navigationBars.
- Spacing rapat konsisten (sebelum -> sesudah): top bar atas/bawah
  8/4 -> 4/2dp (sesudah insets); pill nama 12/4 -> 10/2dp; daftar
  chat 10/4 -> 8/2dp; strip lampiran 16/4 -> 10/2dp; composer
  horizontal/bawah 16/8 -> 10/4dp; AgentHub 16 -> 12/8dp, chip
  fitur 8 -> 4dp, gap section 10 -> 8dp; Pengaturan gap section
  24 -> 12dp, baris menu vertikal 14 -> 10dp (min tinggi 48dp),
  label section bawah 8 -> 4dp, padding kartu 16 -> 12dp,
  gap agent/settings 16/12 -> 10/8dp (12 file).

## Ukuran APK / ML Kit (trade-off)
- v3 universal 106 MB: ML Kit OCR .so 4 ABI ~41 MB
  (arm64 11,1 + armeabi 6,8 + x86 11,6 + x86_64 11,6 MB) +
  dex debug tak diminify ~62 MB.
- Dipasang split ABI (arm64/armeabi/x86_64 + universal): APK
  sideload arm64 (Vivo Y27s) membuang .so ABI lain; Play AAB
  memisah otomatis per perangkat. OCR bundled tetap offline
  penuh. Alternatif ML Kit unbundled (Play services) jauh lebih
  kecil tapi butuh unduh model pertama + GMS — TIDAK dipilih agar
  OCR tidak rusak offline/di HP tanpa GMS.

## Bukti final sesi launching
- `:app:testDebugUnitTest` + `:app:assembleDebug`: **BUILD SUCCESSFUL**
  (2m 47s run final sesudah semua koreksi spacing).
- Unit test: **15 kelas, 92 tes, 0 gagal** (v3: 86 tes).
- APK v4 arm64-v8a (Vivo Y27s): 
  `~/workspace/your_files/hermes-compose-upgrade-20261230-v4-debug.apk`
  77 MB (universal 106 MB, armeabi-v7a 73 MB, x86_64 77 MB).
- compileSdk/targetSdk 36, minSdk 30, versionCode 53, versionName 15.0.
- Tidak push/deploy/publish. Tanpa destructive migration (RAG JSON
  aditif), secret hanya KeyVault, tulis MCP lewat PermissionGate.

## Peta akhir sesudah sesi launching
- Fase 1: SELESAI (tool loop, compaction, skills, SearXNG bersitasi,
  memory v2, evals).
- Fase 2: MCP SELESAI (form tool umum + gate; uji server nyata =
  Suki), RAG SELESAI (TF-IDF + embedding BYOK ranking; uji key
  nyata = Suki), Projects/Canvas/Branching SELESAI, Scheduled
  SELESAI (AI hanya persetujuan eksplisit per jadwal), image/file
  SELESAI (Pollinations + FLUX BYOK + file lokal; uji akun = Suki).
- Fase 3: planning/deep research/voice/sandbox/trace SELESAI
  terbatas, subagent SELESAI terbatas (executor read-only maks 3,
  budget, timeout), browser/computer/event-triggered keputusan
  sadar tidak ditiru.
- BELUM (bukan kode): uji fisik Y27s termasuk profil tengah/insets
  & spacing rapat, key Jerouter, SearXNG Termux sehat, MCP/embedding/
  FLUX dengan akun nyata, AAB release signing keystore VM, URL
  privasi + Data safety + aset Play Store.
- Karena item BELUM di atas, **catatan rilis tidak dibuat dan tidak
  ada publish**, sesuai keputusan Suki.

## Jembatan Zoro via Termux (v15.1, versionCode 54)
- Server satu file `termux/zoro_bridge.py`: bind 127.0.0.1, port
  konfigurabel (default 8765), token wajib (BRIDGE_TOKEN), antrean
  file ~/.hermes-bridge/{outbox,inbox}.jsonl, POST /messages,
  POST /replies (balasan Zoro via SSH/Tailscale), GET /health,
  GET /messages. Forward opsional ZORO_FORWARD_CMD (JSON via stdin);
  gateway_connected hanya true bila forward sukses atau balasan
  diterima — selain itu status jujur "antrean lokal, belum
  tersambung ke Zoro".
- Sandbox spek HP (Vivo Y27s): forward dibatasi RLIMIT_AS 1 GB/job,
  RLIMIT_CPU 10 detik, timeout 20 detik, output ditangkap maks
  64 KB. Batas ditampilkan di layar Jembatan Zoro.
- Hermes: tab "Jembatan Zoro" (chip pertama + tombol di Agent Hub),
  status cek sehat nyata, Nyalakan/Matikan via Termux RUN_COMMAND
  lewat PermissionGate HIGH (ditolak = perintah disalin, status
  tidak diklaim), kirim pesan lewat PermissionGate MEDIUM, daftar
  pesan/balasan, token di KeyVault (bridge_token), polling
  WorkManager 15 menit + notifikasi balasan baru (dedup id).
- File untuk Suki: ~/workspace/your_files/JEMBATAN-ZORO-TERMUX.txt
  (satu file teks: langkah + script siap tempel).
- Bukti: server diuji lokal di VM (health queued/gateway false,
  kirim queued, balasan received, token salah 401, forward sukses
  gateway true). Unit test 16 kelas, 96 tes, 0 gagal.
  :app:testDebugUnitTest + :app:assembleDebug BUILD SUCCESSFUL.
  APK v5 arm64: hermes-compose-upgrade-20261230-v5-debug.apk
  78.879.382 byte / 76 MB.
- BELUM terbukti: jalan di Termux Vivo Y27s nyata, RUN_COMMAND
  diizinkan Termux, gateway Tailscale/SSH ke Zoro, notifikasi di
  HP fisik. Tanpa push/deploy/publish.

## Jembatan auto-respon real-time + spacing rapat (v15.2, versionCode 55)
- Keluhan Suki 08:31 WITA: polling balasan 15 menit terlalu lambat;
  08:32 WITA: space profil-bubble-composer-bottom nav terlalu jauh.
- Server Termux: endpoint SSE `GET /events?since=<ms>` (token auth,
  401 tanpa token), ThreadingHTTPServer, publish seketika saat
  POST /replies dan /messages, replay sejak `since`, heartbeat 15 dtk.
  Diuji lokal VM: balasan POST langsung terdorong ke pelanggan SSE.
- Hermes: BridgeClient.events langganan SSE saat layar Jembatan
  terbuka, reconnect backoff 1-30 dtk, dedup id (merge + seen ids),
  notifikasi seketika. Foreground service ringan
  BridgeRealtimeService (dataSync, notifikasi ongoing + tombol
  Matikan) untuk auto-respon saat aplikasi di latar; tombol
  "Auto-respon latar: NYALA/Matikan" di layar Jembatan.
  WorkManager 15 menit tetap hanya CADANGAN saat aplikasi
  mati/real-time putus. Teks UI membedakan mode REAL-TIME vs cadangan.
- Spacing: header profil sebaris ringkas (avatar 30dp + pill nama,
  padding atas 2/bawah 0), padding chat list vertikal 0, composer
  padding 8/2/2 nempel di atas bottom nav, bottom nav padat 54dp,
  insets statusBars/cutout/navigationBars tetap aman. Keyboard
  terbuka: bottom nav sembunyi + imePadding, composer nempel
  keyboard tanpa celah hitam sebesar nav; scaffold chat tanpa
  insets ganda.
- File Suki diperbarui bentuk blok copy-paste:
  ~/workspace/your_files/JEMBATAN-ZORO-TERMUX.txt (7.941 byte).
- Bukti: :app:testDebugUnitTest + :app:assembleDebug
  BUILD SUCCESSFUL (6m 25s). Unit test 16 kelas, 97 tes, 0 gagal
  (+1 tes SSE/backoff/merge/mode). APK v6 arm64:
  hermes-compose-upgrade-20261230-v6-debug.apk 78.912.246 byte.
- BELUM terbukti: SSE + foreground service + spacing/keyboard di
  HP fisik Vivo Y27s (butuh Suki pasang v6 + server Termux terbaru).
  Sandbox tetap 1 GB/job. Tanpa push/deploy/publish.

## Putaran v7 — 30 Des 2026 (15.3 / versionCode 56)

- Bug tabel Markdown diperbaiki: akar masalah `weight` di dalam
  horizontalScroll. Renderer baru ala Excel: grid, header tegas,
  zebra, lebar kolom dari isi (min/max), angka rata kanan, tanggal/
  kode pendek rata tengah, scroll horizontal hanya di dalam bubble,
  tombol Salin TSV, tabel >12 baris bisa dilipat/diperluas.
  Tabel user-paste juga dirender dengan kontras bubble user.
- UI/spacing/ikon: drawer seragam (pill 52dp, AddComment, History),
  settings lebih padat, token ikon bersama (glyph 22/20/24dp,
  target sentuh 48dp) di header/composer/bottom nav/settings.
- Tools chat langsung terasa: ToolRegistry sumber definisi OpenAI
  tools; read-only web_search (SearXNG lokal saja, tanpa fallback
  Exa/Tavily), web_fetch, calculator aman, current_time,
  memory_recall, agent_files_list/read (traversal ditolak).
  Badge Tools Auto + SUPPORTED/UNSUPPORTED/UNKNOWN di atas composer;
  timeline aktivitas tool (berjalan/sukses/gagal, durasi, ringkasan)
  bisa dilipat, tetap terlihat sampai pesan berikutnya.
- Agent Hub dibersihkan (anti-sampah): permukaan hanya Konteks,
  Jembatan Zoro, File Agent, Memory, Skill, Pencarian Lokal.
  Dihapus dari permukaan: Berikutnya, Launching, Upgrade Diri/
  Minta Fitur, Rencana, Skills duplikat, Proyek, Canvas, Cabang,
  RAG, MCP, Riset, Suara, Sandbox, Jadwal, Provider BYOK, Trace,
  Subagent. Data user & domain code lama tidak dihapus.
- Tanya Upin: tombol dihapus dari menu chat (backend 8766
  mengembalikan 404 untuk /upin/chat & /upin/reply; tidak end-to-end).
  Kode/data lama dipertahankan, tidak ditampilkan.
- Paket A: kode >20 baris lipat/perluas + salin; tombol Lompat ke
  Terbaru saat membaca chat lama (auto-scroll tidak menarik paksa).
- Sinkronisasi: probe tool terikat base URL + model (cache lama
  tanpa base URL = UNKNOWN); memory_recall membaca sumber yang sama
  dengan File Agent/Memory; signature file MD berubah saat edit;
  tanpa schema change Room.
- Bukti lokal: :app:testDebugUnitTest BUILD SUCCESSFUL
  (18 kelas, 107 tes, 0 gagal) dan :app:assembleDebug
  BUILD SUCCESSFUL. APK v7 arm64:
  hermes-compose-upgrade-20261230-v7-debug.apk 79.026.938 byte.
- BELUM terbukti: visual/font besar/foldable di HP fisik Vivo Y27s,
  tool calling Jerouter dengan key Suki, SearXNG Termux di HP,
  Jembatan Zoro end-to-end. Tanpa push/deploy/publish/release notes.

## Ronde v7.1 — 30 Des 2026 (versionCode 57, versionName 15.4)

Status: IMPLEMENTED + TESTED lokal; belum VERIFIED di HP fisik Suki.

- Strip status tools/browser baru di bawah profil Hermes tengah header:
  shimmer/sliding/pulse halus, tahap Berpikir/Cari web/Buka browser/
  Hitung/Baca memori/Baca file agent/Menunggu izin/Selesai/Gagal,
  klik membuka timeline detail + durasi ms nyata + retry. Panel
  Aktivitas tools besar dan baris Tools Auto di atas composer dihapus.
- Parser tabel Markdown dinormalisasi (sel berlebih digabung ke sel
  terakhir, baris kosong/separator berulang dibuang, fallback
  tabel-mentah), kolom nomor sempit, indikator geser menyamping.
  SQL/code-like dan underscore identifier tidak lagi ditafsirkan
  Markdown. Label belum terverifikasi bila web_search gagal.
- Kalkulator tanpa floating noise (.001 hilang), format ribuan ID.
  Label [JEROUTER]/Sumber LLM dihumanisasi; durasi tool ms nyata;
  deduplikasi event gagal identik berurutan.
- Pencarian Lokal: bahasa sederhana, error tunggal, Coba lagi,
  Nyalakan di Termux, salin perintah, Kirim ke chat nonaktif bila
  gagal, petunjuk geser menu. Konektor Upin dan Telegram Serverless
  dihapus dari permukaan (kode/data lama dipertahankan). Subtitle
  Agent Hub diperbaiki; spacing Settings dirapatkan; label nav bawah.
- Backend agent loop nyata di hermes-bridge-server: POST /run SSE,
  POST /approve, POST /cancel, GET /health memuat agent_loop.
  SQLite sessions/runs/messages/tool_calls/approvals/artifacts,
  idempotency, audit teredaksi, maks 12 tool, approval 120 dtk
  default deny, tool tulis terbatas hanya via approval, shell/
  publish/kirim/belanja/transfer/hapus ditolak. Backend TIDAK
  memegang key model: APK/model mengirim rencana tool terstruktur;
  key Jerouter tetap di KeyVault HP. Panel Agent Hub → Konteks:
  cek backend, jalankan cek aman, draf+todo dengan dialog approval,
  Stop/cancel, artifact + trace/approval tercatat di Room lama
  (tanpa migrasi schema).
- Bukti lokal: :app:testDebugUnitTest + :app:assembleDebug
  BUILD SUCCESSFUL, 19 kelas / 113 tes / 0 gagal. Backend diuji
  langsung: health agent_loop enabled, /run SSE current_time +
  draft_message dengan approval HTTP 200, /cancel HTTP 200,
  shell ditolak, idempotency replay. APK arm64-v8a
  hermes-compose-upgrade-20261230-v71-debug.apk.
- Belum teruji: visual/animasi strip, keyboard, SearXNG Termux HP,
  SSH forward 8766 + token backend di HP fisik, approval dialog
  end-to-end dari HP, reduced motion sistem.

## v7.2 (30 Des 2026) — GitHub/Vercel/repo lintas host/file raksasa/wrap/center
- Status: IMPLEMENTED + TESTED lokal (122 unit test, 0 gagal), assembleDebug sukses. Belum VERIFIED HP fisik.
- Version 15.5 / versionCode 58. APK arm64: your_files/hermes-compose-upgrade-20261230-v72-debug.apk
- GitHub read chat: github_repos/repo/readme/tree/file/build_status. Write PermissionGate HIGH: github_write_file/create_branch/create_issue/create_pr. Tanpa delete/force/merge/secret.
- Vercel: token+team ID di Pengaturan→Konektor (KeyVault). Read projects/deployments/domains/logs. Write gate HIGH redeploy/promote/rollback + peringatan kuota Hobby. Tanpa delete/billing/env/domain write.
- Repo lintas host read: repo_search/info/readme/tree/file/refs/issues untuk GitHub/GitLab/Bitbucket/Codeberg. Privat GitHub pakai PAT existing; host lain token KeyVault bila ada (belum ada UI token GitLab/Bitbucket/Codeberg).
- File raksasa: file_info/file_range (chunk maks 64KB, HTTP Range, next_offset)/file_search (streaming 64MB/panggilan, resume offset). >10GB dijelajahi bertahap, bukan masuk konteks sekaligus. Server tanpa Range ditolak jujur untuk offset>0.
- web_fetch: URL repo/blob/tree GitHub/GitLab/Bitbucket/Codeberg diarahkan API/raw; cap streaming 512KB dipotong aman; text/markdown/json/raw diterima; SSRF tetap.
- Anti retry-loop: panggilan identik gagal tidak diulang dalam satu giliran; event gagal identik dideduplikasi; dialog jalan keluar spesifik 404/SearXNG/Vercel.
- Wrap URL/teks panjang bubble+dialog; strip status center horizontal bawah profil; dialog Progres Hermes judul center, teks wrap.
- Batas: belum uji fisik Vivo Y27s, belum uji live API privat/write nyata, Bitbucket search terbatas API publik.

## v7.3 — Sintesis tool loop + Kabar nyata (30 Des 2026 sore)

Status: IMPLEMENTED + TESTED lokal, BELUM VERIFIED di HP fisik.
Version 15.5/code58 → 15.6/code59. APK arm64:
`your_files/hermes-compose-upgrade-20261230-v73-debug.apk`
(79.872.157 byte, SHA-256
d6a011370dc8f2870ed51293aec981522ce9d26255ec55bb14495c69fc349654).
Tes: 137 unit, 0 gagal/error/skip. assembleDebug sukses.
Tidak ada push/publish; secret scan pola umum bersih.

### Bug A2A: akar + perbaikan
- Akar: ToolLoopGuard lama 4 putaran untuk semua prompt; eksplorasi
  repo menghabiskan putaran dan ChatRemoteRepository mengakhiri
  jawaban hanya dengan pesan batas putaran, tanpa sintesis.
- Batas adaptif: 4 → 6 putaran umum / 8 eksplorasi repo
  (repo/GitHub/A2A/protokol/SDK/library/open source).
- Putaran final WAJIB sintesis tanpa tool dari bukti terkumpul;
  dilarang berakhir hanya pesan batas. Model kosong/gagal →
  sintesis fallback deterministik (temuan sementara, belum
  terverifikasi, aksi lanjut).
- Deduplikasi panggilan identik sukses/gagal dalam satu giliran;
  hasil tool besar diringkas ±5.000 char (kepala, baris kunci
  URL/lisensi/bahasa/Android/Kotlin/SDK/star/updated, ekor).
- Bukti belum cukup → fase CONTINUE + tombol "Lanjutkan eksplorasi"
  di strip/dialog; lanjut tanpa mengulang tool yang sudah berhasil.
- Strip/dialog: label Putaran n/m + tahap "Menyusun jawaban".
- Guidance repo: repo_search → repo_info/readme → tree/file
  seperlunya; bandingkan kandidat; sebut URL, lisensi, bahasa/SDK,
  kecocokan Android/Kotlin, risiko; belum diperiksa ≠ rekomendasi.

### Kabar nyata + sinkron online
- Akar kosong: parser RSS lama membaca p.name pada event TEXT
  (null) sehingga judul/link tidak pernah tertangkap.
- Parser baru murni Kotlin (tertes): RSS 2.0, Atom/arXiv,
  Hacker News Algolia JSON, GitHub Search JSON.
- Sumber publik internasional (RSS/API resmi, tanpa key berbayar,
  tanpa bypass blokir, hanya judul/ringkasan pendek + atribusi +
  tautan asli): Hacker News, GitHub, arXiv, BBC Technology,
  The Verge, Ars Technica, TechCrunch, MIT Technology Review,
  Google AI Blog, OpenAI, Hugging Face, GitHub Blog,
  CNBC Indonesia. Sumber gagal/blokir disebut per nama di status;
  belum terverifikasi live di HP Suki sumber mana yang lolos
  jaringan HP — itu batas jujurnya.
- Kategori: Agentic AI, Model AI, Android/Kotlin, Developer Tools,
  Open Source, Keamanan AI; skor relevansi Hermes; saring generik;
  deduplikasi URL kanonis (utm dibuang); urut terbaru; maks 120.
- Sinkron NYATA = sumber publik + cache Room: refresh manual +
  otomatis saat tab dibuka bila cache basi >3 jam; timeout
  12 dtk/sumber paralel; cache lama tidak dihapus sebelum fetch
  berhasil; online berikutnya merge/dedupe tanpa duplikat;
  offline tetap baca cache. BUKAN sinkron akun/cloud — disebut di UI.
- UI: status Online/Offline/Gagal + sinkron terakhir, chip kategori,
  search lokal, kartu kategori + waktu relatif + tanggal + sumber,
  tap kartu membuka tautan asli, empty state manusiawi + tombol
  Muat kabar, teks wrap.

### File berubah v7.3
ToolRegistry, ChatRemoteRepository, AppCapabilities, ToolStatusStrip,
ChatViewModel, MainActivity, KabarEngine (baru), RssFetcher,
FeedRepository, AppDao, WebFetchConnector, KabarViewModel,
KabarScreen, app/build.gradle.kts, V73ToolLoopTest (6),
V73KabarTest (9).

## v7.4 (30 Des 2026) — Python tertanam/installer/browser/upgrade diri/steering/profil/riset
- Status: IMPLEMENTED + TESTED lokal (162 unit test, 0 gagal/error/skip), assembleDebug sukses. Belum VERIFIED HP fisik.
- Version 15.7 / versionCode 60. APK arm64: your_files/hermes-compose-upgrade-20261230-v74-debug.apk, 106.692.837 byte, SHA-256 40b9d383298269e053797718e2af47198764f6dd0f237087c97a71dad5c67db8.
- Runtime: Chaquopy 17.2.0 (MIT), CPython 3.12 tertanam (PSF), libpython3.12.so arm64 terbukti di APK. ABI hanya arm64-v8a/x86_64 (Python 3.12 tanpa 32-bit; armeabi-v7a dilepas).
- Python chat: python_compile/python_analyze (tanpa eksekusi), python_run sandbox filesDir + PermissionGate + batas waktu trace/output + blokir subprocess/socket/ctypes. Agent Hub → Python + kill switch.
- Installer: repo_install/tool_install URL GitHub/GitLab/Bitbucket/Codeberg/ZIP publik, download streaming maks 100MB, SHA-256, ekstrak anti zip-slip maks 5000 file/200MB, inventaris, deteksi bahasa/manifest/README, compile Python maks 20 file, install script asing tidak dijalankan. tool_list/tool_remove (gate).
- Tool dinamis: tool_propose manifest+validasi+gate, dynamic_tool_run; bukan self-modify APK.
- Browser: Agent Hub WebView visual back/forward/reload/loading/error/ekstrak/screenshot/form guard izin; browser_extract judul/teks/tautan/tabel anti-SSRF; browser_backend Playwright kontrak POST {backend}/browser, gagal manusiawi bila mati, tidak tertanam Android.
- Upgrade Diri tampil di Agent Hub + chat self_upgrade_plan/execute/status/rollback: rencana file/risiko/tes, gate, snapshot, patch sandbox, tes compile/analisa, paket zip+hash, backend/CI bila dikonfigurasi, tanpa backend status siap dikirim build, unduh APK verifikasi hash/versi, tombol pasang installer Android, rollback snapshot, APK lama tidak dihapus.
- Strip dinamis kompak maks 300dp bergandengan profil (offset menyatu), animateContentSize, reduced motion, tahap Python/Install/Browser/Upgrade/Steer/Riset/Sintesis, dialog detail timeline/putaran/durasi/Lanjutkan/Coba lagi.
- Profil header: sheet Ubah avatar (photo picker, crop persegi, kompresi 512px, reset), Edit nama validasi persisten, reset Hermes, buka Layar Agen.
- Steering chat: kirim saat streaming -> dialog Sela sekarang/Antrekan/Batalkan tugas; konteks+bukti tool dipertahankan, token generasi menolak hasil lama, izin sensitif tidak ditimpa.
- Header tanpa ikon pause/stop duplikat; stop tunggal composer modern 44dp gradasi, ring progres, stop rounded, morph kirim-stop, reduced motion, label Hentikan; mengetik saat streaming = tombol sela.
- Riset Web: proyek persisten (mis. Perumahan subsidi Kendari), multi-URL maks 10 failure isolation, ekstrak kolom nama/pengembang/lokasi/harga/unit/sumber/tanggal/status, BELUM_TERVERIFIKASI, dedupe sumber, tabel geser horizontal + filter + edit verifikasi, ekspor CSV/Markdown, snapshot hash + diff harga/stok, tool research_collect/export/recheck, Playwright via backend.
- Spacing Pengaturan: token konsisten padding layar 16dp, gap grup 16dp, baris min 56dp, padding baris 16/10dp, kartu radius 20dp, divider inset, padding kartu subhalaman 16dp.
- Keamanan: sandbox path, anti zip-slip, batas download/ekstrak, timeout, output cap, secret redaction, audit jsonl, kill switch. Secret scan file baru bersih.
- Batas: belum uji HP fisik Vivo Y27s (Python start, installer jaringan, WebView, photo picker, steering race, installer APK); compile APK Android + Playwright berat tetap backend/CI; Python sandbox bukan isolasi keamanan penuh melawan kode jahat — gate user wajib; APK membesar karena CPython.

## v7.5 (30 Des 2026) — Dukung Hermes / Traktir Kopi
- Status: IMPLEMENTED + TESTED lokal (168 unit test, 0 gagal/error/skip; v7.4: 162, +6 V75SupportTest), assembleDebug sukses. Belum VERIFIED HP fisik. Tidak push/publish, data user aman, secret scan file baru bersih.
- Version 15.8 / versionCode 61. APK arm64: your_files/hermes-compose-upgrade-20261230-v75-debug.apk, 105.325.878 byte, SHA-256 153c5d3b58238cd62940b0e0edaf2057e7868ad42773e13529c82c1205cfa7f9.
- Kartu mencolok elegan "Dukung Hermes ☕" (gradasi primaryContainer→secondaryContainer, ikon kopi lingkaran, radius 20dp, spacing v7.4, tema gelap/terang, wrap): teks persis permintaan Suki, tombol "Traktir Kopi", subteks sekali traktir tanpa langganan.
- Penempatan tiga: Agent Hub (di bawah tombol Jembatan Zoro), sheet profil header (compact), Pengaturan (kartu di atas + baris "Dukung Hermes" dengan status → layar Pengaturan → Dukung Hermes).
- Tautan diatur Suki sendiri (Buy Me a Coffee/Ko-fi/Trakteer/Saweria/QRIS), validasi HTTPS ketat (skema lain, kredensial tertanam, spasi, localhost/IP ditolak), simpan persisten lokal prefs support_url, hapus tautan tersedia. Aplikasi tidak membawa tautan/akun pembayaran bawaan.
- Belum diatur: status jujur "Tautan dukungan belum diatur" + tombol "Atur tautan dukungan" ke pengaturan, bukan tautan palsu. Sudah diatur: tombol membuka tautan (label platform dikenali), Salin tautan, Bagikan teks dukungan.
- Tanpa paywall, tanpa kunci fitur, tanpa pop-up berulang.
- File: domain/support/SupportCore.kt, ui/support/SupportCard.kt, ui/support/SupportScreen.kt, Nav.SUPPORT, Prefs/AppPrefs supportUrl, wiring MainActivity/AgentHubScreen/SettingsScreen/SettingsViewModel, tes V75SupportTest.
- Batas: belum uji HP fisik (visual kartu, buka tautan, salin/bagikan, simpan tautan).

## v8 (30 Des 2026) — dukungan permanen compact + aksi pesan + composer premium
- Status: IMPLEMENTED + TESTED lokal, belum VERIFIED HP fisik. v8 UI/chat/support; fondasi A2A multi-agent penuh BELUM live, tetap tahap arsitektur berikutnya.
- Version 16.0 / versionCode 62. APK arm64: your_files/hermes-compose-upgrade-20261230-v8-debug.apk
- Dukung Hermes: tautan permanen bawaan https://saweria.co/Sukidev aktif instalasi baru; override lokal + reset ke permanen; kartu compact shimmer/denyut hati ringan, reduced motion dihormati.
- Aksi pesan tekan lama: reaksi emoji persisten (Room v9 reaction), Balas berkutipan tersimpan + konteks prompt, Salin, Pilih teks, Bagikan, Teruskan ke percakapan lain/baru (forwarded_from), Hapus pesan sendiri dengan konfirmasi, Edit/Buat ulang tetap.
- Composer premium: rekam suara MediaRecorder waveform/timer/stop/buang/kirim sebagai lampiran audio, izin mikrofon; plus foto/video/kamera/file/web; preview lampiran berikon jenis + hapus.
- Regresi: seluruh unit test lama + baru hijau dalam satu run testDebugUnitTest + assembleDebug.
- Batas: belum uji HP fisik rekam suara, photo/video picker, forward, reaksi, migrasi Room 8->9 di perangkat nyata.

## Hermes v8 pembaruan UI profil compact (30 Des 2026)
- Status: IMPLEMENTED + TESTED lokal (182 unit test, 0 gagal/error/skip), assembleDebug sukses. Belum VERIFIED HP fisik.
- Label tetap Hermes v8, versionName 16.0, versionCode 63 (naik dari 62 agar terpasang di atas v8 lama). APK arm64: your_files/hermes-compose-upgrade-20261230-v8-debug.apk, 105.489.714 byte, SHA-256 919733423d9ef561589adb996ec4dd47205b09ed6ceac8931de303eca736b6e3.
- Sheet profil compact seperti Muse: foto profil 84dp terlihat jelas, nama di bawah, ikon pensil 28dp menempel pojok foto membuka panel edit ringkas (Ubah avatar/Edit nama/Reset profil/Layar Agen, grid 2x2), bukan daftar teks panjang.
- Dukung Hermes jauh lebih compact: satu baris ikon kopi + judul + subteks satu baris + tombol Traktir Kopi ringkas + salin/bagikan ikon kecil, shimmer/denyut hati halus, reduced motion, tautan permanen https://saweria.co/Sukidev dipertahankan.
- Di bawah Saweria tombol mini ikon+teks kecil: Gabung Komunitas + Chat Developer (Telegram saja, tautan diatur di Pengaturan, validasi https://t.me/..., belum diatur = status jujur + jalan ke pengaturan, tanpa karangan username), Website SukiApps (bawaan https://sukiapps.web.id, bisa diganti di Pengaturan, tidak diklaim live), Discord Sunny-go (bawaan permanen https://discord.gg/Rmqaunb2cF, bisa diganti, validasi discord.gg/discord.com/invite).
- Pengaturan → Dukung Hermes: kartu Komunitas & website untuk mengatur keempat tautan dengan validasi.
- Batas: belum uji HP fisik (visual sheet profil, pensil edit, tombol mini, buka Telegram/Discord/website).


## Hermes v8 timpa — 30 Des 2026 18:14 WITA
- APK sebelumnya label v8 versionName16.0/code63 tidak bisa menimpa versi HP yang kemungkinan repo publik main 20.2/code66 (downgrade ditolak Android).
- Diperbaiki: versionName20.3, versionCode67, label produk Hermes v8 tetap, applicationId id.sukiapps.hermes.
- Build :app:testDebugUnitTest :app:assembleDebug BUILD SUCCESSFUL; hasil tes tersimpan 182 tes 0 gagal/error/skip.
- APK: your_files/hermes-compose-upgrade-20261230-v8-timpa-debug.apk, 105489714 byte, SHA-256 f176633217f4b07043d457920a15c80f603a505089ee476d0dc6632e571a5e50.
- apksigner: sertifikat Android Debug SHA-256 ad7101f508cd55c4f0cc4921eef735d488660bb82d7f030afa4eeb3be067c5ec, sama dengan APK v8 sebelumnya.
- Jujur: code67 bisa menimpa code66 bila versi HP ditandatangani debug lokal yang sama. Bila versi HP ditandatangani keystore resmi berbeda, APK debug tetap tidak bisa menimpa; perlu build release keystore resmi Suki, jangan kirim keystore/password lewat chat.
- Secret scan file berubah bersih. Belum VERIFIED HP fisik.

## Hermes v8 code68 draft 30 Des 2026
- File Agent semua di Profil/Layar Agen; Agent Hub tanpa File Agent/kartu Saweria.
- Pengaturan tanpa baris Dukung/referral; Saweria setelah Akun; spacing compact.
- Strip auto-center; composer compact premium; CodeBlock wrap selebar HP.
- versionName 20.4 versionCode 68 applicationId id.sukiapps.hermes.
- Tes 186, 0 gagal/error/skip; assembleDebug sukses; APK your_files/hermes-compose-upgrade-20261230-v8-code68-debug.apk 105489714 byte SHA256 d9039d6b3ceb12cfbeaf79606555ddb474c886ea978a9f87cf4c5d6af9d84e52.
- BLOCKER timpa: signature debug code68 a860af86... berbeda code67 ad7101f5...; private debug key lama tidak ditemukan di workspace, APK code68 belum terbukti bisa menimpa code67. Room v9 tidak diubah, tanpa destructive migration; prefs/filesDir/agent tidak diubah.

## Keystore persisten + build ulang code68 (30 Des 2026 19:58 WITA)
- Keystore debug persisten khusus Hermes dibuat di luar repo: `~/workspace/hermes-signing/hermes-debug.keystore` (folder 700, file 600), `.gitignore` menolak *.keystore/*.jks/*.p12.
- `app/build.gradle.kts` signingConfigs.debug memakai keystore persisten bila ada, fallback debug bawaan di CI/mesin lain.
- Build ulang: versionName 20.4 versionCode 68, 186 tes 0 gagal/error/skip, assembleDebug BUILD SUCCESSFUL.
- APK arm64: your_files/hermes-compose-upgrade-20261230-v8-code68-persisten-debug.apk, 105489714 byte, SHA-256 62dd8d216046c1985b216154a66611a986b66f5cd1c118b8df88400c5eb846cf, cert SHA-256 b96d85b840eeb748adb11d3fc8896076a297ff6fa49d24abf397512b90f3329f.
- JUJUR: signature persisten baru tetap TIDAK bisa menimpa code67 (cert ad7101f5...). Perpindahan pertama perlu backup File Agent/chat/project lalu uninstall-install; API key masuk ulang. Build berikutnya dari keystore persisten ini bisa saling menimpa.
