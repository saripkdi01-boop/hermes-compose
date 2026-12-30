package id.sukiapps.hermes.data.work

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.ReminderRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Penjadwal notifikasi pengingat (Layar Agen, tab Pengingat).
 *
 * ReminderRepository bergantung pada scheduler ini (dipanggil di
 * add/update/delete/syncFromTodo), jadi ReminderRepository TIDAK boleh
 * di-inject langsung (circular dependency). Akses repository lewat
 * [ReminderSchedulerEntryPoint] saat dibutuhkan saja.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val ctx: Context
) {

    companion object {
        const val UNIQUE_WORK = "reminder_check"
    }

    /** Jadwalkan pengecekan periodik tiap 15 menit (unique, UPDATE). */
    fun scheduleAll() {
        runCatching {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                UNIQUE_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<ReminderWorker>(
                    java.time.Duration.ofMinutes(15)
                ).build()
            )
        }
    }

    /**
     * Cek sekarang & notifikasi yang jatuh tempo. Dipakai saat app dibuka
     * (panggilan manual) — Worker memanggil logika yang sama.
     */
    suspend fun checkNowAndNotify() {
        try {
            val ep = dagger.hilt.android.EntryPointAccessors.fromApplication(
                ctx, ReminderSchedulerEntryPoint::class.java
            )
            val due = ep.reminderRepository().dueNow(System.currentTimeMillis())
            due.forEach { ReminderNotifier.showReminder(ctx, it) }
        } catch (e: Exception) {
            // Best-effort — jangan crash pemanggil.
        }
    }
}

/** EntryPoint pemecah circular dependency ReminderRepository ↔ scheduler. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderSchedulerEntryPoint {
    fun reminderRepository(): ReminderRepository
    fun prefs(): AppPrefs
}
