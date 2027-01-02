package id.sukiapps.hermes.data.runtime

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import kotlin.concurrent.thread

/**
 * Code87: Python proses terpisah Android (process=":python").
 * Crash/hang Python tidak membunuh proses utama/antrean durable.
 * Kontrak file: intent extras code_path + result_path; hasil JSON
 * ditulis atomik ke result_path. Tetap lewat PermissionGate di
 * pemanggil sebelum service dimulai.
 */
class PythonIsolatedService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val codePath = intent?.getStringExtra("code_path")
        val resultPath = intent?.getStringExtra("result_path")
        val maxSeconds = intent?.getIntExtra("max_seconds", 15) ?: 15
        thread(name = "hermes-python-isolated") {
            val result = runCatching {
                if (!Python.isStarted()) Python.start(AndroidPlatform(this))
                val code = File(codePath!!).readText()
                val sandbox = File(filesDir, "hermes-runtime/sandbox")
                    .apply { mkdirs() }
                val py = Python.getInstance().getModule("hermes_runtime")
                py.callAttr(
                    "run_code", code, sandbox.absolutePath,
                    maxSeconds.coerceIn(1, 600), 2_000_000, 0
                ).toString()
            }.getOrElse { "Python terisolasi gagal: ${it.message}" }
            runCatching {
                val out = File(resultPath!!)
                val tmp = File(out.parentFile, out.name + ".tmp")
                tmp.writeText(result)
                if (!tmp.renameTo(out)) out.writeText(result)
            }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }
}
