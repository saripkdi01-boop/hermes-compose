package id.sukiapps.hermes.di

import android.app.Application
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.work.WorkScheduler

@HiltAndroidApp
class HermesApp : Application() {

    /**
     * v11: jadwalkan worker latar (idempoten — unique work UPDATE).
     * Brief pagi hanya bila toggle aktif; laporan mingguan selalu.
     */
    override fun onCreate() {
        super.onCreate()
        runCatching {
            val ep = dagger.hilt.android.EntryPointAccessors.fromApplication(
                this, HermesAppEntryPoint::class.java
            )
            val scheduler = ep.workScheduler()
            if (ep.prefs().briefPagi) scheduler.scheduleMorningBrief()
            scheduler.scheduleWeeklyReport()
        }
    }
}

/** EntryPoint untuk HermesApp.onCreate (sebelum graph siap di Activity). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface HermesAppEntryPoint {
    fun workScheduler(): WorkScheduler
    fun prefs(): AppPrefs
}
