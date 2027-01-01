# Hermes code71 durable
versionCode 71, versionName 20.7, applicationId id.sukiapps.hermes.
Putaran tool 500, backend 100, CPU 600s, timeout 1800s, tampil 200000, hasil 100MB.
Tool: shell_run allowlist, js_run Rhino sandbox, sql_run SQLite sandbox,
subagent_parallel/a2a_fanout maks 8 Python paralel, checkpoint_save/resume
filesDir/hermes-runtime/checkpoint.json atomic rename survive reboot/update
dan ikut backup full, observability_status audit.jsonl, browser_verify,
self_upgrade existing, Manus/A2A existing.
Permanen: source di repo, batas satu sumber SandboxLimits, signing persisten
di luar git, data Room/prefs/filesDir tidak diubah struktur.
Jujur: Playwright backend harus hidup terpisah; Python Chaquopy in-process
dengan guard HIGH untuk java/android/chaquo, bukan proses terpisah penuh;
shell allowlist bukan shell bebas; JS Rhino tanpa Java/file/jaringan.

Notifikasi activity chat code71: prompt/tool/selesai/error/kartu persetujuan, approval HIGH, tap buka Hermes, activity.jsonl durable filesDir.
Nada notifikasi hermes_premium.wav original hasil sintesis sendiri, gaya premium, bukan file Apple.
