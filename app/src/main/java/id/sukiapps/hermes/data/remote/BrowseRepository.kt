package id.sukiapps.hermes.data.remote

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.domain.AIHttpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v11 F3 — Browser automation via muse-vm: POST /api/browse {url, mode}.
 *
 * Server menjalankan Playwright headless (Chromium, viewport 1280x720,
 * timeout 30 dtk) lalu mengembalikan teks utama halaman (readability,
 * maks 50KB). Auth & transport SAMA seperti UpinConnector: loopback HP
 * via SSH forward Termux, Proxy.NO_PROXY (jangan lewat proxy/VPN sistem),
 * secret KeyVault "upin_secret" sebagai header Authorization.
 *
 * Fallback: bila server mati / secret kosong / error jaringan → Result
 * failure dengan pesan jelas; pemanggil (WebFetchViewModel) otomatis
 * beralih ke mode "ambil langsung dari HP" agar fitur lama tidak hilang.
 */
@Singleton
class BrowseRepository @Inject constructor(
    private val prefs: AppPrefs,
    @ApplicationContext private val ctx: Context
) {
    companion object {
        const val DEFAULT_URL = "http://127.0.0.1:8766"
        const val SECRET_KEY = "upin_secret"
        const val MAX_CHARS = 50_000
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS) // Playwright butuh waktu render
        .proxy(Proxy.NO_PROXY) // loopback via SSH forward — jangan lewat proxy sistem
        .build()
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    private fun base(): String =
        prefs.upinUrl.trim().trimEnd('/').ifBlank { DEFAULT_URL }

    /**
     * Ambil ringkasan teks halaman via server.
     * @return Result.success(teks) atau Result.failure(Exception(pesan ID)).
     */
    suspend fun browseText(url: String): Result<String> =
        withContext(Dispatchers.IO) {
            val target = url.trim()
            if (!target.startsWith("http://") && !target.startsWith("https://")) {
                return@withContext Result.failure(
                    Exception("Hanya URL http/https yang didukung.")
                )
            }
            val secret = KeyVault.getSecret(ctx, SECRET_KEY).orEmpty().trim()
            if (secret.isEmpty()) {
                return@withContext Result.failure(
                    Exception(
                        "Server browse belum dikonfigurasi (secret Upin kosong). " +
                            "Pakai mode \"Ambil langsung dari HP\"."
                    )
                )
            }
            val body = buildJsonObject {
                put("url", target)
                put("mode", "text")
            }.toString()
            val req = Request.Builder()
                .url("${base()}/api/browse")
                .addHeader("Authorization", "Bearer $secret")
                .post(body.toRequestBody(mediaType))
                .build()
            try {
                client.newCall(req).execute().use { resp ->
                    when {
                        resp.code == 401 -> Result.failure(
                            Exception("Secret salah (401) — periksa Konektor Upin.")
                        )
                        resp.code == 429 -> Result.failure(
                            Exception("Rate limit server (20/jam) — coba lagi nanti.")
                        )
                        !resp.isSuccessful -> Result.failure(
                            Exception("Server menolak (HTTP ${resp.code}).")
                        )
                        else -> {
                            val raw = resp.body?.string().orEmpty()
                            val text = runCatching {
                                json.decodeFromString<BrowseResp>(raw).text
                            }.getOrDefault(raw).trim()
                            if (text.isEmpty()) {
                                Result.failure(Exception("Server tidak mengembalikan teks."))
                            } else {
                                Result.success(text.take(MAX_CHARS))
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                // Server mati / SSH forward belum jalan → pemanggil fallback.
                Result.failure(
                    Exception(
                        "Server browse tidak terjangkau " +
                            "(${e.javaClass.simpleName}). " +
                            "Pastikan SSH forward Termux jalan, atau pakai mode langsung."
                    )
                )
            } catch (e: Exception) {
                if (e is AIHttpException) throw e
                Result.failure(Exception((e.message ?: "Gagal.").take(200)))
            }
        }

    @Serializable
    internal data class BrowseResp(val text: String = "")
}
