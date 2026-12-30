"""Runner katalog tools Hermes (D1, 14.30): eksekusi skrip .py katalog via Chaquopy.

Kontrak: run_code(code) -> JSON string {"ok": bool, "output": str, "error": str}.
- stdout+stderr ditangkap via StringIO (stdout dulu, lalu stderr bila ada).
- Tanpa argumen dinamis (kontrak v1 spek D1); tanpa akses KeyVault: modul ini
  murni Python stdlib dan tidak mengimpor apa pun dari aplikasi.

v20.2 (audit v20, P1): timeout DITEGAKKAN di dalam Python lewat sys.settrace —
tiap 256 baris kode memeriksa tenggat. Sebelumnya hanya sisi Kotlin yang
berhenti menunggu (withTimeoutOrNull) sementara thread Python terus jalan:
`while True: pass` menahan GIL selamanya sehingga semua tool Python berikutnya
ikut macet, dan sys.stdout global tetap tertukar ke buffer run yang macet.
- Batas Python (28 dtk) sengaja sedikit di bawah batas Kotlin (30 dtk) supaya
  hasil timeout kembali sebagai JSON error yang rapi dan stdout sudah pulih.
- Batas yang tetap ada (jujur): kode yang terblokir di dalam panggilan C
  (mis. sleep/socket read sangat lama) tidak memicu event baris sehingga baru
  ditinggalkan sisi Kotlin (thread tetap tertahan); kode yang mematikan tracing
  sendiri (sys.settrace(None)) juga lolos dari batas ini. Tracing membuat kode
  CPU-bound berjalan ±3× lebih lambat.
"""

import io
import json
import sys
import time

DEFAULT_TIMEOUT_S = 28.0


class _CodeTimeout(BaseException):
    """BaseException agar `except Exception` milik kode user tidak menelannya."""


def run_code(code, timeout_s=DEFAULT_TIMEOUT_S):
    out_buf = io.StringIO()
    err_buf = io.StringIO()
    old_out, old_err = sys.stdout, sys.stderr
    deadline = time.monotonic() + float(timeout_s)
    ticks = [0]

    def _trace(frame, event, arg):
        if event == "line":
            ticks[0] += 1
            if ticks[0] >= 256:
                ticks[0] = 0
                if time.monotonic() > deadline:
                    raise _CodeTimeout()
        return _trace

    sys.stdout, sys.stderr = out_buf, err_buf
    try:
        sys.settrace(_trace)
        exec(compile(code, "<tool>", "exec"), {"__name__": "__main__"})
        return json.dumps(
            {"ok": True, "output": out_buf.getvalue(), "error": err_buf.getvalue()}
        )
    except _CodeTimeout:
        return json.dumps(
            {
                "ok": False,
                "output": out_buf.getvalue(),
                "error": "TimeoutError: kode melewati batas waktu 30 detik (dihentikan)",
            }
        )
    except BaseException as e:  # noqa: BLE001 - semua error tool jadi pesan, bukan crash
        return json.dumps(
            {
                "ok": False,
                "output": out_buf.getvalue(),
                "error": "%s: %s\n%s" % (type(e).__name__, e, err_buf.getvalue()),
            }
        )
    finally:
        sys.settrace(None)
        sys.stdout, sys.stderr = old_out, old_err
