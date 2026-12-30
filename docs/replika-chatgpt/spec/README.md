# Folder Spesifikasi

Spesifikasi perilaku ditulis DARI evidence, bukan dari kode pihak lain.
Satu perilaku = satu file `spec/PERILAKU-XXX-nama.md`.

## Format baku (salin persis struktur ini)

PERILAKU: (nama perilaku)
SUMBER  : (evidence apa, tanggal, label observed/derived)
PEMICU  : (aksi pengguna / kondisi pemicu)
RESPONS : (respons yang terlihat + batas waktu bila ada)
GAGAL   : (keadaan gagal dan perilaku yang diharapkan)
UJI     : (cara membuktikan di Hermes: langkah manual di perangkat / uji otomatis)

## Aturan

- Tanpa menyebut kode atau internal pihak lain.
- Setiap perilaku dapat: masuk antrean fase, ditunda, atau ditolak — dengan
  alasan tertulis. Yang ditolak tetap disimpan agar tidak diobservasi ulang.
- Matriks paritas (Hermes vs target) menyusul di Fase 2.
