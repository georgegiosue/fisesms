package xyz.ggeorge.fisesms.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Última respuesta de FISE sobre un vale ([COUPON_ID]) y el vale que aún la espera ([PENDING_ID]).
 * Los saldos van en [BalanceEntity].
 */
@Entity(tableName = "processing_result")
data class ProcessingResultEntity(
    @PrimaryKey val id: Long,
    val state: String,
    val smsBody: String,
    val timestamp: Long = System.currentTimeMillis(),
    /** Vale que se envió: los SMS de "errado" y "ya usado" no lo dicen. */
    val dni: String? = null,
    val code: String? = null
) {
    companion object {
        const val COUPON_ID = 1L
        const val PENDING_ID = 2L
    }
}
