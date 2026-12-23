package xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.ggeorge.components.ChartPoint
import xyz.ggeorge.components.LineChart
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.data.Balance
import xyz.ggeorge.fisesms.framework.ui.lib.SHORT_DATE
import xyz.ggeorge.fisesms.framework.ui.lib.formatDate
import xyz.ggeorge.fisesms.framework.ui.lib.friendlyDate
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.SectionTitle
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private enum class Period(val label: String, val days: Long?) {
    MONTH("30 días", 30),
    QUARTER("3 meses", 90),
    ALL("Todo", null)
}

/** Un saldo y cuánto cambió respecto a la consulta anterior; null en la primera. */
private data class BalanceChange(val balance: Balance, val change: Double?)

/** @param balances del más antiguo al más reciente; al menos uno. */
@Composable
fun BalanceHistory(balances: List<Balance>, modifier: Modifier = Modifier) {
    var period by rememberSaveable { mutableStateOf(Period.ALL) }

    val changes = remember(balances) {
        balances.mapIndexed { i, balance ->
            BalanceChange(balance, balances.getOrNull(i - 1)?.let { balance.amount - it.amount })
        }
    }
    val visible = remember(changes, period) {
        val since = period.days?.let { System.currentTimeMillis() - TimeUnit.DAYS.toMillis(it) } ?: 0L
        changes.filter { it.balance.updatedAt >= since }
    }
    // Al cambiar de periodo o llegar un saldo nuevo se vuelve a señalar el último.
    var selected by rememberSaveable(period, balances.size) { mutableIntStateOf(visible.lastIndex) }
    val shown = visible.getOrNull(selected) ?: changes.last()

    LazyColumn(modifier = modifier.fillMaxWidth()) {
        item {
            Text(
                text = friendlyDate(shown.balance.updatedAt),
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(text = shown.balance.label, style = MaterialTheme.typography.headlineLarge)
            shown.change?.let { Text(text = describeChange(it), fontSize = 16.sp) }
            Spacer(Modifier.height(16.dp))
        }

        // Los periodos solo aportan algo si hay consultas de hace más de un mes.
        val span = balances.last().updatedAt - balances.first().updatedAt
        if (span > TimeUnit.DAYS.toMillis(30)) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Period.entries.forEach {
                    FilterChip(
                        selected = it == period,
                        onClick = { period = it },
                        label = { Text(it.label, fontSize = 16.sp, maxLines = 1) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        item {
            if (visible.size >= 2) {
                val points = remember(visible) {
                    visible.map { ChartPoint(it.balance.updatedAt, it.balance.amount) }
                }
                LineChart(
                    points = points,
                    selected = selected,
                    onSelect = { selected = it },
                    valueLabel = ::axisLabel,
                    dateLabel = { formatDate(Date(it), SHORT_DATE) },
                    description = "Gráfica del saldo contable: de ${visible.first().balance.label} " +
                            "a ${visible.last().balance.label}. La lista de abajo tiene todos los valores.",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                )
                Text(
                    text = "Toca la gráfica para ver cada día.",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            } else {
                Text(
                    text = if (balances.size < 2) "La gráfica aparecerá cuando consultes tu saldo otra vez."
                    else "No hay suficientes consultas en este periodo.",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(24.dp))
            SectionTitle("Todas las consultas")
            Spacer(Modifier.height(4.dp))
        }

        items(visible.asReversed()) { item ->
            BalanceRow(item)
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun BalanceRow(item: BalanceChange) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = friendlyDate(item.balance.updatedAt),
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(text = item.balance.label, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            item.change?.takeIf { !it.isZero() }?.let {
                Text(
                    text = (if (it > 0) "+ " else "− ") + formatSoles(abs(it)),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun Double.isZero() = abs(this) < 0.005

private fun describeChange(change: Double): String = when {
    change.isZero() -> "Igual que en la consulta anterior"
    change > 0 -> "Subió ${formatSoles(change)} desde la consulta anterior"
    else -> "Bajó ${formatSoles(-change)} desde la consulta anterior"
}

/** Sin decimales, salvo que el saldo apenas varíe. */
private fun axisLabel(value: Double): String =
    if (value % 1.0 == 0.0) "S/ " + String.format(Locale.US, "%,.0f", value) else formatSoles(value)
