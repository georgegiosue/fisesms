package xyz.ggeorge.fisesms.framework.ui.navigation.screens.transactions

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import xyz.ggeorge.components.FiseVoucher
import xyz.ggeorge.components.VoucherMark
import xyz.ggeorge.components.VoucherPhase
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.framework.ui.lib.HANDWRITTEN_DATE
import xyz.ggeorge.fisesms.framework.ui.lib.TIME
import xyz.ggeorge.fisesms.framework.ui.lib.formatDate
import xyz.ggeorge.fisesms.framework.ui.lib.friendlyDay
import xyz.ggeorge.theme.SignalColors

internal data class CouponDay(val label: String, val coupons: List<Fise.Processed>)

/** Los vales de un mes y lo que sumaron. */
internal data class CouponMonth(val label: String, val days: List<CouponDay>) {
    val count: Int get() = days.sumOf { it.coupons.size }
    val total: Double get() = days.sumOf { day -> day.coupons.sumOf { it.amount ?: 0.0 } }
}

/** Agrupa sin reordenar: [coupons] ya viene del más nuevo al más viejo. */
internal fun groupByMonth(
    coupons: List<Fise.Processed>,
    now: Long = System.currentTimeMillis()
): List<CouponMonth> = coupons
    .groupBy { it.processedAt?.let { date -> formatDate(date, "MMMM yyyy") } ?: "Sin fecha" }
    .map { (month, inMonth) ->
        CouponMonth(
            label = month.replaceFirstChar(Char::uppercase),
            days = inMonth
                .groupBy { it.processedAt?.let { date -> friendlyDay(date, now) }.orEmpty() }
                .map { (day, inDay) -> CouponDay(day, inDay) }
        )
    }

/** Los vales canjeados, dibujados enteros y ordenados por día, como el fajo que guarda el agente. */
@Composable
internal fun CouponHistory(coupons: List<Fise.Processed>) {
    val months = remember(coupons) { groupByMonth(coupons) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp)
    ) {
        months.forEachIndexed { index, month ->
            item(key = "mes ${month.label}") {
                MonthHeader(month, Modifier.padding(top = if (index == 0) 0.dp else 28.dp))
            }
            month.days.forEach { day ->
                item(key = "día ${month.label} ${day.label}") {
                    Text(
                        text = day.label,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .padding(top = 20.dp)
                            .semantics { heading() }
                    )
                }
                items(day.coupons, key = { it.code }) { coupon ->
                    CouponItem(coupon, Modifier.padding(top = 10.dp, bottom = 26.dp))
                }
            }
        }
    }
}

@Composable
private fun CouponItem(coupon: Fise.Processed, modifier: Modifier = Modifier) {
    Column(modifier = modifier.semantics(mergeDescendants = true) { }) {
        Row(
            modifier = Modifier.padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = coupon.processedAt?.let { formatDate(it, TIME) }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = coupon.amountLabel,
                style = MaterialTheme.typography.titleMedium,
                color = if (isSystemInDarkTheme()) SignalColors.MoneyOnDark else SignalColors.Money
            )
        }
        FiseVoucher(
            coupon = Fise.ToSend(coupon.dni, coupon.code),
            phase = VoucherPhase.DONE,
            mark = VoucherMark.REDEEMED,
            redeemedOn = coupon.processedAt?.let { formatDate(it, HANDWRITTEN_DATE) },
            amount = coupon.amount,
            animateMark = false,
            // Cada papel cae un poco distinto, pero siempre igual.
            tilt = (coupon.code.hashCode().mod(5) - 2) * 0.6f
        )
    }
}

@Composable
private fun MonthHeader(month: CouponMonth, modifier: Modifier = Modifier) {
    Column(modifier = modifier.semantics(mergeDescendants = true) { heading() }) {
        Text(
            text = month.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = formatSoles(month.total), style = MaterialTheme.typography.headlineLarge)
        Text(
            text = if (month.count == 1) "Ingresaron con 1 vale" else "Ingresaron con ${month.count} vales",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
