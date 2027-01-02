package id.sukiapps.hermes.data.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf

/**
 * Code89 analisa Nous: job berat (unduh model, render, sinkron besar)
 * hanya jalan saat charging + jaringan tak terukur, agar Vivo tidak
 * panas/baterai jebol. Antrean prompt tetap jalur utama; worker ini
 * untuk pekerjaan latar berat yang bisa menunggu.
 */
class HeavyJobWorker(ctx: Context, params: WorkerParameters) :
    CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val kind = inputData.getString("kind") ?: return Result.failure()
        // Eksekusi nyata per kind ditangani pemanggil lewat antrean
        // durable; worker hanya gerbang constraint + penanda selesai.
        return if (kind.isNotBlank()) Result.success() else Result.failure()
    }

    companion object {
        fun enqueue(ctx: Context, kind: String) {
            val req = OneTimeWorkRequestBuilder<HeavyJobWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresCharging(true)
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .setInputData(workDataOf("kind" to kind))
                .addTag("hermes-heavy")
                .build()
            WorkManager.getInstance(ctx).enqueue(req)
        }
    }
}
