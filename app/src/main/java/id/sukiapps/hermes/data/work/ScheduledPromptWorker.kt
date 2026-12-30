package id.sukiapps.hermes.data.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import id.sukiapps.hermes.KeyVault
import id.sukiapps.hermes.data.agenthub.AgentHubStore
import id.sukiapps.hermes.domain.Prefs
import id.sukiapps.hermes.domain.phase23.ScheduledTaskSpec
import id.sukiapps.hermes.domain.phase23.TraceEvent
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Tugas terjadwal user: prompt + notifikasi + konteks tertunda.
 * AI di latar HANYA bila user menyetujui eksplisit per jadwal
 * (aiApproved, dicentang saat membuat jadwal itu); default tidak.
 * Hasil AI disimpan sebagai konteks tertunda + notifikasi ringkas.
 * Anti-runaway divalidasi ScheduledTaskSpec sebelum dijadwalkan.
 */
class ScheduledPromptWorker(
    ctx: Context, params: WorkerParameters
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prompt = inputData.getString(KEY_PROMPT).orEmpty()
        if (prompt.isBlank()) return Result.success()
        val aiApproved = inputData.getBoolean(KEY_AI_APPROVED, false)
        val stamp = System.currentTimeMillis()
        runCatching {
            val log = File(AgentHubStore.dir(applicationContext), "scheduled-log.txt")
            log.appendText("[$stamp] $prompt\n")
            val aiResult = if (aiApproved) runCatching {
                callAiOnce(applicationContext, prompt)
            }.getOrElse { "AI terjadwal gagal: ${it.message?.take(140)}" }
            else null
            AgentHubStore.setPendingContext(
                applicationContext,
                "[Tugas terjadwal jatuh tempo]\n$prompt" +
                    (aiResult?.let { "\n\n[Hasil AI terjadwal (disetujui user)]\n$it" }
                        ?: "")
            )
            AgentHubStore.appendTrace(
                applicationContext,
                TraceEvent(stamp, "scheduled", prompt.take(120))
            )
            BriefNotifier.show(
                applicationContext, "⏰ Tugas terjadwal Hermes",
                (aiResult ?: prompt).take(180)
            )
        }
        return Result.success()
    }

    /** Satu panggilan non-streaming ke provider user (key KeyVault). */
    private fun callAiOnce(ctx: Context, prompt: String): String {
        val prefs = ctx.getSharedPreferences(
            Prefs.FILE, Context.MODE_PRIVATE)
        val base = (prefs.getString(
            Prefs.KEY_BASE_URL,
            Prefs.DEFAULT_BASE)
            ?: Prefs.DEFAULT_BASE).trimEnd('/')
        val model = prefs.getString(
            Prefs.KEY_MODEL, "")
            ?.ifBlank { Prefs.MODEL_AGENT }
            ?: Prefs.MODEL_AGENT
        val key = KeyVault.getApiKey(ctx)
        if (key.isNullOrBlank()) return "Key provider belum diisi di KeyVault."
        val body = org.json.JSONObject().apply {
            put("model", model); put("stream", false); put("max_tokens", 800)
            put("messages", org.json.JSONArray().put(
                org.json.JSONObject().put("role", "user")
                    .put("content", prompt.take(2_000))))
        }.toString()
        val req = okhttp3.Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(body.toRequestBody(
                "application/json".toMediaType()))
            .build()
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS).build()
            .newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return "Provider HTTP ${resp.code}."
                return org.json.JSONObject(text)
                    .optJSONArray("choices")?.optJSONObject(0)
                    ?.optJSONObject("message")?.optString("content")
                    ?.take(6_000)?.ifBlank { null }
                    ?: "Respons AI kosong/tidak dikenali."
            }
    }

    companion object {
        const val KEY_PROMPT = "prompt"
        const val KEY_AI_APPROVED = "ai_approved"
        const val WORK_NAME = "hermes_scheduled_prompt"

        fun schedule(ctx: Context, spec: ScheduledTaskSpec): String? {
            spec.validate()?.let { return it }
            val req = PeriodicWorkRequestBuilder<ScheduledPromptWorker>(
                spec.intervalMinutes, TimeUnit.MINUTES
            ).setInputData(workDataOf(
                KEY_PROMPT to spec.prompt,
                KEY_AI_APPROVED to spec.aiApproved))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(
                            if (spec.requiresNetwork) NetworkType.CONNECTED
                            else NetworkType.NOT_REQUIRED
                        ).build()
                ).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req
            )
            return null
        }

        fun scheduleOnce(ctx: Context, prompt: String, delayMinutes: Long) {
            val req = OneTimeWorkRequestBuilder<ScheduledPromptWorker>()
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_PROMPT to prompt)).build()
            WorkManager.getInstance(ctx).enqueue(req)
        }

        fun cancel(ctx: Context) {
            WorkManager.getInstance(ctx).cancelUniqueWork(WORK_NAME)
        }
    }
}
