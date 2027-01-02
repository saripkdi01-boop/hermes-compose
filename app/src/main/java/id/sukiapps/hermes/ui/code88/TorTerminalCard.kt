package id.sukiapps.hermes.ui.code88

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import java.net.Proxy as NetProxy
import java.net.URL

/** Tor tertanam + Terminal Termux developer-only.
 *  Tor: tor-android Guardian Project (BSD-3), SOCKS 9050.
 *  Terminal: terminal-view Termux (Apache-2.0 library), shell sh
 *  sandbox; bootstrap pkg/apt penuh BELUM (W^X targetSdk 36). */
@Composable
fun TorTerminalCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var torStatus by remember { mutableStateOf("Tor: mati") }
    var showTerm by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tor + Terminal (Developer)",
                style = MaterialTheme.typography.titleMedium)
            Text(torStatus, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    torStatus = "Tor: menyalakan…"
                    runCatching {
                        val cls = listOf(
                            "org.torproject.android.service.TorService",
                            "org.torproject.jni.TorService",
                            "info.guardianproject.tor.TorService")
                            .firstNotNullOfOrNull { runCatching {
                                Class.forName(it) }.getOrNull() }
                            ?: error("kelas TorService tidak ditemukan di AAR")
                        ctx.startService(Intent(ctx, cls))
                        torStatus = "Tor: service jalan (${cls.name}), " +
                            "bootstrap via SOCKS 127.0.0.1:9050"
                    }.onFailure { torStatus = "Tor gagal: ${it.message}" }
                }) { Text("Nyalakan Tor") }
                OutlinedButton(onClick = {
                    scope.launch {
                        torStatus = withContext(Dispatchers.IO) {
                            runCatching {
                                val proxy = NetProxy(NetProxy.Type.SOCKS,
                                    InetSocketAddress("127.0.0.1", 9050))
                                val c = URL("https://check.torproject.org/api/ip")
                                    .openConnection(proxy)
                                c.connectTimeout = 20000; c.readTimeout = 30000
                                "Tes Tor: " + c.getInputStream()
                                    .bufferedReader().readText().take(200)
                            }.getOrElse { "Tes Tor gagal (bootstrap belum " +
                                "selesai / Tor mati): ${it.message}" }
                        }
                    }
                }) { Text("Tes check.torproject") }
            }
            if (id.sukiapps.hermes.domain.Edition.isDeveloper) {
                OutlinedButton(onClick = { showTerm = !showTerm }) {
                    Text(if (showTerm) "Tutup Terminal" else "Buka Terminal")
                }
                if (showTerm) {
                    Text("Shell /system/bin/sh sandbox Hermes. Bootstrap " +
                        "pkg/apt Termux penuh BELUM (W^X targetSdk 36).",
                        style = MaterialTheme.typography.bodySmall)
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().height(320.dp),
                        factory = { c ->
                            val view = TerminalView(c, null)
                            fun proxy(iface: Class<*>): Any =
                                Proxy.newProxyInstance(iface.classLoader,
                                    arrayOf(iface)) { _, m, _ ->
                                    when (m.name) {
                                        "onTextChanged" -> view.onScreenUpdated()
                                        "getTerminalCursorStyle" -> 0
                                        "isTerminalViewSelected" -> true
                                        else -> when (m.returnType) {
                                            java.lang.Boolean.TYPE -> false
                                            Integer.TYPE -> 0
                                            else -> null }
                                    } }
                            view.setTerminalViewClient(
                                proxy(TerminalViewClient::class.java)
                                    as TerminalViewClient)
                            val home = c.filesDir.absolutePath
                            val env = arrayOf("HOME=$home",
                                "TERM=xterm-256color",
                                "PATH=/system/bin:/system/xbin")
                            val session = TerminalSession(
                                "/system/bin/sh", home,
                                arrayOf("/system/bin/sh", "-i"), env, 2000,
                                proxy(TerminalSessionClient::class.java)
                                    as TerminalSessionClient)
                            view.attachSession(session)
                            view.isFocusable = true
                            view.requestFocus()
                            view
                        })
                }
            }
        }
    }
}
