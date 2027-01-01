# DESIGN.md — Hermes Agent by SukiApps

Sumber kebenaran visual Hermes. Token kode: `ui/theme/Color.kt`,
`Tokens.kt`, `Type.kt`, `Components.kt`. Bila dokumen dan kode
berbeda, perbaiki salah satunya di perubahan yang sama.

## Identitas
Obsidian, chrome, gold amber. Premium, tegas, anti-generik.
Satu aksi utama per layar. Visual di atas teks. Target utama
Vivo Y27s; batas HP kentang dicabut di code76.

## Warna semantik
Dark: background obsidian `#070708`, surface `#141416`,
surfaceVariant `#232326`, onSurface `#FFFFFF`,
onSurfaceVariant chrome `#C7C9CE`, primary gold `#D9A441`,
onPrimary `#171106`, error `#FF453A`.
Light: background `#F7F3EA`, surface `#FFFFFF`,
surfaceVariant `#EDE4D3`, onSurface `#17130A`,
onSurfaceVariant `#55555C`, primary gold `#9A6B14`
(kontras teks di atas terang), onPrimary `#FFFFFF`.
Dilarang hardcode `Color(0x…)` di luar `ui/theme`.

## Tipografi
Display serif sistem editorial besar; headline 24/32
semibold; title 22/28 dan 16/24; body 15.5/21 dan 14/19;
label 14/20 dan 12/16. Teks isi tidak di bawah 12sp.

## Spacing, radius, elevasi
Grid 4/8dp: 4, 8, 12, 16, 20, 24, 32.
Radius: chip 999, input/tombol 14, kartu 20, dialog 24,
bubble pesan 16 dengan sudut ekor 4.
Elevasi datar: bedakan permukaan dengan warna + garis 1dp
halus, bukan bayangan berat.

## Motion
150–400ms scroll-storytelling spring, interaksi 150–300ms.
Hormati reduced-motion. Liquid glass + blur backdrop adalah
standar code76.

## Komponen dan state
Tombol primer/sekunder/ghost, kartu, chip, input, tab,
list row, badge status, empty/loading/error, dialog
persetujuan. State lengkap: normal, pressed, disabled,
loading, error, fokus. Target sentuh minimum 48dp.

## Aksesibilitas
Kontras teks ≥4.5:1 (dites di `DesignTokenContrastTest`).
Status tidak disampaikan warna saja — selalu ada label teks.
Ikon vektor dengan contentDescription bila bermakna.

## Anti-pattern
Gradient AI murahan, emoji sebagai ikon, warna acak per
layar, teks abu di atas abu, banyak aksi utama bersaing,
animasi yang menghalangi aksi.

## Atribusi
Prinsip desain diadaptasi dan ditulis ulang dari
anthropics/skills frontend-design (Apache-2.0) dan
nextlevelbuilder/ui-ux-pro-max-skill (MIT). Tidak ada teks
atau aset kedua repo yang disalin ke Hermes.

## Code76 — Liquid Glass (batas HP kentang dicabut)
Atas perintah Kapten 1 Jan 2027, batas HP kentang untuk UI
Hermes DICABUT. Target utama Vivo Y27s. Standar visual kini:
- Liquid glass: backdrop gradient-mesh obsidian/gold dengan
  orb cahaya yang benar-benar di-blur (Modifier.blur/RenderEffect
  API 31+, fallback lembut di bawahnya), permukaan kaca tembus
  cahaya dengan tepi highlight, bayangan berlapis, glow aksen.
  Implementasi: `ui/theme/Glass.kt`, backdrop global di
  `HermesTheme`, permukaan scaffold/kartu/dialog/bottom bar
  translusen di atasnya. Scrim token menjaga kontras >=4.5:1.
- Scroll-storytelling: hero editorial + konten muncul berurutan
  spring 150-400ms (`HermesStoryReveal`), reduced-motion
  dihormati lewat skala animasi sistem.
- Tipografi fashion/editorial: display serif sistem besar
  berani, eyebrow uppercase berjarak lebar, isi sans terbaca.
  Tanpa font bundel berlisensi tidak jelas.
- Radius kartu 24, dialog 28, tombol/input 16. Motion hingga
  400ms untuk babak cerita; interaksi tetap 150-300ms.
Anti-pattern yang tetap dilarang: gradient AI murahan, emoji
sebagai ikon, teks tak terbaca di atas kaca, animasi menghalangi
aksi, warna acak per layar.

## Code77 — Finishing dari screenshot fisik Vivo Y27s
Perbaikan bug visual nyata 1 Jan 2027 + modernisasi ikon/label:
- Backdrop seamless: satu kanvas full-screen, orb radial gradient
  memudar ke transparan sebelum tepi kanvas. Kotak blur terpisah
  DILARANG (terpotong batas layer, meninggalkan seam persegi).
  Scaffold/topbar transparan di atas backdrop.
- Judul tidak dobel: layar ber-hero editorial menyembunyikan judul
  topbar; spacing eyebrow-judul-subtitle rapat.
- Status bar adaptif: ikon gelap di light, terang di dark
  (WindowInsetsController di HermesTheme).
- Status satu suara: header, kapsul progres, typing indicator tidak
  bertabrakan; streaming tidak pernah berlabel "Selesai".
- Dialog progres manusiawi: label pengaman internal tidak ditampilkan
  berulang; cukup nama file pendek + satu catatan sekali.
- Ikon modern: keluarga Material Rounded konsisten (bottom nav,
  header, Pengaturan, composer, rekaman, empty state, status).
  Aktif aksen emas SemiBold, nonaktif chrome Medium. Emoji sebagai
  ikon UI dilarang (termasuk ✨/💬 di tombol).
- Label nav 11sp letter-spacing 0.4sp; kapsul aktif bottom nav
  membungkus ikon+label utuh dengan margin aman dari tepi.
- Empty state: ikon besar lingkaran kaca + judul + subjudul +
  tombol aksi berfungsi.
- Bar rekaman mengikuti tema kaca/emas; merah hanya titik rekam.

## Code80 — pelajaran screenshot Vivo 1 Jan 2027
- Shadow elevation besar di permukaan tembus cahaya (kaca/bubble/composer)
  menembus permukaan dan tampil sebagai panel persegi bergeser di dalam
  kartu. Aturan: permukaan translucent shadowElevation <= 3dp / shadow <= 8dp,
  brush kaca alpha >= 0.80.
- Kapsul/chip/tombol: kata aksi softWrap=false + maxLines=1; teks status
  ellipsis. Kata tidak pernah patah ("Deta/il").
- Divider grup inset dua sisi; kartu satu permukaan, kolom fillMaxWidth.
- Run chat: heartbeat + watchdog 15 menit; run basi/restart = Terhenti
  jujur + tombol Ulangi, header kembali Siap.
- Pesan sedikit ter-anchor bawah dekat composer, bukan void setengah layar.

## Code82 — token kaca datar + divider (screenshot Vivo 09.29-09.31)
- Brush kaca hampir datar alpha 0.96/0.94/0.93 satu warna surface.
  Gradasi curam + variant krem = garis putih horizontal melintasi
  kartu/composer/bottom nav dan kartu atas putih bawah krem pekat.
  Border highlight putih maks alpha 0.22; shadow permukaan kaca
  maks 2dp; permukaan composer/nav/header alpha >= 0.94.
- Divider grup: 0.5dp, outlineVariant alpha 0.28, inset sejajar
  teks (68dp berikon), inset kanan 16dp. Chevron alpha 0.75.
  Baris grup min-height seragam 64dp, kartu padding vertikal 6dp
  agar ubin ikon baris terakhir tidak kepotong tepi.
- Chat anchor atas; auto-scroll menangani riwayat panjang.
  Anchor bawah hanya memindah void ke atas saat sedikit pesan.
- Pemisah waktu tidak memisah pasangan tanya-jawab run lanjut.
- Aksi bubble assistant terakhir sembunyi selama run aktif,
  termasuk pesan tersimpan saat tool berjalan.
- Info progres/putaran satu sumber: kapsul status saja.
