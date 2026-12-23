package xyz.ggeorge.fisesms.framework.ui.navigation.screens.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AirlineStops
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Tag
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGate
import xyz.ggeorge.fisesms.framework.ui.lib.rememberPermissionGranted
import xyz.ggeorge.fisesms.framework.ui.lib.showPermissionDenied
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.SectionLabel
import xyz.ggeorge.fisesms.framework.ui.viewmodels.SettingsViewModel

private enum class SettingsDialog { ALIAS, SERVICE_NUMBER, SIM }

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel,
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsState()
    var openDialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }

    val canReadSims = rememberPermissionGranted(Manifest.permission.READ_PHONE_STATE)
    val sims = remember(canReadSims, openDialog) {
        if (canReadSims) activeSims(context) else emptyList()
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
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Ajustes",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.37.sp
        )

        Spacer(modifier = Modifier.height(32.dp))

        SettingsSection("GENERAL") {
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
        }

        Spacer(modifier = Modifier.height(32.dp))

        AdvancedSection {
            SwitchRow(
                icon = Icons.Filled.PhotoCamera,
                title = "Escanear vale con la cámara",
                description = "Función sin mantenimiento: puede fallar o dejar de funcionar. " +
                        "La foto se envía por Internet a un servidor que lee el DNI y el código.",
                checked = settings.couponScanEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) withCamera { viewModel.setCouponScanEnabled(true) }
                    else viewModel.setCouponScanEnabled(false)
                }
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
    }

    val closeDialog = { openDialog = null }
    when (openDialog) {
        SettingsDialog.ALIAS -> EditValueDialog(
            title = "Alias del agente",
            description = "Se incluye en cada SMS que se envía a FISE.",
            initialValue = settings.alias,
            sanitize = { input -> input.filter { it.isLetterOrDigit() }.take(10) },
            keyboardType = KeyboardType.Ascii,
            onSave = viewModel::setAlias,
            onDismiss = closeDialog
        )

        SettingsDialog.SERVICE_NUMBER -> EditValueDialog(
            title = "Número de servicio de FISE",
            description = "Los SMS se envían a este número y desde él se aceptan las respuestas.",
            initialValue = settings.serviceNumber,
            sanitize = { input -> input.filter { it in '0'..'9' }.take(15) },
            keyboardType = KeyboardType.Number,
            onSave = viewModel::setServiceNumber,
            onDismiss = closeDialog
        )

        SettingsDialog.SIM -> SimDialog(
            sims = sims,
            selectedId = settings.simSubscriptionId,
            onSelect = viewModel::setSimSubscriptionId,
            onDismiss = closeDialog
        )

        null -> {}
    }
}

@SuppressLint("MissingPermission") // Solo se llama con READ_PHONE_STATE concedido.
private fun activeSims(context: Context): List<SubscriptionInfo> =
    @Suppress("DEPRECATION")
    SubscriptionManager.from(context).activeSubscriptionInfoList.orEmpty()

private fun SubscriptionInfo.label() = "SIM ${simSlotIndex + 1} — $carrierName"

private fun simLabel(selectedId: Int, sims: List<SubscriptionInfo>, canReadSims: Boolean): String {
    if (selectedId == AppSettings.DEFAULT_SIM) return "Predeterminada"
    return sims.find { it.subscriptionId == selectedId }?.label()
        ?: if (canReadSims) "No disponible" else "Elegida"
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    SectionLabel(title, modifier = Modifier.padding(bottom = 10.dp))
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
            AnimatedVisibility(visible = expanded) { content() }
        }
    }
}

@Composable
private fun ValueRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = title, fontSize = 17.sp, modifier = Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = 180.dp)
        )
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
                style = MaterialTheme.typography.bodySmall,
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
    onDismiss: () -> Unit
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
                enabled = value.text.isNotEmpty(),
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
