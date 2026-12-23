package xyz.ggeorge.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.ggeorge.theme.SignalColors

/** Un vale en una fila: miniatura del papel, qué pasó y su número. */
@Composable
fun VoucherRow(
    title: String,
    detail: String,
    mark: VoucherMark?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick == null) Modifier
                else Modifier.clickable(role = Role.Button, onClickLabel = "Ver detalle", onClick = onClick)
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        VoucherThumbnail(mark)
        Column(modifier = Modifier.weight(1f)) {
            // Sin toque, la fila es para comparar los números con los del papel: grandes y en una línea.
            if (onClick == null) BasicText(
                text = title,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 23.sp),
                style = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            ) else Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = detail,
                fontSize = if (onClick == null) 18.sp else 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onClick != null) Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** El mismo papel de [FiseVoucher], tan pequeño que solo quedan el código, el DNI a mano y la etiqueta. */
@Composable
private fun VoucherThumbnail(mark: VoucherMark?) {
    val edge = MaterialTheme.colorScheme.outlineVariant

    Canvas(Modifier.size(width = 58.dp, height = 40.dp)) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(2.dp.toPx())
        drawRoundRect(SignalColors.Paper, cornerRadius = corner)
        drawRoundRect(edge, cornerRadius = corner, style = Stroke(1.dp.toPx()))

        fun line(left: Float, top: Float, width: Float, thickness: Float, color: Color) = drawRect(
            color = color,
            topLeft = Offset(w * left, h * top),
            size = Size(w * width, thickness.dp.toPx())
        )
        line(left = 0.22f, top = 0.20f, width = 0.56f, thickness = 1.5f, color = Color(0xFFB4B8C2))
        line(left = 0.15f, top = 0.38f, width = 0.70f, thickness = 3.5f, color = SignalColors.Ink)
        line(left = 0.15f, top = 0.70f, width = 0.34f, thickness = 2f, color = Pen)

        if (mark != null) {
            val pill = Size(w * 0.40f, h * 0.26f)
            drawRoundRect(mark.color, Offset(w * 0.66f, h * 0.80f), pill, CornerRadius(pill.height / 2))
        }
    }
}
