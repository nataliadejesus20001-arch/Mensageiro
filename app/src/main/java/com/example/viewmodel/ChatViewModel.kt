package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BackupRecord
import com.example.data.ChatRepository
import com.example.data.Conversation
import com.example.data.DecryptedMessage
import com.example.data.DirectoryEntry
import com.example.data.EncryptedMessage
import com.example.data.PendingAttachment
import com.example.data.SystemConfig
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.friendlyFirestoreMessage
import com.example.notifications.RealtimeNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    val repository: ChatRepository,
    val currentUserId: String,
    private val appContext: Context
) : ViewModel() {

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastExportedArchive = MutableStateFlow<String?>(null)
    val lastExportedArchive: StateFlow<String?> = _lastExportedArchive.asStateFlow()

    private var seenConversationTimestamps = mutableMapOf<String, Long>()
    private var initialSnapshotLoaded = false

    val profileState: StateFlow<UiState<UserProfile?>> =
        repository.observeCurrentUser(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error ->
                unwrapOrRethrow(error, "observeCurrentUser") { msg -> emit(UiState.Error(msg)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val directoryState: StateFlow<UiState<List<DirectoryEntry>>> =
        repository.observeDirectory(currentUserId)
            .map<List<DirectoryEntry>, UiState<List<DirectoryEntry>>> { UiState.Success(it) }
            .catch { error ->
                unwrapOrRethrow(error, "observeDirectory") { msg -> emit(UiState.Error(msg)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        repository.observeConversations(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { list ->
                checkForRealtimeNotifications(list)
                UiState.Success(list)
            }
            .catch { error ->
                unwrapOrRethrow(error, "observeConversations") { msg -> emit(UiState.Error(msg)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val activeMessagesState: StateFlow<UiState<List<DecryptedMessage>>> =
        _activeConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(convId, currentUserId)
                    .map<List<DecryptedMessage>, UiState<List<DecryptedMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        unwrapOrRethrow(error, "observeMessages") { msg -> emit(UiState.Error(msg)) }
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val backupsState: StateFlow<UiState<List<BackupRecord>>> =
        repository.observeBackups(currentUserId)
            .map<List<BackupRecord>, UiState<List<BackupRecord>>> { UiState.Success(it) }
            .catch { error ->
                unwrapOrRethrow(error, "observeBackups") { msg -> emit(UiState.Error(msg)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val systemConfigState: StateFlow<SystemConfig> =
        repository.observeSystemConfig(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(SystemConfig(id = "global"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SystemConfig(id = "global"))

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                repository.ensureUserProfile(user).onFailure { error ->
                    _snackbarEvents.tryEmit(friendlyFirestoreMessage(error))
                }
            }
        }
    }

    private fun checkForRealtimeNotifications(list: List<Conversation>) {
        val pushEnabled = (profileState.value as? UiState.Success)?.data?.pushEnabled ?: true
        if (!initialSnapshotLoaded) {
            list.forEach { conv ->
                seenConversationTimestamps[conv.id] = conv.lastMessageAt?.toDate()?.time ?: 0L
            }
            initialSnapshotLoaded = true
            return
        }
        list.forEach { conv ->
            val msgMs = conv.lastMessageAt?.toDate()?.time ?: 0L
            val prevMs = seenConversationTimestamps[conv.id] ?: 0L
            if (msgMs > prevMs) {
                seenConversationTimestamps[conv.id] = msgMs
                if (pushEnabled &&
                    conv.lastMessageSenderId.isNotBlank() &&
                    conv.lastMessageSenderId != currentUserId &&
                    _activeConversationId.value != conv.id
                ) {
                    RealtimeNotificationHelper.postIncomingMessageNotification(
                        context = appContext,
                        conversationId = conv.id,
                        title = conv.displayTitleFor(currentUserId),
                        body = conv.lastMessageLabel
                    )
                }
            }
        }
    }

    fun selectConversation(convId: String?) {
        _activeConversationId.value = convId
    }

    fun startDirectChat(peer: DirectoryEntry, onOpened: (String) -> Unit) {
        val current = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.openOrCreateDirectConversation(current, peer)
                .onSuccess { conv ->
                    _activeConversationId.value = conv.id
                    onOpened(conv.id)
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun createGroupChat(title: String, peers: List<DirectoryEntry>, onCreated: (String) -> Unit) {
        val current = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.createGroupConversation(current, title, peers)
                .onSuccess { conv ->
                    _activeConversationId.value = conv.id
                    onCreated(conv.id)
                    _snackbarEvents.tryEmit("Grupo criptografado criado com sucesso.")
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun sendMessage(conversation: Conversation, text: String, attachment: PendingAttachment? = null) {
        val sender = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.sendEncryptedMessage(conversation, sender, text, attachment)
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun markRead(convId: String, message: EncryptedMessage) {
        if (message.senderId == currentUserId || message.readBy.contains(currentUserId)) return
        viewModelScope.launch {
            repository.markMessageRead(convId, message.id, currentUserId)
        }
    }

    fun savePhoneRegistration(phoneE164: String, verified: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updatePhoneRegistration(currentUserId, phoneE164, verified)
                .onSuccess {
                    _snackbarEvents.tryEmit(
                        if (verified) "Telefone verificado via SMS e vinculado à sua conta!"
                        else "Telefone salvo (aguardando verificação por SMS)."
                    )
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun saveProfilePreferences(
        displayName: String,
        username: String,
        bio: String,
        pushEnabled: Boolean,
        readReceiptsEnabled: Boolean,
        autoBackupEnabled: Boolean,
        backupFrequency: String,
        backupIncludeMedia: Boolean,
        backupWifiOnly: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateProfileAndPreferences(
                uid = currentUserId,
                displayName = displayName,
                username = username,
                bio = bio,
                pushEnabled = pushEnabled,
                readReceiptsEnabled = readReceiptsEnabled,
                autoBackupEnabled = autoBackupEnabled,
                backupFrequency = backupFrequency,
                backupIncludeMedia = backupIncludeMedia,
                backupWifiOnly = backupWifiOnly
            )
                .onSuccess { _snackbarEvents.tryEmit("Preferências salvas.") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun rotateMyKeys() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.rotateEncryptionKeys(currentUserId)
                .onSuccess { fp -> _snackbarEvents.tryEmit("Nova chave gerada: $fp") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun createEncryptedBackup(passphrase: String, includeMedia: Boolean, onReadyToExport: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.buildEncryptedBackupArchive(currentUserId, passphrase, includeMedia)
                .onSuccess { (archiveJson, _, count) ->
                    _lastExportedArchive.value = archiveJson
                    _snackbarEvents.tryEmit("Backup criptografado criado ($count mensagens).")
                    onReadyToExport(archiveJson)
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun deleteBackup(backupId: String) {
        viewModelScope.launch {
            repository.deleteBackupRecord(currentUserId, backupId)
                .onSuccess { _snackbarEvents.tryEmit("Registro de backup removido.") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun reportMessage(conversationId: String, message: EncryptedMessage, reason: String) {
        val reporter = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.reportMessage(reporter, conversationId, message, reason)
                .onSuccess { _snackbarEvents.tryEmit("Denúncia enviada ao painel administrativo.") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun emitMessage(text: String) {
        _snackbarEvents.tryEmit(text)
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
        Log.w("ChatVM", "Error in $tag", rootError)
        emitError(friendlyFirestoreMessage(rootError))
    }
}
