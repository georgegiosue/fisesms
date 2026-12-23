package xyz.ggeorge.fisesms.framework.ui.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ReceiptLong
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.ProcessScreen
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.TransactionResultScreen
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.transactionOutcome
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings.Settings
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings.SettingsScreen
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions.Transactions
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions.TransactionsScreen
import xyz.ggeorge.fisesms.framework.ui.viewmodels.FiseViewModel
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
    TabItem("Historial", Icons.Filled.Receipt, Icons.Outlined.ReceiptLong, Transactions),
    TabItem("Ajustes", Icons.Filled.Settings, Icons.Outlined.Settings, Settings)
)

class MainActivity : ComponentActivity() {

    private val viewModel by viewModels<FiseViewModel> {
        viewModelFactory {
            initializer {
                val app = application as FiseSMSApp
                FiseViewModel(
                    fiseDao = app.fiseDao,
                    settings = app.settingsRepository.settings,
                    smsManager = SMSManager(app),
                    savedState = createSavedStateHandle()
                )
            }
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
                ActivityContent(viewModel, settingsViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openResultIfRequested(intent)
    }

    private fun openResultIfRequested(intent: Intent) {
        if (intent.getBooleanExtra(FiseNotificationHelper.EXTRA_OPEN_RESULT, false)) {
            viewModel.openResult()
        }
    }
}

@Composable
fun ActivityContent(
    viewModel: FiseViewModel,
    settingsViewModel: SettingsViewModel
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }

    val processState by viewModel.processState.collectAsState()
    val result by viewModel.result.collectAsState()
    val lastFiseSent by viewModel.lastFiseSent.collectAsState()
    val fiseError by viewModel.fiseError.collectAsState()
    val isResultOpen by viewModel.isResultOpen.collectAsState()
    val outcome = remember(processState, result, lastFiseSent, fiseError) {
        transactionOutcome(processState, result, lastFiseSent, fiseError)
    }
    val showResult = isResultOpen && outcome != null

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
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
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
                ProcessScreen(
                    vm = viewModel,
                    settingsViewModel = settingsViewModel,
                    snackbarHostState = snackbarHostState
                )
            }
            composable<Transactions> {
                TransactionsScreen(vm = viewModel)
            }
            composable<Settings> {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    snackbarHostState = snackbarHostState
                )
            }
        }
    }

    // Va por encima de todo: el resultado se ve igual desde cualquier pestaña.
    AnimatedVisibility(
        visible = showResult,
        enter = fadeIn() + slideInVertically { it / 6 },
        exit = fadeOut()
    ) {
        outcome?.let {
            TransactionResultScreen(
                outcome = it,
                onClose = viewModel::closeResult,
                onRetry = viewModel::sendCoupon
            )
        }
    }
}
