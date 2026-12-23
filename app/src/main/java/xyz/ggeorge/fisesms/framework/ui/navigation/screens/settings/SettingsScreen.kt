package xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings

import android.Manifest
import android.content.Context
import android.telephony.SubscriptionInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AirlineStops
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.fisesms.data.settings.AgentKeySource
import xyz.ggeorge.fisesms.data.settings.AgentLogEntry
import xyz.ggeorge.fisesms.data.settings.AgentProviderOption
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.lib.activeSims
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGate
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGranted
import xyz.ggeorge.fisesms.framework.ui.lib.showPermissionDenied
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.ScreenTitle
import xyz.ggeorge.fisesms.framework.ui.viewmodels.SettingsViewModel

private enum class SettingsDialog { AGENT, ALIAS, SERVICE_NUMBER, SIM, AGENT_PROVIDER, AGENT_LOG }

@Composable
fun SettingsRoute(viewModel: SettingsViewModel, snackbarHostState: SnackbarHostState) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val agentProviders by viewModel.agentProviders.collectAsStateWithLifecycle()
    val agentLog by viewModel.agentLog.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    SettingsScreen(
        settings = settings,
        agentProviders = agentProviders,
        agentLog = agentLog,
        onClearAgentLog = viewModel::clearAgentLog,
        snackbarHostState = snackbarHostState,
        onAgentProviderChange = { id, key ->
            viewModel.setAgentProvider(id, key) {
                scope.launch { snackbarHostState.showSnackbar("Este teléfono no pudo guardar la clave.") }
            }
        },
        onAgentChange = viewModel::setAgentDocument,
        onAliasChange = viewModel::setAlias,
        onServiceNumberChange = viewModel::setServiceNumber,
        onSimChange = viewModel::setSimSubscriptionId,
        onCheckBalanceChange = viewModel::setCheckBalanceAfterRedeem,
        onCouponScanChange = viewModel::setCouponScanEnabled
    )
}

@Composable
private fun SettingsScreen(
    settings: AppSettings,
    agentProviders: List<AgentProviderOption>,
    agentLog: List<AgentLogEntry>,
    onClearAgentLog: () -> Unit,
    snackbarHostState: SnackbarHostState,
    onAgentProviderChange: (id: String, key: String?) -> Unit,
    onAgentChange: (String) -> Unit,
    onAliasChange: (String) -> Unit,
    onServiceNumberChange: (String) -> Unit,
    onSimChange: (Int) -> Unit,
    onCheckBalanceChange: (Boolean) -> Unit,
    onCouponScanChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var openDialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }

    val canReadSims = rememberPermissionGranted(Manifest.permission.READ_PHONE_STATE)
    val sims = remember(canReadSims, openDialog) {
        activeSims(context).orEmpty()
    }

    val withPhoneState = rememberPermissionGate(
        listOf(Manifest.permission.READ_PHONE_STATE)
    ) { permanently ->
        scope.launch {
            snackbarHostState.showPermissionDenied(
                context, "Sin el permiso de teléfono no se pueden listar tus SIM.", permanently
            )
        }
    }
    val withCamera = rememberPermissionGate(listOf(Manifest.permission.CAMERA)) { permanently ->
        scope.launch {
            snackbarHostState.showPermissionDenied(
                context, "Sin la cámara no se puede escanear el vale.", permanently
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        ScreenTitle("Ajustes")

        Spacer(modifier = Modifier.height(20.dp))

        SettingsSection {
            ValueRow(Icons.Filled.Badge, "Mi DNI o RUC", settings.agent?.label ?: "Sin indicar") {
                openDialog = SettingsDialog.AGENT
            }
            ValueRow(Icons.Filled.AirlineStops, "Alias", settings.alias) {
                openDialog = SettingsDialog.ALIAS
            }
            ValueRow(Icons.Filled.Tag, "Número de servicio", settings.serviceNumber) {
                openDialog = SettingsDialog.SERVICE_NUMBER
            }
            ValueRow(
                icon = Icons.Filled.SimCard,
                title = "Tarjeta SIM",
                value = simLabel(settings.simSubscriptionId, sims, canReadSims)
            ) {
                withPhoneState { openDialog = SettingsDialog.SIM }
            }
            SwitchRow(
                icon = Icons.Filled.AccountBalanceWallet,
                title = "Consultar saldo tras cada canje",
                description = "Cuando un vale se procesa bien, se envía otro SMS para pedir el saldo.",
                checked = settings.checkBalanceAfterRedeem,
                onCheckedChange = onCheckBalanceChange
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        AdvancedSection {
            ValueRow(
                icon = Icons.Filled.GraphicEq,
                title = "Agente",
                description = "Modo autónomo",
                value = agentProviders.find { it.isSelected && it.key != AgentKeySource.NONE }
                    ?.provider?.name ?: "Sin clave"
            ) { openDialog = SettingsDialog.AGENT_PROVIDER }
            if (agentLog.isNotEmpty()) ValueRow(
                icon = Icons.Filled.Timeline,
                title = "Registro del agente",
                description = "Tiempos, cortes y errores",
                value = agentLog.size.toString()
            ) { openDialog = SettingsDialog.AGENT_LOG }
            SwitchRow(
                icon = Icons.Filled.PhotoCamera,
                title = "Escanear vale con la cámara",
                description = "Función sin mantenimiento: puede fallar o dejar de funcionar. " +
                        "La foto se envía por Internet a un servidor que lee el DNI y el código.",
                checked = settings.couponScanEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) withCamera { onCouponScanChange(true) }
                    else onCouponScanChange(false)
                }
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
    }

    val closeDialog = { openDialog = null }
    when (openDialog) {
        SettingsDialog.AGENT -> EditValueDialog(
            title = "Mi DNI o RUC",
            description = "Para decirte si un vale ya usado lo canjeaste tú. No se envía a nadie. " +
                    "8 dígitos si es DNI, 11 si es RUC.",
            initialValue = settings.agentDocument,
            sanitize = { input -> input.filter { it in '0'..'9' }.take(FiseAgent.RUC_LENGTH) },
            keyboardType = KeyboardType.Number,
            isValid = {
                it.isEmpty() || it.length == FiseAgent.DNI_LENGTH || it.length == FiseAgent.RUC_LENGTH
            },
            onSave = onAgentChange,
            onDismiss = closeDialog
        )

        SettingsDialog.ALIAS -> EditValueDialog(
            title = "Alias del agente",
            description = "Se incluye en cada SMS que se envía a FISE.",
            initialValue = settings.alias,
            sanitize = { input -> input.filter { it.isLetterOrDigit() }.take(10) },
            keyboardType = KeyboardType.Ascii,
            onSave = onAliasChange,
            onDismiss = closeDialog
        )

        SettingsDialog.SERVICE_NUMBER -> EditValueDialog(
            title = "Número de servicio de FISE",
            description = "Los SMS se envían a este número y desde él se aceptan las respuestas.",
            initialValue = settings.serviceNumber,
            sanitize = { input -> input.filter { it in '0'..'9' }.take(15) },
            keyboardType = KeyboardType.Number,
            onSave = onServiceNumberChange,
            onDismiss = closeDialog
        )

        SettingsDialog.SIM -> SimDialog(
            sims = sims,
            selectedId = settings.simSubscriptionId,
            onSelect = onSimChange,
            onDismiss = closeDialog
        )

        SettingsDialog.AGENT_PROVIDER -> AgentProviderDialog(
            options = agentProviders,
            onSave = onAgentProviderChange,
            onDismiss = closeDialog
        )

        SettingsDialog.AGENT_LOG -> AgentLogDialog(
            entries = agentLog,
            onClear = onClearAgentLog,
            onDismiss = closeDialog
        )

        null -> {}
    }
}

/**
 * Solo aparecen los proveedores que la app sabe usar. La clave guardada no se muestra: se cambia o se
 * quita. Lo escrito no se conserva al girar la pantalla, porque Android lo guardaría sin cifrar.
 */
@Composable
private fun AgentProviderDialog(
    options: List<AgentProviderOption>,
    onSave: (id: String, key: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedId by remember { mutableStateOf(options.find { it.isSelected }?.provider?.id) }
    var key by remember(selectedId) { mutableStateOf("") }
    val selected = options.find { it.provider.id == selectedId } ?: return
    val hasSavedKey = selected.key == AgentKeySource.SAVED

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agente") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Column(modifier = Modifier.selectableGroup()) {
                    options.forEach { option ->
                        val isSelected = option == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { selectedId = option.provider.id }
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(selected = isSelected, onClick = null)
                            Text(option.provider.name, fontSize = 17.sp)
                        }
                    }
                }
                OutlinedTextField(
                    value = key,
                    onValueChange = { input -> key = input.filterNot { it.isWhitespace() } },
                    label = { Text(if (hasSavedKey) "Cambiar la clave" else "Clave") },
                    supportingText = { Text(selected.provider.credentialUrl) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = key.isNotEmpty() || !selected.isSelected,
                onClick = {
                    onSave(selected.provider.id, key.ifEmpty { null })
                    onDismiss()
                }
            ) { Text("Guardar") }
        },
        dismissButton = {
            if (hasSavedKey) TextButton(
                onClick = {
                    onSave(selected.provider.id, "")
                    onDismiss()
                }
            ) { Text("Quitar clave") }
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

private fun SubscriptionInfo.label() = "SIM ${simSlotIndex + 1} — $carrierName"

private fun simLabel(selectedId: Int, sims: List<SubscriptionInfo>, canReadSims: Boolean): String {
    if (selectedId == AppSettings.DEFAULT_SIM) return "Predeterminada"
    return sims.find { it.subscriptionId == selectedId }?.label()
        ?: if (canReadSims) "No disponible" else "Elegida"
}

@Composable
private fun SettingsSection(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    ) {
        Column { content() }
    }
}

/** Cerrada por defecto: agrupa lo que la mayoría de usuarios no necesita tocar. */
@Composable
private fun AdvancedSection(content: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) "Abierta" else "Cerrada" }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Configuración avanzada",
                    fontSize = 17.sp,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) { Column { content() } }
        }
    }
}

@Composable
private fun ValueRow(
    icon: ImageVector,
    title: String,
    value: String,
    description: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        // Con letra grande el valor baja a otra línea, en vez de partir el título.
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.padding(end = 12.dp)) {
                Text(text = title, fontSize = 17.sp)
                if (description != null) Text(
                    text = description,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 17.sp)
            Text(
                text = description,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun EditValueDialog(
    title: String,
    description: String,
    initialValue: String,
    sanitize: (String) -> String,
    keyboardType: KeyboardType,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    isValid: (String) -> Boolean = { it.isNotEmpty() }
) {
    // Se abre con el valor seleccionado, para reemplazarlo sin tener que borrarlo.
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialValue, TextRange(0, initialValue.length)))
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = {
                    val clean = sanitize(it.text)
                    value = if (clean == it.text) it
                    else TextFieldValue(clean, TextRange(clean.length))
                },
                singleLine = true,
                supportingText = { Text(description) },
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        },
        confirmButton = {
            TextButton(
                enabled = isValid(value.text),
                onClick = {
                    onSave(value.text)
                    onDismiss()
                }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun SimDialog(
    sims: List<SubscriptionInfo>,
    selectedId: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(AppSettings.DEFAULT_SIM to "Predeterminada del sistema") +
            sims.map { it.subscriptionId to it.label() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tarjeta SIM para enviar") },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                options.forEach { (id, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = id == selectedId,
                                role = Role.RadioButton,
                                onClick = {
                                    onSelect(id)
                                    onDismiss()
                                }
                            )
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = id == selectedId, onClick = null)
                        Text(label, fontSize = 16.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
