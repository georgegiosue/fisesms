package xyz.ggeorge.fisesms.framework.ui.navigation.screens.process

import java.util.Date
import xyz.ggeorge.components.VoucherMark
import xyz.ggeorge.components.VoucherPhase
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.core.domain.FiseAgent
import xyz.ggeorge.core.util.formatSoles
import xyz.ggeorge.fisesms.framework.ui.lib.LONG_DATE
import xyz.ggeorge.fisesms.framework.ui.lib.TIME
import xyz.ggeorge.fisesms.framework.ui.lib.formatDate
import xyz.ggeorge.fisesms.framework.ui.state.CouponStatus

enum class OutcomeKind { WAITING, SUCCESS, WARNING, ERROR }

/** Un dato suelto, como "Fecha: 25 de octubre de 2024". Se lee mejor que metido en una frase. */
data class Fact(val label: String, val value: String)

/**
 * Lo que se le cuenta al usuario sobre el último envío. Lo usan personas mayores: primero va lo que
 * importa (si ingresó dinero y cuánto) y después los datos para comprobarlo.
 */
data class TransactionOutcome(
    val kind: OutcomeKind,
    val title: String,
    /** Dinero que ingresó con este envío; null si no ingresó nada. */
    val amount: Double? = null,
    val message: String? = null,
    val facts: List<Fact> = emptyList(),
    /** Datos que se dibujan en el vale; null si no se conocen. */
    val coupon: Fise.ToSend? = null,
    /** Los vales a los que afecta el resultado, si son varios; entonces [coupon] es null. */
    val coupons: List<Fise.ToSend> = emptyList(),
    /** Cuándo se canjeó; se escribe a mano en el vale. */
    val redeemedAt: Date? = null,
    /** Etiqueta del vale; null si aún no hay resultado. */
    val mark: VoucherMark? = null,
    /** Texto del botón que cierra el resultado. */
    val closeLabel: String = "Volver",
    /** El SMS no llegó a salir, así que se puede repetir el mismo envío. */
    val canRetry: Boolean = false,
    /** En qué momento de la espera está el envío; [VoucherPhase.DONE] si ya terminó. */
    val phase: VoucherPhase = VoucherPhase.DONE,
    /** Agente que canjeó el vale, si falta saber si es el propio usuario. */
    val unknownAgent: FiseAgent? = null
) {
    /**
     * Se entiende de un vistazo y no pide nada: el dinero ingresó. En cualquier otro caso hay algo que
     * leer o corregir, y la pantalla no debe irse sola.
     */
    val canCloseItself: Boolean
        get() = kind == OutcomeKind.SUCCESS && facts.isEmpty() && unknownAgent == null
}

/** El resultado en una frase corrida, para que el agente lo cuente igual que la pantalla. */
fun TransactionOutcome.asText(): String = (
        listOfNotNull(title, amount?.let { "Ingresaron ${formatSoles(it)}" }, message.takeIf { amount == null }) +
                facts.map { "${it.label}: ${it.value}" } +
                coupons.map { "Vale ${Fise.ToSend.formatCode(it.code)} con DNI ${it.dni}" }
        ).joinToString(". ") { it.trimEnd('.') }

/**
 * Devuelve null mientras no haya nada que contar.
 *
 * @param me quién usa la app, según Ajustes; null si no lo ha indicado.
 */
fun transactionOutcome(status: CouponStatus, me: FiseAgent?): TransactionOutcome? = when (status) {
    CouponStatus.Idle -> null

    is CouponStatus.Sending -> TransactionOutcome(
        kind = OutcomeKind.WAITING,
        title = "Enviando el vale…",
        coupon = status.coupon,
        phase = VoucherPhase.SENDING
    )

    is CouponStatus.Waiting -> TransactionOutcome(
        kind = OutcomeKind.WAITING,
        title = "El Banco de la Nación está revisando el vale",
        message = "Te avisaremos aunque salgas de la app.",
        coupon = status.coupon,
        phase = VoucherPhase.CHECKING
    )

    is CouponStatus.AlreadyRedeemed -> TransactionOutcome(
        kind = OutcomeKind.WARNING,
        title = "Ya canjeaste este vale",
        message = "No hace falta enviarlo otra vez.",
        facts = dateFacts(status.redeemed.processedAt) +
                listOfNotNull(status.redeemed.amount?.let { Fact("Ingresaron", formatSoles(it)) }),
        coupon = Fise.ToSend(status.redeemed.dni, status.redeemed.code),
        redeemedAt = status.redeemed.processedAt,
        mark = VoucherMark.USED,
        closeLabel = "Entendido"
    )

    is CouponStatus.Answered -> severalCoupons(status, me) ?: when (val result = status.reply) {
        is Fise.Processed -> TransactionOutcome(
            kind = OutcomeKind.SUCCESS,
            title = "Vale procesado",
            amount = result.amount,
            message = if (result.amount != null) "Ingresaron a tu cuenta." else "El dinero ingresó a tu cuenta.",
            // Al confirmarse este vale se supo de cuál era un rechazo anterior.
            facts = status.rejected.map { Fact("Rechazado", Fise.ToSend.formatCode(it.code)) },
            coupon = Fise.ToSend(result.dni, result.code),
            redeemedAt = status.receivedAt,
            mark = VoucherMark.REDEEMED,
            closeLabel = "Listo"
        )

        is Fise.PreviouslyProcessed -> previouslyProcessed(result, status.sent, me)

        is Fise.Wrong -> TransactionOutcome(
            kind = OutcomeKind.ERROR,
            title = "DNI o vale incorrecto",
            message = if (status.sent != null) "No ingresó dinero. Compara estos números con los del vale."
            else "No ingresó dinero. Revisa el DNI y el número del vale.",
            coupon = status.sent,
            mark = VoucherMark.WRONG,
            closeLabel = "Corregir datos"
        )

        is Fise.SyntaxError -> TransactionOutcome(
            kind = OutcomeKind.WARNING,
            title = "FISE respondió esto",
            message = result.msg,
            coupon = status.sent
        )

        is Fise.ToSend -> null
    }

    is CouponStatus.NotSent -> TransactionOutcome(
        kind = OutcomeKind.ERROR,
        title = "El vale no se envió",
        message = status.reason,
        coupon = status.coupon,
        mark = VoucherMark.NOT_SENT,
        canRetry = true
    )

    is CouponStatus.NoResponse -> TransactionOutcome(
        kind = OutcomeKind.WARNING,
        title = "El banco aún no responde",
        message = "El mensaje sí salió. No lo envíes otra vez: te avisaremos cuando responda.",
        coupon = status.coupon,
        mark = VoucherMark.NO_REPLY,
        closeLabel = "Entendido"
    )
}

/** FISE rechazó un vale sin decir cuál, o ya se sabe que rechazó varios. Null si no es el caso. */
private fun severalCoupons(status: CouponStatus.Answered, me: FiseAgent?): TransactionOutcome? {
    val reply = status.reply
    if (reply is Fise.Processed || (status.doubt.isEmpty() && status.rejected.isEmpty())) return null
    if (status.rejected.isNotEmpty()) return TransactionOutcome(
        kind = OutcomeKind.ERROR,
        title = "Estos vales no se procesaron",
        message = "No ingresó dinero por ninguno. Compara los números con los del papel.",
        coupons = status.rejected,
        closeLabel = "Entendido"
    )
    val facts = (reply as? Fise.PreviouslyProcessed)?.let { previouslyProcessed(it, null, me).facts }
    return TransactionOutcome(
        kind = OutcomeKind.WARNING,
        title = if (facts != null) "Uno de estos vales ya se usó" else "Uno de estos vales es incorrecto",
        message = "FISE no dice cuál, y por ese no ingresó dinero. No los envíes otra vez: " +
                "falta una respuesta y te avisaremos.",
        facts = facts.orEmpty(),
        coupons = status.doubt,
        closeLabel = "Entendido"
    )
}

/** Lo más útil es saber si lo canjeó el propio usuario, que a veces no lo recuerda, u otro agente. */
private fun previouslyProcessed(
    reply: Fise.PreviouslyProcessed,
    sent: Fise.ToSend?,
    me: FiseAgent?
): TransactionOutcome {
    val agent = reply.agent
    val isMine = if (agent != null && me != null) agent.isSameAs(me) else null

    return TransactionOutcome(
        kind = OutcomeKind.WARNING,
        title = when (isMine) {
            true -> "Tú ya canjeaste este vale"
            false -> "Lo canjeó otro agente"
            null -> "Este vale ya se usó"
        },
        message = "No ingresó dinero esta vez.",
        facts = listOfNotNull(agent?.takeIf { isMine != true }?.let { Fact("Lo canjeó", it.label) }) +
                dateFacts(reply.date),
        coupon = sent,
        redeemedAt = reply.date,
        mark = VoucherMark.USED,
        closeLabel = if (isMine == null) "Volver" else "Entendido",
        unknownAgent = agent.takeIf { isMine == null }
    )
}

private fun dateFacts(date: Date?): List<Fact> =
    if (date == null) emptyList()
    else listOf(Fact("Fecha", formatDate(date, LONG_DATE)), Fact("Hora", formatDate(date, TIME)))
