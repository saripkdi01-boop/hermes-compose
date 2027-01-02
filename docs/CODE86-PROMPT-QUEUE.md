# Code86 v21.12 — Antrean/Sela Prompt Durable

## Masalah code85
Steering lama hanya menyimpan satu `steerPendingText` dan satu
`queuedText` di memori ViewModel. Prompt susulan berikutnya menimpa yang
lama, antrean hilang saat proses mati, dan sela membatalkan stream aktif.

## Implementasi tahap 1
- `PromptQueue.kt`: multi-job durable JSON atomik di
  `filesDir/hermes-runtime/prompt-queue.json`, maks 50 job, anti-dobel
  prompt persis sama, FIFO + prioritas + STEERING terdepan.
- Klasifikasi otomatis prompt saat streaming: STOP eksplisit menghentikan
  tugas; CORRECTION menunggu checkpoint aman; PRIORITY/CONTEXT/NORMAL
  masuk antrean tanpa dialog yang memblokir.
- Checkpoint aman tahap ini adalah batas setelah stream/tool-loop aktif
  selesai dan sebelum prompt berikutnya. Provider tool-loop belum punya
  hook injeksi di tengah tool, jadi koreksi tidak diklaim mengubah tool
  yang sedang berjalan dan proses tidak dibunuh membabi buta.
- Status terlihat di ChatScreen: Berjalan, Koreksi menunggu checkpoint,
  Menunggu izin, Jeda/pulih, Antre. Aksi: Checkpoint, Prioritas, Naik,
  Turun, Jalankan, Batal.
- Selesai normal memajukan antrean. Stop/cancel tidak menyalakan job
  berikutnya diam-diam.
- Recovery: RUNNING/WAITING_APPROVAL dari proses lama menjadi PAUSED
  terlihat, bukan jalan ulang diam-diam. Job yang sudah pernah jalan
  dilanjut lewat streamReply agar pesan user tidak dobel.
- Rust `hermes-core`: klasifikasi, validasi transisi, ranking + unit
  test. Kotlin fallback paritas bila `.so` lama/tidak tersedia. Secret
  tidak masuk Rust.

## React, TypeScript, Apache — keputusan jujur
- Audit repo: React belum menjadi runtime/panel Hermes. TypeScript hanya
  disebut sebagai bahasa file pada `RuntimeCore` (ekstensi `.ts/.tsx`),
  bukan runtime TypeScript di APK.
- Tahap ini menambah kontrak `contracts/prompt-queue.ts` +
  `contracts/prompt-queue.schema.json` untuk panel Lab/web berikutnya.
  Ini fondasi schema, bukan panel React hidup dan bukan WebView pengganti
  Compose.
- Apache yang terbukti di repo adalah lisensi Apache-2.0 pada referensi
  `ldjx7/multi-agent-account-manager` dan `anthropics/skills`
  frontend-design. Tidak ada bukti kebutuhan Apache HTTP Server di APK;
  memasangnya akan menambah permukaan server tanpa manfaat terbukti.
  Bila pemilik maksudnya komponen Apache lain, keputusan itu perlu nama
  komponen dan alasan arsitektur sebelum implementasi.

## Batas belum teruji
- Injeksi koreksi di tengah tool-loop provider.
- Lampiran belum ikut antrean; teks antre, lampiran tetap di composer.
- Antrean per percakapan; job percakapan lain tersimpan tetapi tidak
  dijalankan dari percakapan aktif.
- Emulator dan uji fisik Vivo Y27s belum dilakukan pada tahap ini.
