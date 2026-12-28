package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuditLog
import com.example.data.ChatRepository
import com.example.data.Conversation
import com.example.data.EncryptedMessage
import com.example.data.ModerationReport
import com.example.data.SystemConfig
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.friendlyFirestoreMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminViewModel(
    private val repository: ChatRepository,
    private val adminUid: String
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _selectedConvMessages = MutableStateFlow<UiState<List<EncryptedMessage>>>(UiState.Success(emptyList()))
    val selectedConvMessages: StateFlow<UiState<List<EncryptedMessage>>> = _selectedConvMessages.asStateFlow()

    private val _selectedConvId = MutableStateFlow<String?>(null)
    val selectedConvId: StateFlow<String?> = _selectedConvId.asStateFlow()

    val usersState: StateFlow<UiState<List<UserProfile>>> =
        repository.observeAllUsers(adminUid)
            .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
            .catch { error -> unwrapOrRethrow(error, "observeAllUsers") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        repository.observeAllConversations(adminUid)
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .catch { error -> unwrapOrRethrow(error, "observeAllConversations") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val reportsState: StateFlow<UiState<List<ModerationReport>>> =
        repository.observeAllReports(adminUid)
            .map<List<ModerationReport>, UiState<List<ModerationReport>>> { UiState.Success(it) }
            .catch { error -> unwrapOrRethrow(error, "observeAllReports") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val auditLogsState: StateFlow<UiState<List<AuditLog>>> =
        repository.observeAuditLogs(adminUid)
            .map<List<AuditLog>, UiState<List<AuditLog>>> { UiState.Success(it) }
            .catch { error -> unwrapOrRethrow(error, "observeAuditLogs") { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    fun inspectConversation(convId: String) {
        _selectedConvId.value = convId
        viewModelScope.launch {
            _selectedConvMessages.value = UiState.Loading
            repository.adminFetchConversationMessages(convId)
                .onSuccess { _selectedConvMessages.value = UiState.Success(it) }
                .onFailure { _selectedConvMessages.value = UiState.Error(friendlyFirestoreMessage(it)) }
        }
    }

    fun clearInspection() {
        _selectedConvId.value = null
        _selectedConvMessages.value = UiState.Success(emptyList())
    }

    fun toggleUserSuspension(admin: UserProfile, target: UserProfile) {
        val next = if (target.status == "active") "suspended" else "active"
        viewModelScope.launch {
            repository.adminSetUserStatus(admin, target.userId, next)
                .onSuccess {
                    _events.tryEmit(
                        if (next == "suspended") "${target.displayName} foi suspenso."
                        else "${target.displayName} foi reativado."
                    )
                }
                .onFailure { _events.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleVerifiedBadge(admin: UserProfile, target: UserProfile) {
        viewModelScope.launch {
            repository.adminToggleVerifiedBadge(admin, target.userId, !target.verifiedBadge)
                .onSuccess {
                    _events.tryEmit("Selo de verificação atualizado para ${target.displayName}.")
                }
                .onFailure { _events.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun moderateMessage(admin: UserProfile, convId: String, msgId: String, newStatus: String) {
        viewModelScope.launch {
            repository.adminModerateMessage(admin, convId, msgId, newStatus)
                .onSuccess {
                    _events.tryEmit("Status da mensagem atualizado: $newStatus")
                    inspectConversation(convId)
                }
                .onFailure { _events.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun deleteMessage(admin: UserProfile, convId: String, msgId: String) {
        viewModelScope.launch {
            repository.adminDeleteMessage(admin, convId, msgId)
                .onSuccess {
                    _events.tryEmit("Mensagem excluída pelo administrador.")
                    inspectConversation(convId)
                }
                .onFailure { _events.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun resolveReport(admin: UserProfile, reportId: String, newStatus: String, note: String) {
        viewModelScope.launch {
            repository.adminResolveReport(admin, reportId, newStatus, note)
                .onSuccess { _events.tryEmit("Denúncia atualizada para $newStatus.") }
                .onFailure { _events.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun updateSystemConfig(admin: UserProfile, config: SystemConfig) {
        viewModelScope.launch {
            repository.adminUpdateSystemConfig(admin, config)
                .onSuccess { _events.tryEmit("Políticas do sistema atualizadas.") }
                .onFailure { _events.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    private suspend inline fun unwrapOrRethrow(
        error: Throwable,
        tag: String,
        emitError: (String) -> Unit
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w("AdminVM", "Error in $tag", rootError)
        emitError(friendlyFirestoreMessage(rootError))
    }
}
