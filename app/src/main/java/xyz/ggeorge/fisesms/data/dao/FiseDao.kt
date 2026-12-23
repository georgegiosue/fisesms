package xyz.ggeorge.fisesms.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import xyz.ggeorge.fisesms.data.entities.AwaitingReplyEntity
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.data.entities.UnmatchedRejectionEntity
import kotlinx.coroutines.flow.Flow

/** Lo que cambia al llegar un SMS sobre un vale. */
data class ReplyChange(
    val processed: FiseEntity? = null,
    val result: ProcessingResultEntity? = null,
    val unmatched: UnmatchedRejectionEntity? = null,
    val answered: List<AwaitingReplyEntity> = emptyList(),
    val matched: List<UnmatchedRejectionEntity> = emptyList()
)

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

    /** Todo lo que cambia con una respuesta se guarda junto o no se guarda nada. */
    @Transaction
    suspend fun saveReply(change: ReplyChange) {
        change.processed?.let { upsert(it) }
        change.result?.let { upsertResult(it) }
        change.unmatched?.let { insertRejection(it) }
        deleteAwaiting(change.answered.map { it.id })
        deleteRejections(change.matched.map { it.id })
    }

    /** Los vales que esperan respuesta, en el orden en que se enviaron. */
    @Query("SELECT * FROM awaiting_reply ORDER BY id")
    fun observeAwaiting(): Flow<List<AwaitingReplyEntity>>

    @Insert
    suspend fun insertAwaiting(coupon: AwaitingReplyEntity)

    @Query("DELETE FROM awaiting_reply WHERE id IN (:ids)")
    suspend fun deleteAwaiting(ids: List<Long>)

    @Query("SELECT * FROM unmatched_rejection ORDER BY id")
    suspend fun getRejections(): List<UnmatchedRejectionEntity>

    @Insert
    suspend fun insertRejection(rejection: UnmatchedRejectionEntity)

    @Query("DELETE FROM unmatched_rejection WHERE id IN (:ids)")
    suspend fun deleteRejections(ids: List<Long>)

    @Query("SELECT * FROM processing_result WHERE id = :id")
    fun observeResult(id: Long): Flow<ProcessingResultEntity?>

    @Query("DELETE FROM processing_result WHERE id = :id")
    suspend fun clearResult(id: Long)
}
