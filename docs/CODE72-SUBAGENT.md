# Hermes code72 subagent penuh

Tool subagent_full: maks 4 agen model paralel, konteks system terpisah per peran riset/coding/browser, rem 1200 token/agen, PermissionGate HIGH, checkpoint durable mulai/selesai, hasil lapor agen utama. Browser live tetap butuh backend Playwright hidup; subagent tidak mengklaim live tanpa bukti URL.

Browser live: APK POST /browser/run + Bearer upin_secret ke bridge 127.0.0.1:8766 via SSH forward. Backend terverifikasi live 31 Des 2026: health playwright=true, POST /browser/run example.com HTTP 200, title Example Domain, screenshot 81402 byte. HP tetap butuh SSH forward + secret sama.
