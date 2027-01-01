# Code85 v21.11 — Sandbox advanced 7 lapis
1. Gerbang kebijakan: rencana terstruktur ShellEngine + SandboxEngine.policy
   + risiko Rust + PermissionGate pratinjau + audit tool-history.
2. Ruang kerja per tugas: sandbox/tasks/<id> terisolasi, panen artefak,
   checkpoint/rollback membersihkan.
3. Runtime per bahasa: shell timeout/output, Python sesi+batas waktu/output
   + modul terblokir, JS sesi+batas instruksi, SQL satu query. Sesi =
   checkpoint variabel (Python/JS/shell cwd-env) + reset.
4. Jaringan default mati di shell/Python; buka hanya tool resmi per tujuan
   + izin + audit, lalu tutup (tidak ada jaringan bebas).
5. Artefak: ringkasan + file sandbox + sha256.
6. Observability per eksekusi, checkpoint sebelum tugas berisiko,
   rollback satu ketuk, kill switch semua proses latar.
7. Jembatan backend: kontrak job antrean Lab + hash payload, status
   QUEUED_BACKEND_BELUM_HIDUP — backend compiler/build/model besar belum
   hidup, tidak diklaim.
Batas jujur: isolasi proses Android bukan VM; memori Python tidak dibatasi
keras per proses; backend eksternal belum terdeploy.
