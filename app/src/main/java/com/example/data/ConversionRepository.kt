package com.example.data

import android.content.Context
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.ConversionRecordDao
import com.example.data.local.ConversionRecordEntity
import com.example.data.local.OfflineSyncStore
import com.example.data.local.SyncState
import com.example.data.remote.FirestoreConversionDto
import com.example.domain.ConversionCategory
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/**
 * Offline-first repository coordinating local Room SQLite storage (via [OfflineSyncStore])
 * with per-user Firebase Firestore synchronization.
 */
class ConversionRepository(
    dao: ConversionRecordDao,
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        dao = AppDatabase.getInstance(context.applicationContext).conversionRecordDao(),
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val localStore = OfflineSyncStore(dao)
    private val syncMutex = Mutex()

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userConversionsCollection(userId: String) =
        db.collection("users").document(userId).collection("conversions")

    fun observeLocalConversions(userId: String): Flow<List<ConversionRecordEntity>> =
        localStore.observeVisibleRecords(userId)

    fun observePendingSyncCount(userId: String): Flow<Int> =
        localStore.observePendingCount(userId)

    fun observeRemoteConversions(userId: String): Flow<List<FirestoreConversionDto>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user listener." }
        val path = "users/$uid/conversions"
        emitAll(
            userConversionsCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreConversionDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveConversionLocally(
        userId: String,
        category: ConversionCategory,
        inputValue: Double,
        fromUnit: String,
        toUnit: String,
        resultValue: Double,
        note: String? = null,
        starred: Boolean = false
    ): ConversionRecordEntity = localStore.saveConversionLocally(
        userId = userId,
        category = category,
        inputValue = inputValue,
        fromUnit = fromUnit,
        toUnit = toUnit,
        resultValue = resultValue,
        note = note,
        starred = starred
    )

    suspend fun toggleStarredLocally(recordId: String): ConversionRecordEntity? =
        localStore.toggleStarredLocally(recordId)

    suspend fun updateNoteLocally(recordId: String, rawNote: String): ConversionRecordEntity? =
        localStore.updateNoteLocally(recordId, rawNote)

    suspend fun deleteConversionLocally(recordId: String) =
        localStore.deleteConversionLocally(recordId)

    suspend fun mergeRemoteSnapshot(
        userId: String,
        remoteRecords: List<FirestoreConversionDto>
    ) = syncMutex.withLock {
        localStore.mergeRemoteSnapshot(userId, remoteRecords)
    }

    suspend fun syncPendingChanges(userId: String): Result<Int> = syncMutex.withLock {
        val pending = localStore.getPendingSyncRecords(userId)
        if (pending.isEmpty()) return@withLock Result.success(0)

        var syncedCount = 0
        for (record in pending) {
            val docPath = "users/$userId/conversions/${record.id}"
            try {
                val uid = requireUserId()
                check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
                require(record.id.isNotBlank()) { "Record ID must not be blank." }
                val docRef = userConversionsCollection(uid).document(record.id)

                when (record.syncState) {
                    SyncState.PENDING_CREATE -> {
                        val payload = buildCreatePayload(uid, record)
                        docRef.set(payload).await()
                        localStore.markSynced(record)
                        syncedCount++
                    }
                    SyncState.PENDING_UPDATE -> {
                        val payload = buildUpdatePayload(record)
                        try {
                            docRef.update(payload).await()
                        } catch (updateEx: FirebaseFirestoreException) {
                            if (updateEx.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                                docRef.set(buildCreatePayload(uid, record)).await()
                            } else {
                                throw updateEx
                            }
                        }
                        localStore.markSynced(record)
                        syncedCount++
                    }
                    SyncState.PENDING_DELETE -> {
                        docRef.delete().await()
                        localStore.hardDeleteById(record.id)
                        syncedCount++
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val op = when (record.syncState) {
                    SyncState.PENDING_CREATE -> OperationType.CREATE
                    SyncState.PENDING_UPDATE -> OperationType.UPDATE
                    SyncState.PENDING_DELETE -> OperationType.DELETE
                    else -> OperationType.WRITE
                }
                handleFirestoreError(e, op, docPath)
                return@withLock Result.failure(e)
            }
        }
        Result.success(syncedCount)
    }

    private fun buildCreatePayload(
        uid: String,
        record: ConversionRecordEntity
    ): Map<String, Any> {
        val sanitizedCategory = ConversionCategory.fromStorageName(record.category).name
        val sanitizedNote = record.note?.trim()?.take(MAX_NOTE_LENGTH)?.takeIf { it.isNotEmpty() }
        val rawMap: Map<String, Any?> = mapOf(
            "userId" to uid,
            "category" to sanitizedCategory,
            "inputValue" to record.inputValue,
            "fromUnit" to record.fromUnit.take(MAX_UNIT_CODE_LENGTH),
            "toUnit" to record.toUnit.take(MAX_UNIT_CODE_LENGTH),
            "resultValue" to record.resultValue,
            "starred" to record.starred,
            "note" to sanitizedNote,
            "clientUpdatedAtMs" to record.clientUpdatedAtMs.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return rawMap.filterValues { it != null } as Map<String, Any>
    }

    private fun buildUpdatePayload(record: ConversionRecordEntity): Map<String, Any> {
        val sanitizedNote = record.note?.trim()?.take(MAX_NOTE_LENGTH) ?: ""
        return mapOf(
            "starred" to record.starred,
            "note" to sanitizedNote,
            "clientUpdatedAtMs" to record.clientUpdatedAtMs.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    companion object {
        const val MAX_NOTE_LENGTH = 120
        const val MAX_UNIT_CODE_LENGTH = 16
    }
}
