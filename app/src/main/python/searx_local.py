"""Server pencarian lokal Hermes, API kompatibel SearXNG JSON.

Subset terdekat SearXNG (AGPL-3.0 upstream TIDAK disalin): stdlib
saja, agregasi DuckDuckGo HTML + Bing HTML, GET /search?q=&format=json
-> {"results":[{title,url,content,engine}]}. Jalan di Chaquopy.
"""
import html as _html
import json
import re
import threading
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

_server = None
_thread = None
PORT = 8888

def _fetch(url):
    req = urllib.request.Request(url, headers={
        "User-Agent": "Mozilla/5.0 (Linux; Android) Hermes/SearxLocal"})
    with urllib.request.urlopen(req, timeout=15) as r:
        return r.read().decode("utf-8", "ignore")

def _strip(s):
    return _html.unescape(re.sub(r"<[^>]+>", "", s)).strip()

def _ddg(q):
    out = []
    page = _fetch("https://lite.duckduckgo.com/lite/?q=" +
                  urllib.parse.quote(q))
    for href, title in re.findall(
            r"<a[^>]+href='([^']+)'[^>]*class='result-link'[^>]*>(.*?)</a>",
            page, re.S) or re.findall(
            r'class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>',
            page, re.S):
        m = re.search(r"[?&]uddg=([^&]+)", href)
        if m:
            href = urllib.parse.unquote(m.group(1))
        elif href.startswith("//"):
            href = "https:" + href
        if href.startswith("http"):
            out.append({"title": _strip(title), "url": href,
                        "content": "", "engine": "duckduckgo"})
    return out[:10]

def _bing(q):
    out = []
    page = _fetch("https://www.bing.com/search?q=" +
                  urllib.parse.quote(q))
    for href, title in re.findall(
            r'<a[^>]+href="(https?://[^"]+)"[^>]*><h2[^>]*>(.*?)</h2>',
            page, re.S):
        out.append({"title": _strip(title), "url": _html.unescape(href),
                    "content": "", "engine": "bing"})
    return out[:10]

def search(q):
    results, errors = [], []
    for fn in (_ddg, _bing):
        try:
            results += fn(q)
        except Exception as e:  # mesin gagal dilaporkan, bukan karangan
            errors.append("%s: %s" % (fn.__name__, e))
    seen, uniq = set(), []
    for r in results:
        if r["url"] not in seen:
            seen.add(r["url"]); uniq.append(r)
    return {"query": q, "results": uniq[:15], "errors": errors,
            "engine": "hermes-searx-subset"}

class _H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass
    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        if u.path not in ("/search", "/healthz"):
            self.send_response(404); self.end_headers(); return
        if u.path == "/healthz":
            body = b'{"ok":true,"engine":"hermes-searx-subset"}'
        else:
            q = urllib.parse.parse_qs(u.query).get("q", [""])[0]
            body = json.dumps(search(q)).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers(); self.wfile.write(body)

def start():
    global _server, _thread
    if _server is not None:
        return json.dumps({"ok": True, "status": "sudah jalan",
                           "url": "http://127.0.0.1:%d" % PORT})
    _server = ThreadingHTTPServer(("127.0.0.1", PORT), _H)
    _thread = threading.Thread(target=_server.serve_forever, daemon=True)
    _thread.start()
    return json.dumps({"ok": True, "status": "jalan",
                       "url": "http://127.0.0.1:%d" % PORT})

def stop():
    global _server, _thread
    if _server is None:
        return json.dumps({"ok": True, "status": "sudah mati"})
    _server.shutdown(); _server.server_close()
    _server = None; _thread = None
    return json.dumps({"ok": True, "status": "mati"})

def status():
    return json.dumps({"ok": _server is not None,
                       "status": "jalan" if _server else "mati",
                       "url": "http://127.0.0.1:%d" % PORT})
