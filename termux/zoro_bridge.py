#!/usr/bin/env python3
"""Jembatan Zoro <-> Hermes Compose (server Termux, satu file).

Jalan di Vivo Y27s:  python zoro_bridge.py
Env: BRIDGE_PORT (default 8765), BRIDGE_TOKEN (wajib sama dengan token
di Hermes > Agent Hub > Jembatan Zoro), ZORO_FORWARD_CMD (opsional:
perintah shell yang menerima JSON pesan di stdin, mis. ssh ke gateway
Zoro; sukses = gateway terbukti tersambung).
Antrean file: ~/.hermes-bridge/{outbox,inbox}.jsonl
Balasan real-time: GET /events (SSE, header X-Bridge-Token,
?since=<ms> untuk replay) mendorong balasan baru seketika.
Balasan Zoro: POST /replies {"text": "..."} (header X-Bridge-Token),
mis. via SSH: curl -H "X-Bridge-Token: $BRIDGE_TOKEN" \
  -d '{"text":"siap"}' http://127.0.0.1:8765/replies
Hanya bind 127.0.0.1. Tanpa token env, server menolak jalan.
"""
import json, os, queue, resource, subprocess, threading, time, uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs
from pathlib import Path

PORT = int(os.environ.get("BRIDGE_PORT", "8765"))
TOKEN = os.environ.get("BRIDGE_TOKEN", "")
FORWARD = os.environ.get("ZORO_FORWARD_CMD", "")
DIR = Path.home() / ".hermes-bridge"
DIR.mkdir(parents=True, exist_ok=True)
OUT, IN = DIR / "outbox.jsonl", DIR / "inbox.jsonl"
gateway_ok = False
_subs = []          # antrean SSE per pelanggan Hermes
_subs_lock = threading.Lock()

def publish(msg):
    with _subs_lock:
        subs = list(_subs)
    for q in subs:
        try: q.put_nowait(msg)
        except queue.Full: pass

# Sandbox spek HP (Vivo Y27s): 1 GB/job, CPU 10 dtk, timeout 20 dtk.
def _limits():
    resource.setrlimit(resource.RLIMIT_AS, (1024**3, 1024**3))
    resource.setrlimit(resource.RLIMIT_CPU, (10, 10))

def append(path, obj):
    with path.open("a", encoding="utf-8") as f:
        f.write(json.dumps(obj, ensure_ascii=False) + "\n")

def read(path):
    if not path.exists():
        return []
    out = []
    for line in path.read_text(encoding="utf-8").splitlines():
        try:
            out.append(json.loads(line))
        except json.JSONDecodeError:
            pass
    return out[-200:]

class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def reply(self, code, obj):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def authed(self):
        return TOKEN and self.headers.get("X-Bridge-Token") == TOKEN

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path == "/events":
            if not self.authed():
                return self.reply(401, {"error": "token salah/kosong"})
            since = int(parse_qs(parsed.query).get("since", ["0"])[0] or 0)
            q = queue.Queue(maxsize=100)
            with _subs_lock: _subs.append(q)
            try:
                self.send_response(200)
                self.send_header("Content-Type", "text/event-stream")
                self.send_header("Cache-Control", "no-cache")
                self.end_headers()
                def send(msg):
                    self.wfile.write(("id: %s\nevent: message\ndata: %s\n\n"
                        % (msg["id"], json.dumps(msg, ensure_ascii=False))).encode())
                    self.wfile.flush()
                for m in sorted(read(OUT) + read(IN), key=lambda m: m.get("at", 0)):
                    if m.get("at", 0) > since: send(m)
                while True:
                    try: send(q.get(timeout=15))
                    except queue.Empty:
                        self.wfile.write(b": ping\n\n"); self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError):
                pass
            finally:
                with _subs_lock:
                    if q in _subs: _subs.remove(q)
            return
        if self.path == "/health":
            queued = sum(1 for m in read(OUT) if m.get("status") == "queued")
            return self.reply(200, {"ok": True, "queued": queued,
                "gateway_connected": gateway_ok,
                "detail": "antrean lokal" if not gateway_ok else "gateway ok"})
        if self.path == "/messages":
            if not self.authed():
                return self.reply(401, {"error": "token salah/kosong"})
            msgs = sorted(read(OUT) + read(IN), key=lambda m: m.get("at", 0))
            return self.reply(200, {"messages": msgs})
        self.reply(404, {"error": "tidak ada"})

    def do_POST(self):
        global gateway_ok
        if not self.authed():
            return self.reply(401, {"error": "token salah/kosong"})
        try:
            data = json.loads(self.rfile.read(
                int(self.headers.get("Content-Length", 0))) or b"{}")
        except json.JSONDecodeError:
            return self.reply(400, {"error": "json rusak"})
        text = str(data.get("text", "")).strip()[:8000]
        if not text:
            return self.reply(400, {"error": "text kosong"})
        now = int(time.time() * 1000)
        if self.path == "/messages":
            msg = {"id": uuid.uuid4().hex, "direction": "ke_zoro",
                   "text": text, "at": now, "status": "queued"}
            if FORWARD:
                try:
                    r = subprocess.run(FORWARD, shell=True, timeout=20,
                        input=json.dumps(msg).encode(), check=True,
                        capture_output=True, preexec_fn=_limits)
                    msg["forward_output"] = r.stdout.decode(
                        errors="replace")[:65536]
                    msg["status"] = "forwarded"
                    gateway_ok = True
                except Exception:
                    gateway_ok = False
            append(OUT, msg); publish(msg)
            return self.reply(200, {"id": msg["id"], "status": msg["status"],
                "gateway_connected": gateway_ok})
        if self.path == "/replies":
            msg = {"id": uuid.uuid4().hex, "direction": "dari_zoro",
                   "text": text, "at": now, "status": "received"}
            append(IN, msg); publish(msg)
            gateway_ok = True
            return self.reply(200, {"id": msg["id"], "status": "received"})
        self.reply(404, {"error": "tidak ada"})

if __name__ == "__main__":
    if not TOKEN:
        raise SystemExit("BRIDGE_TOKEN wajib diisi (sama dengan di Hermes).")
    print(f"jembatan jalan di 127.0.0.1:{PORT}, antrean {DIR}")
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
