package id.sukiapps.hermes.domain
import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
/** Server pencarian lokal embedded (subset SearXNG, stdlib Python). */
object SearxLocal {
    const val URL = "http://127.0.0.1:8888"
    private fun mod(ctx: Context) = run {
        if (!Python.isStarted()) Python.start(AndroidPlatform(ctx))
        Python.getInstance().getModule("searx_local") }
    fun start(ctx: Context): String = runCatching {
        mod(ctx).callAttr("start").toString() }
        .getOrElse { "Gagal start Searx lokal: ${it.message}" }
    fun stop(ctx: Context): String = runCatching {
        mod(ctx).callAttr("stop").toString() }
        .getOrElse { "Gagal stop: ${it.message}" }
    fun status(ctx: Context): String = runCatching {
        mod(ctx).callAttr("status").toString() }
        .getOrElse { "Status tidak diketahui: ${it.message}" }
}
