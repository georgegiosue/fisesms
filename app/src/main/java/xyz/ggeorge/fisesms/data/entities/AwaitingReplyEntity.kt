package xyz.ggeorge.fisesms.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Un SMS enviado que aún no tiene respuesta. Reenviar un vale añade otra fila: FISE responde a cada SMS. */
@Entity(tableName = "awaiting_reply")
data class AwaitingReplyEntity(
    val dni: String,
    val code: String,
    val sentAt: Long,
    @PrimaryKey(autoGenerate = true) val id: Long = 0
)

/**
 * Un "errado" o "ya usado" que llegó con varios vales en espera, así que no se sabe de cuál es. Se
 * recuerda para deducirlo cuando se confirme alguno de ellos.
 */
@Entity(tableName = "unmatched_rejection")
data class UnmatchedRejectionEntity(
    val receivedAt: Long,
    @PrimaryKey(autoGenerate = true) val id: Long = 0
)
