# Audit Hermes Compose v20.0–v20.1 → v20.2

Tanggal: 30 Des 2026 · Basis: `main` @ `1e1990b` (merge PR #55 `opus/agent-tools`,
v20.1, versionCode 65)
Cakupan: seluruh yang masuk sejak audit v19 (`b321cd4`): v19.2 (UI modern),
v19.3 (Jiwa Hermes), v19.4 (kebersihan repo + CI), **v20.0 (gaya Muse)** dan
**v20.1 (toolkit agen: todo, session_search, skills, execute_code, cronjob,
delegate_task)** — dengan fokus pada dua rilis terakhir.

Prioritas: **P0** = crash / kehilangan data / keamanan · **P1** = bug nyata yang
merusak pengalaman, kontrak, atau keamanan yang dijanjikan · **P2** = kebersihan,
konsistensi, utang teknis. Status: ✅ diperbaiki di PR audit ini · 🟡 dijadwalkan
PR berikutnya · ⏸ butuh keputusan pemilik.

## 0. Kesehatan build (baseline sebelum perubahan)

| Cek | Hasil |
|---|---|
| CI build-gate `main` @ `1e1990b` | ✅ hijau (run 46020880147, job 140579928307) — `assembleDebug` + `testDebugUnitTest` + `lintDebug` |
| Gradle lokal di HP | tidak dijalankan ulang (build APK di HP ±4 jam); gerbang verifikasi PR ini = CI GitHub |
| Python watchdog (toolrunner) | ✅ diuji harness Python lokal: `while True: pass` terhenti 1,05 dtk (batas 1 dtk), stdout pulih, panggilan berikutnya normal; overhead tracing 3,2× pada loop 1,5 juta iterasi |

## 1. Temuan P0

Tidak ditemukan P0 baru. Jalur data/keamanan yang diaudit di v19.1 (backup
sadar-tipe, snapshot tanpa menutup Room, incognito tidak ikut backup, `AuthScope`,
`TermuxConnector` intent eksplisit) tidak berubah di v19.2–v20.1; skema Room
tetap v6. `session_search` menyaring `c.incognito = 0` di SQL.

## 2. Temuan P1

| # | Area | Temuan | Dampak | Status |
|---|---|---|---|---|
| P1-1 | Kartu izin v20.1 | Teks kartu izin **dipotong**: `execute_code` hanya menampilkan `code.take(600)` dari 20.000 karakter, `cronjob create` hanya `prompt.take(300)` dari 2.000, `delegate_task` hanya `goal.take(100)` dari 1.000, dan `skill_manage` **tidak menampilkan isi skill sama sekali**. Selain itu isi `AlertDialog` memakai `Text` biasa **tanpa gulir** → teks panjang terpotong di layar. `docs/TOOLS.md` mengklaim "kodenya ditampilkan di kartu izin" — tidak benar di luar 600 karakter pertama. | Model (atau prompt injection lewat konten yang dibaca) bisa menaruh kode/prompt berbahaya di ekor yang tidak terlihat user, lalu user menekan "Izinkan" untuk kode yang tidak pernah dibacanya. Untuk `skill_manage` (MEDIUM, bisa "ingat"), isi yang disetujui malah tidak tampil sama sekali, padahal skill tersimpan ikut masuk system prompt (indeks) dan bisa dibaca model kapan pun. | ✅ `ConsentText` (AgentTools.kt): kode, prompt, isi skill, dan goal ditampilkan **lengkap** + jumlah karakter; `PermissionGateDialog` dapat digulir (maks 320 dp). Test: `AgentToolsTest.consentTexts_showFullPayload`. |
| P1-2 | `execute_code` / Chaquopy | Timeout hanya ada di sisi Kotlin (`withTimeoutOrNull(30 dtk)`): ia berhenti **menunggu**, bukan menghentikan Python. `while True: pass` terus menahan GIL interpreter selamanya → semua tool Python berikutnya (termasuk katalog Tools) macet sampai aplikasi di-restart; tiap panggilan yang timeout meninggalkan thread; `sys.stdout` global tetap tertukar ke buffer run yang macet sampai run itu selesai. Di v14–v19 risiko ini terbatas di Katalog Tools (kartu terpisah); v20.1 menaikkannya ke chat lewat `execute_code`. | Satu kode yang disetujui user (bisa karena user tidak membaca ekornya, lihat P1-1) mematikan seluruh kemampuan Python aplikasi secara permanen untuk sesi itu. | ✅ `toolrunner.py`: watchdog `sys.settrace` memeriksa tenggat tiap 256 baris (batas 28 dtk, sedikit di bawah 30 dtk Kotlin agar hasil kembali sebagai JSON rapi dan stdout sudah pulih); `_CodeTimeout(BaseException)` agar tidak ditelan `except Exception` kode user. Batas yang tetap ada ditulis jujur di docstring + TOOLS.md: panggilan C yang memblokir lama / kode yang memanggil `sys.settrace(None)` masih lolos, dan kode CPU-bound ±3× lebih lambat. |
| P1-3 | Penyimpanan tugas terjadwal (`CronJobStore`) | `@Synchronized` dipasang di method **instance**, padahal `CronJobStore.forApp()` membuat instance baru di tiap panggilan (CronJobTool di chat, CronJobWorker di latar). Read-modify-write bersamaan memakai file `cron_jobs.json.tmp` yang sama → rename/writeText bisa saling menimpa; JSON rusak/terpotong. Lalu `all()` membaca JSON rusak → `runCatching` mengembalikan daftar **kosong**, dan `add()` berikutnya menulis ulang file dengan daftar kosong itu → **semua tugas hilang permanen**. | Kehilangan seluruh tugas terjadwal user (data user) tanpa peringatan; juga `get()`/`update()` bisa gagal acak. | ✅ Lock global `CronJobStore.LOCK` untuk `all/add/update/remove`; `readAll()` toleran per-entri (entri tanpa `id`/rusak dilewati, entri sehat tetap terbaca). Test: `CronJobsTest.corruptEntry_doesNotWipeValidJobs`, `concurrentAdds_areNotLost` (12 thread → 12 tugas). |

## 3. Temuan P2

| # | Area | Temuan | Status |
|---|---|---|---|
| P2-1 | Mode Agen / `PlanValidator` | `REQUIRED_ARGS` dan `knownTools()` belum mengenal 8 tool v20.1. Akibatnya rencana LLM berisi `execute_code` tanpa `code`, `session_search` tanpa `query`, `skill_view` tanpa `name`, dll. lolos validasi dan baru gagal saat dieksekusi; bila `allowedTools` kosong, `knownTools()` membuang semua langkah memakai tool baru. | ✅ Ditambahkan `todo`, `session_search`, `skill_view`, `skill_manage`, `execute_code`, `cronjob` (argumen wajib) + `skills_list`, `delegate_task` (tanpa argumen wajib tetap). Test: `UnifiedAgentTest.planV20_toolAgenDikenalDanArgumenWajibDijaga`. |
| P2-2 | System prompt (`AppCapabilities`) | Blok yang menjelaskan "TOOL YANG BISA KAMU PANGGIL SENDIRI" masih enumerasi tool pra-v20.1, padahal komentarnya sendiri minta sinkron dengan `toolsArray()`. Model tetap melihat tool baru dari `tools[]`, jadi ini kontradiksi prompt, bukan blocker. | ✅ 8 tool baru ditambahkan ke blok. |
| P2-3 | `cronjob` tugas "sekali" | Bila tugas `sekali …` gagal (mis. jaringan/model error), `Result.success()` dicatat tetapi `paused` tetap `false`; OneTimeWork sudah terpakai sehingga tugas tidak akan pernah jalan lagi namun tampil aktif di daftar. | ✅ `CronJobWorker` menandai `paused = true` untuk tugas `Once` yang gagal. |
| P2-4 | `skill_manage` | Deskripsi multi-baris merusak front-matter: `format()` menulisnya apa adanya sehingga `parse()` hanya membaca baris pertama dan sisa baris masuk blok front matter. | ✅ `SkillStore.cleanDesc` meratakan spasi jadi satu baris (create/edit/format). Test: `SkillStoreTest.description_multiline_normalized`. |
| P2-5 | `cronjob` (WorkManager) | Jadwal memakai WorkManager (periodic/one-time) yang **tidak eksak** — bisa tertunda saat Doze/hemat baterai. Deskripsi tool v20.1 menyiratkan jadwal tepat ("setiap hari 07:30"). | ✅ Deskripsi tool + `docs/TOOLS.md` menyebut WorkManager bisa tertunda. |
| P2-6 | Backup ZIP | Skill tersimpan (`filesDir/agent/skills/`) dan tugas terjadwal (`filesDir/agent/cron_jobs.json`) **tidak ikut backup ZIP** (didokumentasikan di v20.1). Restore/pindah HP = skill & jadwal hilang. Berbeda dengan `todo.md`/`memory.md` yang ikut (di `filesDir/agent/`). | ⏸ keputusan pemilik: ikutkan ke backup (skill bisa memuat data sensitif) atau biarkan; minimal UI Backup menyebut eksplisit. |
| P2-7 | `execute_code` vs kredensial | Klaim v20.1 "key/token tidak pernah disuntik ke proses tool" benar secara harfiah, tetapi Chaquopy mengekspos kelas Java aplikasi ke Python (`from java import …` / modul `android`), sehingga `KeyVault.getApiKeyCached(ctx)` terjangkau dari kode yang diizinkan. Dokumen v20.1 tidak menyebut ini. | 🟡 Sebagian: `docs/TOOLS.md` kini jujur menyebut jembatan Chaquopy + `KeyVault` terjangkau; tampilan kode lengkap (P1-1) membuat izin benar-benar informed. Guard impor `java`/`android` di toolrunner diusulkan untuk PR berikutnya (bukan batas keamanan sungguhan — in-process). |
| P2-8 | Mode Agen × PermissionGate | Di Mode Agen, langkah yang tool-nya memanggil `ctx.gate` sendiri (mis. `todo`, `skill_manage`, `execute_code`, dan sejak dulu `memory_save`) memunculkan **dua** permintaan izin: kartu Manus (risk default MEDIUM untuk nama tool yang tak dikenal `risk()`) lalu popup PermissionGate. Pre-existing, makin terasa karena 8 tool baru. | ⏸ PR berikutnya: teruskan keputusan kartu Manus ke `ToolContext` agar tidak bertanya dua kali. |
| P2-9 | `cronjob`/`skill_manage` (desain izin) | `skill_manage` & `cronjob run` berlevel MEDIUM sehingga bisa "ingat pilihan". Setelah diingat, perubahan skill/prompt terjadwal berikutnya lolos otomatis — padahal skill ikut system prompt (indeks, maks 20) dan tugas terjadwal memakai kuota API. | ⏸ Keputusan pemilik: pertimbangkan HIGH untuk `skill_manage create/edit` (paling tidak saat "ingat" dimatikan) atau biarkan dengan tampilan isi lengkap (P1-1 sudah ditutup). |
| P2-10 | org.json `optString` untuk JSON `null` | Di runtime Android, `optString(k)` atas `JSONObject.NULL` mengembalikan string `"null"` (berbeda dari org.json JVM yang dipakai unit test → fallback `""`). Tool v20.1 memakai `args.optString(...)` untuk `text`, `prompt`, `code`, `name`; mis. `cronjob create` dengan `prompt: null` menjadi prompt literal `"null"` (tetap lolos `isNotEmpty`). | ⏸ Pola lama seluruh repo (bukan hanya v20.1); perbaikan menyeluruh = helper `optText()` yang memeriksa `isNull(k)`. Dicatat, belum diubah agar PR tetap fokus. |

## 4. Yang diperiksa dan dinilai sehat

- **Gaya Muse v20.0**: palet netral near-black (`luminance < 0.01`), kontras teks
  utama ≥ 7:1 & sekunder ≥ 4,5:1, teks di bubble user ≥ 7:1 (test); seluruh peran
  M3 (`surfaceContainer*`, `secondary*`, `tertiary*`, `inverse*`, `outline*`)
  diturunkan dari palet; `surfaceRoles` monoton; `ui_style` default `"muse"`,
  `UiStyle.clean` menolak nilai asing, listener SharedPreferences membuat tema
  berganti tanpa restart; gaya "Hangat" tetap palet v15–v19 yang teruji.
- **Drawer per waktu**: batas hari kalender, timestamp masa depan (jam mundur)
  masuk "Hari ini", urutan dalam grup mempertahankan urutan DAO — ber-test.
- **Sheet alat "+" & emoji**: urutan tile lama dipertahankan + emoji di akhir
  (test); `Emoji.replaceShortcodes` tidak menyentuh blok kode berpagar/inline.
- **Reaksi (v19.2)**: disimpan di prefs terpisah `hermes_reactions` (Room tidak
  berubah), reaksi chat incognito hanya di memori, id pesan AUTOINCREMENT tidak
  dipakai ulang, `load()` mengabaikan key `recent_emoji`, semantik tab
  aksesibilitas `reactionToggle`.
- **Insets (v19.2)**: bottom bar kustom memakai `navigationBarsPadding()`,
  padding Scaffold dikonsumsi (`consumeWindowInsets`) sehingga TopAppBar layar
  dalam tidak menambah padding status bar lagi; `imePadding()` composer tidak
  menumpuk bottom bar.
- **Jiwa Hermes v19.3**: komentar HTML multi-baris dibuang utuh, stopwords
  Indonesia/Inggris, anggaran kata berprioritas (fitur & skill dipangkas dulu,
  ingatan/todo/soul dipertahankan), `features.md` ≤ 160 baris dan disegarkan
  sekali per proses.
- **SoulPrompt v20.1**: indeks skill (maks 20) ikut dirakit; `SkillStore.index`
  membatasi nama/deskripsi; kegagalan baca skill tidak menggagalkan prompt
  (`runCatching`).
- **`session_search`**: query `LIKE` di-escape (`\`, `%`, `_`) + `ESCAPE '\'`
  (byte sumber diverifikasi), `JOIN conversations` + `c.incognito = 0`, limit
  1..100 di-clamp, cuplikan 80 karakter, hasil dikelompokkan per chat (test).
- **`SkillStore`**: validasi nama `^[a-z0-9][a-z0-9-]{0,39}$` menutup path
  traversal (`../soul` ditolak — test), batas 12 KB & 50 skill, delete/rename
  bersih, tulis lewat file sementara.
- **`cronjob`**: parser jadwal Indonesia/Inggris round-trip lewat `describe()`
  (test), minimal 15 menit (batas WorkManager) & maksimal 7 hari, "sekali" di
  masa lalu ditolak, WorkManager `enqueueUniqueWork/PeriodicWorkPolicy.UPDATE`
  per id, `NET` constraint, ketiga jenis spec (Once/Every/Daily) tertangani,
  worker mencatat `lastStatus`, tidak retry tanpa henti, kegagalan tidak
  melempar keluar `doWork`.
- **`delegate_task`**: 1–3 tugas, goal/context dipotong ke batas (1000/4000),
  paralel via `coroutineScope`+`async`, `withTimeoutOrNull(90 dtk)` per tugas,
  pembatalan coroutine → `call.cancel()` (SimpleCompletion), error per sub-agen
  tidak menggagalkan yang lain, output dibatasi `MAX_OUT`.
- **`SimpleCompletion`**: Bearer hanya ke host base URL (OkHttpClient bersama +
  AuthScope), `stream=false`, parse defensif (`"null"` & non-JSON → null),
  status non-2xx → `AIHttpException` dengan flag retryable, bisa dibatalkan.
- **Registrasi tool**: 8 tool baru punya `id` snake_case, skema JSON valid,
  ditawarkan di chat (`toolsArray(includeSelfUpgrade=false)`), gagal tertutup
  tanpa konteks Android (test), `requiresApproval` benar, capability jujur.
- **PermissionGate**: HIGH tidak pernah bisa diingat, LOW/MEDIUM bisa diingat
  per tipe; tipe baru (`Todo`, `Skill`, `Python`, `Jadwal`, `Sub-agen`) terpisah
  dari tipe lama; semua keputusan tercatat di `AuditLog`.
- **v19.4**: `.gitignore` ada; file mati (`net/`, `ui/chatv3` sebagian, `.bak`,
  zip sumber) terhapus dan tidak ada referensi tersisa (CI kompilasi hijau);
  ikon adaptive + monochrome vector; build-gate mem-pin Gradle 8.11.1 dan
  menjalankan `assembleDebug testDebugUnitTest lintDebug`.
- **Tidak ada `Log.*`/`println` baru yang memuat key/token**; tidak ada
  `HttpLoggingInterceptor`; manifest tidak berubah (allowBackup=false,
  usesCleartextTraffic=false).

## 5. Tindak lanjut audit v19 (v19.2–v19.4)

| Item v19 | Status sekarang |
|---|---|
| P1-8 insets, P1-9 tap target, P1-10 emoji + reaksi, P1-11 Jiwa, P2-5/6/9 | ✅ dikerjakan di v19.2/v19.3 (lihat §4) |
| P2-1 .gitignore, P2-2 kebersihan repo, P2-3 README, P2-4 CI, P2-7 ikon | ✅ v19.4 |
| P2-8 `userMsgCount` reset | ✅ (`ChatViewModel.kt:244`) |
| PR lama (#41, #19, #17, #15, #14, #10) | sudah tidak ada di daftar PR terbuka (ditutup/digabung menurut riwayat repo) |

## 6. PR terbuka

Hanya **#37** (login Google via Supabase, 14.31) yang masih terbuka —
keputusan produk pemilik (butuh URL/anon key Supabase + pendaftaran redirect).
Tidak ada issue murni yang terbuka. Rekomendasi tidak berubah dari v19: putuskan
lanjut (rebase ke `main` v20.2) atau tutup.

## 7. Ringkasan perubahan di PR ini (v20.2, versionCode 66)

Perbaikan P1:
- `tool/AgentTools.kt` — `ConsentText` (isi kartu izin lengkap) dipakai
  `execute_code`, `cronjob create`, `skill_manage`, `delegate_task`.
- `ui/audit/PermissionGateDialog.kt` — teks detail dapat digulir (maks 320 dp).
- `python/toolrunner.py` — watchdog timeout `sys.settrace` (28 dtk) + pemulihan
  stdout; batas yang tersisa didokumentasikan.
- `data/work/CronJobs.kt` — lock global + pembacaan toleran per-entri.

Perbaikan P2: `PlanValidator.kt`, `AppCapabilities.kt`, `CronJobWorker.kt`,
`SkillStore.kt`, deskripsi `CronJobTool`.

Dokumentasi: `docs/TOOLS.md`, `CHANGELOG.md`, `docs/AUDIT-v20.md`.

Test baru/tambahan: `AgentToolsTest.consentTexts_showFullPayload`,
`CronJobsTest.corruptEntry_doesNotWipeValidJobs` + `concurrentAdds_areNotLost`,
`SkillStoreTest.description_multiline_normalized`,
`UnifiedAgentTest.planV20_toolAgenDikenalDanArgumenWajibDijaga`.
Watchdog Python diverifikasi terpisah di luar Gradle (harness Python lokal).

Belum tersentuh (menunggu keputusan / PR terpisah): P2-6 backup skill+cronjob,
P2-7 guard impor Java di toolrunner, P2-8 popup izin ganda Mode Agen, P2-9 level
izin `skill_manage`, P2-10 helper `optText()` untuk JSON `null`.
