package xyz.ggeorge.fisesms.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Una fila por cada saldo contable que FISE ha respondido. */
@Entity(tableName = "balance")
data class BalanceEntity(
    val amount: Double,
    val timestamp: Long = System.currentTimeMillis(),
    @PrimaryKey(autoGenerate = true) val id: Long = 0
)
