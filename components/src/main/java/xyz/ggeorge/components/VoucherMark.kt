package xyz.ggeorge.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.ggeorge.theme.SignalColors

/** Cómo quedó un vale. Solo el verde significa que ingresó dinero y solo el rojo, que hay algo que corregir. */
enum class VoucherMark(val label: String, val color: Color, val icon: ImageVector) {
    REDEEMED("Canjeado", SignalColors.Money, Icons.Rounded.Check),
    USED("Ya usado", SignalColors.Neutral, Icons.Rounded.History),
    WRONG("Errado", SignalColors.Stop, Icons.Rounded.Close),
    NOT_SENT("No enviado", SignalColors.Stop, Icons.Rounded.Close),
    NO_REPLY("Sin respuesta", SignalColors.Neutral, Icons.Rounded.Schedule)
}

@Composable
internal fun VoucherPill(mark: VoucherMark, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .shadow(3.dp, CircleShape)
            .background(mark.color, CircleShape)
            .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(mark.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(text = mark.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
