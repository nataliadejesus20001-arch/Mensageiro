package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Conversation
import com.example.data.DecryptedMessage
import com.example.data.EncryptedMessage
import com.example.data.PollDraft
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatBytes

val TELEGRAM_QUICK_REACTIONS = listOf("👍", "❤️", "😂", "🔥", "👏", "😮")
val TELEGRAM_QUICK_STICKERS = listOf("🚀", "🔒", "🎉", "😎", "🤖", "🙌", "💎", "🛡️", "⚡", "✨", "❤️‍🔥", "🫶")

fun formatAutoDeleteLabel(seconds: Long): String = when (seconds) {
    0L -> "Desativado"
    10L -> "10s"
    30L -> "30s"
    60L -> "1 min"
    3600L -> "1 hora"
    86400L -> "24 horas"
    else -> "${seconds}s"
}

@Composable
fun StickerPickerTray(
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TELEGRAM_QUICK_STICKERS.forEach { emoji ->
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPick(emoji) }
                        .testTag("sticker_pick_$emoji"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = emoji, fontSize = 26.sp)
                }
            }
        }
    }
}

@Composable
fun ReactionsChipsRow(
    reactionsByUid: Map<String, String>,
    currentUserId: String,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (reactionsByUid.isEmpty()) return
    val grouped = remember(reactionsByUid) {
        reactionsByUid.entries.groupBy({ it.value }, { it.key })
    }
    Row(
        modifier = modifier
            .padding(top = 4.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        grouped.forEach { (emoji, uids) ->
            val mine = uids.contains(currentUserId)
            Surface(
                shape = RoundedCornerShape(50),
                color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .clickable { onToggle(emoji) }
                    .padding(vertical = 1.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = emoji, fontSize = 13.sp)
                    Text(
                        text = uids.size.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun PollMessageCard(
    message: EncryptedMessage,
    currentUserId: String,
    isMine: Boolean,
    textColor: Color,
    metaColor: Color,
    onVote: (Int) -> Unit
) {
    val question = message.pollQuestion.ifBlank { "Enquete cifrada" }
    val options = message.pollOptions
    val votes = message.pollVotesByUid
    val totalVotes = votes.size
    val myChoice = votes[currentUserId]?.toInt()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Poll,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Enquete • $totalVotes voto${if (totalVotes == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = metaColor
            )
        }
        Text(
            text = question,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
        options.forEachIndexed { idx, opt ->
            val count = votes.values.count { it.toInt() == idx }
            val ratio = if (totalVotes > 0) count.toFloat() / totalVotes.toFloat() else 0f
            val selected = myChoice == idx
            val barBg = if (isMine) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
            val barFill = if (isMine) Color.White.copy(alpha = 0.34f) else MaterialTheme.colorScheme.primaryContainer

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(barBg)
                    .clickable { onVote(idx) }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .fillMaxWidth(ratio.coerceIn(0f, 1f))
                        .background(barFill, RoundedCornerShape(6.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Seu voto",
                                tint = textColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = opt,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (totalVotes > 0) {
                        Text(
                            text = "${(ratio * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceNoteCard(
    durationSec: Long,
    isPlaying: Boolean,
    hasAudioBytes: Boolean,
    isMine: Boolean,
    textColor: Color,
    metaColor: Color,
    onTogglePlay: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isMine) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (isMine) Color.White.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            ) {
                IconButton(
                    onClick = onTogglePlay,
                    enabled = hasAudioBytes
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pausar áudio" else "Reproduzir áudio",
                        tint = Color.White
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (hasAudioBytes) "Mensagem de voz cifrada" else "Áudio cifrado indisponível",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor
                )
                Text(
                    text = "${durationSec.coerceAtLeast(1L)}s • AAC E2EE",
                    style = MaterialTheme.typography.labelSmall,
                    color = metaColor
                )
            }
            Icon(
                imageVector = Icons.Filled.Mic,
                contentDescription = null,
                tint = metaColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun CreatePollDialog(
    onDismiss: () -> Unit,
    onCreate: (PollDraft) -> Unit
) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Poll, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Nova enquete") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Pergunta") },
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("poll_question_input")
                )
                options.forEachIndexed { idx, value ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = value,
                            onValueChange = { options[idx] = it },
                            label = { Text("Opção ${idx + 1}") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("poll_option_input_$idx")
                        )
                        if (options.size > 2) {
                            IconButton(onClick = { options.removeAt(idx) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remover opção")
                            }
                        }
                    }
                }
                if (options.size < 6) {
                    TextButton(
                        onClick = { options.add("") },
                        modifier = Modifier.testTag("poll_add_option_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Adicionar opção")
                    }
                }
            }
        },
        confirmButton = {
            val validOptions = options.map { it.trim() }.filter { it.isNotEmpty() }
            Button(
                onClick = {
                    onCreate(PollDraft(question = question.trim(), options = validOptions))
                },
                enabled = question.isNotBlank() && validOptions.size >= 2,
                modifier = Modifier.testTag("confirm_create_poll_btn")
            ) {
                Text("Publicar enquete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun ForwardMessageDialog(
    conversations: List<Conversation>,
    currentUserId: String,
    currentConvId: String,
    onDismiss: () -> Unit,
    onSelectTarget: (Conversation) -> Unit
) {
    val targets = remember(conversations, currentConvId) {
        conversations.filter { it.id != currentConvId && it.canPost(currentUserId) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Forward, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Encaminhar mensagem") },
        text = {
            if (targets.isEmpty()) {
                Text(
                    "Crie ou abra outra conversa (ou Mensagens Salvas) para encaminhar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    items(targets, key = { it.id }) { target ->
                        val title = target.displayTitleFor(currentUserId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectTarget(target) }
                                .padding(vertical = 8.dp, horizontal = 4.dp)
                                .testTag("forward_target_${target.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            UserAvatar(
                                name = title,
                                colorHex = target.peerColorFor(currentUserId),
                                size = 40.dp,
                                isGroup = target.convType != "direct",
                                groupIcon = when (target.convType) {
                                    "saved" -> Icons.Filled.Bookmark
                                    "channel" -> Icons.Filled.Campaign
                                    else -> Icons.Filled.Groups
                                }
                            )
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )
}

@Composable
fun ChatInfoAndMediaDialog(
    conversation: Conversation,
    currentUserId: String,
    messages: List<DecryptedMessage>,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleArchive: () -> Unit,
    onSelectAutoDelete: (Long) -> Unit,
    onOpenSafetyKey: () -> Unit
) {
    var selectedTab by remember { mutableStateOf("media") }
    val isPinned = conversation.pinnedBy.contains(currentUserId)
    val isMuted = conversation.mutedBy.contains(currentUserId)
    val isArchived = conversation.archivedBy.contains(currentUserId)
    val timers = remember { listOf(0L, 10L, 30L, 60L, 3600L, 86400L) }

    val mediaItems = remember(messages) { messages.filter { it.message.messageType == "image" } }
    val fileItems = remember(messages) { messages.filter { it.message.messageType == "file" } }
    val audioItems = remember(messages) { messages.filter { it.message.messageType == "audio" } }
    val pollItems = remember(messages) { messages.filter { it.message.messageType == "poll" } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = conversation.displayTitleFor(currentUserId),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (conversation.convType == "channel" && conversation.handle.isNotBlank()) {
                    Text(
                        text = "@${conversation.handle} • ${conversation.memberUids.size} inscritos",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                if (conversation.description.isNotBlank()) {
                    Text(
                        text = conversation.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Quick actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(onClick = onTogglePin, modifier = Modifier.testTag("info_pin_btn")) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = if (isPinned) "Desafixar" else "Fixar",
                            tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onToggleMute, modifier = Modifier.testTag("info_mute_btn")) {
                        Icon(
                            if (isMuted) Icons.Filled.NotificationsOff else Icons.Filled.NotificationsActive,
                            contentDescription = if (isMuted) "Ativar alertas" else "Silenciar",
                            tint = if (isMuted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onToggleArchive, modifier = Modifier.testTag("info_archive_btn")) {
                        Icon(
                            Icons.Filled.Archive,
                            contentDescription = if (isArchived) "Desarquivar" else "Arquivar",
                            tint = if (isArchived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onOpenSafetyKey, modifier = Modifier.testTag("info_key_btn")) {
                        Icon(
                            Icons.Filled.Security,
                            contentDescription = "Verificar chave E2EE",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                HorizontalDivider()

                // Auto-delete timer selector
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Timer, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                    Text("Autodestruição", style = MaterialTheme.typography.labelLarge)
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    timers.forEach { sec ->
                        FilterChip(
                            selected = conversation.autoDeleteSeconds == sec,
                            onClick = { onSelectAutoDelete(sec) },
                            label = { Text(formatAutoDeleteLabel(sec), maxLines = 1) }
                        )
                    }
                }

                HorizontalDivider()

                // Shared Media Tabs
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == "media",
                        onClick = { selectedTab = "media" },
                        label = { Text("Fotos (${mediaItems.size})") }
                    )
                    FilterChip(
                        selected = selectedTab == "files",
                        onClick = { selectedTab = "files" },
                        label = { Text("Arquivos (${fileItems.size})") }
                    )
                    FilterChip(
                        selected = selectedTab == "audio",
                        onClick = { selectedTab = "audio" },
                        label = { Text("Áudios (${audioItems.size})") }
                    )
                    FilterChip(
                        selected = selectedTab == "polls",
                        onClick = { selectedTab = "polls" },
                        label = { Text("Enquetes (${pollItems.size})") }
                    )
                }

                val shown = when (selectedTab) {
                    "media" -> mediaItems
                    "files" -> fileItems
                    "audio" -> audioItems
                    else -> pollItems
                }
                if (shown.isEmpty()) {
                    Text(
                        text = "Nenhum item compartilhado nesta categoria.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 150.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(shown, key = { it.message.id }) { dec ->
                            val icon = when (dec.message.messageType) {
                                "image" -> Icons.Filled.Image
                                "audio" -> Icons.Filled.Mic
                                "poll" -> Icons.Filled.Poll
                                else -> Icons.AutoMirrored.Filled.InsertDriveFile
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            dec.message.pollQuestion.isNotBlank() -> dec.message.pollQuestion
                                            dec.message.mediaName.isNotBlank() -> dec.message.mediaName
                                            else -> dec.text
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (dec.message.mediaSizeBytes > 0) {
                                        Text(
                                            text = formatBytes(dec.message.mediaSizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) { Text("Fechar") }
        }
    )
}
