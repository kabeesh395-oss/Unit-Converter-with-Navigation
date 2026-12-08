package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ConversionRepository
import com.example.data.NetworkMonitor
import com.example.data.local.ConversionRecordEntity
import com.example.domain.ConversionCategory
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SyncBannerState {
    data object Synced : SyncBannerState
    data object Syncing : SyncBannerState
    data class Pending(val count: Int) : SyncBannerState
    data class Offline(val pendingCount: Int) : SyncBannerState
    data class Error(val message: String) : SyncBannerState
}

/**
 * Per-user offline-first ViewModel coordinating local Room state, real-time Firestore
 * incoming snapshots, ConnectivityManager awareness, and outgoing sync queue flushes.
 */
class ConverterViewModel(
    private val repository: ConversionRepository,
    private val networkMonitor: NetworkMonitor,
    private val currentUserId: String
) : ViewModel() {

    val records: StateFlow<List<ConversionRecordEntity>> =
        repository.observeLocalConversions(currentUserId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = emptyList()
            )

    val pendingSyncCount: StateFlow<Int> =
        repository.observePendingSyncCount(currentUserId)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = 0
            )

    val isOnline: StateFlow<Boolean> =
        networkMonitor.observeIsOnline()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = networkMonitor.isCurrentlyOnline()
            )

    private val _isSyncing = MutableStateFlow(false)
    private val _syncError = MutableStateFlow<String?>(null)
    private val _lastSyncAtMs = MutableStateFlow<Long?>(null)
    val lastSyncAtMs: StateFlow<Long?> = _lastSyncAtMs.asStateFlow()

    val syncBannerState: StateFlow<SyncBannerState> = combine(
        isOnline,
        pendingSyncCount,
        _isSyncing,
        _syncError
    ) { online, pending, syncing, error ->
        when {
            syncing -> SyncBannerState.Syncing
            error != null -> SyncBannerState.Error(error)
            !online -> SyncBannerState.Offline(pending)
            pending > 0 -> SyncBannerState.Pending(pending)
            else -> SyncBannerState.Synced
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = if (networkMonitor.isCurrentlyOnline()) SyncBannerState.Synced else SyncBannerState.Offline(0)
    )

    init {
        startRemoteSnapshotSync()
        observeConnectivityForAutoSync()
    }

    private fun startRemoteSnapshotSync() {
        viewModelScope.launch {
            repository.observeRemoteConversions(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Cloud sync stream interrupted", rootError)
                    if (isOnline.value) {
                        _syncError.value = rootError.message ?: "Unable to sync cloud conversions."
                    }
                }
                .collect { remoteRecords ->
                    repository.mergeRemoteSnapshot(currentUserId, remoteRecords)
                    _syncError.value = null
                    _lastSyncAtMs.value = System.currentTimeMillis()
                }
        }
    }

    private fun observeConnectivityForAutoSync() {
        viewModelScope.launch {
            isOnline.collectLatest { online ->
                if (online) {
                    syncNow()
                }
            }
        }
    }

    fun saveConversion(
        category: ConversionCategory,
        inputValue: Double,
        fromUnit: String,
        toUnit: String,
        resultValue: Double,
        note: String? = null,
        onSaved: (syncedImmediately: Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveConversionLocally(
                userId = currentUserId,
                category = category,
                inputValue = inputValue,
                fromUnit = fromUnit,
                toUnit = toUnit,
                resultValue = resultValue,
                note = note
            )
            if (isOnline.value) {
                val result = performSync()
                onSaved(result.isSuccess)
            } else {
                onSaved(false)
            }
        }
    }

    fun toggleStarred(recordId: String) {
        viewModelScope.launch {
            repository.toggleStarredLocally(recordId)
            if (isOnline.value) {
                performSync()
            }
        }
    }

    fun updateNote(recordId: String, note: String) {
        viewModelScope.launch {
            repository.updateNoteLocally(recordId, note)
            if (isOnline.value) {
                performSync()
            }
        }
    }

    fun deleteConversion(recordId: String) {
        viewModelScope.launch {
            repository.deleteConversionLocally(recordId)
            if (isOnline.value) {
                performSync()
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            if (!isOnline.value) {
                _syncError.value = null
                return@launch
            }
            performSync()
        }
    }

    fun dismissSyncError() {
        _syncError.value = null
    }

    private suspend fun performSync(): Result<Int> {
        _isSyncing.value = true
        return try {
            val result = repository.syncPendingChanges(currentUserId)
            result.onSuccess {
                _syncError.value = null
                _lastSyncAtMs.value = System.currentTimeMillis()
            }.onFailure { err ->
                _syncError.value = err.message ?: "Sync failed. Changes remain saved locally."
            }
            result
        } finally {
            _isSyncing.value = false
        }
    }

    private companion object {
        const val TAG = "ConverterVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
