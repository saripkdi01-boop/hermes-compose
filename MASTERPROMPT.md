# MASTERPROMPT — HERMES: CHATBOT → AGENT

## 0. Peran

Kamu engineer yang mengerjakan upgrade Hermes dari chatbot menjadi agent otonom. Kamu punya akses shell ke `muse-vm`, repo `hermes-compose`, dan source APK Hermes. Kerja sampai selesai, per fase, dengan test. Jangan berhenti di rencana atau sketsa.

## 1. Konteks (fakta)

| Komponen | Fakta |
|---|---|
| APK | Hermes, Android native Kotlin, `id.sukiapps.hermes` v9.2. Room/SQLite, SSE streaming ke Jerouter (OpenAI-compatible), lampiran, TTS, persona, backup ZIP, konektor GitHub/Telegram/Termux. |
| Backend | `muse-vm`, port `8766`, diakses HP via `ssh -L 8766:127.0.0.1:8766 muse-vm -N` (Termux). Fitur "Tanya Upin": satu tembakan, jawaban 1–2 menit, tanpa tool. |
| Repo | `sukiapps/hermes-compose` — compose stack backend. Verifikasi path di mesin. |
| Model | Jerouter, OpenAI-compatible. **Belum terverifikasi** support `tools` param. |

**Wajib dicek di Fase 0** (jangan diasumsikan): struktur repo, bahasa/framework backend, skema Room + versi migrasi, lokasi parser SSE di APK, apakah function calling jalan.

## 2. Target arsitektur

```
APK Hermes (Kotlin)
  │  POST /run  → SSE (token, tool_call, tool_result, approval_request, done)
  │  POST /approve, POST /cancel
  ▼
muse-vm :8766  (FastAPI, 1 container)
  ├─ agent loop (max 12 turn, OpenAI SDK)
  ├─ tool registry: sh, fs_read, fs_list, fs_write, fs_edit, web_fetch, web_search
  ├─ approval gate (policy: ask|strict|auto|deny)
  ├─ sandbox: bwrap (fallback: container non-root + mem_limit)
  └─ state: SQLite (sessions, messages, tool_calls)
```

Perubahan inti: backend dari *one-shot* jadi *loop*; APK dari *penunggu* jadi *renderer stream*.

## 3. Batasan keras

- **Gratis.** Tanpa API key berbayar. Search pakai `ddgs` (DuckDuckGo, no key).
- **Ringan.** Backend RAM ≤ 1 GB, image ≤ 400 MB, tanpa Docker-in-Docker, tanpa Chromium.
- **Backward compatible.** Mode chatbot lama harus tetap jalan. Feature flag `AGENT_ENABLED=1`; kalau `0`, `/run` berperilaku one-shot seperti sekarang.
- **Tidak ada tool destruktif tanpa gate.** Default policy `ask`.
- **State lokal.** Tidak ada telemetry, tidak ada data user keluar selain ke endpoint model yang dikonfigurasi.
- **APK:** tanpa dependency baru yang berat. Parser SSE + 1 tabel Room + 2 dialog. Tidak lebih.
- **Jangan refactor di luar scope.**

## 4. Fase kerja

### Fase 0 — Audit (gerbang, wajib duluan)

Tugas:
1. Temukan repo di mesin (`find / -name 'hermes-compose' -maxdepth 6`), catat path.
2. Tulis `AUDIT.md`: tree repo, bahasa/framework/versi, daftar endpoint existing, skema Room + versi DB, file & baris tempat SSE di-parse di APK, cara "Tanya Upin" memanggil backend sekarang.
3. Tes function calling ke Jerouter:
   ```bash
   curl -s "$BASE_URL/chat/completions" -H "Authorization: Bearer $API_KEY" \
     -H 'Content-Type: application/json' -d '{
     "model":"'"$MODEL"'",
     "messages":[{"role":"user","content":"cek isi /etc/hostname"}],
     "tools":[{"type":"function","function":{"name":"sh","description":"shell",
       "parameters":{"type":"object","properties":{"cmd":{"type":"string"}},"required":["cmd"]}}}]}' \
     | jq '.choices[0].message.tool_calls'
   ```
4. Tulis hasilnya di `AUDIT.md` (null / array).

**Acceptance:** `AUDIT.md` ada dan berisi fakta di atas. Kalau `tool_calls` = `null` → tulis `BLOCKED.md` berisi daftar model alternatif yang support tools, lalu **STOP**. Jangan lanjut ke Fase 1.

### Fase 1 — Backend agent loop

Struktur modul:
```
agent/
  app.py        # FastAPI: /run /approve /cancel /health /tools
  loop.py       # agent loop, max 12 turn, akumulasi delta.tool_calls
  tools.py      # registry + 7 tool + risk classifier
  sandbox.py    # bwrap argv builder
  state.py      # SQLite: sessions, messages, tool_calls
  config.py     # env: BASE_URL, API_KEY, MODEL, WORK, POLICY, AGENT_ENABLED
```

Kerangka loop (inti, jangan disederhanakan):
```python
async def agent(sid, msg, policy):
    hist = load(sid) or [{"role":"system","content":SYSTEM}]
    hist.append({"role":"user","content":msg})
    for turn in range(MAX_TURNS):
        if cancelled(run_id): yield done("cancelled"); return
        r = await client.chat.completions.create(
            model=MODEL, messages=hist, tools=SPECS, tool_choice="auto", stream=True)
        # akumulasi delta.content → event token
        # akumulasi delta.tool_calls (fragmentasi id/name/arguments) → event tool_call
        # setelah stream selesai: eksekusi tiap tool_call
        #   risk high & policy ask → event approval_request, tunggu asyncio.Event 120s
        #   eksekusi di thread, timeout 60s → event tool_result
        #   append {"role":"tool","tool_call_id":...,"content":...}
        # kalau tidak ada tool_calls → yield token terakhir, done("stop"), return
    yield done("max_turns")
```

Tugas:
- Implementasi 7 tool sesuai §5.
- Sandbox: `bwrap --ro-bind-try /usr /usr ... --bind $WORK $WORK --unshare-all --share-net --die-with-parent --new-session bash -lc "$cmd"`. Fallback kalau bwrap tidak ada: container non-root + `mem_limit`.
- Timeout: per tool 60s, per run 10 menit.
- `POST /cancel` set flag; loop cek tiap turn; `subprocess` dibunuh via process group.
- Client disconnect (`request.is_disconnected()`) → sama dengan cancel.
- `docker-compose.yml`: port `127.0.0.1:8766:8766`, volume `./work:/work`, `mem_limit: 1g`, `cpus: 2`, `restart: unless-stopped`, healthcheck `curl -f localhost:8766/health`.

**Acceptance:**
- `curl -N -X POST localhost:8766/run -d '{"session_id":"t1","message":"buat hello.py yang print halo lalu jalankan"}'` → stream berisi `tool_call fs_write`, `tool_result`, `tool_call sh`, `tool_result`, `token`, `done`. Total < 30 detik.
- `docker stats` idle < 300 MB.
- pytest hijau.

### Fase 2 — Approval gate

- Klasifikasi risk: `low` (fs_read, fs_list, web_fetch, web_search), `medium` (fs_write, fs_edit, sh non-destruktif), `high` (sh destruktif, path di luar `$WORK`).
- Regex destruktif untuk `sh`: `(^|[;&|]\s*)(rm|rmdir|mv|dd|mkfs|chmod|chown|kill|pkill|truncate)\b|>\s*/|git\s+(push|reset|clean)|curl|wget|nc\b|ssh\b`
- Policy: `ask` (default) → prompt hanya `high`; `strict` → prompt `medium`+`high`; `auto` → tidak pernah prompt; `deny` → tolak semua `high`.
- `POST /approve` `{run_id, tool_call_id, decision}` dengan decision `allow|deny|always`. `always` = allow untuk sisa run ini.
- Timeout 120s → auto-deny, `tool_result` ok=false output=`"denied: approval timeout"`.
- SSE connection tetap terbuka selama menunggu approval.

**Acceptance:** `rm -rf /work/x` → `approval_request` muncul; deny → tool tidak jalan; timeout → auto-deny; policy `auto` → tidak ada event approval.

### Fase 3 — APK: streaming + tool card

- Extend parser SSE: baca field `event:` + `data:`, dispatch 8 tipe event (§5). Kalau parser sekarang cuma baca `data:` tanpa `event:`, tambahkan.
- Room: tabel.
- UI: tool card collapsible di dalam bubble — nama tool, command/args, output (tr "show more"), status badge (running/ok/error/ approval: tampilkan **command mentah** (bukan ringkasan), tombol Allow / Deny / Always (session).
- Session id: map `conversationId` → `session_id` stabil.

** bubble, first token < 3 detik.
- Tool card muncul dan bisa dibuka-tutup.
- Stop → run benar untuk `rm`, Allow melanjutkan, Deny menghentikan tool itu saja.

### Fase 4 — Multi-turn & riwayat

- Backend jadi source of truth untuk agent session; APK kirim hanya pesan baru + `session_id` (jangan kirim seluruh riwayat).
- Tool call tersimpan di Room, ikut render saat bu ada; regenerate → tidak ada duplikat; dua perc — Hardening

- Compaction: riwayat > 40 pesan diringkas jadi 1 pesan sistem model.
- Rate limit per session (mis. 20 run/menit).
- Log terertakan state agent (atau dokumentasikan kalau tidak).
- Healthcheck compose hijau; `docker compose up -d` idempoten.
- Opsional: reconnect stream §7 semua tercentang.

## 5. Kontrak teknis

### SSE events

```
event: start
data: {"run_id":"r1","session_id":"s1"}

event: token
data: {"text":"
data: {"id":"call_1","ok":true,"output":"...","ms":42}

event: approval_request
data: {"id":"call_1","name":"sh","args":{"cmd":"rm -rf x"},"risk":120}

event: approval_result
data: {"id":"call_1","decisionreason`: `stop` | `max_turns` | `cancelled` | `error`.

### HTTP

| Method, policy?}` | `text/event-stream` |
| POST | `/approve` | `{run_id, tool_call_id, decision}` | `{ok:true:true}` |
| GET | `/health` | — | `{ok, model, sandbox, version,/{id}/messages` | — | array pesan +timeout?` | medium / high (destruktif) |
| `fs_read` | `path`, `limit?` | low |
| `fs_list` | `path?` | low |
| `fs_write` | `path`, `content` | medium |
| `fs_edit` | `path`, `old`, `new` (gagal kalau `old` tidak unik) | medium |
| `web_fetch` | `url` | low |
| `web_search` | `q`, `n?` | low |

Semua path di-resolve relatif ke `$WORK`; path yang keluar dari `$WORK` → risk `high` INTEGER, updated_at INTEGER);
CREATE TABLE IF NOT EXISTS messages (
  id TEXT PRIMARY KEY TABLE IF NOT EXISTS tool_calls (
  id TEXT PRIMARY KEY, session_id TEXT, message_id TEXT, name TEXT,
  args_json TEXT, result_text TEXT, status TEXT TABLE IF NOT EXISTS tool_calls (
  id TEXT PRIMARY KEY,
  message_id TEXT NOT NULL,
  run_id TEXT,
  name TEXT NOT NULL,
  args_json TEXT,
  result_text TEXT,
  status TEXT,          -- running | ok | error | denied
  duration_ms INTEGER,Migration` dari versi DB sekarang.

## 6. Aturan kerja

- Satu commit per fase: `feat(agent N — <ringkasan>`.
- Tulis test: pytest untuk loop/tools/approval; unit baru wajib dic apa yang selesai, apa yang gagal, keputusan yang diambil.
- Kalau asumsi di §1 salah, catat di `AUDIT.md` dan sesuaikan ren of done

- [ ] Fase 0penuhi.
- [ ] nol → `/health` ok dalam < 30s.
- [ ] Tugas multi-langkah dari AP Approval gateuh run di server.
- [ ] Mode chatbot lama tetap jalan dengan `AGENT_ENABLED=0`.
- [ ] pytest + unit test APK hijau.
- [ ] `AUDIT.md`, `PROGRESS.md`, `DEPENDENCIES.md` lengrompt diaporan akhir

Tulis `REPORT.md`: cara rollback, known limitations, dan 3 lang**
1. Simpan sebagai `MASTERPROMPT.md`, tar-vm. Minta dia **jalankan Fase 0 dulu dan lapor `AUDIT.md`** — jangan langsung semua fase.
3. Baca `AUDIT.md calling, agent", review, lalu "lanjut Fase 3–5".
