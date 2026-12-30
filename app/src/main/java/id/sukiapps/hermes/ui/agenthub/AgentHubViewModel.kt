package id.sukiapps.hermes.ui.agenthub

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import id.sukiapps.hermes.data.audit.PermissionGate
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.ChatRepository
import javax.inject.Inject

@HiltViewModel
class AgentHubViewModel @Inject constructor(
    val gate: PermissionGate,
    val repo: ChatRepository,
    val prefs: AppPrefs,
    val remote: id.sukiapps.hermes.data.remote.ChatRemoteRepository,
    val appDao: id.sukiapps.hermes.data.local.AppDao
) : ViewModel()
