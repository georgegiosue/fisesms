package xyz.ggeorge.fisesms.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.core.util.FiseStateResolver
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.data.dao.FiseDao
import xyz.ggeorge.fisesms.data.dao.ReplyChange
import xyz.ggeorge.fisesms.data.entities.AwaitingReplyEntity
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.data.entities.UnmatchedRejectionEntity

data class Balance(val amount: Double, val updatedAt: Long) {
    val label: String get() = formatSoles(amount)
}

/**
 * Respuesta de FISE sobre un vale. [receivedAt] distingue dos respuestas con el mismo texto; [sent]
 * es el vale que se envió, null si el SMS no responde a un envío de la app.
 */
data class CouponReply(
    val fise: Fise,
    val receivedAt: Long,
    val sent: Fise.ToSend?,
    /** La respuesta es de uno de estos vales, y el SMS no dice de cuál. */
    val doubt: List<Fise.ToSend> = emptyList(),
    /** Vales que, con esta respuesta, se sabe que FISE rechazó todos. */
    val rejected: List<Fise.ToSend> = emptyList()
)

/** Un vale cuyo SMS salió y que aún no tiene respuesta. */
data class SentCoupon(val coupon: Fise.ToSend, val sentAt: Long)

/** Lo que se guardó de un SMS. [coupon] es null si era un saldo. */
data class SavedReply(val state: FiseState, val coupon: CouponReply? = null)

/**
 * Única puerta a lo que FISE ha respondido. SmsReceiver escribe aquí y la interfaz lo observa,
 * así que funciona igual con la app abierta o cerrada.
 */
class FiseRepository(
    private val dao: FiseDao,
    private val now: () -> Long = System::currentTimeMillis
) {
    companion object {
        /**
         * Hasta cuándo puede llegar una respuesta tardía. Sin un plazo, un vale que FISE nunca contestó
         * haría dudar de todas las respuestas siguientes.
         */
        const val LATE_REPLY_WINDOW_MS = 2 * 60 * 60 * 1000L
    }

    /** Dos SMS seguidos, o uno que llega mientras se envía otro vale, se atienden de uno en uno. */
    private val mutex = Mutex()

    /** Vales procesados con éxito, el más reciente primero. */
    val processedCoupons: Flow<List<Fise.Processed>> =
        dao.getAllOrderedByProcessedTimestampDesc().map { coupons -> coupons.map { it.toDomain() } }

    /** Todos los saldos consultados, del más antiguo al más reciente. */
    val balanceHistory: Flow<List<Balance>> =
        dao.observeBalances().distinctUntilChanged().map { rows ->
            rows.map { Balance(it.amount, it.timestamp) }
        }

    // Room vuelve a emitir aunque la fila no cambie: sin distinctUntilChanged parecería una
    // respuesta nueva.
    val lastCouponReply: Flow<CouponReply?> =
        dao.observeResult(ProcessingResultEntity.COUPON_ID)
            .distinctUntilChanged()
            .map { it?.toCouponReply() }

    val lastBalance: Flow<Balance?> =
        balanceHistory.map { it.lastOrNull() }

    /** El vale, si ya se canjeó desde este teléfono. */
    suspend fun findProcessed(code: String): Fise.Processed? = dao.findByCode(code)?.toDomain()

    /** Vales enviados que aún pueden recibir respuesta, el más antiguo primero. */
    val awaitingCoupons: Flow<List<SentCoupon>> = dao.observeAwaiting().map { rows ->
        rows.filterNot { it.isExpired() }.map { SentCoupon(it.coupon, it.sentAt) }
    }

    /**
     * Olvida la última respuesta: la siguiente será la de [coupon], o la de otro vale que siga en
     * espera. Se guarda porque puede llegar con la app cerrada y casi nunca dice de qué vale es.
     */
    suspend fun startWaitingFor(coupon: Fise.ToSend) = mutex.withLock {
        forgetExpired()
        dao.clearResult(ProcessingResultEntity.COUPON_ID)
        dao.insertAwaiting(AwaitingReplyEntity(coupon.dni, coupon.code, now()))
    }

    /** El SMS de [coupon] no salió: ninguna respuesta será suya. */
    suspend fun stopWaiting(coupon: Fise.ToSend) = mutex.withLock {
        val last = dao.observeAwaiting().first().lastOrNull { it.coupon == coupon }
        dao.deleteAwaiting(listOfNotNull(last?.id))
    }

    /** Clasifica y guarda un SMS de FISE. */
    suspend fun saveReply(smsBody: String): SavedReply = mutex.withLock {
        val state = FiseStateResolver.determine(smsBody)
        if (state == FiseState.CHECK_BALANCE) {
            FiseStateResolver.balanceAmount(smsBody)?.let { dao.insertBalance(BalanceEntity(it)) }
            return SavedReply(state)
        }

        // Si la plantilla cambió y no se pueden leer los datos, se guarda el texto tal cual:
        // es mejor mostrarlo que dejar al usuario esperando.
        val fise = parse(smsBody, state)
        forgetExpired()
        val awaiting = dao.observeAwaiting().first()
        val reply = ProcessingResultEntity(
            id = ProcessingResultEntity.COUPON_ID,
            state = fise.state.name,
            smsBody = smsBody,
            timestamp = now()
        )
        val saved = when (fise) {
            is Fise.Processed -> saveProcessed(fise, reply, awaiting)
            is Fise.Wrong, is Fise.PreviouslyProcessed -> saveRejection(reply, awaiting)
            // Puede ser un aviso general: no cuenta como respuesta de ningún vale.
            is Fise.SyntaxError, is Fise.ToSend -> reply.about(awaiting.coupons().singleOrNull()).also {
                dao.saveReply(ReplyChange(result = it))
            }
        }
        return SavedReply(fise.state, saved.toCouponReply())
    }

    /** Es la única respuesta que dice de qué vale es, así que puede resolver las dudas anteriores. */
    private suspend fun saveProcessed(
        fise: Fise.Processed,
        reply: ProcessingResultEntity,
        awaiting: List<AwaitingReplyEntity>
    ): ProcessingResultEntity {
        val coupon = Fise.ToSend(fise.dni, fise.code)
        val own = awaiting.find { it.coupon == coupon } ?: awaiting.find { it.code == fise.code }
        val (rejected, matched) = settle(awaiting - listOfNotNull(own).toSet(), dao.getRejections())
        val saved = reply.about(coupon).copy(candidates = rejected.coupons().encode(), isSettled = true)

        // Si aún se espera el último vale, una respuesta tardía de otro no debe ocupar su sitio.
        val last = awaiting.lastOrNull()
        val isWaitingForOther = last != null && last.code != fise.code &&
                dao.observeResult(ProcessingResultEntity.COUPON_ID).first() == null
        dao.saveReply(
            ReplyChange(
                processed = FiseEntity(fise.code, fise.dni, fise.amount),
                result = saved.takeUnless { isWaitingForOther },
                answered = rejected + listOfNotNull(own),
                matched = matched
            )
        )
        return saved
    }

    /** "Errado" y "ya usado" no traen el vale. Con varios en espera no se adivina: se guardan todos. */
    private suspend fun saveRejection(
        reply: ProcessingResultEntity,
        awaiting: List<AwaitingReplyEntity>
    ): ProcessingResultEntity {
        val coupons = awaiting.coupons()
        val rejections = dao.getRejections()
        val (saved, change) = when {
            coupons.size <= 1 && rejections.isEmpty() ->
                reply.about(coupons.firstOrNull()) to ReplyChange(answered = awaiting.take(1))

            // Hay tantos rechazos como vales: se rechazaron todos.
            awaiting.size <= rejections.size + 1 -> {
                val all = if (coupons.size == 1) reply.about(coupons.single())
                else reply.copy(candidates = coupons.encode(), isSettled = true)
                all to ReplyChange(answered = awaiting, matched = rejections)
            }

            else -> {
                val doubt = if (coupons.size == 1) reply.about(coupons.single())
                else reply.copy(candidates = coupons.encode())
                doubt to ReplyChange(unmatched = UnmatchedRejectionEntity(now()))
            }
        }
        dao.saveReply(change.copy(result = saved))
        return saved
    }

    /**
     * Si al llegar un rechazo había tantos vales en espera como rechazos, eran de esos vales. Los
     * enviados después no cuentan: ese rechazo no podía ser suyo.
     */
    private fun settle(
        awaiting: List<AwaitingReplyEntity>,
        rejections: List<UnmatchedRejectionEntity>
    ): Pair<List<AwaitingReplyEntity>, List<UnmatchedRejectionEntity>> {
        for (last in rejections.asReversed()) {
            val sent = awaiting.filter { it.sentAt <= last.receivedAt }
            val received = rejections.filter { it.receivedAt <= last.receivedAt }
            if (sent.size <= received.size) return sent to received
        }
        return emptyList<AwaitingReplyEntity>() to emptyList()
    }

    /** Sin uno de los vales ya no se puede deducir nada de los rechazos que quedaban por asignar. */
    private suspend fun forgetExpired() {
        val expired = dao.observeAwaiting().first().filter { it.isExpired() }
        if (expired.isEmpty()) return
        dao.saveReply(ReplyChange(answered = expired, matched = dao.getRejections()))
    }

    private fun AwaitingReplyEntity.isExpired() = now() - sentAt >= LATE_REPLY_WINDOW_MS

    private val AwaitingReplyEntity.coupon get() = Fise.ToSend(dni, code)

    private fun List<AwaitingReplyEntity>.coupons() = map { it.coupon }.distinct()

    private fun ProcessingResultEntity.about(coupon: Fise.ToSend?) = copy(dni = coupon?.dni, code = coupon?.code)

    private fun List<Fise.ToSend>.encode() = joinToString(";") { "${it.dni} ${it.code}" }.ifEmpty { null }

    private fun decode(candidates: String?) = candidates?.split(';').orEmpty().map {
        Fise.ToSend(it.substringBefore(' '), it.substringAfter(' '))
    }

    private fun ProcessingResultEntity.toCouponReply(): CouponReply {
        val savedState = FiseState.entries.find { it.name == state } ?: FiseState.SYNTAX_ERROR
        val sent = if (dni != null && code != null) Fise.ToSend(dni, code) else null
        val coupons = decode(candidates)
        return CouponReply(
            fise = parse(smsBody, savedState),
            receivedAt = timestamp,
            sent = sent,
            doubt = if (isSettled) emptyList() else coupons,
            rejected = if (isSettled) coupons else emptyList()
        )
    }

    private fun parse(smsBody: String, state: FiseState): Fise = try {
        Fise.fromSMS(smsBody, state)
    } catch (e: Exception) {
        Timber.tag("FiseRepository").e(e, "Respuesta con formato inesperado")
        Fise.SyntaxError(smsBody)
    }
}
