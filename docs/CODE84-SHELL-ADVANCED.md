# Code84 v21.10 — Shell/Python/JS/SQL advanced

- Shell: pipeline terstruktur maks 6 tahap allowlist baca + tulis sandbox
  (mkdir/touch/cp/mv), builtin sesi cd/export/unset/env/history/jobs/reset,
  sesi cwd/env persisten, streaming chunk, proses latar + notifikasi +
  jobs/stop, pratinjau dampak per tahap di gerbang izin, risiko tahap dari
  Rust `shell_stage_risk` (fallback Kotlin paritas), timeout 60 dtk,
  output maks 200rb char (besar = ringkasan + file sandbox), path wajib
  di dalam sandbox, operator ;&><&&|| dan substitusi ditolak, secret
  tidak masuk env shell, tanpa root.
- Python: sesi variabel persisten antar run + reset_session, pratinjau
  dampak import/file/jaringan/exec, batas waktu nyata s.d. 600 dtk
  (sebelumnya diam-diam terpotong 30), output cap, modul jaringan/proses
  terblokir, akses Hermes hanya tool resmi/PermissionGate.
- JS: sesi scope persisten + reset, batas instruksi, riwayat.
- SQL: satu query per run, pratinjau BACA/TULIS/HAPUS, riwayat.
- Tool umum: registry runtime code84, observability tool-history.jsonl
  (durasi/status, maks 500), hasil shell besar ringkasan+file.
- Antrean code83: injeksi impor Muse ke konteks (importedClaudeContext)
  dan migrasi bertahap store ke format engine Rust (.rustdb + snapshot,
  JSON asli tetap utuh). Store lain belum dialihkan penuh — jujur antre.
