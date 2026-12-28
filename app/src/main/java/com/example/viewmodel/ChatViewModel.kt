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
import com.example.data.PollDraft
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

    val publicChannelsState: StateFlow<UiState<List<Conversation>>> =
        repository.observePublicChannels(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .catch { error ->
                unwrapOrRethrow(error, "observePublicChannels") { msg -> emit(UiState.Error(msg)) }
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
                val isMuted = conv.mutedBy.contains(currentUserId)
                if (pushEnabled &&
                    !isMuted &&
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

    fun openSavedMessages(onOpened: (String) -> Unit = {}) {
        val current = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.openOrCreateSavedMessages(current)
                .onSuccess { conv ->
                    _activeConversationId.value = conv.id
                    onOpened(conv.id)
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun createChannel(title: String, handle: String, description: String, onCreated: (String) -> Unit = {}) {
        val current = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.createChannel(current, title, handle, description)
                .onSuccess { conv ->
                    _activeConversationId.value = conv.id
                    onCreated(conv.id)
                    _snackbarEvents.tryEmit("Canal criado com sucesso!")
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun joinChannel(channel: Conversation, onJoined: (String) -> Unit = {}) {
        val current = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.joinChannel(current, channel)
                .onSuccess { conv ->
                    _activeConversationId.value = conv.id
                    onJoined(conv.id)
                    _snackbarEvents.tryEmit("Você entrou no canal ${conv.title}.")
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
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

    fun sendMessage(
        conversation: Conversation,
        text: String,
        attachment: PendingAttachment? = null,
        replyToId: String = "",
        replyToSender: String = "",
        audioDurationSec: Long = 0L,
        stickerEmoji: String? = null,
        pollDraft: PollDraft? = null
    ) {
        val sender = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.sendEncryptedMessage(
                conversation = conversation,
                sender = sender,
                text = text,
                attachment = attachment,
                replyToId = replyToId,
                replyToSender = replyToSender,
                audioDurationSec = audioDurationSec,
                stickerEmoji = stickerEmoji,
                pollDraft = pollDraft
            ).onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun editMessage(conversation: Conversation, message: EncryptedMessage, newText: String) {
        val sender = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.editEncryptedMessage(conversation, message, sender, newText)
                .onSuccess { _snackbarEvents.tryEmit("Mensagem editada.") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
            _isBusy.value = false
        }
    }

    fun deleteMessage(convId: String, messageId: String) {
        viewModelScope.launch {
            repository.deleteMessage(convId, messageId)
                .onSuccess { _snackbarEvents.tryEmit("Mensagem apagada.") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleReaction(convId: String, message: EncryptedMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleReaction(convId, message.id, currentUserId, emoji, message.reactionsByUid)
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun votePoll(convId: String, message: EncryptedMessage, optionIndex: Int) {
        viewModelScope.launch {
            repository.voteInPoll(convId, message.id, currentUserId, optionIndex, message.pollVotesByUid)
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun togglePinChat(conv: Conversation) {
        val on = conv.pinnedBy.contains(currentUserId)
        viewModelScope.launch {
            repository.toggleConversationFlag(conv.id, "pinnedBy", currentUserId, on)
                .onSuccess {
                    _snackbarEvents.tryEmit(if (on) "Conversa desafixada." else "Conversa fixada no topo.")
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleMuteChat(conv: Conversation) {
        val on = conv.mutedBy.contains(currentUserId)
        viewModelScope.launch {
            repository.toggleConversationFlag(conv.id, "mutedBy", currentUserId, on)
                .onSuccess {
                    _snackbarEvents.tryEmit(if (on) "Notificações ativadas." else "Conversa silenciada.")
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleArchiveChat(conv: Conversation) {
        val on = conv.archivedBy.contains(currentUserId)
        viewModelScope.launch {
            repository.toggleConversationFlag(conv.id, "archivedBy", currentUserId, on)
                .onSuccess {
                    _snackbarEvents.tryEmit(if (on) "Conversa desarquivada." else "Conversa arquivada.")
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun pinMessage(convId: String, messageId: String, label: String) {
        viewModelScope.launch {
            repository.pinMessage(convId, messageId, label)
                .onSuccess { _snackbarEvents.tryEmit("Mensagem fixada no topo da conversa.") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun unpinMessage(convId: String) {
        viewModelScope.launch {
            repository.unpinMessage(convId)
                .onSuccess { _snackbarEvents.tryEmit("Mensagem desafixada.") }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun setAutoDeleteSeconds(convId: String, seconds: Long) {
        viewModelScope.launch {
            repository.setAutoDeleteTimer(convId, seconds)
                .onSuccess {
                    val label = if (seconds == 0L) "desativada" else "definida para ${formatTimerLabel(seconds)}"
                    _snackbarEvents.tryEmit("Autodestruição $label.")
                }
                .onFailure { _snackbarEvents.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun setTyping(conv: Conversation, typing: Boolean) {
        viewModelScope.launch {
            repository.updateTypingStatus(conv.id, currentUserId, typing, conv.typingByUid)
        }
    }

    fun forwardMessage(targetConv: Conversation, originalText: String, originalSenderName: String) {
        val sender = (profileState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            _isBusy.value = true
            repository.forwardMessage(targetConv, sender, originalText, originalSenderName)
                .onSuccess {
                    _snackbarEvents.tryEmit("Encaminhada para ${targetConv.displayTitleFor(currentUserId)}.")
                }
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

    private fun formatTimerLabel(seconds: Long): String = when {
        seconds < 60L -> "${seconds}s"
        seconds < 3600L -> "${seconds / 60L}min"
        seconds < 86400L -> "${seconds / 3600L}h"
        else -> "${seconds / 86400L}d"
    }

    fun updateProfilePhoto(avatarBase64: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateAvatar(currentUserId, avatarBase64)
                .onSuccess {
                    _snackbarEvents.tryEmit(
                        if (avatarBase64.isBlank()) "Foto de perfil removida."
                        else "Foto de perfil atualizada!"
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
