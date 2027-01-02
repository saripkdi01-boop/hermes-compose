# Code87 — Sandbox Bertingkat, Notifikasi, Browser Native

## Timeout persetujuan
Dulu 120 detik, mengganggu. Sekarang default 15 menit, dapat diatur
5/15/30/60 menit di Pengaturan > Notifikasi. Pengingat notifikasi
2 menit sebelum kedaluwarsa; kedaluwarsa = aksi ditolak tercatat audit
+ notifikasi, pekerjaan lain tidak dibunuh diam-diam.

## Output besar
Cap Python dinaikkan 200.000 → 2.000.000 karakter. Output >200.000
disimpan penuh sebagai artefak file di `hermes-runtime/artifacts/`,
yang tampil ringkasan + awal 100.000 + akhir 50.000 + path artefak.
Batas UI tidak memotong bukti.

## Modul Python terblokir — jalur aman bertingkat (bukan blokir permanen)
Kenapa diblokir di proses utama: `subprocess`/`socket`/`ctypes` di
dalam proses aplikasi bisa melewati PermissionGate, audit, dan batas
sandbox; satu script jahat bisa membaca secret proses atau membuka
jaringan tanpa izin. Jalur sah bertingkat:
1. Jaringan: `web_fetch`/`web_search`/`browser_extract` native
   (anti-SSRF, audit) — pengganti `socket` untuk pekerjaan web.
   Socket mentah berikutnya lewat gateway jaringan berizin per host/port.
2. Proses: shell allowlist Hermes (pipeline terbatas, timeout, output
   cap, workspace per job) — pengganti `subprocess` bebas. Berikutnya
   proses sandbox terpisah dengan batas CPU/RAM/deadline.
3. Native: `ctypes` hanya payload native terverifikasi checksum +
   tanda tangan, dimuat di proses sandbox, bukan proses utama.
Setiap tingkat tetap lewat PermissionGate + audit.

## Browser/search native, Termux tidak wajib hidup
`web_search` sekarang native Hermes (OkHttp + DuckDuckGo HTML, cache
10 menit) sebagai jalur utama; SearXNG/Termux hanya fallback eksplisit
bila dikonfigurasi user. `web_fetch` dan `browser_extract` sudah native
Kotlin/OkHttp anti-SSRF. Playwright tetap backend eksternal opsional,
gagal jujur bila mati. Tujuannya baterai: Termux tidak perlu jalan terus.

## Notifikasi aktivitas composer
Channel terpisah: persetujuan (HIGH), respon/selesai, gagal/hambatan
(HIGH), progres job (LOW ongoing, throttle anti-spam). Selesai/gagal/
approval selalu muncul (throttle lama dihapus). Ketuk notifikasi deep
link ke chat/titik hambatan. Setuju/tolak tidak dari notifikasi:
keputusan tetap di aplikasi lewat PermissionGate + audit.
Izin POST_NOTIFICATIONS diminta di ChatScreen dan Pengaturan > Notifikasi.
Foreground service tidak ditambah tahap ini: pekerjaan latar memakai
WorkManager yang sudah ada; FGS hanya bila terbukti perlu, dengan
notifikasi jujur dan batas baterai.

## Hasil trial VM fallback Vivo Y27s (2027-01-01 21.04 WITA, cek Termux Surya)
- virtualization_framework false; com.android.virt.apex ada tetapi AVF
  tidak aktif untuk aplikasi; /apex permission denied dari Termux.
- unshare -r/-n/-p GAGAL: namespace isolation tidak tersedia.
- proot-distro Ubuntu terpasang; proot BERHASIL 0,125 detik.
- Python Termux 3.14.11: subprocess dan socket keluar BERHASIL di
  Termux (di Hermes tetap lewat gateway izin), benchmark 3 juta loop
  1,110 detik, NOFILE 32768.
- Keputusan: bukan VM penuh. Fallback resmi isolasi proses Python +
  gateway izin + proot Ubuntu opsional, tanpa klaim namespace/VM.
