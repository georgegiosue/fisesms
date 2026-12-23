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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.ScreenTitle
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistoryUiState
import xyz.ggeorge.fisesms.framework.ui.viewmodels.HistoryViewModel

private enum class HistorySection(val label: String) { COUPONS("Vales"), BALANCE("Saldo") }

@Composable
fun TransactionsRoute(vm: HistoryViewModel) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    TransactionsScreen(state)
}

@Composable
private fun TransactionsScreen(state: HistoryUiState) {
    var section by rememberSaveable { mutableStateOf(HistorySection.COUPONS) }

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
                    selected = item == section,
                    onClick = { section = item },
                    shape = SegmentedButtonDefaults.itemShape(index, HistorySection.entries.size),
                    label = { Text(item.label, fontSize = 16.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (state.isLoading) {
            // Room responde enseguida: no mostrar "Sin vales" mientras carga.
        } else if (section == HistorySection.BALANCE) {
            if (state.balances.isEmpty()) {
                EmptyMessage(
                    icon = Icons.AutoMirrored.Outlined.ShowChart,
                    title = "Todavía no hay saldos",
                    message = "Consulta tu saldo en Procesar\ny aquí verás cómo cambia."
                )
            } else {
                Box(Modifier.padding(horizontal = 24.dp)) { BalanceHistory(state.balances) }
            }
        } else if (state.coupons.isEmpty()) {
            EmptyMessage(
                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                title = "Todavía no hay vales",
                message = "Los vales FISE que proceses\naparecerán aquí."
            )
        } else {
            CouponHistory(state.coupons)
        }
    }
}

@Composable
private fun EmptyMessage(icon: ImageVector, title: String, message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 80.dp),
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
                style = MaterialTheme.typography.titleMedium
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
