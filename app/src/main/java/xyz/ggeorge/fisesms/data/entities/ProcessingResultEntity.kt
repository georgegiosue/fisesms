package xyz.ggeorge.fisesms.data.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Última respuesta de FISE sobre un vale: una sola fila, [COUPON_ID]. Los vales que aún la esperan
 * van en [AwaitingReplyEntity] y los saldos en [BalanceEntity].
 */
@Entity(tableName = "processing_result")
data class ProcessingResultEntity(
    @PrimaryKey val id: Long,
    val state: String,
    val smsBody: String,
    val timestamp: Long = System.currentTimeMillis(),
    /** Vale que se envió: los SMS de "errado" y "ya usado" no lo dicen. */
    val dni: String? = null,
    val code: String? = null,
    /** Varios vales, como "dni codigo;dni codigo", si la respuesta afecta a más de uno. */
    val candidates: String? = null,
    /** Todos los de [candidates] se rechazaron; si no, fue uno de ellos y no se sabe cuál. */
    @ColumnInfo(defaultValue = "0") val isSettled: Boolean = false
) {
    companion object {
        const val COUPON_ID = 1L
    }
}
