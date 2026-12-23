package xyz.ggeorge.fisesms.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Última respuesta recibida por SMS: una fila para el vale y otra para el saldo. */
@Entity(tableName = "processing_result")
data class ProcessingResultEntity(
    @PrimaryKey val id: Long,
    val state: String,
    val smsBody: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    companion object {
        const val COUPON_ID = 1L
        const val BALANCE_ID = 2L
    }
}
