package id.sukiapps.hermes.ui.agent

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.agent.ActivityLogger
import id.sukiapps.hermes.data.agent.IdentityVersionStore
import id.sukiapps.hermes.data.local.AppDao
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.ApprovalRepository
import id.sukiapps.hermes.data.local.ReminderRepository
import javax.inject.Inject

/**
 * v10 — ViewModel Layar Agen (modal full-screen). Satu tempat untuk semua
 * dependensi tab ①–⑤; AgentViewModel tetap dipakai untuk simpan file jiwa.
 */
@HiltViewModel
class AgentScreenViewModel @Inject constructor(
    @ApplicationContext val appCtx: Context,
    val prefs: AppPrefs,
    val logger: ActivityLogger,
    val approvals: ApprovalRepository,
    val reminders: ReminderRepository,
    val versions: IdentityVersionStore,
    val dao: AppDao
) : ViewModel() {

    /** SharedPreferences internal untuk state sistem agen (bukan prefs user). */
    val agentSys: SharedPreferences by lazy {
        appCtx.getSharedPreferences("agent_sys", Context.MODE_PRIVATE)
    }

    /** syncFromTodo() hanya sekali per buka layar (idempotent di repo). */
    var todoSynced = false
}
