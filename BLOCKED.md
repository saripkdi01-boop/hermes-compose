# BLOCKED — GERBANG FASE 0 HERMES AGENT

Tanggal: 30 Desember 2026 WITA  
Status: **STOP sebelum Fase 1**  
Alasan: dukungan parameter `tools` Jerouter belum terbukti karena API key yang sah tidak tersedia untuk proses audit di VM.

## Bukti

Tes ke `POST https://je.jerouter.web.id/v1/chat/completions` dengan tool `sh`:

| Model | Mode | Hasil |
|---|---|---|
| `deepseek-1214-unrestricted` | `tool_choice` auto | HTTP 401 `missing_api_key`, `tool_calls=null` |
| `deepseek-1214-unrestricted` | `tool_choice` forced | HTTP 401 `missing_api_key`, `tool_calls=null` |
| `sensenova-6.9-flash-unrestricted` | `tool_choice` auto | HTTP 401 `missing_api_key`, `tool_calls=null` |
| `sensenova-6.9-flash-unrestricted` | `tool_choice` forced | HTTP 401 `missing_api_key`, `tool_calls=null` |

`tool_calls=null` di sini disebabkan autentikasi gagal sebelum model diproses. Ini **bukan** bukti model/provider tidak mendukung tools.

`GET /models` berhasil tanpa key dan memuat 40 model, tetapi metadata tidak menyatakan dukungan tool/function calling untuk model mana pun.

## Cara membuka gerbang

### Jalur A — probe di Hermes v6, paling aman dan sudah tersedia

1. Pasang APK Hermes v6 yang sudah terunduh.
2. Masukkan API key Jerouter sendiri di Hermes/KeyVault. Jangan kirim key lewat chat.
3. Buka **Agent Hub → Konteks**.
4. Pastikan model yang dipilih adalah model agent yang akan dipakai, mulai dari `deepseek-1214-unrestricted`.
5. Ketuk **Probe dukungan tool calling model ini**.
6. Kirim screenshot hasil `SUPPORTED`, `UNSUPPORTED`, atau `UNKNOWN` tanpa menampilkan key.
7. Ulangi untuk `sensenova-6.9-flash-unrestricted` bila model cepat juga akan dipakai untuk agent.

Probe APK mengirim tool dummy `ping` dengan `tool_choice` dipaksa. Hasil `SUPPORTED` membuka gerbang model, tetapi Fase 1 tetap harus menguji streaming `delta.tool_calls` dan loop tool nyata.

### Jalur B — akses API aman untuk VM

Sediakan akses Jerouter untuk backend melalui mekanisme kredensial aman yang disepakati, bukan lewat chat dan bukan hard-code. Setelah akses tersedia, ulangi tes masterprompt untuk:

- `tool_choice` auto;
- `tool_choice` forced;
- streaming `delta.tool_calls`;
- tool result putaran kedua;
- model preset dan model cadangan.

Jalur ini juga menjawab kebutuhan Fase 1: agent loop server-side membutuhkan kredensial model di VM atau mekanisme delegasi aman dari APK. Key yang hanya ada di KeyVault HP tidak otomatis bisa dipakai backend.

### Jalur C — ganti arsitektur loop ke APK

APK memegang key dan menjalankan loop model; backend 8766 hanya menyediakan tool VM melalui endpoint terautentikasi dan approval. Jalur ini menghindari penyimpanan key Jerouter di VM, tetapi mengubah target arsitektur masterprompt dan membutuhkan keputusan Suki.

## Kandidat model untuk diprobe setelah key tersedia

Belum ada model alternatif yang **terverifikasi** mendukung tools di Jerouter. Kandidat berikut hanya daftar probe berikutnya dari `/models`, bukan klaim dukungan:

1. `deepseek-1214-unrestricted` — preset agent saat ini.
2. `sensenova-6.9-flash-unrestricted` — preset cepat saat ini.
3. `deepseek-unrestricted` — alternatif preset yang sudah dicatat di APK.
4. `sensenova-6.8-flash-lite-unrestricted` — alternatif cepat yang sudah dicatat di APK.
5. `deepseek-v4.1-flash-1214`
6. `qwen3.8-27b`
7. `minimax-m2.7`
8. `ministral-14b-2512`
9. `sensenova-6.9-flash`
10. `auto`

Urutan probe harus mempertimbangkan ketersediaan model saat itu. Laporan Jerouter pagi 30 Desember 2026 menunjukkan beberapa model sedang down, jadi hasil probe harus dicatat dengan waktu dan status HTTP.

## Syarat lanjut Fase 1

Fase 1 boleh dimulai setelah semua ini jelas:

- [ ] Minimal satu model Jerouter terbukti mengembalikan `tool_calls` dengan key sah.
- [ ] Streaming `delta.tool_calls` terbukti dapat dirakit menjadi nama tool dan argumen JSON utuh.
- [ ] Penempatan kredensial model untuk backend diputuskan secara aman.
- [ ] Kontrak SSE/HTTP/SQL yang garbled di masterprompt dilengkapi.
- [ ] Keputusan kompatibilitas `/upin/chat` lama: dipulihkan, diganti `/run`, atau keduanya.
- [ ] Tree/remote/branch untuk commit per fase ditetapkan tanpa menimpa perubahan existing.

Sampai syarat itu terpenuhi, jangan membangun agent loop Fase 1 di atas asumsi dukungan tools.
