package com.example.ui.auth

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.UserProfile
import com.example.data.UserProfileRepository
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class AuthProfileViewModel(
    private val repository: UserProfileRepository,
    private val currentUserId: String,
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing user profile", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    fun syncSignedInUser(user: FirebaseUser) {
        if (user.uid != currentUserId) return
        viewModelScope.launch {
            val result = repository.syncSignedInUser(user)
            _syncError.value = result.exceptionOrNull()?.localizedMessage
            repository.backfillDirectoryFromUsersForAdmin(user)
        }
    }

    companion object {
        private const val TAG = "AuthProfileVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
        private val settingsConfigured = java.util.concurrent.atomic.AtomicBoolean(false)

        fun factory(currentUserId: String) = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId).apply {
                    if (settingsConfigured.compareAndSet(false, true)) {
                        try {
                            firestoreSettings = com.google.firebase.firestore.firestoreSettings {
                                setLocalCacheSettings(
                                    com.google.firebase.firestore.persistentCacheSettings {
                                        setSizeBytes(100L * 1024L * 1024L)
                                    }
                                )
                            }
                        } catch (_: IllegalStateException) {
                            // Firestore instance already active with settings
                        }
                    }
                }
                AuthProfileViewModel(UserProfileRepository(db), currentUserId)
            }
        }
    }
}
