package xyz.ggeorge.fisesms.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FiseDao {
    @Query("SELECT * FROM fise ORDER BY processed_timestamp DESC")
    fun getAllOrderedByProcessedTimestampDesc(): Flow<List<FiseEntity>>

    @Query("SELECT * FROM fise WHERE code = :code")
    suspend fun findByCode(code: String): FiseEntity?

    @Query("SELECT * FROM balance ORDER BY timestamp, id")
    fun observeBalances(): Flow<List<BalanceEntity>>

    @Insert
    suspend fun insertBalance(balance: BalanceEntity)

    @Upsert
    suspend fun upsert(fise: FiseEntity)

    @Upsert
    suspend fun upsertResult(result: ProcessingResultEntity)

    /** Historial y último resultado se guardan juntos o no se guarda ninguno. */
    @Transaction
    suspend fun saveProcessed(fise: FiseEntity, result: ProcessingResultEntity) {
        upsert(fise)
        upsertResult(result)
    }

    @Query("SELECT * FROM processing_result WHERE id = :id")
    fun observeResult(id: Long): Flow<ProcessingResultEntity?>

    @Query("DELETE FROM processing_result WHERE id = :id")
    suspend fun clearResult(id: Long)
}
