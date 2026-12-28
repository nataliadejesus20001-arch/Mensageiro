package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.VoiceNoteHelper
import com.example.crypto.E2EECryptoManager
import com.example.data.Conversation
import com.example.data.DecryptedMessage
import com.example.data.EncryptedMessage
import com.example.data.PendingAttachment
import com.example.data.PollDraft
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatBytes
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.LocalCipherExtras
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

@Composable
fun ChatRoomScreen(
    conversation: Conversation,
    allConversations: List<Conversation>,
    currentUser: UserProfile,
    messagesState: UiState<List<DecryptedMessage>>,
    crypto: E2EECryptoManager,
    isSending: Boolean,
    peerAvatarBase64: String = "",
    onBack: () -> Unit,
    onSendMessage: (
        text: String,
        attachment: PendingAttachment?,
        replyToId: String,
        replyToSender: String,
        audioDurationSec: Long,
        stickerEmoji: String?,
        pollDraft: PollDraft?
    ) -> Unit,
    onEditMessage: (EncryptedMessage, String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onToggleReaction: (EncryptedMessage, String) -> Unit,
    onVotePoll: (EncryptedMessage, Int) -> Unit,
    onPinMessage: (String, String) -> Unit,
    onUnpinMessage: () -> Unit,
    onTogglePinChat: () -> Unit,
    onToggleMuteChat: () -> Unit,
    onToggleArchiveChat: () -> Unit,
    onSetAutoDeleteSeconds: (Long) -> Unit,
    onTyping: (Boolean) -> Unit,
    onForwardMessage: (target: Conversation, text: String, originalSender: String) -> Unit,
    onMarkRead: (EncryptedMessage) -> Unit,
    onReportMessage: (EncryptedMessage, String) -> Unit,
    onNotify: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val extras = LocalCipherExtras.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val voiceHelper = remember { VoiceNoteHelper(context.applicationContext) }

    DisposableEffect(Unit) {
        onDispose {
            onTyping(false)
            voiceHelper.releaseAll()
        }
    }

    var composerText by remember { mutableStateOf("") }
    var pendingAttachment by remember { mutableStateOf<PendingAttachment?>(null) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showStickerTray by remember { mutableStateOf(false) }
    var showPollDialog by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    var replyTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var editingTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var forwardTarget by remember { mutableStateOf<DecryptedMessage?>(null) }
    var reportingMessage by remember { mutableStateOf<EncryptedMessage?>(null) }
    var reportReason by remember { mutableStateOf("") }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var isRecording by remember { mutableStateOf(false) }
    var recordingSec by remember { mutableLongStateOf(0L) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val rawList = (messagesState as? UiState.Success)?.data.orEmpty()
    val hasExpiring = remember(rawList) { rawList.any { it.message.expiresAtMs > 0L } }

    LaunchedEffect(hasExpiring) {
        if (hasExpiring) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSec = 0L
            while (isRecording) {
                delay(1000L)
                recordingSec += 1L
                if (recordingSec >= 24L) {
                    voiceHelper.stopAndRead()
                        .onSuccess { rec ->
                            onSendMessage(
                                "Mensagem de voz (${rec.durationSec}s)",
                                PendingAttachment(
                                    name = "voz_${rec.durationSec}s.m4a",
                                    mimeType = "audio/mp4",
                                    sizeBytes = rec.bytes.size.toLong(),
                                    type = "audio",
                                    previewBytes = rec.bytes
                                ),
                                replyTarget?.message?.id.orEmpty(),
                                replyTarget?.message?.senderName.orEmpty(),
                                rec.durationSec,
                                null,
                                null
                            )
                            replyTarget = null
                        }
                        .onFailure { onNotify("Falha ao finalizar áudio.") }
                    isRecording = false
                }
            }
        }
    }

    // Typing debounce
    LaunchedEffect(composerText) {
        if (composerText.isNotBlank() && editingTarget == null) {
            onTyping(true)
            delay(3500L)
            onTyping(false)
        } else {
            onTyping(false)
        }
    }

    val messageList = remember(rawList, nowMs, searchQuery) {
        rawList.filter { dec ->
            val notExpired = dec.message.expiresAtMs == 0L || dec.message.expiresAtMs > nowMs
            val matchesQuery = searchQuery.isBlank() ||
                dec.text.contains(searchQuery, ignoreCase = true) ||
                dec.message.senderName.contains(searchQuery, ignoreCase = true)
            notExpired && matchesQuery
        }
    }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val info = readAttachmentMetadata(context.contentResolver, uri, "image")
            val compressed = compressImageForE2EE(context.contentResolver, uri)
            pendingAttachment = info.copy(previewBytes = compressed)
        }
    }

    // Zero-permission SAF Document Picker
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingAttachment = readAttachmentMetadata(context.contentResolver, uri, "file")
        }
    }

    // Runtime permission for Voice Notes
    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceHelper.startRecording()
                .onSuccess { isRecording = true }
                .onFailure { onNotify("Não foi possível iniciar o microfone.") }
        } else {
            onNotify("Permissão de microfone negada.")
        }
    }

    LaunchedEffect(messageList.size) {
        if (messageList.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(messageList.lastIndex)
            messageList.takeLast(5).forEach { dec -> onMarkRead(dec.message) }
        }
    }

    val title = conversation.displayTitleFor(currentUser.userId)
    val canPost = conversation.canPost(currentUser.userId)
    val peerUid = conversation.peerUidFor(currentUser.userId)
    val peerPubKey = peerUid?.let { conversation.memberPublicKeys[it] }.orEmpty()
    val peerFingerprint = if (peerPubKey.isNotBlank()) crypto.computeSafetyFingerprint(peerPubKey) else "Grupo multi-chaves"
    val someoneTyping = remember(conversation.typingByUid, currentUser.userId, nowMs) {
        val threshold = System.currentTimeMillis() - 6000L
        conversation.typingByUid.any { (uid, ts) -> uid != currentUser.userId && ts > threshold }
    }

    val subtitle = when {
        someoneTyping -> "digitando..."
        conversation.convType == "saved" -> "Cofre pessoal criptografado"
        conversation.convType == "channel" -> "@${conversation.handle.ifBlank { "canal" }} • ${conversation.memberUids.size} inscritos"
        conversation.autoDeleteSeconds > 0L -> "E2EE • Auto: ${formatAutoDeleteLabel(conversation.autoDeleteSeconds)}"
        else -> "Criptografia ponta a ponta"
    }

    val avatarIcon = when (conversation.convType) {
        "saved" -> Icons.Filled.Bookmark
        "channel" -> Icons.Filled.Campaign
        else -> Icons.Filled.Groups
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top App Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("chat_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showInfoDialog = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UserAvatar(
                        name = title,
                        colorHex = conversation.peerColorFor(currentUser.userId),
                        size = 40.dp,
                        isGroup = conversation.convType != "direct",
                        groupIcon = avatarIcon,
                        avatarBase64 = if (conversation.convType == "direct") peerAvatarBase64 else ""
                    )
                    Spacer(Modifier.size(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (someoneTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                fontWeight = if (someoneTyping) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    },
                    modifier = Modifier.testTag("chat_in_search_btn")
                ) {
                    Icon(
                        imageVector = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = "Buscar na conversa"
                    )
                }
                IconButton(
                    onClick = { showInfoDialog = true },
                    modifier = Modifier.testTag("chat_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "Informações e mídias compartilhadas",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar mensagens decifradas...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("in_chat_search_input")
            )
        }

        // Pinned Message Banner
        if (conversation.pinnedMessageId.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val idx = messageList.indexOfFirst { it.message.id == conversation.pinnedMessageId }
                        if (idx >= 0) {
                            scope.launch { listState.animateScrollToItem(idx) }
                        }
                    }
                    .testTag("pinned_message_banner")
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PushPin,
                        contentDescription = "Mensagem fixada",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mensagem fixada",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = conversation.pinnedMessageLabel.ifBlank { "Toque para ver" },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onUnpinMessage,
                        modifier = Modifier.testTag("unpin_message_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Desafixar mensagem",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Messages List
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (messagesState) {
                is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(messagesState.message, color = MaterialTheme.colorScheme.error)
                }
                is UiState.Success -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "AES-256-GCM + RSA-2048 ativos. Reações, enquetes, voz, respostas, edição e autodestruição integrados.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        if (messageList.isEmpty()) {
                            item {
                                Text(
                                    text = if (searchQuery.isNotBlank()) "Nenhuma mensagem encontrada para \"$searchQuery\"."
                                    else "Envie a primeira mensagem criptografada abaixo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp)
                                )
                            }
                        }

                        items(messageList, key = { it.message.id }) { dec ->
                            MessageBubble(
                                item = dec,
                                currentUserId = currentUser.userId,
                                nowMs = nowMs,
                                showSenderName = conversation.convType == "group" || conversation.convType == "channel",
                                otherMemberCount = (conversation.memberUids.size - 1).coerceAtLeast(1),
                                isPlayingAudio = playingMessageId == dec.message.id,
                                onTogglePlayAudio = {
                                    val bytes = dec.decryptedMediaBytes ?: return@MessageBubble
                                    if (playingMessageId == dec.message.id) {
                                        voiceHelper.stopPlayback()
                                        playingMessageId = null
                                    } else {
                                        voiceHelper.playAudioBytes(dec.message.id, bytes) {
                                            playingMessageId = null
                                        }.onSuccess {
                                            playingMessageId = dec.message.id
                                        }.onFailure {
                                            onNotify("Não foi possível reproduzir o áudio.")
                                        }
                                    }
                                },
                                onImageClick = { bmp -> previewBitmap = bmp },
                                onReact = { emoji -> onToggleReaction(dec.message, emoji) },
                                onVotePoll = { idx -> onVotePoll(dec.message, idx) },
                                onReply = {
                                    editingTarget = null
                                    replyTarget = dec
                                },
                                onForward = { forwardTarget = dec },
                                onPin = { onPinMessage(dec.message.id, dec.text.take(80)) },
                                onEdit = {
                                    replyTarget = null
                                    editingTarget = dec
                                    composerText = dec.text
                                },
                                onDelete = { onDeleteMessage(dec.message.id) },
                                onReportClick = { reportingMessage = dec.message }
                            )
                        }
                    }
                }
            }
        }

        // Channel read-only notice OR Composer
        if (!canPost) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "Apenas administradores podem publicar neste canal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Sticker Tray
            if (showStickerTray) {
                StickerPickerTray(
                    onPick = { emoji ->
                        onSendMessage(
                            emoji,
                            null,
                            replyTarget?.message?.id.orEmpty(),
                            replyTarget?.message?.senderName.orEmpty(),
                            0L,
                            emoji,
                            null
                        )
                        replyTarget = null
                        showStickerTray = false
                    }
                )
            }

            // Reply / Edit preview bar
            val bannerTarget = editingTarget ?: replyTarget
            if (bannerTarget != null) {
                val isEdit = editingTarget != null
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isEdit) Icons.Filled.Edit else Icons.AutoMirrored.Filled.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isEdit) "Editando mensagem" else "Respondendo a ${bannerTarget.message.senderName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = bannerTarget.text,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                editingTarget = null
                                replyTarget = null
                                if (isEdit) composerText = ""
                            }
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancelar")
                        }
                    }
                }
            }

            // Pending Attachment Bar
            pendingAttachment?.let { att ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (att.type == "image") Icons.Filled.Image else Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = att.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatBytes(att.sizeBytes)} • Será enviado cifrado",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        IconButton(onClick = { pendingAttachment = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "Remover anexo")
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                if (isRecording) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(
                            onClick = {
                                voiceHelper.cancelRecording()
                                isRecording = false
                            },
                            modifier = Modifier.testTag("cancel_voice_btn")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Descartar áudio", tint = MaterialTheme.colorScheme.error)
                        }
                        Icon(Icons.Filled.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = "Gravando áudio cifrado... ${recordingSec}s",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    isRecording = false
                                    voiceHelper.stopAndRead()
                                        .onSuccess { rec ->
                                            onSendMessage(
                                                "Mensagem de voz (${rec.durationSec}s)",
                                                PendingAttachment(
                                                    name = "voz_${rec.durationSec}s.m4a",
                                                    mimeType = "audio/mp4",
                                                    sizeBytes = rec.bytes.size.toLong(),
                                                    type = "audio",
                                                    previewBytes = rec.bytes
                                                ),
                                                replyTarget?.message?.id.orEmpty(),
                                                replyTarget?.message?.senderName.orEmpty(),
                                                rec.durationSec,
                                                null,
                                                null
                                            )
                                            replyTarget = null
                                        }
                                        .onFailure { onNotify("Áudio muito curto ou erro no microfone.") }
                                },
                                modifier = Modifier.testTag("send_voice_btn")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = "Parar e enviar áudio", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                modifier = Modifier.testTag("attach_media_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AttachFile,
                                    contentDescription = stringResource(R.string.cd_attach),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Foto da galeria (cifrada)") },
                                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Documento / Arquivo") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        filePicker.launch(arrayOf("*/*"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Criar enquete") },
                                    leadingIcon = { Icon(Icons.Filled.Poll, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        showPollDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Figurinhas rápidas") },
                                    leadingIcon = { Icon(Icons.Filled.EmojiEmotions, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        showStickerTray = !showStickerTray
                                    }
                                )
                            }
                        }

                        IconButton(
                            onClick = { showStickerTray = !showStickerTray },
                            modifier = Modifier.testTag("toggle_stickers_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEmotions,
                                contentDescription = "Figurinhas rápidas",
                                tint = if (showStickerTray) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = composerText,
                            onValueChange = { composerText = it },
                            placeholder = { Text(if (editingTarget != null) "Editar mensagem..." else "Mensagem cifrada...") },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_input_field")
                        )

                        val hasContent = composerText.isNotBlank() || pendingAttachment != null
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        ) {
                            if (hasContent || editingTarget != null) {
                                IconButton(
                                    onClick = {
                                        val editMsg = editingTarget?.message
                                        if (editMsg != null) {
                                            if (composerText.isNotBlank()) {
                                                onEditMessage(editMsg, composerText)
                                                composerText = ""
                                                editingTarget = null
                                            }
                                        } else if (hasContent) {
                                            onSendMessage(
                                                composerText,
                                                pendingAttachment,
                                                replyTarget?.message?.id.orEmpty(),
                                                replyTarget?.message?.senderName.orEmpty(),
                                                0L,
                                                null,
                                                null
                                            )
                                            composerText = ""
                                            pendingAttachment = null
                                            replyTarget = null
                                        }
                                    },
                                    enabled = !isSending && hasContent,
                                    modifier = Modifier.testTag("send_message_button")
                                ) {
                                    if (isSending) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (editingTarget != null) Icons.Filled.Done else Icons.AutoMirrored.Filled.Send,
                                            contentDescription = stringResource(R.string.cd_send),
                                            tint = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            voiceHelper.startRecording()
                                                .onSuccess { isRecording = true }
                                                .onFailure { onNotify("Não foi possível iniciar o microfone.") }
                                        } else {
                                            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    modifier = Modifier.testTag("record_voice_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Mic,
                                        contentDescription = "Gravar mensagem de voz",
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Poll Dialog
    if (showPollDialog) {
        CreatePollDialog(
            onDismiss = { showPollDialog = false },
            onCreate = { draft ->
                onSendMessage(draft.question, null, "", "", 0L, null, draft)
                showPollDialog = false
            }
        )
    }

    // Forward Message Dialog
    forwardTarget?.let { target ->
        ForwardMessageDialog(
            conversations = allConversations,
            currentUserId = currentUser.userId,
            currentConvId = conversation.id,
            onDismiss = { forwardTarget = null },
            onSelectTarget = { dest ->
                onForwardMessage(dest, target.text, target.message.senderName)
                forwardTarget = null
            }
        )
    }

    // Chat Info & Shared Media Dialog
    if (showInfoDialog) {
        ChatInfoAndMediaDialog(
            conversation = conversation,
            currentUserId = currentUser.userId,
            messages = rawList,
            onDismiss = { showInfoDialog = false },
            onTogglePin = onTogglePinChat,
            onToggleMute = onToggleMuteChat,
            onToggleArchive = onToggleArchiveChat,
            onSelectAutoDelete = onSetAutoDeleteSeconds,
            onOpenSafetyKey = {
                showInfoDialog = false
                showKeyDialog = true
            }
        )
    }

    // Safety Key Verification Dialog
    if (showKeyDialog) {
        val pairNumber = if (peerPubKey.isNotBlank()) {
            crypto.computePairSafetyNumber(currentUser.safetyFingerprint, peerFingerprint)
        } else {
            "Conversa com ${conversation.memberUids.size} chave(s) pública(s)"
        }
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            icon = { Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Verificação de Criptografia") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Compare este código de segurança com o contato para confirmar ausência de interceptação:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = pairNumber,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = com.example.ui.theme.JetBrainsMonoFamily,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Text("Sua chave: ${currentUser.safetyFingerprint}", style = MaterialTheme.typography.labelSmall)
                    if (peerPubKey.isNotBlank()) {
                        Text("Chave do contato: $peerFingerprint", style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Algoritmo: AES-256-GCM + RSA-2048 OAEP", style = MaterialTheme.typography.labelSmall, color = extras.verifiedBlue)
                }
            },
            confirmButton = {
                Button(onClick = { showKeyDialog = false }) { Text("Fechar") }
            }
        )
    }

    // Report Message Dialog
    reportingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = {
                reportingMessage = null
                reportReason = ""
            },
            icon = { Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Denunciar mensagem") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Apenas metadados e o motivo da denúncia são enviados ao painel administrativo. O conteúdo permanece cifrado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = reportReason,
                        onValueChange = { reportReason = it },
                        label = { Text("Motivo da denúncia") },
                        placeholder = { Text("Ex.: spam, abuso ou golpe") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("report_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReportMessage(msg, reportReason)
                        reportingMessage = null
                        reportReason = ""
                    },
                    enabled = reportReason.trim().length >= 3,
                    modifier = Modifier.testTag("confirm_report_btn")
                ) {
                    Text("Enviar denúncia")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    reportingMessage = null
                    reportReason = ""
                }) { Text("Cancelar") }
            }
        )
    }

    // Fullscreen Image Preview
    previewBitmap?.let { bmp ->
        AlertDialog(
            onDismissRequest = { previewBitmap = null },
            text = {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Imagem criptografada ampliada",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(16.dp))
                )
            },
            confirmButton = {
                Button(onClick = { previewBitmap = null }) { Text("Fechar") }
            }
        )
    }
}

@Composable
private fun MessageBubble(
    item: DecryptedMessage,
    currentUserId: String,
    nowMs: Long,
    showSenderName: Boolean,
    otherMemberCount: Int,
    isPlayingAudio: Boolean,
    onTogglePlayAudio: () -> Unit,
    onImageClick: (Bitmap) -> Unit,
    onReact: (String) -> Unit,
    onVotePoll: (Int) -> Unit,
    onReply: () -> Unit,
    onForward: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReportClick: () -> Unit
) {
    val extras = LocalCipherExtras.current
    val msg = item.message
    val isMine = msg.senderId == currentUserId
    var showMenu by remember { mutableStateOf(false) }

    val bubbleColor = if (isMine) extras.bubbleOutgoing else extras.bubbleIncoming
    val textColor = if (isMine) extras.onBubbleOutgoing else extras.onBubbleIncoming
    val metaColor = if (isMine) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    val bitmap = remember(item.decryptedMediaBytes, msg.messageType) {
        if (msg.messageType == "image") {
            item.decryptedMediaBytes?.let { bytes ->
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            }
        } else null
    }

    val remainingSec = if (msg.expiresAtMs > 0L) ((msg.expiresAtMs - nowMs) / 1000L).coerceAtLeast(0L) else null

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom
        ) {
            if (isMine && msg.moderationStatus != "removed") {
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("msg_menu_${msg.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Ações da mensagem",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    MessageActionsMenu(
                        expanded = showMenu,
                        isMine = true,
                        canEdit = msg.messageType == "text",
                        onDismiss = { showMenu = false },
                        onReact = onReact,
                        onReply = onReply,
                        onForward = onForward,
                        onPin = onPin,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        onReport = onReportClick
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isMine) 18.dp else 4.dp,
                    bottomEnd = if (isMine) 4.dp else 18.dp
                ),
                color = if (msg.moderationStatus == "removed") MaterialTheme.colorScheme.errorContainer
                else if (msg.messageType == "sticker") Color.Transparent
                else bubbleColor,
                border = if (!isMine && msg.messageType != "sticker") BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                modifier = Modifier.widthIn(max = 290.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (msg.forwardedFrom.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(bottom = 2.dp)
                        ) {
                            Icon(Icons.Filled.Forward, contentDescription = null, tint = metaColor, modifier = Modifier.size(12.dp))
                            Text(
                                text = "Encaminhada de ${msg.forwardedFrom}",
                                style = MaterialTheme.typography.labelSmall,
                                fontStyle = FontStyle.Italic,
                                color = metaColor
                            )
                        }
                    }

                    if (!isMine && showSenderName) {
                        Text(
                            text = msg.senderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }

                    if (msg.replyToSender.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isMine) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = metaColor, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Resposta a ${msg.replyToSender}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    when {
                        msg.moderationStatus == "removed" -> {
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        msg.messageType == "sticker" -> {
                            Text(
                                text = item.text,
                                fontSize = 52.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                        msg.messageType == "poll" -> {
                            PollMessageCard(
                                message = msg,
                                currentUserId = currentUserId,
                                isMine = isMine,
                                textColor = textColor,
                                metaColor = metaColor,
                                onVote = onVotePoll
                            )
                        }
                        msg.messageType == "audio" -> {
                            VoiceNoteCard(
                                durationSec = msg.audioDurationSec,
                                isPlaying = isPlayingAudio,
                                hasAudioBytes = item.decryptedMediaBytes != null && item.decryptedMediaBytes.isNotEmpty(),
                                isMine = isMine,
                                textColor = textColor,
                                metaColor = metaColor,
                                onTogglePlay = onTogglePlayAudio
                            )
                        }
                        bitmap != null -> {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = msg.mediaName.ifBlank { "Imagem cifrada" },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onImageClick(bitmap) }
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(text = item.text, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                        msg.messageType == "file" && msg.mediaName.isNotBlank() -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isMine) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = textColor, modifier = Modifier.size(22.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = msg.mediaName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = textColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = formatBytes(msg.mediaSizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor
                                        )
                                    }
                                }
                            }
                            Text(text = item.text, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                        else -> {
                            Text(text = item.text, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    val effectiveMetaColor = if (msg.messageType == "sticker") MaterialTheme.colorScheme.onSurfaceVariant else metaColor
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (remainingSec != null) {
                            Icon(Icons.Filled.Timer, contentDescription = "Autodestruição", tint = effectiveMetaColor, modifier = Modifier.size(11.dp))
                            Text(text = "${remainingSec}s", style = MaterialTheme.typography.labelSmall, color = effectiveMetaColor)
                        }
                        if (msg.editedFlag) {
                            Text(text = "editada", style = MaterialTheme.typography.labelSmall, fontStyle = FontStyle.Italic, color = effectiveMetaColor)
                        }
                        if (msg.moderationStatus == "flagged") {
                            Icon(Icons.Filled.Flag, contentDescription = "Em revisão", tint = extras.warning, modifier = Modifier.size(12.dp))
                        }
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = effectiveMetaColor, modifier = Modifier.size(10.dp))
                        Text(text = formatRelativeTime(msg.createdAt), style = MaterialTheme.typography.labelSmall, color = effectiveMetaColor)
                        if (isMine) {
                            val isReadByAll = (msg.readBy.size - 1) >= otherMemberCount
                            Icon(
                                imageVector = if (isReadByAll) Icons.Filled.DoneAll else Icons.Filled.Done,
                                contentDescription = if (isReadByAll) "Lida" else "Enviada",
                                tint = if (isReadByAll) Color(0xFF6EE7B7) else effectiveMetaColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            if (!isMine && msg.moderationStatus != "removed") {
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("msg_menu_${msg.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Ações da mensagem",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    MessageActionsMenu(
                        expanded = showMenu,
                        isMine = false,
                        canEdit = false,
                        onDismiss = { showMenu = false },
                        onReact = onReact,
                        onReply = onReply,
                        onForward = onForward,
                        onPin = onPin,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        onReport = onReportClick
                    )
                }
            }
        }

        // Reaction chips row
        ReactionsChipsRow(
            reactionsByUid = msg.reactionsByUid,
            currentUserId = currentUserId,
            onToggle = onReact,
            modifier = Modifier.padding(horizontal = if (isMine) 48.dp else 8.dp)
        )
    }
}

@Composable
private fun MessageActionsMenu(
    expanded: Boolean,
    isMine: Boolean,
    canEdit: Boolean,
    onDismiss: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onForward: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            TELEGRAM_QUICK_REACTIONS.forEach { emoji ->
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable {
                            onDismiss()
                            onReact(emoji)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = emoji, fontSize = 18.sp)
                }
            }
        }
        DropdownMenuItem(
            text = { Text("Responder") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
            onClick = { onDismiss(); onReply() }
        )
        DropdownMenuItem(
            text = { Text("Encaminhar") },
            leadingIcon = { Icon(Icons.Filled.Forward, contentDescription = null) },
            onClick = { onDismiss(); onForward() }
        )
        DropdownMenuItem(
            text = { Text("Fixar no topo") },
            leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
            onClick = { onDismiss(); onPin() }
        )
        if (isMine && canEdit) {
            DropdownMenuItem(
                text = { Text("Editar") },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = { onDismiss(); onEdit() }
            )
        }
        if (isMine) {
            DropdownMenuItem(
                text = { Text("Apagar") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onDelete() }
            )
        } else {
            DropdownMenuItem(
                text = { Text("Denunciar") },
                leadingIcon = { Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onReport() }
            )
        }
    }
}

private fun readAttachmentMetadata(
    resolver: android.content.ContentResolver,
    uri: Uri,
    type: String
): PendingAttachment {
    var name = if (type == "image") "imagem_cifrada.jpg" else "arquivo_cifrado"
    var size = 0L
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
    }
    val mime = resolver.getType(uri) ?: if (type == "image") "image/jpeg" else "application/octet-stream"
    return PendingAttachment(name = name, mimeType = mime, sizeBytes = size, type = type)
}

private fun compressImageForE2EE(
    resolver: android.content.ContentResolver,
    uri: Uri
): ByteArray? {
    return runCatching {
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
        val maxSide = 640f
        val scale = (maxSide / maxOf(raw.width, raw.height)).coerceAtMost(1f)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
        } else raw
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
        out.toByteArray()
    }.getOrNull()
}
