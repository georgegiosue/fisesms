package xyz.ggeorge.fisesms

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import xyz.ggeorge.fisesms.data.dao.FiseDao
import xyz.ggeorge.fisesms.data.entities.AwaitingReplyEntity
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.entities.ProcessingResultEntity
import xyz.ggeorge.fisesms.data.entities.UnmatchedRejectionEntity

class FakeFiseDao : FiseDao {
    private val coupons = MutableStateFlow(emptyMap<String, FiseEntity>())
    private val results = MutableStateFlow(emptyMap<Long, ProcessingResultEntity>())

    override fun getAllOrderedByProcessedTimestampDesc(): Flow<List<FiseEntity>> =
        coupons.map { all -> all.values.sortedByDescending { it.processedTimestamp } }

    private val balances = MutableStateFlow(emptyList<BalanceEntity>())

    override suspend fun findByCode(code: String): FiseEntity? = coupons.value[code]

    override fun observeBalances(): Flow<List<BalanceEntity>> = balances

    override suspend fun insertBalance(balance: BalanceEntity) {
        balances.value += balance.copy(id = balances.value.size + 1L)
    }

    override suspend fun upsert(fise: FiseEntity) {
        coupons.value += fise.code to fise
    }

    override fun observeResult(id: Long): Flow<ProcessingResultEntity?> = results.map { it[id] }

    override suspend fun upsertResult(result: ProcessingResultEntity) {
        results.value += result.id to result
    }

    override suspend fun clearResult(id: Long) {
        results.value -= id
    }

    private var nextId = 1L
    private val awaiting = MutableStateFlow(emptyList<AwaitingReplyEntity>())
    private val rejections = MutableStateFlow(emptyList<UnmatchedRejectionEntity>())

    override fun observeAwaiting(): Flow<List<AwaitingReplyEntity>> = awaiting

    override suspend fun insertAwaiting(coupon: AwaitingReplyEntity) =
        awaiting.update { it + coupon.copy(id = nextId++) }

    override suspend fun deleteAwaiting(ids: List<Long>) = awaiting.update { all -> all.filter { it.id !in ids } }

    override suspend fun getRejections(): List<UnmatchedRejectionEntity> = rejections.value

    override suspend fun insertRejection(rejection: UnmatchedRejectionEntity) =
        rejections.update { it + rejection.copy(id = nextId++) }

    override suspend fun deleteRejections(ids: List<Long>) =
        rejections.update { all -> all.filter { it.id !in ids } }
}
