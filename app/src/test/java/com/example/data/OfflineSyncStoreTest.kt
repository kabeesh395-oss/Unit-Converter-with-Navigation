package com.example.data

import com.example.data.local.ConversionRecordDao
import com.example.data.local.ConversionRecordEntity
import com.example.data.local.OfflineSyncStore
import com.example.data.local.SyncState
import com.example.data.remote.FirestoreConversionDto
import com.example.domain.ConversionCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeConversionRecordDao : ConversionRecordDao {
    private val store = MutableStateFlow<Map<String, ConversionRecordEntity>>(emptyMap())

    override fun observeVisibleRecords(userId: String): Flow<List<ConversionRecordEntity>> =
        store.map { map ->
            map.values
                .filter { it.userId == userId && it.syncState != SyncState.PENDING_DELETE }
                .sortedWith(
                    compareByDescending<ConversionRecordEntity> { it.starred }
                        .thenByDescending { it.clientUpdatedAtMs }
                )
        }

    override fun observePendingCount(userId: String): Flow<Int> =
        store.map { map ->
            map.values.count { it.userId == userId && it.syncState != SyncState.SYNCED }
        }

    override suspend fun getAllForUser(userId: String): List<ConversionRecordEntity> =
        store.value.values.filter { it.userId == userId }

    override suspend fun getPendingSyncRecords(userId: String): List<ConversionRecordEntity> =
        store.value.values
            .filter { it.userId == userId && it.syncState != SyncState.SYNCED }
            .sortedBy { it.clientUpdatedAtMs }

    override suspend fun getById(id: String): ConversionRecordEntity? = store.value[id]

    override suspend fun upsert(record: ConversionRecordEntity) {
        store.value = store.value + (record.id to record)
    }

    override suspend fun upsertAll(records: List<ConversionRecordEntity>) {
        store.value = store.value + records.associateBy { it.id }
    }

    override suspend fun hardDeleteById(id: String) {
        store.value = store.value - id
    }
}

class OfflineSyncStoreTest {

    @Test
    fun `offline create edit and delete transitions behave deterministically`() = runTest {
        val dao = FakeConversionRecordDao()
        val syncStore = OfflineSyncStore(dao)

        // 1. Offline save queues PENDING_CREATE
        val created = syncStore.saveConversionLocally(
            userId = "alice",
            category = ConversionCategory.LENGTH,
            inputValue = 10.0,
            fromUnit = "km",
            toUnit = "mile",
            resultValue = 6.2137119,
            note = "  Morning run  ",
            nowMs = 1000L
        )
        assertEquals(SyncState.PENDING_CREATE, created.syncState)
        assertEquals("Morning run", created.note)
        assertEquals(1, syncStore.observePendingCount("alice").first())

        // 2. Editing an unpushed PENDING_CREATE keeps it PENDING_CREATE
        val starredBeforeSync = syncStore.toggleStarredLocally(created.id, nowMs = 1100L)!!
        assertTrue(starredBeforeSync.starred)
        assertEquals(SyncState.PENDING_CREATE, starredBeforeSync.syncState)

        // 3. Deleting an unpushed PENDING_CREATE removes it locally immediately
        syncStore.deleteConversionLocally(created.id, nowMs = 1200L)
        assertNull(dao.getById(created.id))
        assertEquals(0, syncStore.observePendingCount("alice").first())
    }

    @Test
    fun `synced record edits queue update and deletes become tombstones`() = runTest {
        val dao = FakeConversionRecordDao()
        val syncStore = OfflineSyncStore(dao)

        val record = syncStore.saveConversionLocally(
            userId = "alice",
            category = ConversionCategory.TEMPERATURE,
            inputValue = 100.0,
            fromUnit = "C",
            toUnit = "F",
            resultValue = 212.0,
            nowMs = 2000L
        )
        syncStore.markSynced(record)
        assertEquals(0, syncStore.observePendingCount("alice").first())

        // Toggle star offline -> PENDING_UPDATE
        val updated = syncStore.toggleStarredLocally(record.id, nowMs = 2100L)!!
        assertEquals(SyncState.PENDING_UPDATE, updated.syncState)
        assertEquals(1, syncStore.observePendingCount("alice").first())

        // Update note enforces 120-char bound
        val longNote = "x".repeat(200)
        val noteUpdated = syncStore.updateNoteLocally(record.id, longNote, nowMs = 2200L)!!
        assertEquals(120, noteUpdated.note?.length)

        // Delete synced record offline -> PENDING_DELETE tombstone hidden from UI
        syncStore.deleteConversionLocally(record.id, nowMs = 2300L)
        assertTrue(syncStore.observeVisibleRecords("alice").first().isEmpty())
        assertEquals(1, syncStore.getPendingSyncRecords("alice").size)
        assertEquals(SyncState.PENDING_DELETE, syncStore.getPendingSyncRecords("alice").first().syncState)
    }

    @Test
    fun `remote snapshot merge protects local pending mutations and cleans remotely deleted records`() = runTest {
        val dao = FakeConversionRecordDao()
        val syncStore = OfflineSyncStore(dao)

        // Local record 1: SYNCED, will be deleted remotely
        val staleSynced = ConversionRecordEntity(
            id = "remote-deleted",
            userId = "alice",
            category = "WEIGHT",
            inputValue = 1.0,
            fromUnit = "kg",
            toUnit = "lb",
            resultValue = 2.20462,
            starred = false,
            note = null,
            clientUpdatedAtMs = 1000L,
            createdAtMs = 1000L,
            syncState = SyncState.SYNCED
        )
        // Local record 2: PENDING_UPDATE, must NOT be overwritten by stale cloud snapshot
        val localDirty = ConversionRecordEntity(
            id = "local-dirty",
            userId = "alice",
            category = "LENGTH",
            inputValue = 5.0,
            fromUnit = "km",
            toUnit = "m",
            resultValue = 5000.0,
            starred = true,
            note = "Edited offline",
            clientUpdatedAtMs = 3000L,
            createdAtMs = 1000L,
            syncState = SyncState.PENDING_UPDATE
        )
        dao.upsertAll(listOf(staleSynced, localDirty))

        val incomingRemote = listOf(
            FirestoreConversionDto(
                id = "local-dirty",
                userId = "alice",
                category = "LENGTH",
                inputValue = 5.0,
                fromUnit = "km",
                toUnit = "m",
                resultValue = 5000.0,
                starred = false,
                note = "Old cloud note",
                clientUpdatedAtMs = 1500L
            ),
            FirestoreConversionDto(
                id = "new-from-tablet",
                userId = "alice",
                category = "TEMPERATURE",
                inputValue = 0.0,
                fromUnit = "C",
                toUnit = "F",
                resultValue = 32.0,
                starred = false,
                note = "Freezing point",
                clientUpdatedAtMs = 2500L
            )
        )

        syncStore.mergeRemoteSnapshot("alice", incomingRemote, fallbackNowMs = 4000L)

        // Remotely deleted synced record was removed locally
        assertNull(dao.getById("remote-deleted"))

        // Local pending edit was preserved
        val preserved = dao.getById("local-dirty")!!
        assertTrue(preserved.starred)
        assertEquals("Edited offline", preserved.note)
        assertEquals(SyncState.PENDING_UPDATE, preserved.syncState)

        // New cloud record from another device was merged as SYNCED
        val mergedNew = dao.getById("new-from-tablet")!!
        assertEquals(SyncState.SYNCED, mergedNew.syncState)
        assertFalse(mergedNew.starred)
        assertEquals("Freezing point", mergedNew.note)
    }
}
