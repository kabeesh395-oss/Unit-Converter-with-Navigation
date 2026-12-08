package com.example.data.local

import com.example.data.ConversionRepository
import com.example.data.remote.FirestoreConversionDto
import com.example.domain.ConversionCategory
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Pure local offline-first store & merge coordinator backed by [ConversionRecordDao].
 * Keeps local mutation semantics and conflict-safe remote merge 100% testable on the JVM.
 */
class OfflineSyncStore(
    private val dao: ConversionRecordDao
) {
    fun observeVisibleRecords(userId: String): Flow<List<ConversionRecordEntity>> =
        dao.observeVisibleRecords(userId)

    fun observePendingCount(userId: String): Flow<Int> =
        dao.observePendingCount(userId)

    suspend fun getPendingSyncRecords(userId: String): List<ConversionRecordEntity> =
        dao.getPendingSyncRecords(userId)

    suspend fun markSynced(record: ConversionRecordEntity) {
        dao.upsert(record.copy(syncState = SyncState.SYNCED))
    }

    suspend fun hardDeleteById(recordId: String) {
        dao.hardDeleteById(recordId)
    }

    suspend fun saveConversionLocally(
        userId: String,
        category: ConversionCategory,
        inputValue: Double,
        fromUnit: String,
        toUnit: String,
        resultValue: Double,
        note: String? = null,
        starred: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): ConversionRecordEntity {
        val sanitizedNote = note?.trim()?.take(ConversionRepository.MAX_NOTE_LENGTH)
            ?.takeIf { it.isNotEmpty() }
        val entity = ConversionRecordEntity(
            id = UUID.randomUUID().toString(),
            userId = userId,
            category = category.name,
            inputValue = inputValue,
            fromUnit = fromUnit.take(ConversionRepository.MAX_UNIT_CODE_LENGTH),
            toUnit = toUnit.take(ConversionRepository.MAX_UNIT_CODE_LENGTH),
            resultValue = resultValue,
            starred = starred,
            note = sanitizedNote,
            clientUpdatedAtMs = nowMs,
            createdAtMs = nowMs,
            syncState = SyncState.PENDING_CREATE
        )
        dao.upsert(entity)
        return entity
    }

    suspend fun toggleStarredLocally(
        recordId: String,
        nowMs: Long = System.currentTimeMillis()
    ): ConversionRecordEntity? {
        val existing = dao.getById(recordId) ?: return null
        val nextSyncState = if (existing.syncState == SyncState.PENDING_CREATE) {
            SyncState.PENDING_CREATE
        } else {
            SyncState.PENDING_UPDATE
        }
        val updated = existing.copy(
            starred = !existing.starred,
            clientUpdatedAtMs = nowMs,
            syncState = nextSyncState
        )
        dao.upsert(updated)
        return updated
    }

    suspend fun updateNoteLocally(
        recordId: String,
        rawNote: String,
        nowMs: Long = System.currentTimeMillis()
    ): ConversionRecordEntity? {
        val existing = dao.getById(recordId) ?: return null
        val sanitizedNote = rawNote.trim().take(ConversionRepository.MAX_NOTE_LENGTH)
            .takeIf { it.isNotEmpty() }
        val nextSyncState = if (existing.syncState == SyncState.PENDING_CREATE) {
            SyncState.PENDING_CREATE
        } else {
            SyncState.PENDING_UPDATE
        }
        val updated = existing.copy(
            note = sanitizedNote,
            clientUpdatedAtMs = nowMs,
            syncState = nextSyncState
        )
        dao.upsert(updated)
        return updated
    }

    suspend fun deleteConversionLocally(
        recordId: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val existing = dao.getById(recordId) ?: return
        if (existing.syncState == SyncState.PENDING_CREATE) {
            dao.hardDeleteById(recordId)
        } else {
            dao.upsert(
                existing.copy(
                    clientUpdatedAtMs = nowMs,
                    syncState = SyncState.PENDING_DELETE
                )
            )
        }
    }

    suspend fun mergeRemoteSnapshot(
        userId: String,
        remoteRecords: List<FirestoreConversionDto>,
        fallbackNowMs: Long = System.currentTimeMillis()
    ) {
        val localRecords = dao.getAllForUser(userId)
        val localById = localRecords.associateBy { it.id }
        val remoteIds = remoteRecords.mapTo(HashSet()) { it.id }

        val toUpsert = mutableListOf<ConversionRecordEntity>()
        for (remote in remoteRecords) {
            if (remote.id.isBlank()) continue
            val local = localById[remote.id]
            // Protect unpushed local offline edits from being clobbered by stale cloud snapshots
            if (local != null && local.syncState != SyncState.SYNCED) {
                continue
            }
            val createdMs = remote.createdAt?.toDate()?.time
                ?: remote.clientUpdatedAtMs.takeIf { it > 0L }
                ?: fallbackNowMs
            val updatedMs = remote.clientUpdatedAtMs.takeIf { it > 0L }
                ?: remote.updatedAt?.toDate()?.time
                ?: createdMs

            toUpsert.add(
                ConversionRecordEntity(
                    id = remote.id,
                    userId = userId,
                    category = ConversionCategory.fromStorageName(remote.category).name,
                    inputValue = remote.inputValue,
                    fromUnit = remote.fromUnit,
                    toUnit = remote.toUnit,
                    resultValue = remote.resultValue,
                    starred = remote.starred,
                    note = remote.note?.takeIf { it.isNotBlank() },
                    clientUpdatedAtMs = updatedMs,
                    createdAtMs = createdMs,
                    syncState = SyncState.SYNCED
                )
            )
        }
        if (toUpsert.isNotEmpty()) {
            dao.upsertAll(toUpsert)
        }

        for (local in localRecords) {
            if (local.syncState == SyncState.SYNCED && local.id !in remoteIds) {
                dao.hardDeleteById(local.id)
            }
        }
    }
}
