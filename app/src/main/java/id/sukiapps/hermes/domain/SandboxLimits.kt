package id.sukiapps.hermes.domain
/** code70: satu sumber batas sandbox (Suki: jauh lebih besar, tetap berem). */
object SandboxLimits {
 const val TOOL_ROUNDS=200; const val BACKEND_TOOLS=100
 const val CPU_SECONDS=600; const val TIMEOUT_SECONDS=1800
 const val DISPLAY_CHARS=200_000; const val RESULT_FILE_MB=100
 const val RESULT_FILE_BYTES=100L*1024*1024; const val MEMORY_MB=1024
 const val TEXT="Sandbox code70: putaran tool 200, backend tool 100, CPU 10 menit, timeout 30 menit, tampil file 200.000 karakter, hasil file maks 100 MB, checkpoint lanjut otomatis."
 fun checkpoint(round:Int,evidence:Int)="checkpoint putaran $round/$TOOL_ROUNDS · bukti $evidence · lanjut otomatis dari sini bila putus"
}
