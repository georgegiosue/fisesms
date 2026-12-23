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
import xyz.ggeorge.fisesms.data.SavedReply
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

    fun showResultNotification(context: Context, saved: SavedReply, smsBody: String, me: FiseAgent?) {
        val fiseState = saved.state
        val reply = saved.coupon
        val fise = reply?.fise
        val (title, text) = when {
            fise is Fise.Processed ->
                "Ingresaron ${fise.amountLabel}" to
                        (listOf("Vale procesado: ${Fise.ToSend.formatCode(fise.code)}, DNI ${fise.dni}") +
                                reply.rejected.map { "Rechazado: ${Fise.ToSend.formatCode(it.code)}" })
                            .joinToString("\n")

            fise is Fise.Wrong && reply.doubt.isEmpty() && reply.rejected.isEmpty() ->
                "DNI o vale incorrecto" to "No ingresó dinero. Corrige los datos y vuelve a enviar."

            fise is Fise.Wrong || fise is Fise.PreviouslyProcessed -> {
                // El mismo texto que verá al abrir el resultado.
                val status = CouponStatus.Answered(
                    fise, sent = null, doubt = reply.doubt, rejected = reply.rejected
                )
                val outcome = transactionOutcome(status, me)
                val lines = outcome?.facts.orEmpty().map { "${it.label}: ${it.value}" } +
                        outcome?.coupons.orEmpty().map { Fise.ToSend.formatCode(it.code) }
                outcome?.title.orEmpty() to (listOfNotNull(outcome?.message) + lines).joinToString("\n")
            }

            fiseState == FiseState.CHECK_BALANCE ->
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
