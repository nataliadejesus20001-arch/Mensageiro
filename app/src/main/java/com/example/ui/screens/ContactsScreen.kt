package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DirectoryEntry
import com.example.data.UiState
import com.example.ui.components.InfoBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalCipherExtras

@Composable
fun ContactsScreen(
    currentUserId: String,
    directoryState: UiState<List<DirectoryEntry>>,
    onStartDirectChat: (DirectoryEntry) -> Unit,
    onCreateGroup: (String, List<DirectoryEntry>) -> Unit,
    onCreateChannel: (String, String, String) -> Unit,
    onOpenSavedMessages: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extras = LocalCipherExtras.current
    var query by remember { mutableStateOf("") }
    var showGroupDialog by remember { mutableStateOf(false) }
    var showChannelDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Contatos",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Diretório público com chaves E2EE",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { showChannelDialog = true },
                    modifier = Modifier.testTag("contacts_create_channel_btn")
                ) {
                    Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Canal")
                }
                FilledTonalButton(
                    onClick = { showGroupDialog = true },
                    modifier = Modifier.testTag("open_create_group_button")
                ) {
                    Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Grupo")
                }
            }
        }

        // Saved Messages Shortcut
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .clickable(onClick = onOpenSavedMessages)
                .testTag("contacts_saved_messages_card"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                UserAvatar(
                    name = "Salvas",
                    colorHex = "#0284C7",
                    size = 44.dp,
                    isGroup = true,
                    groupIcon = Icons.Filled.Bookmark
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mensagens Salvas",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Seu cofre pessoal de notas, áudios e arquivos cifrados",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar por nome ou @usuario") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("contacts_search_input")
        )

        InfoBanner(
            icon = Icons.Filled.Key,
            text = "Identidade privada: apenas nomes de exibição, @usuario e chaves públicas RSA-2048 aparecem aqui.",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
        )

        when (directoryState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(directoryState.message, color = MaterialTheme.colorScheme.error)
            }
            is UiState.Success -> {
                val peers = remember(directoryState.data, currentUserId, query) {
                    directoryState.data
                        .filter { it.userId != currentUserId }
                        .filter {
                            query.isBlank() ||
                                it.displayName.contains(query, ignoreCase = true) ||
                                it.username.contains(query, ignoreCase = true)
                        }
                }

                if (peers.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Filled.Chat,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Nenhum outro contato ativo encontrado",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Quando outro usuário criar conta no CifraChat, ele aparecerá automaticamente aqui com sua chave pública pronta para E2EE.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(peers, key = { it.userId }) { entry ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onStartDirectChat(entry) }
                                    .testTag("contact_card_${entry.userId}"),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    UserAvatar(
                                        name = entry.displayName,
                                        colorHex = entry.avatarColorHex,
                                        size = 48.dp,
                                        verifiedBadge = entry.verifiedBadge,
                                        avatarBase64 = entry.avatarBase64
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = entry.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "@${entry.username}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        StatusPill(
                                            text = entry.safetyFingerprint.take(19),
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { onStartDirectChat(entry) },
                                        modifier = Modifier.testTag("start_chat_${entry.userId}")
                                    ) {
                                        Text("Conversar")
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(84.dp)) }
                    }
                }
            }
        }
    }

    if (showGroupDialog) {
        val availablePeers = (directoryState as? UiState.Success)?.data
            ?.filter { it.userId != currentUserId }
            .orEmpty()
        var groupTitle by remember { mutableStateOf("") }
        val selected = remember { mutableStateListOf<DirectoryEntry>() }

        AlertDialog(
            onDismissRequest = { showGroupDialog = false },
            title = { Text("Novo grupo criptografado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = groupTitle,
                        onValueChange = { groupTitle = it },
                        label = { Text("Nome do grupo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("group_title_input")
                    )
                    if (availablePeers.isEmpty()) {
                        Text(
                            "Aguarde mais contatos entrarem no app para criar um grupo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(modifier = Modifier.height(180.dp)) {
                            items(availablePeers, key = { it.userId }) { peer ->
                                val isChecked = selected.any { it.userId == peer.userId }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (isChecked) selected.removeAll { it.userId == peer.userId }
                                            else selected.add(peer)
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            if (checked) {
                                                if (!isChecked) selected.add(peer)
                                            } else {
                                                selected.removeAll { it.userId == peer.userId }
                                            }
                                        }
                                    )
                                    Text(peer.displayName, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateGroup(groupTitle.trim(), selected.toList())
                        showGroupDialog = false
                    },
                    enabled = groupTitle.isNotBlank() && selected.isNotEmpty(),
                    modifier = Modifier.testTag("confirm_create_group_btn")
                ) {
                    Text("Criar grupo")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGroupDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showChannelDialog) {
        CreateChannelDialog(
            onDismiss = { showChannelDialog = false },
            onCreate = { title, handle, desc ->
                onCreateChannel(title, handle, desc)
                showChannelDialog = false
            }
        )
    }
}
