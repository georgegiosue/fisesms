package xyz.ggeorge.fisesms.interactors.implementation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.fisesms.FiseSMSApp
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.framework.notifications.FiseNotificationHelper
import xyz.ggeorge.fisesms.interactors.abstraction.SmsSendException

class SmsReceiver : BroadcastReceiver() {

    private val logger = Timber.tag("SmsReceiver")

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        // Un SMS largo llega en varias partes dentro del mismo intent.
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        val sender = parts.firstOrNull()?.displayOriginatingAddress ?: return
        val sms = SMS(sender, parts.joinToString("") { it.displayMessageBody.orEmpty() })

        val app = context.applicationContext as FiseSMSApp
        val pendingResult = goAsync()

        app.applicationScope.launch {
            var balanceRequest: AppSettings? = null
            try {
                val settings = app.settingsRepository.settings.first()
                if (sms.isFromService(settings.serviceNumber)) {
                    val reply = app.fiseRepository.saveReply(sms.body)
                    FiseNotificationHelper.showResultNotification(app, reply, sms.body, settings.agent)
                    balanceRequest = settings.takeIf { it.shouldCheckBalanceAfter(reply.state) }
                }
            } catch (e: Exception) {
                logger.e(e, "Error procesando SMS en background")
            } finally {
                pendingResult.finish()
            }
            // Después de finish(): esperar la confirmación del envío puede pasar del tiempo que
            // Android da a un receiver.
            balanceRequest?.let { requestBalance(app, it) }
        }
    }

    /** Se pide desde aquí, y no desde la pantalla, para que funcione con la app cerrada. */
    private suspend fun requestBalance(app: FiseSMSApp, settings: AppSettings) {
        try {
            SMSManager(app).send(
                SMS(settings.serviceNumber, Fise.balancePayload(settings.alias)),
                settings.simSubscriptionId
            )
        } catch (e: SmsSendException) {
            // El vale ya se canjeó; el saldo se puede consultar a mano.
            logger.w(e, "No se pudo pedir el saldo tras el canje")
        }
    }
}
