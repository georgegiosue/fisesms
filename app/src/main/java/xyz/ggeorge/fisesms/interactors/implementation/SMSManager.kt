package xyz.ggeorge.fisesms.interactors.implementation

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.interactors.abstraction.ISMSManager
import xyz.ggeorge.fisesms.interactors.abstraction.SmsSendException
import java.util.UUID
import kotlin.coroutines.resume

class SMSManager(private val context: Context) : ISMSManager {

    private companion object {
        // Amplio a propósito: Android puede pedir al usuario que confirme el envío a un número corto.
        const val SENT_TIMEOUT_MS = 120_000L
    }

    override suspend fun send(sms: SMS, subscriptionId: Int) {
        val resultCode = try {
            withTimeoutOrNull(SENT_TIMEOUT_MS) { sendAndAwait(sms, subscriptionId) }
        } catch (e: SecurityException) {
            Timber.e(e, "Envío de SMS sin permiso")
            throw SmsSendException("Falta el permiso de SMS o de teléfono para enviar el mensaje.")
        } catch (e: IllegalArgumentException) {
            Timber.e(e, "SMS rechazado por el sistema")
            throw SmsSendException("No se pudo enviar el SMS. Revisa el número de servicio en Ajustes.")
        }

        if (resultCode != Activity.RESULT_OK) throw SmsSendException(describe(resultCode))
    }

    private suspend fun sendAndAwait(sms: SMS, subscriptionId: Int): Int =
        suspendCancellableCoroutine { continuation ->
            // Acción única por envío, para no confundir la confirmación con la de otro SMS.
            val action = "${context.packageName}.SMS_SENT.${UUID.randomUUID()}"

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val code = resultCode
                    context.unregisterReceiver(this)
                    if (continuation.isActive) continuation.resume(code)
                }
            }
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            continuation.invokeOnCancellation {
                runCatching { context.unregisterReceiver(receiver) }
            }

            val sentIntent = PendingIntent.getBroadcast(
                context,
                0,
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )

            try {
                smsManagerFor(subscriptionId)
                    .sendTextMessage(sms.phone, null, sms.body, sentIntent, null)
            } catch (e: Exception) {
                runCatching { context.unregisterReceiver(receiver) }
                throw e
            }
        }

    @Suppress("DEPRECATION")
    private fun smsManagerFor(subscriptionId: Int): SmsManager {
        val useDefault = subscriptionId == AppSettings.DEFAULT_SIM
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(SmsManager::class.java)
            if (useDefault) manager else manager.createForSubscriptionId(subscriptionId)
        } else {
            if (useDefault) SmsManager.getDefault()
            else SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
        }
    }

    private fun describe(resultCode: Int?): String = when (resultCode) {
        null -> "Android no confirmó el envío. Revisa tus mensajes antes de reintentar."
        SmsManager.RESULT_ERROR_RADIO_OFF ->
            "El teléfono está en modo avión o sin SIM activa."

        SmsManager.RESULT_ERROR_NO_SERVICE ->
            "Sin señal. Intenta de nuevo cuando tengas cobertura."

        SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED,
        SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED ->
            "Android bloqueó el envío a este número. Permite los SMS premium para Fise SMS en los ajustes del teléfono."

        else -> "No se pudo enviar el SMS. Revisa tu señal, tu saldo y la SIM elegida en Ajustes."
    }
}
