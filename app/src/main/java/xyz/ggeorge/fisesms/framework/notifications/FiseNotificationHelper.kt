package xyz.ggeorge.fisesms.framework.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.core.util.FiseStateResolver
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.R
import xyz.ggeorge.fisesms.framework.ui.activities.MainActivity
import xyz.ggeorge.fisesms.framework.ui.navigation.screens.process.transactionOutcome
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus

object FiseNotificationHelper {

    private const val CHANNEL_ID = "fise_results_channel"

    // Uno por tipo: el saldo no debe reemplazar el aviso de un vale sin leer.
    private const val COUPON_NOTIFICATION_ID = 1001
    private const val BALANCE_NOTIFICATION_ID = 1002

    /** El usuario tocó el aviso de un vale: hay que abrir su resultado. */
    const val EXTRA_OPEN_RESULT = "open_result"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Resultados FISE",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notificaciones de resultados de procesamiento de vales FISE"
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    fun showResultNotification(context: Context, fiseState: FiseState, smsBody: String, me: FiseAgent?) {
        val (title, text) = when (fiseState) {
            FiseState.PROCESSED -> {
                val fise = Fise.fromSMS(smsBody, fiseState) as Fise.Processed
                "Ingresaron ${fise.amountLabel}" to
                        "Vale procesado: ${Fise.ToSend.formatCode(fise.code)}, DNI ${fise.dni}"
            }

            FiseState.PREVIOUSLY_PROCESSED -> {
                // El mismo texto que verá al abrir el resultado.
                val reply = CouponStatus.Answered(Fise.fromSMS(smsBody, fiseState), sent = null)
                val outcome = transactionOutcome(reply, me)
                val lines = outcome?.facts.orEmpty().map { "${it.label}: ${it.value}" }
                outcome?.title.orEmpty() to (listOfNotNull(outcome?.message) + lines).joinToString("\n")
            }

            FiseState.WRONG ->
                "DNI o vale incorrecto" to "No ingresó dinero. Corrige los datos y vuelve a enviar."

            FiseState.CHECK_BALANCE ->
                "Saldo contable" to (FiseStateResolver.balanceAmount(smsBody)?.let(::formatSoles) ?: smsBody)

            else -> "Respuesta de FISE" to smsBody
        }

        val isBalance = fiseState == FiseState.CHECK_BALANCE
        val notificationId = if (isBalance) BALANCE_NOTIFICATION_ID else COUPON_NOTIFICATION_ID

        val intent = Intent(context, MainActivity::class.java).apply {
            // SINGLE_TOP: reutiliza la pantalla abierta en vez de recrearla y perder su estado.
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_RESULT, !isBalance)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notify(notificationId, notification)
    }
}
