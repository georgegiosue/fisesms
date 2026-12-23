package xyz.ggeorge.fisesms.interactors.implementation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.fisesms.FiseSMSApp
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.framework.notifications.FiseNotificationHelper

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

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val serviceNumber = app.settingsRepository.settings.first().serviceNumber
                if (sms.isFromService(serviceNumber)) handle(app, sms)
            } catch (e: Exception) {
                logger.e(e, "Error procesando SMS en background")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handle(app: FiseSMSApp, sms: SMS) {
        val state = FiseStateResolver.determine(sms.body)

        if (state == FiseState.PROCESSED) {
            val fise = Fise.fromSMS(sms.body, state) as Fise.Processed
            app.fiseDao.upsert(
                FiseEntity(code = fise.code, dni = fise.dni, amount = fise.amount)
            )
        }

        app.fiseDao.upsertResult(
            ProcessingResultEntity(
                id = if (state == FiseState.CHECK_BALANCE) ProcessingResultEntity.BALANCE_ID
                else ProcessingResultEntity.COUPON_ID,
                state = state.name,
                smsBody = sms.body,
            )
        )

        FiseNotificationHelper.showResultNotification(app, state, sms.body)
    }
}
