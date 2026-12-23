package xyz.ggeorge.fisesms.interactors.abstraction

import xyz.ggeorge.core.domain.SMS

/** El mensaje está redactado para mostrarse al usuario. */
class SmsSendException(message: String) : Exception(message)

interface ISMSManager {

    /**
     * Envía el SMS y suspende hasta que Android confirma que salió del teléfono.
     * @throws SmsSendException si no se pudo enviar o confirmar.
     */
    suspend fun send(sms: SMS, subscriptionId: Int)
}
