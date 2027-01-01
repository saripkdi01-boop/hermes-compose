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

def _run(code, workdir, max_seconds, max_output, filename="<hermes>", session=False):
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
    old_import = builtins.__import__
    started = time.monotonic()
    error = ""
    try:
        sys.stdout, sys.stderr = out, err
        builtins.__import__ = _guarded_import
        os.chdir(workdir)
        if workdir not in sys.path:
            sys.path.insert(0, workdir)
        if session:
            g = _SESSION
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
        builtins.__import__ = old_import
        try:
            os.chdir(old_cwd)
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


def run_code(code, workdir, max_seconds=15, max_output=16000, session=1):
    return _run(code, workdir, max_seconds, max_output, session=bool(session))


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
