package xyz.ggeorge.fisesms.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.state.FiseState
import xyz.ggeorge.core.util.FiseStateResolver
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.data.dao.FiseDao
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity

data class Balance(val amount: Double, val updatedAt: Long) {
    val label: String get() = formatSoles(amount)
}

/**
 * Respuesta de FISE sobre un vale. [receivedAt] distingue dos respuestas con el mismo texto; [sent]
 * es el vale que se envió, null si el SMS no responde a un envío de la app.
 */
data class CouponReply(val fise: Fise, val receivedAt: Long, val sent: Fise.ToSend?)

/**
 * Única puerta a lo que FISE ha respondido. SmsReceiver escribe aquí y la interfaz lo observa,
 * así que funciona igual con la app abierta o cerrada.
 */
class FiseRepository(private val dao: FiseDao) {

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

    /**
     * Olvida la última respuesta: la siguiente será la de [coupon]. Se guarda porque la respuesta
     * puede llegar con la app cerrada y casi nunca dice de qué vale es.
     */
    suspend fun startWaitingFor(coupon: Fise.ToSend) {
        dao.clearResult(ProcessingResultEntity.COUPON_ID)
        dao.upsertResult(
            ProcessingResultEntity(
                id = ProcessingResultEntity.PENDING_ID,
                state = coupon.state.name,
                smsBody = "",
                dni = coupon.dni,
                code = coupon.code
            )
        )
    }

    /** El SMS no salió: ninguna respuesta será de ese vale. */
    suspend fun stopWaiting() = dao.clearResult(ProcessingResultEntity.PENDING_ID)

    /** Clasifica y guarda un SMS de FISE. Devuelve el estado con el que quedó guardado. */
    suspend fun saveReply(smsBody: String): FiseState {
        val state = FiseStateResolver.determine(smsBody)
        if (state == FiseState.CHECK_BALANCE) {
            FiseStateResolver.balanceAmount(smsBody)?.let { dao.insertBalance(BalanceEntity(it)) }
            return state
        }

        // Si la plantilla cambió y no se pueden leer los datos, se guarda el texto tal cual:
        // es mejor mostrarlo que dejar al usuario esperando.
        val fise = parse(smsBody, state)
        val sent = dao.observeResult(ProcessingResultEntity.PENDING_ID).first()
        if (fise is Fise.Processed && sent != null && fise.code != sent.code) {
            // Respuesta tardía de un vale anterior: el dinero ingresó, pero se sigue esperando la del
            // vale pendiente.
            dao.upsert(FiseEntity(fise.code, fise.dni, fise.amount))
            return fise.state
        }
        val reply = ProcessingResultEntity(
            id = ProcessingResultEntity.COUPON_ID,
            state = fise.state.name,
            smsBody = smsBody,
            dni = sent?.dni,
            code = sent?.code
        )
        if (fise is Fise.Processed) {
            dao.saveProcessed(FiseEntity(fise.code, fise.dni, fise.amount), reply)
        } else {
            dao.upsertResult(reply)
        }
        stopWaiting()
        return fise.state
    }

    private fun ProcessingResultEntity.toCouponReply(): CouponReply {
        val savedState = FiseState.entries.find { it.name == state } ?: FiseState.SYNTAX_ERROR
        val sent = if (dni != null && code != null) Fise.ToSend(dni, code) else null
        return CouponReply(parse(smsBody, savedState), timestamp, sent)
    }

    private fun parse(smsBody: String, state: FiseState): Fise = try {
        Fise.fromSMS(smsBody, state)
    } catch (e: Exception) {
        Timber.tag("FiseRepository").e(e, "Respuesta con formato inesperado")
        Fise.SyntaxError(smsBody)
    }
}
