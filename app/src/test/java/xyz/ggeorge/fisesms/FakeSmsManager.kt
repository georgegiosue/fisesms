package xyz.ggeorge.fisesms

import kotlinx.coroutines.CompletableDeferred
import xyz.ggeorge.core.domain.SMS
import xyz.ggeorge.fisesms.interactors.abstraction.ISMSManager

class FakeSmsManager : ISMSManager {
    val sent = mutableListOf<Pair<SMS, Int>>()
    var confirmation: CompletableDeferred<Unit>? = null

    override suspend fun send(sms: SMS, subscriptionId: Int) {
        sent += sms to subscriptionId
        confirmation?.await()
    }
}
