package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversionRecordDao {

    @Query(
        """
        SELECT * FROM conversion_records
        WHERE userId = :userId AND syncState != '${SyncState.PENDING_DELETE}'
        ORDER BY starred DESC, clientUpdatedAtMs DESC
        """
    )
    fun observeVisibleRecords(userId: String): Flow<List<ConversionRecordEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM conversion_records
        WHERE userId = :userId AND syncState != '${SyncState.SYNCED}'
        """
    )
    fun observePendingCount(userId: String): Flow<Int>

    @Query("SELECT * FROM conversion_records WHERE userId = :userId")
    suspend fun getAllForUser(userId: String): List<ConversionRecordEntity>

    @Query(
        """
        SELECT * FROM conversion_records
        WHERE userId = :userId AND syncState != '${SyncState.SYNCED}'
        ORDER BY clientUpdatedAtMs ASC
        """
    )
    suspend fun getPendingSyncRecords(userId: String): List<ConversionRecordEntity>

    @Query("SELECT * FROM conversion_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ConversionRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: ConversionRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(records: List<ConversionRecordEntity>)

    @Query("DELETE FROM conversion_records WHERE id = :id")
    suspend fun hardDeleteById(id: String)
}
