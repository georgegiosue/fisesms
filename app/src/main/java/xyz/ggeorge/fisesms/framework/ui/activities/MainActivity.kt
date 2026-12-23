package xyz.ggeorge.fisesms.framework.ui.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import xyz.ggeorge.fisesms.FiseSMSApp
import xyz.ggeorge.fisesms.framework.notifications.FiseNotificationHelper
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.Process
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.ProcessRoute
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.TransactionResultScreen
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.transactionOutcome
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings.Settings
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings.SettingsRoute
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions.Transactions
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions.TransactionsRoute
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistoryViewModel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.SettingsViewModel
import xyz.ggeorge.fisesms.interactors.implementation.SMSManager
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
            initializer { SettingsViewModel((application as FiseSMSApp).settingsRepository) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openResultIfRequested(intent)
        setContent {
            FisesmsTheme {
                ActivityContent(viewModel, historyViewModel, settingsViewModel)
            }
        }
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
    settingsViewModel: SettingsViewModel
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }

    val processUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val me = settingsViewModel.settings.collectAsStateWithLifecycle().value.agent
    val outcome = remember(processUiState.coupon, me) { transactionOutcome(processUiState.coupon, me) }
    val showResult = processUiState.isResultOpen && outcome != null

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
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = null
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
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
                    snackbarHostState = snackbarHostState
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
                isNew = processUiState.isResultNew
            )
        }
    }
}
