# Folder Evidence

Setiap observasi REA disimpan di subfolder bertanggal: `evidence/YYYY-MM-DD/`.
Isi tiap observasi: file JSON Evidence utuh + tangkapan layar + satu catatan
`CATATAN.md` berisi label (observed/derived/inferred), keterbatasan, dan daftar
unknowns.

## Template CATATAN.md

SUMBER   : (perintah REA + target + tanggal)
LABEL    : observed | derived | inferred
TERLIHAT : (apa yang diamati, kalimat perilaku, tanpa menyebut kode pihak lain)
BATAS    : (apa yang TIDAK terlihat / tidak bisa disimpulkan)
UNKNOWN  : (daftar pertanyaan terbuka)

## Aturan

- Satu perilaku = satu catatan. Jangan campur.
- File mentah REA tidak diubah; interpretasi hanya di CATATAN.md dan spec/.
- inferred tidak boleh menjadi syarat fitur.
