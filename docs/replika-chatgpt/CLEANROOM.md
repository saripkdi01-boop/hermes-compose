# Aturan Clean-Room — Program Replika ChatGPT untuk Hermes

Disahkan: Fase 0 · 18 Oktober 2026
Status: MENUNGGU TANDA TANGAN SUKI (balas "setuju" = sah)

## Prinsip satu kalimat

**Tiru perilaku yang teramati, bangun kode orisinal.** Tidak ada satu baris pun
kode, aset, teks, ikon, atau merek milik pihak lain yang masuk ke repo ini.

## Aturan dua ruangan

1. **Ruang observasi** hanya boleh berisi: keluaran REA (JSON Evidence,
   tangkapan layar, catatan perilaku), dan spesifikasi perilaku yang ditulis
   dari observasi. Letaknya: `docs/replika-chatgpt/evidence/`.
2. **Ruang implementasi** (seluruh kode di `app/`) hanya boleh membaca
   spesifikasi di `docs/replika-chatgpt/spec/`. Implementasi TIDAK PERNAH
   membaca keluaran dekompilasi, bundle, atau source map pihak lain secara
   langsung.
3. Yang boleh diobservasi: halaman web publik, perilaku aplikasi yang terlihat
   di layar, bundle JavaScript yang memang dikirim ke browser. Yang dilarang:
   bypass login/paywall/auth, menembus proteksi, menyalin kode/aset/teks/merek.

## Label Evidence (wajib di setiap temuan)

- `observed` — terlihat langsung dan bisa diuji ulang.
- `derived` — dihitung dari bukti observed.
- `inferred` — dugaan. TIDAK boleh menjadi syarat fitur; jadi pertanyaan terbuka.

Hanya `observed` dan `derived` yang boleh masuk spesifikasi.

## Yang tidak dikerjakan (eksplisit)

Menyalin tampilan/merek ChatGPT secara identik, mengambil prompt sistem
internal pihak lain, dan mengandalkan API tidak resmi.

---

Tanda tangan: ______________________ (Suki) · Tanggal: __________
