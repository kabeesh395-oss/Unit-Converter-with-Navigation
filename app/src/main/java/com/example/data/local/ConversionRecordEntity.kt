package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object SyncState {
    const val SYNCED = "SYNCED"
    const val PENDING_CREATE = "PENDING_CREATE"
    const val PENDING_UPDATE = "PENDING_UPDATE"
    const val PENDING_DELETE = "PENDING_DELETE"
}

@Entity(tableName = "conversion_records")
data class ConversionRecordEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val category: String,
    val inputValue: Double,
    val fromUnit: String,
    val toUnit: String,
    val resultValue: Double,
    val starred: Boolean = false,
    val note: String? = null,
    val clientUpdatedAtMs: Long,
    val createdAtMs: Long,
    val syncState: String = SyncState.PENDING_CREATE
)
