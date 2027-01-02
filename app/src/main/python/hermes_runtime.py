"""Runtime Python tertanam Hermes (Chaquopy CPython 3.12).

Dipanggil dari Kotlin. Semua fungsi mengembalikan string JSON agar
kontrak Kotlin<->Python stabil. Eksekusi kode asing TIDAK dianggap
sandbox keamanan penuh: izin user (PermissionGate) di Kotlin adalah
gerbangnya; di sini ada batas waktu (trace deadline), batas output,
folder kerja sandbox, dan blokir modul paling berbahaya.
"""
import ast
import builtins
import io
import json
import os
import sys
import time
import traceback

_BLOCKED = {
    "subprocess", "socket", "ctypes", "multiprocessing",
    "pty", "commands", "telnetlib", "ftplib",
}
_real_import = builtins.__import__


def _guarded_import(name, globals=None, locals=None, fromlist=(), level=0):
    root = name.split(".")[0]
    if root in _BLOCKED:
        raise ImportError(
            "Modul '%s' diblokir di Python tertanam Hermes. "
            "Pakai tool Hermes/backend untuk jaringan/proses." % root)
    return _real_import(name, globals, locals, fromlist, level)


def version_info():
    return json.dumps({
        "python": sys.version.split()[0],
        "implementation": sys.implementation.name,
        "platform": sys.platform,
    })


def compile_code(code):
    try:
        compile(code, "<hermes>", "exec")
        return json.dumps({"ok": True, "error": ""})
    except SyntaxError as e:
        return json.dumps({"ok": False,
                           "error": "SyntaxError baris %s: %s" % (e.lineno, e.msg)})


def analyze_code(code):
    try:
        tree = ast.parse(code)
    except SyntaxError as e:
        return json.dumps({"ok": False,
                           "error": "SyntaxError baris %s: %s" % (e.lineno, e.msg)})
    imports, functions, classes = [], [], []
    calls = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            imports += [a.name for a in node.names]
        elif isinstance(node, ast.ImportFrom):
            imports.append(node.module or "")
        elif isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
            functions.append(node.name)
        elif isinstance(node, ast.ClassDef):
            classes.append(node.name)
        elif isinstance(node, ast.Call):
            f = node.func
            if isinstance(f, ast.Name):
                calls.add(f.id)
            elif isinstance(f, ast.Attribute):
                calls.add(f.attr)
    risky = sorted(c for c in calls if c in
                   {"eval", "exec", "open", "system", "popen", "remove",
                    "unlink", "rmtree", "urlopen", "request"})
    return json.dumps({
        "ok": True, "lines": code.count("\n") + 1,
        "imports": sorted(set(imports)), "functions": functions,
        "classes": classes, "risky_calls": risky,
        "blocked_imports": sorted(set(i.split(".")[0] for i in imports) & _BLOCKED),
    })


class _Capped(io.StringIO):
    def __init__(self, cap):
        super().__init__()
        self.cap = cap
        self.truncated = False

    def write(self, s):
        if self.tell() >= self.cap:
            self.truncated = True
            return len(s)
        room = self.cap - self.tell()
        if len(s) > room:
            super().write(s[:room])
            self.truncated = True
            return len(s)
        return super().write(s)


_SESSION = {}

def reset_session():
    _SESSION.clear()
    return json.dumps({"ok": True, "session_vars": 0})

def preview_code(code):
    a = json.loads(analyze_code(code))
    if not a.get("ok"):
        return json.dumps(a)
    a["impact"] = {
        "file": bool(set(a["risky_calls"]) & {"open", "remove", "unlink", "rmtree"}),
        "network": bool(set(a["risky_calls"]) & {"urlopen", "request"}) or
                   bool(set(i.split(".")[0] for i in a["imports"]) &
                        {"urllib", "http", "requests", "socket"}),
        "exec": bool(set(a["risky_calls"]) & {"eval", "exec", "system", "popen"}),
        "blocked": a["blocked_imports"],
    }
    return json.dumps(a)

def _run(code, workdir, max_seconds, max_output, filename="<hermes>", session=False, stdin_text=""):
    os.makedirs(workdir, exist_ok=True)
    out, err = _Capped(max_output), _Capped(max_output)
    deadline = time.monotonic() + max(1, min(int(max_seconds), 600))
    counter = [0]

    def tracer(frame, event, arg):
        counter[0] += 1
        if counter[0] % 2000 == 0 and time.monotonic() > deadline:
            raise TimeoutError(
                "Python dihentikan: batas %d detik tercapai." % max_seconds)
        return tracer

    old_out, old_err, old_cwd = sys.stdout, sys.stderr, os.getcwd()
    old_in = sys.stdin
    old_import = builtins.__import__
    started = time.monotonic()
    error = ""
    try:
        sys.stdout, sys.stderr = out, err
        sys.stdin = io.StringIO(stdin_text or "")
        builtins.__import__ = _guarded_import
        os.chdir(workdir)
        if workdir not in sys.path:
            sys.path.insert(0, workdir)
        if session:
            g = _SESSION
            # Code89: pulihkan snapshot variabel primitif sesi lalu
            snap = os.path.join(workdir, ".python-session.json")
            if not any(not k.startswith("__") for k in g) and os.path.isfile(snap):
                try:
                    with open(snap, encoding="utf-8") as fh:
                        for k, v in json.load(fh).items():
                            if isinstance(v, (str, int, float, bool, list, dict)) or v is None:
                                g[k] = v
                except Exception:
                    pass
            # Gateway info bahasa tertanam (baca saja, berizin di Kotlin)
            g.setdefault("hermes_gateway", {
                "kotlin": "UI/notifikasi via PermissionGate",
                "rust": "antrean/keamanan JNI",
                "go": "jadwal/jaringan/CRDT",
                "js": "Rhino sandbox", "sql": "SQLite sandbox",
                "python": "CPython tertanam sesi persisten"})
            g.setdefault("__name__", "__main__")
            g["__file__"] = os.path.join(workdir, filename)
        else:
            g = {"__name__": "__main__", "__file__": os.path.join(workdir, filename)}
        sys.settrace(tracer)
        try:
            exec(compile(code, filename, "exec"), g)
        finally:
            sys.settrace(None)
    except BaseException as e:  # noqa: BLE001 - laporkan ke user
        if isinstance(e, (KeyboardInterrupt, SystemExit)) and \
                str(getattr(e, "code", "")) in ("", "0", "None"):
            error = ""
        else:
            error = "".join(traceback.format_exception_only(type(e), e)).strip()
    finally:
        sys.stdout, sys.stderr = old_out, old_err
        sys.stdin = old_in
        builtins.__import__ = old_import
        try:
            os.chdir(old_cwd)
        except Exception:
            pass
    if session:
        try:
            snap_data = {k: v for k, v in _SESSION.items()
                         if not k.startswith("__") and
                         isinstance(v, (str, int, float, bool, list, dict, type(None)))}
            with open(os.path.join(workdir, ".python-session.json"),
                      "w", encoding="utf-8") as fh:
                json.dump(snap_data, fh, ensure_ascii=False)
        except Exception:
            pass
    return json.dumps({
        "ok": not error,
        "stdout": out.getvalue(), "stderr": err.getvalue(),
        "error": error,
        "truncated": bool(out.truncated or err.truncated),
        "duration_ms": int((time.monotonic() - started) * 1000),
        "python": sys.version.split()[0],
        "session_vars": len([k for k in _SESSION if not k.startswith("__")]),
    })


def run_code(code, workdir, max_seconds=15, max_output=16000, session=1, stdin_text=""):
    return _run(code, workdir, max_seconds, max_output, session=bool(session), stdin_text=stdin_text)


def run_file(path, workdir, max_seconds=15, max_output=16000):
    # path wajib di dalam workdir (dicek juga di Kotlin).
    real = os.path.realpath(path)
    root = os.path.realpath(workdir)
    if not (real == root or real.startswith(root + os.sep)):
        return json.dumps({"ok": False, "stdout": "", "stderr": "",
                           "error": "File di luar sandbox ditolak.",
                           "truncated": False, "duration_ms": 0})
    with open(real, "r", encoding="utf-8", errors="replace") as f:
        code = f.read(512_000)
    return _run(code, os.path.dirname(real) or root, max_seconds,
                max_output, filename=os.path.basename(real))


def call_tool(entry_file, function_name, args_json, workdir,
              max_seconds=15, max_output=16000):
    """Panggil fungsi tool dinamis terdaftar: fn(args: dict) -> str/dict."""
    real = os.path.realpath(entry_file)
    root = os.path.realpath(workdir)
    if not real.startswith(root + os.sep):
        return json.dumps({"ok": False, "stdout": "", "stderr": "",
                           "error": "Entry tool di luar sandbox ditolak.",
                           "truncated": False, "duration_ms": 0})
    with open(real, "r", encoding="utf-8", errors="replace") as f:
        code = f.read(512_000)
    wrapper = code + (
        "\nimport json as _json\n"
        "_args = _json.loads(%r)\n"
        "_result = %s(_args)\n"
        "print(_result if isinstance(_result, str) "
        "else _json.dumps(_result, ensure_ascii=False))\n"
    ) % (args_json, function_name)
    return _run(wrapper, os.path.dirname(real), max_seconds,
                max_output, filename=os.path.basename(real))

# --- Code89 Python motor (tinjauan Nous): AST gate, anggaran preset,
# snapshot JSON bertag-tipe (bukan pickle), effect idempoten.
# Sandbox Chaquopy = pagar kebijakan+anggaran, BUKAN isolasi keras.
import ast as _ast
import hashlib as _hashlib
import sqlite3 as _sqlite3

BUDGET_PRESETS = {
    "minim": {"ram_mb": 96, "opcodes": 300_000, "wall_s": 2,
              "output": 16_384},
    "sedang": {"ram_mb": 192, "opcodes": 1_500_000, "wall_s": 5,
               "output": 65_536},
    "max": {"ram_mb": 384, "opcodes": 6_000_000, "wall_s": 15,
            "output": 262_144},
    "ultra": {"ram_mb": 640, "opcodes": 20_000_000, "wall_s": 30,
              "output": 1_048_576},
}
BAD_NAMES = {"open", "eval", "exec", "compile", "__import__",
             "input", "globals", "locals", "vars", "getattr",
             "setattr", "delattr"}
BAD_ATTR = {"__class__", "__dict__", "__globals__", "__subclasses__",
            "__builtins__", "__code__", "__closure__"}
ALLOWED_IMPORTS = {"math", "json", "re", "datetime", "collections",
                   "itertools", "statistics", "random", "string",
                   "textwrap", "decimal", "fractions"}


def ast_gate(code):
    """Return (ok, alasan). Tolak open/import liar/dunder berbahaya."""
    try:
        tree = _ast.parse(code)
    except SyntaxError as e:
        return False, "sintaks: %s" % e
    for node in _ast.walk(tree):
        if isinstance(node, (_ast.Import, _ast.ImportFrom)):
            names = [a.name.split(".")[0] for a in node.names] \
                if isinstance(node, _ast.Import) else \
                [(node.module or "").split(".")[0]]
            for n in names:
                if n not in ALLOWED_IMPORTS:
                    return False, "import tidak diizinkan: %s" % n
        if isinstance(node, _ast.Name) and node.id in BAD_NAMES:
            return False, "nama terlarang: %s" % node.id
        if isinstance(node, _ast.Attribute) and node.attr in BAD_ATTR:
            return False, "atribut terlarang: %s" % node.attr
    return True, "ok"


def _tag(v):
    if v is None or isinstance(v, (bool, int, float, str)):
        return {"t": type(v).__name__, "v": v}
    if isinstance(v, (list, tuple)):
        return {"t": "list", "v": [_tag(x) for x in v]}
    if isinstance(v, dict):
        return {"t": "dict",
                "v": {str(k): _tag(x) for k, x in v.items()}}
    return None  # handle/socket/generator/lambda tidak dipulihkan


def _untag(o):
    t, v = o["t"], o["v"]
    if t == "list":
        return [_untag(x) for x in v]
    if t == "dict":
        return {k: _untag(x) for k, x in v.items()}
    return v


def snapshot_namespace(ns, generation=1):
    items = {}
    for k, v in list(ns.items())[:500]:
        if k.startswith("__"):
            continue
        tagged = _tag(v)
        if tagged is not None:
            items[k] = tagged
    body = json.dumps({"generation": generation, "items": items},
                      sort_keys=True)
    return json.dumps({"sha256": _hashlib.sha256(
        body.encode()).hexdigest(), "body": body})


def restore_namespace(payload, ns):
    outer = json.loads(payload)
    body = outer["body"]
    if _hashlib.sha256(body.encode()).hexdigest() != outer["sha256"]:
        raise ValueError("snapshot rusak, dikarantina")
    data = json.loads(body)
    for k, tagged in data["items"].items():
        ns[k] = _untag(tagged)
    return data["generation"]


class EffectLedger:
    """Effect idempoten (job, step, key): klaim dobel ditolak."""

    def __init__(self, path):
        self.db = _sqlite3.connect(path)
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.execute("PRAGMA synchronous=FULL")
        self.db.execute(
            "CREATE TABLE IF NOT EXISTS effect("
            "job TEXT, step TEXT, key TEXT, "
            "PRIMARY KEY(job, step, key))")
        self.db.commit()

    def claim(self, job, step, key):
        try:
            self.db.execute("INSERT INTO effect VALUES(?,?,?)",
                            (job, step, key))
            self.db.commit()
            return True
        except _sqlite3.IntegrityError:
            return False
