package xyz.ggeorge.fisesms.framework.ui.navigation.screens.process

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.exceptions.FiseError
import xyz.ggeorge.core.domain.state.ProcessState
import java.text.SimpleDateFormat
import java.util.Locale

data class TransactionResultColors(
    val successColor: Color,
    val warningColor: Color,
    val errorColor: Color
)

@Composable
fun TransactionResult(
    processState: ProcessState,
    result: Fise?,
    lastFiseSent: Fise.ToSend?,
    fiseError: FiseError,
    accentColors: TransactionResultColors,
    modifier: Modifier = Modifier
) {
    when (processState) {
        ProcessState.INITIAL -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Sin transacciones",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        ProcessState.SENDING_COUPON -> ProcessingIndicator(
            title = "Enviando SMS",
            detail = "Esperando que el teléfono confirme el envío…",
            modifier = modifier
        )

        ProcessState.PROCESSING_COUPON -> ProcessingIndicator(
            title = "Procesando vale",
            detail = "SMS enviado. Esperando la respuesta de FISE…",
            modifier = modifier
        )

        ProcessState.COUPON_RECEIVED -> {
            var visible by remember(result) { mutableStateOf(false) }
            LaunchedEffect(result) {
                visible = true
            }

            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(400)) + slideInVertically(tween(300))
            ) {
                when (result) {
                    is Fise.Processed -> ResultRow(
                        icon = Icons.Rounded.CheckCircle,
                        accentColor = accentColors.successColor,
                        title = "Vale procesado: ${result.amountLabel}",
                        detail = "Vale: ${result.code}\nDNI: ${result.dni}",
                        modifier = modifier
                    )

                    is Fise.PreviouslyProcessed -> ResultRow(
                        icon = Icons.Rounded.Warning,
                        accentColor = accentColors.warningColor,
                        title = "Vale ya utilizado",
                        detail = listOfNotNull(
                            lastFiseSent?.let { "Vale: ${it.code}" },
                            result.date?.let {
                                "Se procesó el " +
                                        SimpleDateFormat("d MMM yyyy, HH:mm", Locale("es", "PE")).format(it)
                            },
                            "Agente: ${result.agentDNI}"
                        ).joinToString("\n"),
                        modifier = modifier
                    )

                    is Fise.Wrong -> ResultRow(
                        icon = Icons.Rounded.Cancel,
                        accentColor = accentColors.errorColor,
                        title = "DNI o vale incorrecto",
                        detail = "Compara los datos con el vale, corrígelos y vuelve a enviar.",
                        modifier = modifier
                    )

                    is Fise.SyntaxError -> ResultRow(
                        icon = Icons.Rounded.Cancel,
                        accentColor = accentColors.errorColor,
                        title = "Respuesta de FISE",
                        detail = result.msg,
                        modifier = modifier
                    )

                    is Fise.ToSend, null -> {}
                }
            }
        }

        ProcessState.ERROR_PROCESSING_COUPON -> {
            var visible by remember(processState, fiseError) { mutableStateOf(false) }
            LaunchedEffect(processState, fiseError) {
                visible = true
            }

            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(400)) + slideInVertically(tween(300))
            ) {
                ResultRow(
                    icon = Icons.Rounded.Cancel,
                    accentColor = accentColors.errorColor,
                    title = "No se envió el vale",
                    detail = fiseError.message,
                    modifier = modifier
                )
            }
        }

        ProcessState.NO_RESPONSE -> ResultRow(
            icon = Icons.Rounded.Warning,
            accentColor = accentColors.warningColor,
            title = "FISE aún no responde",
            detail = "El SMS sí se envió. Si la respuesta llega más tarde, aparecerá aquí.",
            modifier = modifier
        )
    }
}

@Composable
private fun ProcessingIndicator(title: String, detail: String, modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "processing")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 3.dp,
                strokeCap = StrokeCap.Round,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.graphicsLayer(alpha = pulse)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ResultRow(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    detail: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = accentColor.copy(alpha = 0.08f)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 20.sp
                )
            }
        }
    }
}
