package id.sukiapps.hermes
import id.sukiapps.hermes.domain.Language as Lang

import androidx.compose.foundation.border

import androidx.compose.ui.draw.shadow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import id.sukiapps.hermes.data.audit.PermissionGate
import id.sukiapps.hermes.data.local.AppPrefs
import id.sukiapps.hermes.data.local.ArtifactRepository
import id.sukiapps.hermes.domain.Prefs
import id.sukiapps.hermes.navigation.Nav
import id.sukiapps.hermes.domain.Edition as HermesEdition
import id.sukiapps.hermes.ui.adaptive.Adaptive
import id.sukiapps.hermes.ui.agent.AgentScreen
import id.sukiapps.hermes.ui.agent.AktivitasScreen
import id.sukiapps.hermes.ui.agent.SoulScreen
import id.sukiapps.hermes.ui.agenthub.AgentHubScreen
import id.sukiapps.hermes.ui.apps.AppsScreen
import id.sukiapps.hermes.ui.audit.AuditScreen
import id.sukiapps.hermes.ui.audit.PermissionGateDialog
import id.sukiapps.hermes.ui.chat.ChatScreen
import id.sukiapps.hermes.ui.chat.ChatUiState
import id.sukiapps.hermes.ui.chat.ChatViewModel
import id.sukiapps.hermes.ui.featreq.FeatureRequestScreen
import id.sukiapps.hermes.ui.history.DrawerContent
import id.sukiapps.hermes.ui.history.HistoryViewModel
import id.sukiapps.hermes.ui.ide.IdeScreen
import id.sukiapps.hermes.ui.kabar.KabarScreen
import id.sukiapps.hermes.ui.multiagent.MultiAgentScreen
import id.sukiapps.hermes.ui.network.AgentNetworkScreen
import id.sukiapps.hermes.ui.code88.Code88Screen
import id.sukiapps.hermes.ui.engine.EngineScreen
import id.sukiapps.hermes.ui.keysetup.KeySetupScreen
import id.sukiapps.hermes.ui.onboarding.OnboardingScreen
import id.sukiapps.hermes.ui.sasaran.SasaranScreen
import id.sukiapps.hermes.ui.settings.AccountScreen
import id.sukiapps.hermes.ui.settings.AppLockScreen
import id.sukiapps.hermes.ui.settings.AppearanceScreen
import id.sukiapps.hermes.ui.settings.ArchivedChatsScreen
import id.sukiapps.hermes.ui.settings.ConnectorScreen
import id.sukiapps.hermes.ui.settings.DataControlScreen
import id.sukiapps.hermes.ui.settings.DeviceScreen
import id.sukiapps.hermes.ui.settings.HelpScreen
import id.sukiapps.hermes.ui.settings.LegalScreen
import id.sukiapps.hermes.ui.settings.LockScreen
import id.sukiapps.hermes.ui.settings.ModelApiScreen
import id.sukiapps.hermes.ui.settings.NotificationScreen
import id.sukiapps.hermes.ui.settings.ReferralScreen
import id.sukiapps.hermes.ui.settings.ReportScreen
import id.sukiapps.hermes.ui.settings.SettingsScreen
import id.sukiapps.hermes.ui.settings.UpdateScreen
import id.sukiapps.hermes.ui.support.SupportCard
import id.sukiapps.hermes.ui.support.SupportScreen
import id.sukiapps.hermes.ui.settings.WalletScreen
import id.sukiapps.hermes.ui.theme.AppAccent
import id.sukiapps.hermes.ui.chat.ToolStatusStrip
import id.sukiapps.hermes.ui.theme.HermesIcons
import id.sukiapps.hermes.ui.theme.HermesTheme

/**
 * v10 (revisi "Clone Muse AI") — Single Activity.
 * Root NavHost: onboarding → keysetup → "main".
 * "main" = MainScreen: drawer percakapan + top bar universal +
 * bottom nav 5 tab + inner NavHost (state per tab via
 * saveState/restoreState/launchSingleTop).
 *
 * Tema tri-state (AppPrefs.themeMode: dark|light|system); innerNav
 * di-hoist ke setContent agar kembali dari AppearanceScreen
 * otomatis menerapkan tema baru.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var gate: PermissionGate

    @Inject
    lateinit var appPrefs: AppPrefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id.sukiapps.hermes.domain.Language.init(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (intent?.getStringExtra("hermes_route") == "multiagent") {
            pendingMultiTab.value =
                intent.getStringExtra("hermes_multi_tab") ?: "kontak"
        }

        val prefs = getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
        val startDestination = when {
            !prefs.getBoolean(Prefs.KEY_ONBOARDED, false) -> Nav.ONBOARDING
            !KeyVault.hasKey(this) -> Nav.KEYSETUP
            else -> MAIN_ROUTE
        }

        setContent {
            val rootNav = rememberNavController()
            val innerNav = rememberNavController()
            // Langganan inner nav: tiap pindah layar dalam "main",
            // baca ulang tema (mis. kembali dari AppearanceScreen).
            @Suppress("UNUSED_VARIABLE")
            val ignoredInnerRoute =
                innerNav.currentBackStackEntryAsState().value?.destination?.route
            val themeMode = prefs.getString(Prefs.KEY_THEME_MODE, "dark") ?: "dark"
            val darkTheme = when (themeMode) {
                "light" -> false
                "system" -> isSystemInDarkTheme()
                else -> true
            }
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides
                    if (id.sukiapps.hermes.domain.Language.isRtl)
                        androidx.compose.ui.unit.LayoutDirection.Rtl
                    else androidx.compose.ui.unit.LayoutDirection.Ltr
            ) {
            HermesTheme(darkTheme = darkTheme) {
                id.sukiapps.hermes.ui.splash.HermesSplashOverlay {
                PermissionGateDialog(gate)
                val lockNeeded = appPrefs.appLockEnabled && appPrefs.hasAppLockPin()
                var unlocked by remember { mutableStateOf(false) }
                if (lockNeeded && !unlocked) {
                    LockScreen(onUnlock = { unlocked = true })
                } else {
                    NavHost(
                        navController = rootNav,
                        startDestination = startDestination
                    ) {
                        composable(Nav.ONBOARDING) {
                            OnboardingScreen(
                                onDone = {
                                    prefs.edit()
                                        .putBoolean(Prefs.KEY_ONBOARDED, true)
                                        .apply()
                                    val next =
                                        if (KeyVault.hasKey(this@MainActivity)) MAIN_ROUTE
                                        else Nav.KEYSETUP
                                    rootNav.navigate(next) {
                                        popUpTo(Nav.ONBOARDING) { inclusive = true }
                                    }
                                }
                            )
                        }
                        composable(Nav.KEYSETUP) {
                            KeySetupScreen(
                                onDone = {
                                    rootNav.navigate(MAIN_ROUTE) {
                                        popUpTo(Nav.KEYSETUP) { inclusive = true }
                                    }
                                }
                            )
                        }
                        composable(MAIN_ROUTE) {
                            MainScreen(
                                rootNav = rootNav,
                                innerNav = innerNav,
                                appPrefs = appPrefs
                            )
                        }
                    }
                }
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getStringExtra("hermes_route") == "multiagent") {
            pendingMultiTab.value =
                intent.getStringExtra("hermes_multi_tab") ?: "kontak"
        }
    }

    companion object {
        const val MAIN_ROUTE = "main"

        /** code78: deep-link notifikasi ke tab Multiagent. */
        val pendingMultiTab = mutableStateOf<String?>(null)
    }
}

/**
 * EntryPoint untuk menyimpan file dari menu ⋮ tab Apps tanpa
 * menggandakan ViewModel tab.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ArtifactEntryPoint {
    fun artifactRepository(): ArtifactRepository
}

private suspend fun savePickedArtifact(ctx: Context, uri: Uri) =
    withContext(Dispatchers.IO) {
        try {
            val entry = EntryPointAccessors.fromApplication(
                ctx.applicationContext,
                ArtifactEntryPoint::class.java
            )
            val repo = entry.artifactRepository()
            val cr = ctx.contentResolver
            val name = cr.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i) else null
            } ?: "file_${System.currentTimeMillis()}"
            val mime = cr.getType(uri).orEmpty()
            val type = if (mime.startsWith("image/") ||
                mime.startsWith("video/") || mime.startsWith("audio/")
            ) "media" else "artefak"
            val dir = File(ctx.filesDir, "artifacts").apply { mkdirs() }
            val dest = File(dir, "${System.currentTimeMillis()}_$name")
            cr.openInputStream(uri)?.use { inp ->
                dest.outputStream().use { out -> inp.copyTo(out) }
            }
            val id = repo.addArtifact(name, type, dest.absolutePath, dest.length())
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    ctx,
                    if (id > 0) "File ditambahkan." else "Gagal menambahkan file.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    ctx,
                    "Gagal: ${(e.message ?: "kesalahan").take(120)}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

/**
 * v10 — Layar utama: drawer + top bar universal + bottom nav 5 tab.
 */
@Composable
private fun MainScreen(
    rootNav: androidx.navigation.NavHostController,
    innerNav: androidx.navigation.NavHostController,
    appPrefs: AppPrefs
) {
    val activity = LocalContext.current as ComponentActivity
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    // v10: ViewModel activity-scoped — dipakai drawer & ChatScreen bersama.
    val chatVm: ChatViewModel = hiltViewModel(activity)
    val historyVm: HistoryViewModel = hiltViewModel(activity)
    val chatState by chatVm.state.collectAsStateWithLifecycle()
    val pendingApproval by chatVm.pendingApproval.collectAsStateWithLifecycle()
    val backStack by innerNav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val inTabs = route in Nav.TABS

    // Tandai percakapan aktif di drawer.
    LaunchedEffect(chatState.convId) {
        historyVm.setActive(chatState.convId)
    }

    // code78: ketuk notifikasi multiagent membuka tab terkait.
    val pendingMultiTab by MainActivity.pendingMultiTab
    LaunchedEffect(pendingMultiTab) {
        if (pendingMultiTab != null && route != Nav.MULTIAGENT) {
            innerNav.navigate(Nav.MULTIAGENT) { launchSingleTop = true }
        }
    }

    fun selectTab(tab: String) {
        innerNav.navigate(tab) {
            popUpTo(innerNav.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Picker file untuk menu ⋮ tab Apps.
    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { scope.launch { savePickedArtifact(ctx, it) } }
    }
    var showAppsMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            DrawerContent(
                onSelect = { id ->
                    chatVm.openConversation(id)
                    scope.launch { drawerState.close() }
                },
                onNewChat = {
                    chatVm.newConversation()
                    scope.launch { drawerState.close() }
                },
                onOpenAktivitas = {
                    scope.launch { drawerState.close() }
                    innerNav.navigate(Nav.AKTIVITAS)
                },
                onOpenMintaFitur = {
                    scope.launch { drawerState.close() }
                    innerNav.navigate(Nav.MINTA_FITUR)
                },
                onOpenAudit = {
                    scope.launch { drawerState.close() }
                    innerNav.navigate(Nav.AUDIT)
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    innerNav.navigate(Nav.SETTINGS)
                },
                vm = historyVm
            )
        }
    ) {
        Scaffold(
            topBar = {
                if (inTabs) {
                    UniversalTopBar(
                        route = route,
                        chatState = chatState,
                        identityName = appPrefs.identityName,
                        avatarPath = appPrefs.avatarPath,
                        appPrefs = appPrefs,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onOpenAgent = { innerNav.navigate(Nav.AGENT) },
                        onOpenSettings = { innerNav.navigate(Nav.SETTINGS) },
                        onOpenSupport = { innerNav.navigate(Nav.SUPPORT) },
                        onOpenReferral = { innerNav.navigate(Nav.REFERRAL) },
                        onStopStream = { chatVm.stopStream() },
                        onRetryTools = { chatVm.retry() },
                        onContinueTools = { chatVm.continueExploration() },
                        pendingApproval = pendingApproval,
                        onResolveApproval = { chatVm.resolveApproval(it) },
                        onAppsOverflow = { showAppsMenu = true },
                        onOpenApps = { selectTab(Nav.APPS) },
                        onOpenNetwork = { innerNav.navigate(Nav.JARINGAN) }
                    )
                }
            },
            bottomBar = {
                // Keyboard terbuka: nav sembunyi, composer nempel keyboard
                // (tanpa celah hitam sebesar bottom nav).
                val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                if (inTabs && !imeVisible) {
                    BottomNav(
                        route = route,
                        onSelect = ::selectTab
                    )
                }
            },
            containerColor = Color.Transparent
        ) { pad ->
          androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = Modifier.padding(pad)
          ) {
            val widthDp = maxWidth.value.toInt()
            Row(Modifier.fillMaxWidth()) {
              if (Adaptive.twoPane(widthDp) && inTabs) {
                Box(
                    Modifier.width(Adaptive.sidePanelWidthDp(widthDp).dp)
                ) {
                    DrawerContent(
                        onSelect = { id ->
                            chatVm.openConversation(id); selectTab(Nav.CHAT)
                        },
                        onNewChat = { chatVm.newConversation() },
                        onOpenAktivitas = { innerNav.navigate(Nav.AKTIVITAS) },
                        onOpenMintaFitur = { innerNav.navigate(Nav.MINTA_FITUR) },
                        onOpenAudit = { innerNav.navigate(Nav.AUDIT) },
                        onOpenSettings = { innerNav.navigate(Nav.SETTINGS) },
                        vm = historyVm
                    )
                }
              }
              Box(Modifier.weight(1f)) {
            NavHost(
                navController = innerNav,
                startDestination = Nav.CHAT,
                modifier = Modifier.fillMaxWidth()
            ) {
                composable(Nav.CHAT) {
                    ChatScreen(chatVm = chatVm)
                }
                composable(Nav.KABAR) {
                    KabarScreen(
                        onDiscuss = { title, body, url ->
                            chatVm.prefillInput(
                                "Mari diskusikan kabar ini:\n\n$title\n\n$body\n\nSumber: $url"
                            )
                            selectTab(Nav.CHAT)
                        }
                    )
                }
                composable(Nav.IDE) {
                    IdeScreen(
                        onSendToChat = { text, send ->
                            if (send) {
                                selectTab(Nav.CHAT)
                                chatVm.sendDirect(text)
                            } else {
                                chatVm.prefillInput(text)
                                selectTab(Nav.CHAT)
                            }
                        }
                    )
                }
                composable(Nav.SASARAN) { SasaranScreen() }
                composable(Nav.APPS) { AppsScreen() }
                composable(Nav.AGENT) {
                    AgentScreen(
                        onClose = { innerNav.popBackStack() },
                        onOpenConversation = { id ->
                            chatVm.openConversation(id)
                            innerNav.popBackStack()
                            selectTab(Nav.CHAT)
                        },
                        onNavigate = { innerNav.navigate(it) }
                    )
                }
                composable(Nav.SETTINGS) {
                    SettingsScreen(
                        onBack = { innerNav.popBackStack() },
                        onOpenKeySetup = { rootNav.navigate(Nav.KEYSETUP) },
                        onOpenSoul = { innerNav.navigate(Nav.SOUL) },
                        onOpenAudit = { innerNav.navigate(Nav.AUDIT) },
                        onNavigate = { innerNav.navigate(it) },
                        onLogout = {
                            rootNav.navigate(Nav.KEYSETUP) {
                                popUpTo(MainActivity.MAIN_ROUTE) { inclusive = true }
                            }
                        }
                    )
                }
                composable(Nav.MODEL_API) {
                    ModelApiScreen(
                        onBack = { innerNav.popBackStack() },
                        onOpenKeySetup = { rootNav.navigate(Nav.KEYSETUP) },
                        onOpenSoul = { innerNav.navigate(Nav.SOUL) },
                        onOpenAudit = { innerNav.navigate(Nav.AUDIT) }
                    )
                }
                composable(Nav.CONNECTORS) { ConnectorScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.DATA_CONTROL) {
                    DataControlScreen(
                        onBack = { innerNav.popBackStack() },
                        onNavigate = { innerNav.navigate(it) }
                    )
                }
                composable(Nav.APPEARANCE) { AppearanceScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.APP_LOCK) { AppLockScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.REFERRAL) { ReferralScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.DEVICE) { DeviceScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.HELP) { HelpScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.LEGAL) { LegalScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.ACCOUNT) {
                    AccountScreen(
                        onBack = { innerNav.popBackStack() },
                        onOpenKeySetup = { rootNav.navigate(Nav.KEYSETUP) }
                    )
                }
                composable(Nav.REPORT) { ReportScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.UPDATE) { UpdateScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.NOTIFICATIONS) { NotificationScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.WALLET) { WalletScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.ARCHIVED) { ArchivedChatsScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.SOUL) { if (HermesEdition.isDeveloper) SoulScreen(onBack = { innerNav.popBackStack() }) else DeveloperOnlyScreen { innerNav.popBackStack() } }
                composable(Nav.AGENT_HUB) {
                    AgentHubScreen(
                        onBack = { innerNav.popBackStack() },
                        onOpenMintaFitur = { innerNav.navigate(Nav.MINTA_FITUR) },
                        onOpenSupport = { innerNav.navigate(Nav.SUPPORT) }
                    )
                }
                composable(Nav.ENGINE) { if (HermesEdition.isDeveloper) EngineScreen(onBack = { innerNav.popBackStack() }) else DeveloperOnlyScreen { innerNav.popBackStack() } }
                composable(Nav.JARINGAN) {
                    if (HermesEdition.isDeveloper)
                        AgentNetworkScreen(onBack = { innerNav.popBackStack() })
                    else DeveloperOnlyScreen { innerNav.popBackStack() }
                }
                composable(Nav.CODE88) {
                    if (HermesEdition.isDeveloper)
                        Code88Screen(onBack = { innerNav.popBackStack() })
                    else DeveloperOnlyScreen { innerNav.popBackStack() }
                }
                composable(Nav.SUPPORT) {
                    SupportScreen(onBack = { innerNav.popBackStack() })
                }
                composable(Nav.MULTIAGENT) {
                    MultiAgentScreen(
                        onBack = { innerNav.popBackStack() },
                        initialTab = MainActivity.pendingMultiTab.value ?: "kontak",
                        onOpenSettings = { innerNav.navigate(Nav.SETTINGS) },
                        onOpenAppearance = { innerNav.navigate(Nav.APPEARANCE) }
                    )
                    LaunchedEffect(Unit) { MainActivity.pendingMultiTab.value = null }
                }
                // v10: editor satu file jiwa dari kartu Identitas Layar Agen
                // (route "soul/{file}" dibuat oleh soulFileRoute()).
                composable(
                    route = "${Nav.SOUL}/{file}",
                    arguments = listOf(navArgument("file") { type = NavType.StringType })
                ) { entry ->
                    SoulScreen(
                        onBack = { innerNav.popBackStack() },
                        fileName = entry.arguments?.getString("file")
                    )
                }
                composable(Nav.MINTA_FITUR) {
                    FeatureRequestScreen(onBack = { innerNav.popBackStack() })
                }
                composable(Nav.AUDIT) { AuditScreen(onBack = { innerNav.popBackStack() }) }
                composable(Nav.AKTIVITAS) {
                    AktivitasScreen(
                        onBack = { innerNav.popBackStack() },
                        onOpenSoul = { innerNav.navigate(Nav.SOUL) }
                    )
                }
            }
              }
            }
          }
        }
    }

    // Menu ⋮ tab Apps (dipicu dari top bar).
    if (showAppsMenu) {
        AppsOverflowDialog(
            onDismiss = { showAppsMenu = false },
            onAddFile = { showAppsMenu = false; pickFile.launch("*/*") },
            onOpenSettings = {
                showAppsMenu = false
                innerNav.navigate(Nav.SETTINGS)
            }
        )
    }
}

/** Dialog kecil untuk menu ⋮ tab Apps. */
@Composable
private fun AppsOverflowDialog(
    onDismiss: () -> Unit,
    onAddFile: () -> Unit,
    onOpenSettings: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.tr("Apps")) },
        text = {
            Column {
                Text(
                    "Tambah file",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAddFile)
                        .padding(vertical = 12.dp)
                )
                Text(
                    "Pengaturan",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSettings)
                        .padding(vertical = 12.dp)
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(Lang.tr("Tutup"))
            }
        }
    )
}

/**
 * v10 — Top bar universal semua tab:
 * kiri tombol bulat 56dp ☰ + dot biru 8dp; tengah avatar 64dp +
 * pill nama (tap = Layar Agen); kanan tombol bulat 56dp kontekstual
 * (Chat: 🎁 referral — jadi Stop saat streaming; Kabar/Ide/Sasaran:
 * ⚙; Apps: ⋮).
 */
@Composable
private fun UniversalTopBar(
    route: String?,
    chatState: ChatUiState,
    identityName: String,
    avatarPath: String,
    appPrefs: AppPrefs,
    onOpenDrawer: () -> Unit,
    onOpenAgent: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSupport: () -> Unit = onOpenSettings,
    onOpenReferral: () -> Unit,
    onStopStream: () -> Unit,
    onRetryTools: () -> Unit,
    onContinueTools: () -> Unit = {},
    onAppsOverflow: () -> Unit,
    onOpenApps: () -> Unit = {},
    onOpenNetwork: () -> Unit = {},
    pendingApproval: id.sukiapps.hermes.data.audit.GateRequest? = null,
    onResolveApproval: (Boolean) -> Unit = {}
) {
    // v7.4: profil bisa diedit (nama + avatar) dari header.
    val profileCtx = LocalContext.current
    val profileScope = rememberCoroutineScope()
    var profileRefresh by remember { mutableStateOf(0) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showProfileEdit by remember { mutableStateOf(false) }
    var showEditName by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf("") }
    val displayName = remember(profileRefresh, identityName) {
        appPrefs.identityName.ifBlank { "Hermes" }
    }
    val displayAvatar = remember(profileRefresh, avatarPath) { appPrefs.avatarPath }
    val pickAvatar = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            profileScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = profileCtx.contentResolver.openInputStream(uri)
                            ?: error("Gambar tidak bisa dibuka")
                        val bmp = input.use { BitmapFactory.decodeStream(it) }
                            ?: error("File gambar rusak/tidak didukung")
                        // Kompresi + crop tengah persegi maks 512px.
                        val side = minOf(bmp.width, bmp.height)
                        val cropped = Bitmap.createBitmap(
                            bmp, (bmp.width - side) / 2, (bmp.height - side) / 2,
                            side, side
                        )
                        val scaled = Bitmap.createScaledBitmap(
                            cropped, minOf(512, side), minOf(512, side), true
                        )
                        val dir = File(profileCtx.filesDir, "profile").apply { mkdirs() }
                        val file = File(dir, "avatar.jpg")
                        file.outputStream().use {
                            scaled.compress(Bitmap.CompressFormat.JPEG, 88, it)
                        }
                        file.absolutePath
                    }.getOrNull()
                }
                if (saved != null) {
                    appPrefs.avatarPath = saved
                    profileRefresh++
                    Toast.makeText(profileCtx, "Avatar diperbarui.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        profileCtx,
                        "Gambar rusak/tidak didukung, avatar tidak berubah.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
    if (showProfileSheet) {
        // v8 pembaruan: sheet profil compact seperti Muse — foto besar
        // terlihat, pensil menempel di pojok foto membuka editing.
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                showProfileSheet = false; showProfileEdit = false
            },
            title = null,
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box {
                        AgentAvatar(
                            avatarPath = displayAvatar,
                            size = id.sukiapps.hermes.domain.runtime
                                .ProfileCore.SHEET_AVATAR_DP.dp
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(
                                    id.sukiapps.hermes.domain.runtime
                                        .ProfileCore.EDIT_BADGE_DP.dp
                                )
                                .align(Alignment.BottomEnd)
                                .clip(CircleShape)
                                .clickable {
                                    showProfileEdit =
                                        id.sukiapps.hermes.domain.runtime
                                            .ProfileCore
                                            .toggleEdit(showProfileEdit)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = Lang.tr("Edit profil"),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Ketuk pensil untuk edit profil",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (showProfileEdit) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement =
                                androidx.compose.foundation.layout
                                    .Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    showProfileSheet = false
                                    showProfileEdit = false
                                    pickAvatar.launch(
                                        androidx.activity.result
                                            .PickVisualMediaRequest(
                                                ActivityResultContracts
                                                    .PickVisualMedia.ImageOnly
                                            )
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(Lang.tr("Ubah avatar"), maxLines = 1) }
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    showProfileSheet = false
                                    showProfileEdit = false
                                    nameDraft = displayName; nameError = ""
                                    showEditName = true
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(Lang.tr("Edit nama"), maxLines = 1) }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement =
                                androidx.compose.foundation.layout
                                    .Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    appPrefs.identityName = "Hermes"
                                    appPrefs.avatarPath = ""
                                    profileRefresh++
                                    showProfileEdit = false
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(Lang.tr("Reset profil"), maxLines = 1) }
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    showProfileSheet = false
                                    showProfileEdit = false
                                    onOpenAgent()
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text(Lang.tr("Layar Agen"), maxLines = 1) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    // code87: Apps pindah ke profil; hierarki jelas,
                    // tombol penuh agar teks tidak terpotong.
                    Text(
                        "Fitur",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.material3.Button(
                        onClick = {
                            showProfileSheet = false
                            showProfileEdit = false
                            onOpenApps()
                        },
                        modifier = Modifier.fillMaxWidth().height(40.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(Lang.tr("Apps — Artefak & Media"), maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(6.dp))
                    if (HermesEdition.isDeveloper) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            showProfileSheet = false
                            showProfileEdit = false
                            onOpenNetwork()
                        },
                        modifier = Modifier.fillMaxWidth().height(40.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(Lang.tr("Jaringan Agent"), maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Dukung & komunitas",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    SupportCard(
                        savedUrl = appPrefs.supportUrl,
                        telegramCommunityUrl = appPrefs.telegramCommunityUrl,
                        telegramDeveloperUrl = appPrefs.telegramDeveloperUrl,
                        websiteUrl = appPrefs.websiteUrl,
                        discordUrl = appPrefs.discordUrl,
                        compact = true,
                        onOpenSettings = {
                            showProfileSheet = false
                            showProfileEdit = false
                            onOpenSupport()
                        }
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showProfileSheet = false; showProfileEdit = false
                    }
                ) { Text(Lang.tr("Tutup")) }
            }
        )
    }
    if (showEditName) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showEditName = false },
            title = { Text(Lang.tr("Edit nama")) },
            text = {
                Column {
                    androidx.compose.material3.OutlinedTextField(
                        value = nameDraft, onValueChange = { nameDraft = it },
                        label = { Text(Lang.tr("Nama Hermes")) }, singleLine = true
                    )
                    if (nameError.isNotBlank()) {
                        Text(nameError, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    val errors = id.sukiapps.hermes.domain.runtime.ProfileCore
                        .validateName(nameDraft)
                    if (errors.isNotEmpty()) {
                        nameError = errors.first()
                    } else {
                        appPrefs.identityName =
                            id.sukiapps.hermes.domain.runtime.ProfileCore
                                .normalized(nameDraft)
                        profileRefresh++
                        showEditName = false
                    }
                }) { Text(Lang.tr("Simpan")) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showEditName = false }
                ) { Text(Lang.tr("Batal")) }
            }
        )
    }
    // Koreksi uji fisik Suki 06:49 WITA: profil terlalu ke samping &
    // ke atas tertutup notif bar. Edge-to-edge (setDecorFits=false)
    // wajib hormati statusBars+cutout; profil di tengah persis
    // (sisi kiri/kanan weight sama), diturunkan padding atas 8dp.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 8.dp)
            .padding(top = 2.dp, bottom = 0.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .shadow(2.dp, RoundedCornerShape(999.dp), clip = false)
            .clip(RoundedCornerShape(999.dp))
            .background(
                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
            )
            .border(
                1.dp,
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.20f),
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    )
                ),
                RoundedCornerShape(999.dp)
            )
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Kiri: ☰ + dot biru (weight sama dengan kanan -> profil tengah).
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
        Box {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                ),
                shadowElevation = 3.dp,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenDrawer)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Menu,
                        contentDescription = Lang.tr("Riwayat percakapan"),
                        modifier = Modifier.size(HermesIcons.glyph),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = (-4).dp, y = 4.dp)
                    .background(AppAccent, CircleShape)
            )
        }

        }
        // Tengah: avatar + pill nama, persis di tengah layar.

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            modifier = Modifier.clickable { showProfileSheet = true }
        ) {
            Box(
                Modifier.clip(CircleShape).border(
                    1.5.dp, MaterialTheme.colorScheme.primary, CircleShape
                ).padding(1.5.dp)
            ) { AgentAvatar(avatarPath = displayAvatar, size = 34.dp) }
            Column {
                Text(
                    text = displayName,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(6.dp).clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.primary, CircleShape
                            )
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (chatState.isStreaming) "Bekerja…" else "Siap",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Kanan: kontekstual (weight sama dengan kiri).
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
        when (route) {
            Nav.CHAT -> {
                // Stop hanya satu di composer; header bersih tanpa
                // ikon pause/stop duplikat (koreksi Suki 16:08).
                CircleTopButton(
                    icon = Icons.Rounded.PersonAdd,
                    desc = "Ajak teman, kode referral",
                    onClick = onOpenReferral
                )
            }
            Nav.APPS -> CircleTopButton(
                icon = Icons.Rounded.MoreVert,
                desc = "Lainnya",
                onClick = onAppsOverflow
            )
            else -> CircleTopButton(
                icon = Icons.Rounded.Settings,
                desc = "Pengaturan",
                onClick = onOpenSettings
            )
        }
        }
    }
    if (route == Nav.CHAT) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ToolStatusStrip(
                state = chatState,
                onRetry = onRetryTools,
                onContinue = onContinueTools,
                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                pendingApproval = pendingApproval,
                onResolveApproval = onResolveApproval
            )
        }
    }
    }
}

@Composable
private fun CircleTopButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
        ),
        shadowElevation = 3.dp,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = desc,
                modifier = Modifier.size(HermesIcons.glyph),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Avatar agen: foto dari avatarPath bila ada, else ikon person. */
@Composable
private fun AgentAvatar(avatarPath: String, size: androidx.compose.ui.unit.Dp) {
    var bmp by remember(avatarPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(avatarPath) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(avatarPath)
                if (avatarPath.isNotBlank() && f.exists()) {
                    BitmapFactory.decodeFile(f.absolutePath)
                } else null
            }.getOrNull()
        }
    }
    val b = bmp
    if (b != null) {
        Image(
            bitmap = b.asImageBitmap(),
            contentDescription = Lang.tr("Avatar agen"),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(AppAccent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Person,
                contentDescription = Lang.tr("Avatar agen"),
                tint = Color.White,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

/**
 * v10 — Bottom nav 5 tab, icon-only tanpa label. Aktif = onSurface,
 * nonaktif = onSurfaceVariant. State per tab via saveState di selectTab.
 */
@Composable
private fun BottomNav(
    route: String?,
    onSelect: (String) -> Unit
) {
    // Code77: kapsul aktif membungkus ikon+label utuh (sebelumnya hanya
    // di belakang ikon, label di luar, tab tepi kepotong kontainer).
    val items = listOf(
        Triple(Nav.CHAT, Icons.Rounded.Chat, id.sukiapps.hermes.domain.Language.t("Chat","Chat")),
        Triple(Nav.KABAR, Icons.Rounded.Newspaper, id.sukiapps.hermes.domain.Language.t("Kabar","News","समाचार")),
        Triple(Nav.IDE, Icons.Rounded.Lightbulb, id.sukiapps.hermes.domain.Language.t("Ide","Ideas","विचार")),
        Triple(Nav.SASARAN, Icons.Rounded.Flag, id.sukiapps.hermes.domain.Language.t("Sasaran","Goals","लक्ष्य")),
        Triple(Nav.APPS, Icons.Rounded.GridView, "Apps")
    )
    Box(
        Modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .shadow(2.dp, RoundedCornerShape(28.dp), clip = false)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                .border(
                    1.dp,
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        )
                    ),
                    RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (tab, icon, label) ->
                val selected = route == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 5.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(27.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                            else Color.Transparent
                        )
                        .clickable { if (!selected) onSelect(tab) }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = label,
                        modifier = Modifier.size(HermesIcons.navGlyph),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Code89: ikon saja, label tetap contentDescription.
                }
            }
        }
    }
}

@Composable
private fun DeveloperOnlyScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center) {
        Text(Lang.tr("Fitur edisi Developer"),
            style = MaterialTheme.typography.titleLarge)
        Text(Lang.tr("Di edisi End User fitur ini tidak tersedia. ") +
            "Paketmu sudah jadi, tidak perlu dioprek.",
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onBack) { Text(Lang.tr("Kembali")) }
    }
}

/* akhir MainActivity */
