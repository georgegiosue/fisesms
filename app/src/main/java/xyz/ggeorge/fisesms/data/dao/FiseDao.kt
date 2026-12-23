package xyz.ggeorge.fisesms.data.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FiseDao {
    @Query("SELECT * FROM fise ORDER BY processed_timestamp DESC")
    fun getAllOrderedByProcessedTimestampDesc(): Flow<List<FiseEntity>>

    @Upsert
    suspend fun upsert(fise: FiseEntity)

    @Upsert
    suspend fun upsertResult(result: ProcessingResultEntity)

    @Query("SELECT * FROM processing_result WHERE id = :id")
    fun observeResult(id: Long): Flow<ProcessingResultEntity?>

    @Query("DELETE FROM processing_result WHERE id = :id")
    suspend fun clearResult(id: Long)
}
