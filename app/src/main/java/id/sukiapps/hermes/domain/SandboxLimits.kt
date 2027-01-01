package id.sukiapps.hermes.domain
/** code72: batas permanen satu sumber, durable di source + dokumentasi. */
object SandboxLimits {
 const val TOOL_ROUNDS=500; const val BACKEND_TOOLS=100
 const val CPU_SECONDS=600; const val TIMEOUT_SECONDS=1800
 const val DISPLAY_CHARS=200_000; const val RESULT_FILE_MB=100
 const val RESULT_FILE_BYTES=100L*1024*1024; const val MEMORY_MB=1024
 const val TEXT="Sandbox code72: putaran tool 500, backend tool 100, CPU 10 menit, timeout 30 menit, tampil file 200.000 karakter, hasil file maks 100 MB, checkpoint durable lanjut otomatis."
 fun checkpoint(round:Int,evidence:Int)="checkpoint putaran $round/$TOOL_ROUNDS · bukti $evidence · lanjut otomatis dari sini bila putus"
}
