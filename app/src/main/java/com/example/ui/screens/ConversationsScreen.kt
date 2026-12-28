package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Conversation
import com.example.data.UiState
import com.example.notifications.RealtimeNotificationHelper
import com.example.ui.components.E2EEBadgeChip
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatRelativeTime

@Composable
fun ConversationsScreen(
    currentUserId: String,
    conversationsState: UiState<List<Conversation>>,
    publicChannelsState: UiState<List<Conversation>>,
    avatarsByUid: Map<String, String> = emptyMap(),
    onOpenConversation: (Conversation) -> Unit,
    onOpenSavedMessages: () -> Unit,
    onCreateChannel: (title: String, handle: String, description: String) -> Unit,
    onJoinChannel: (Conversation) -> Unit,
    onTogglePin: (Conversation) -> Unit,
    onToggleMute: (Conversation) -> Unit,
    onToggleArchive: (Conversation) -> Unit,
    onGoToContacts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf("all") }
    var showCreateChannelDialog by remember { mutableStateOf(false) }
    var hasNotifPerm by remember {
        mutableStateOf(RealtimeNotificationHelper.hasNotificationPermission(context))
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
    }

    val folders = remember {
        listOf(
            "all" to "Todas",
            "direct" to "Pessoais",
            "group" to "Grupos",
            "channel" to "Canais",
            "saved" to "Salvas",
            "pinned" to "Fixadas",
            "archived" to "Arquivadas"
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CifraChat",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(2.dp))
                E2EEBadgeChip(label = "E2EE • Canais • Cofre")
            }
            IconButton(
                onClick = onOpenSavedMessages,
                modifier = Modifier.testTag("open_saved_messages_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Bookmark,
                    contentDescription = "Abrir Mensagens Salvas",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = { showCreateChannelDialog = true },
                modifier = Modifier.testTag("open_create_channel_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Campaign,
                    contentDescription = "Criar canal de transmissão",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = {
                    showSearch = !showSearch
                    if (!showSearch) searchQuery = ""
                },
                modifier = Modifier.testTag("toggle_chat_search_button")
            ) {
                Icon(
                    imageVector = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                    contentDescription = "Buscar conversas",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar por nome, grupo ou @canal...") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .testTag("chat_search_input")
            )
        }

        // Notification permission banner (Android 13+)
        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Ative alertas em tempo real para novas mensagens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        modifier = Modifier.testTag("request_notif_permission_btn")
                    ) {
                        Text("Ativar")
                    }
                }
            }
        }

        // Telegram-style Horizontal Chat Folders
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            folders.forEach { (key, label) ->
                FilterChip(
                    selected = selectedFilter == key,
                    onClick = { selectedFilter = key },
                    label = { Text(label, maxLines = 1) },
                    modifier = Modifier.testTag("filter_${key}_chats")
                )
            }
        }

        when (conversationsState) {
            is UiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = conversationsState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            is UiState.Success -> {
                val discoverableChannels = remember(publicChannelsState, currentUserId, searchQuery) {
                    (publicChannelsState as? UiState.Success)?.data.orEmpty()
                        .filter { !it.memberUids.contains(currentUserId) }
                        .filter {
                            searchQuery.isBlank() ||
                                it.title.contains(searchQuery, ignoreCase = true) ||
                                it.handle.contains(searchQuery, ignoreCase = true)
                        }
                }

                val filtered = remember(conversationsState.data, selectedFilter, searchQuery, currentUserId) {
                    conversationsState.data
                        .filter { conv ->
                            val isArchived = conv.archivedBy.contains(currentUserId)
                            val isPinned = conv.pinnedBy.contains(currentUserId)
                            val folderMatch = when (selectedFilter) {
                                "all" -> !isArchived
                                "archived" -> isArchived
                                "pinned" -> isPinned
                                "direct" -> conv.convType == "direct" && !isArchived
                                "group" -> conv.convType == "group" && !isArchived
                                "channel" -> conv.convType == "channel"
                                "saved" -> conv.convType == "saved"
                                else -> true
                            }
                            val title = conv.displayTitleFor(currentUserId)
                            val queryMatch = searchQuery.isBlank() ||
                                title.contains(searchQuery, ignoreCase = true) ||
                                conv.handle.contains(searchQuery, ignoreCase = true)
                            folderMatch && queryMatch
                        }
                        .sortedWith(
                            compareByDescending<Conversation> { it.pinnedBy.contains(currentUserId) }
                                .thenByDescending { it.lastMessageAt?.toDate()?.time ?: it.updatedAt?.toDate()?.time ?: 0L }
                        )
                }

                if (filtered.isEmpty() && !(selectedFilter == "channel" && discoverableChannels.isNotEmpty())) {
                    val emptyAction = when (selectedFilter) {
                        "saved" -> "Abrir Mensagens Salvas" to onOpenSavedMessages
                        "channel" -> "Criar canal" to { showCreateChannelDialog = true }
                        else -> "Explorar contatos" to onGoToContacts
                    }
                    EmptyStatePanel(
                        drawableRes = R.drawable.img_empty_chats,
                        contentDescription = stringResource(R.string.cd_empty_chats),
                        title = when (selectedFilter) {
                            "archived" -> "Nenhuma conversa arquivada"
                            "pinned" -> "Nenhuma conversa fixada"
                            "saved" -> "Seu cofre pessoal cifrado"
                            "channel" -> "Nenhum canal inscrito ainda"
                            else -> "Suas conversas privadas começam aqui"
                        },
                        message = when (selectedFilter) {
                            "archived" -> "Use o menu de uma conversa para arquivá-la e manter sua caixa limpa."
                            "pinned" -> "Fixe conversas importantes para mantê-las sempre no topo da lista."
                            "saved" -> "Guarde notas, arquivos, áudios e links protegidos por RSA-2048."
                            "channel" -> "Crie um canal de transmissão ou entre em canais públicos abaixo."
                            else -> "Encontre contatos verificados no diretório para trocar chaves RSA-2048 e conversar com total privacidade."
                        },
                        actionLabel = emptyAction.first,
                        onAction = emptyAction.second,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { conv ->
                            val peerAvatar = if (conv.convType == "direct") {
                                conv.peerUidFor(currentUserId)?.let { avatarsByUid[it] }.orEmpty()
                            } else {
                                ""
                            }
                            ConversationRowCard(
                                conversation = conv,
                                currentUserId = currentUserId,
                                peerAvatarBase64 = peerAvatar,
                                onClick = { onOpenConversation(conv) },
                                onTogglePin = { onTogglePin(conv) },
                                onToggleMute = { onToggleMute(conv) },
                                onToggleArchive = { onToggleArchive(conv) }
                            )
                        }

                        if (selectedFilter == "channel" && discoverableChannels.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Canais públicos para descobrir",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp)
                                )
                            }
                            items(discoverableChannels, key = { "disc_${it.id}" }) { ch ->
                                DiscoverChannelCard(
                                    channel = ch,
                                    onJoin = { onJoinChannel(ch) }
                                )
                            }
                        }

                        item { Spacer(Modifier.height(84.dp)) }
                    }
                }
            }
        }
    }

    if (showCreateChannelDialog) {
        CreateChannelDialog(
            onDismiss = { showCreateChannelDialog = false },
            onCreate = { title, handle, desc ->
                onCreateChannel(title, handle, desc)
                showCreateChannelDialog = false
            }
        )
    }
}

@Composable
private fun DiscoverChannelCard(
    channel: Conversation,
    onJoin: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discover_channel_${channel.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UserAvatar(
                name = channel.title,
                colorHex = "#6366F1",
                size = 46.dp,
                isGroup = true,
                groupIcon = Icons.Filled.Campaign
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "@${channel.handle.ifBlank { "canal" }} • ${channel.memberUids.size} inscritos",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                if (channel.description.isNotBlank()) {
                    Text(
                        text = channel.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            FilledTonalButton(
                onClick = onJoin,
                modifier = Modifier.testTag("join_channel_${channel.id}")
            ) {
                Text("Entrar")
            }
        }
    }
}

@Composable
private fun ConversationRowCard(
    conversation: Conversation,
    currentUserId: String,
    peerAvatarBase64: String = "",
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleArchive: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val title = conversation.displayTitleFor(currentUserId)
    val isPinned = conversation.pinnedBy.contains(currentUserId)
    val isMuted = conversation.mutedBy.contains(currentUserId)
    val isArchived = conversation.archivedBy.contains(currentUserId)

    val previewIcon = when (conversation.lastMessageType) {
        "image" -> Icons.Filled.Image
        "file" -> Icons.Filled.AttachFile
        "audio" -> Icons.Filled.Mic
        "poll" -> Icons.Filled.Poll
        else -> Icons.Filled.Lock
    }
    val groupAvatarIcon = when (conversation.convType) {
        "saved" -> Icons.Filled.Bookmark
        "channel" -> Icons.Filled.Campaign
        else -> Icons.Filled.Groups
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("conversation_card_${conversation.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isPinned) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            UserAvatar(
                name = title,
                colorHex = conversation.peerColorFor(currentUserId),
                size = 50.dp,
                isGroup = conversation.convType != "direct",
                groupIcon = groupAvatarIcon,
                avatarBase64 = peerAvatarBase64
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isMuted) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = "Conversa silenciada",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (conversation.autoDeleteSeconds > 0L) {
                            Icon(
                                imageVector = Icons.Filled.Timer,
                                contentDescription = "Autodestruição ativa",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = formatRelativeTime(conversation.lastMessageAt ?: conversation.updatedAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = previewIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = conversation.lastMessageLabel.ifBlank { "Canal cifrado" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isPinned) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "Fixada",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (conversation.messageCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isMuted) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = conversation.messageCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isMuted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.testTag("chat_options_${conversation.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Opções da conversa",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (isPinned) "Desafixar" else "Fixar no topo") },
                        leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isMuted) "Ativar alertas" else "Silenciar") },
                        leadingIcon = {
                            Icon(
                                if (isMuted) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsOff,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showMenu = false
                            onToggleMute()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isArchived) "Desarquivar" else "Arquivar") },
                        leadingIcon = {
                            Icon(
                                if (isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            showMenu = false
                            onToggleArchive()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CreateChannelDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, handle: String, description: String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Novo canal de transmissão") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Ideal para comunicados, novidades e comunidades. Apenas administradores publicam; todos os inscritos leem e reagem.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nome do canal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("channel_title_input")
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it },
                    label = { Text("Arroba pública (ex.: novidades)") },
                    singleLine = true,
                    prefix = { Text("@") },
                    modifier = Modifier.fillMaxWidth().testTag("channel_handle_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descrição") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("channel_description_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title.trim(), handle.trim(), description.trim()) },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_channel_btn")
            ) {
                Text("Criar canal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

