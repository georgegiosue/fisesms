package xyz.ggeorge.core.domain.state

enum class ProcessState {
    INITIAL,

    /** El SMS se entregó a Android, que todavía no confirma que haya salido. */
    SENDING_COUPON,

    /** El SMS salió del teléfono y se espera la respuesta de FISE. */
    PROCESSING_COUPON,
    COUPON_RECEIVED,
    ERROR_PROCESSING_COUPON,

    /** El SMS salió, pero FISE no respondió a tiempo. La respuesta aún puede llegar. */
    NO_RESPONSE;

    val isInFlight: Boolean
        get() = this == SENDING_COUPON || this == PROCESSING_COUPON
}
