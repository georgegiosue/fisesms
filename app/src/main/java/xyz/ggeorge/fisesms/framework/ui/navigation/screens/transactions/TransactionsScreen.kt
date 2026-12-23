package xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.ScreenTitle
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistorySection
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistoryUiState
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistoryViewModel

private val HistorySection.label
    get() = when (this) {
        HistorySection.COUPONS -> "Vales"
        HistorySection.BALANCE -> "Saldo"
    }

@Composable
fun TransactionsRoute(vm: HistoryViewModel) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    TransactionsScreen(state, vm.query, vm::onSearch, vm::onSectionChange)
}

@Composable
private fun TransactionsScreen(
    state: HistoryUiState,
    query: String,
    onSearch: (String) -> Unit,
    onSectionChange: (HistorySection) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(Modifier.padding(horizontal = 24.dp)) { ScreenTitle("Historial") }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp)
        ) {
            HistorySection.entries.forEachIndexed { index, item ->
                SegmentedButton(
                    selected = item == state.section,
                    onClick = { onSectionChange(item) },
                    shape = SegmentedButtonDefaults.itemShape(index, HistorySection.entries.size),
                    label = { Text(item.label, fontSize = 16.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (state.isLoading) {
            // Room responde enseguida: no mostrar "Sin vales" mientras carga.
        } else if (state.section == HistorySection.BALANCE) {
            if (state.balances.isEmpty()) {
                EmptyMessage(
                    icon = Icons.AutoMirrored.Outlined.ShowChart,
                    title = "Todavía no hay saldos",
                    message = "Consulta tu saldo en Procesar\ny aquí verás cómo cambia."
                )
            } else {
                Box(Modifier.padding(horizontal = 24.dp)) { BalanceHistory(state.balances) }
            }
        } else if (!state.hasCoupons) {
            EmptyMessage(
                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                title = "Todavía no hay vales",
                message = "Los vales FISE que proceses\naparecerán aquí."
            )
        } else {
            SearchField(
                query = query,
                onSearch = onSearch,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
            )
            if (state.coupons.isEmpty()) {
                EmptyMessage(
                    icon = Icons.Outlined.SearchOff,
                    title = "No se encontró ningún vale",
                    message = "Busca por el DNI, el número del vale\no una fecha, como 23/12 o diciembre.",
                    top = 24.dp
                )
            } else {
                CouponHistory(state.coupons, state.isSearching)
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onSearch: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onSearch,
        modifier = modifier,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        textStyle = LocalTextStyle.current.copy(fontSize = 18.sp),
        label = { Text("DNI, vale o fecha", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onSearch("") }) {
                Icon(Icons.Filled.Clear, contentDescription = "Borrar la búsqueda")
            }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        // Ya se busca al escribir: el botón solo quita el teclado de en medio.
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() })
    )
}

@Composable
private fun EmptyMessage(icon: ImageVector, title: String, message: String, top: Dp = 80.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = top),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .alpha(0.4f)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Text(
                text = message,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
