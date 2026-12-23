package xyz.ggeorge.fisesms.framework.ui.activities

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import xyz.ggeorge.components.FormGuide
import xyz.ggeorge.components.OrbState
import xyz.ggeorge.components.SignalOrb
import xyz.ggeorge.components.VoiceEdgeGlow
import xyz.ggeorge.components.VoiceGlowState
import xyz.ggeorge.fisesms.FiseSMSApp
import xyz.ggeorge.fisesms.framework.notifications.FiseNotificationHelper
import xyz.ggeorge.fisesms.framework.ui.lib.activeSims
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGate
import xyz.ggeorge.fisesms.framework.ui.lib.showPermissionDenied
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.agent.AgentOverlay
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.agent.agentState
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.Process
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.ProcessRoute
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.TransactionResultScreen
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.transactionOutcome
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings.Settings
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings.SettingsRoute
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions.Transactions
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions.TransactionsRoute
import xyz.ggeorge.fisesms.framework.ui.state.AgentStatus
import xyz.ggeorge.fisesms.framework.ui.viewmodels.AgentViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistoryViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.SettingsViewModel
import xyz.ggeorge.fisesms.interactors.implementation.SMSManager
import xyz.ggeorge.fisesms.agent.AgentSetting
import xyz.ggeorge.fisesms.agent.AppScreen
import xyz.ggeorge.agent.audio.AndroidVoiceAudio
import xyz.ggeorge.theme.FisesmsTheme

private data class TabItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: Any
)

private val tabs = listOf(
    TabItem("Procesar", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, Process),
    TabItem("Historial", Icons.Filled.Receipt, Icons.AutoMirrored.Outlined.ReceiptLong, Transactions),
    TabItem("Ajustes", Icons.Filled.Settings, Icons.Outlined.Settings, Settings)
)

class MainActivity : ComponentActivity() {

    private val viewModel by viewModels<FiseViewModel> {
        viewModelFactory {
            initializer {
                val app = application as FiseSMSApp
                FiseViewModel(
                    repository = app.fiseRepository,
                    settings = app.settingsRepository.settings,
                    smsManager = SMSManager(app),
                    savedState = createSavedStateHandle()
                )
            }
        }
    }

    private val historyViewModel by viewModels<HistoryViewModel> {
        viewModelFactory {
            initializer { HistoryViewModel((application as FiseSMSApp).fiseRepository) }
        }
    }

    private val settingsViewModel by viewModels<SettingsViewModel> {
        viewModelFactory {
            initializer {
                val app = application as FiseSMSApp
                SettingsViewModel(
                    app.settingsRepository, app.agentProviderRepository, app.agentLogRepository
                )
            }
        }
    }

    private val agentViewModel by viewModels<AgentViewModel> {
        viewModelFactory {
            initializer {
                val app = application as FiseSMSApp
                val settings = app.settingsRepository
                AgentViewModel(
                    agent = app.voiceAgent,
                    audio = AndroidVoiceAudio(app),
                    repository = app.fiseRepository,
                    settings = settings.settings,
                    saveSetting = { setting, value ->
                        when (setting) {
                            AgentSetting.ALIAS -> settings.setAlias(value)
                            AgentSetting.SERVICE_NUMBER -> settings.setServiceNumber(value)
                            AgentSetting.MY_DOCUMENT -> settings.setAgentDocument(value)
                            AgentSetting.BALANCE_AFTER_REDEEM ->
                                settings.setCheckBalanceAfterRedeem(value.toBoolean())
                            AgentSetting.SIM -> settings.setSimSubscriptionId(value.toInt())
                        }
                    },
                    sims = {
                        activeSims(app)?.associate { it.simSlotIndex + 1 to it.subscriptionId }
                    },
                    openLog = app.agentLogRepository::open
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openResultIfRequested(intent)
        setContent {
            FisesmsTheme {
                ActivityContent(viewModel, historyViewModel, settingsViewModel, agentViewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Al girar la pantalla la conversación sigue.
        if (!isChangingConfigurations) agentViewModel.end()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openResultIfRequested(intent)
    }

    private fun openResultIfRequested(intent: Intent) {
        if (intent.getBooleanExtra(FiseNotificationHelper.EXTRA_OPEN_RESULT, false)) {
            viewModel.openResult(isNew = true)
        }
    }
}

@Composable
fun ActivityContent(
    viewModel: FiseViewModel,
    historyViewModel: HistoryViewModel,
    settingsViewModel: SettingsViewModel,
    agentViewModel: AgentViewModel
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }

    val processUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val me = settingsViewModel.settings.collectAsStateWithLifecycle().value.agent
    val outcome = remember(processUiState.coupon, me) { transactionOutcome(processUiState.coupon, me) }
    val agentStatus = agentViewModel.uiState.collectAsStateWithLifecycle().value.status
    val showAgent = agentStatus != AgentStatus.Off
    val hasAgent by agentViewModel.isAvailable.collectAsStateWithLifecycle()
    val guide = remember { FormGuide() }
    var agentHome by remember { mutableStateOf(Offset.Zero) }
    val showResult = processUiState.isResultOpen && outcome != null

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val withMicrophone = rememberPermissionGate(listOf(Manifest.permission.RECORD_AUDIO)) { permanently ->
        scope.launch {
            snackbarHostState.showPermissionDenied(
                context, "Sin el micrófono no se puede hablar con el agente.", permanently
            )
        }
    }

    // Al volver otro día, una búsqueda olvidada parecería que faltan vales.
    val hasLeftHistory = currentDestination != null && !currentDestination.hasRoute<Transactions>()
    LaunchedEffect(hasLeftHistory) { if (hasLeftHistory) historyViewModel.onSearch("") }

    fun openTab(route: Any) = navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        // Con el resultado encima, el lector de pantalla no debe leer lo que queda debajo.
        modifier = if (showResult) Modifier.clearAndSetSemantics { } else Modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp
            ) {
                tabs.forEach { tab ->
                    val selected = currentDestination?.hasRoute(tab.route::class) == true

                    NavigationBarItem(
                        selected = selected,
                        onClick = { openTab(tab.route) },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = null
                            )
                        },
                        label = { TabLabel(tab.label, selected) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
                // No es una pestaña: se abre desde cualquiera y maneja toda la app.
                if (hasAgent) NavigationBarItem(
                    selected = false,
                    onClick = {
                        if (showAgent) agentViewModel.end()
                        else withMicrophone { agentViewModel.start(viewModel.agentState()) }
                    },
                    icon = {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .onGloballyPositioned { agentHome = it.boundsInWindow().center },
                            contentAlignment = Alignment.Center
                        ) {
                            // La esfera sale de aquí, así que deja su sitio al icono de terminar.
                            if (showAgent) Icon(Icons.Rounded.StopCircle, null, Modifier.requiredSize(30.dp))
                            else SignalOrb(
                                state = OrbState.IDLE,
                                level = { 0f },
                                isPaused = true,
                                modifier = Modifier.requiredSize(42.dp)
                            )
                        }
                    },
                    label = { TabLabel(if (showAgent) "Parar" else "Agente", isSelected = false) }
                )
            }
        },
    ) { innerPadding ->

        NavHost(
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            navController = navController,
            startDestination = Process
        ) {
            composable<Process> {
                ProcessRoute(
                    vm = viewModel,
                    settingsViewModel = settingsViewModel,
                    snackbarHostState = snackbarHostState,
                    guide = guide
                )
            }
            composable<Transactions> {
                TransactionsRoute(vm = historyViewModel)
            }
            composable<Settings> {
                SettingsRoute(
                    viewModel = settingsViewModel,
                    snackbarHostState = snackbarHostState
                )
            }
        }
    }

    // Va por encima de todo: el resultado se ve igual desde cualquier pestaña.
    AnimatedVisibility(
        visible = showResult,
        // Sube opaca: con un fundido se leían a la vez los textos de las dos pantallas.
        enter = slideInVertically(tween(320)) { it },
        exit = slideOutVertically(tween(260)) { it }
    ) {
        outcome?.let {
            TransactionResultScreen(
                outcome = it,
                onClose = viewModel::closeResult,
                onRetry = viewModel::sendCoupon,
                onClaimAgent = { agent -> settingsViewModel.setAgentDocument(agent.document) },
                isNew = processUiState.isResultNew,
                isBeingTold = agentStatus == AgentStatus.Speaking
            )
        }
    }

    AnimatedVisibility(
        visible = showAgent,
        // La entrada y la salida son el vuelo de la esfera.
        enter = EnterTransition.None,
        exit = ExitTransition.None
    ) {
        AgentOverlay(
            vm = agentViewModel,
            fiseViewModel = viewModel,
            historyViewModel = historyViewModel,
            settingsViewModel = settingsViewModel,
            guide = guide,
            home = { agentHome },
            onOpenScreen = { screen ->
                openTab(
                    when (screen) {
                        AppScreen.PROCESS -> Process
                        AppScreen.HISTORY -> Transactions
                        AppScreen.SETTINGS -> Settings
                    }
                )
            }
        )
    }

    VoiceEdgeGlow(
        state = when (agentStatus) {
            AgentStatus.Off, is AgentStatus.Stopped -> VoiceGlowState.OFF
            AgentStatus.Connecting -> VoiceGlowState.CONNECTING
            AgentStatus.Listening -> VoiceGlowState.LISTENING
            AgentStatus.Speaking -> VoiceGlowState.SPEAKING
        },
        level = agentViewModel::level,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun TabLabel(text: String, isSelected: Boolean) {
    Text(
        text = text,
        fontSize = 12.sp,
        maxLines = 1,
        softWrap = false,
        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
    )
}
