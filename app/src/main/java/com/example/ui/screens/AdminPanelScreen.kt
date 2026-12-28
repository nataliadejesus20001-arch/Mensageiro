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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AuditLog
import com.example.data.Conversation
import com.example.data.EncryptedMessage
import com.example.data.ModerationReport
import com.example.data.SystemConfig
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.InfoBanner
import com.example.ui.components.MetricCard
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatFullDateTime
import com.example.ui.theme.LocalCipherExtras

@Composable
fun AdminPanelScreen(
    adminProfile: UserProfile,
    usersState: UiState<List<UserProfile>>,
    conversationsState: UiState<List<Conversation>>,
    reportsState: UiState<List<ModerationReport>>,
    auditLogsState: UiState<List<AuditLog>>,
    systemConfig: SystemConfig,
    selectedConvId: String?,
    selectedConvMessages: UiState<List<EncryptedMessage>>,
    onInspectConversation: (String) -> Unit,
    onClearInspection: () -> Unit,
    onToggleSuspend: (UserProfile) -> Unit,
    onToggleVerified: (UserProfile) -> Unit,
    onModerateMessage: (convId: String, msgId: String, status: String) -> Unit,
    onDeleteMessage: (convId: String, msgId: String) -> Unit,
    onResolveReport: (reportId: String, status: String, note: String) -> Unit,
    onSaveSystemConfig: (SystemConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val extras = LocalCipherExtras.current
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Visão Geral", "Usuários", "Mensagens", "Denúncias", "Políticas")

    val users = (usersState as? UiState.Success)?.data.orEmpty()
    val convs = (conversationsState as? UiState.Success)?.data.orEmpty()
    val reports = (reportsState as? UiState.Success)?.data.orEmpty()
    val logs = (auditLogsState as? UiState.Success)?.data.orEmpty()

    var userQuery by remember { mutableStateOf("") }
    var activeReport by remember { mutableStateOf<ModerationReport?>(null) }
    var adminNote by remember { mutableStateOf("") }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.AdminPanelSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("Painel Administrativo", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Gestão de usuários, moderação E2EE e políticas",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        ScrollableTabRow(selectedTabIndex = activeTab, edgePadding = 16.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("admin_tab_$idx")
                )
            }
        }

        when (activeTab) {
            // ---------- 0. Overview ----------
            0 -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    val activeUsers = users.count { it.status == "active" }
                    val totalMessages = convs.sumOf { it.messageCount }
                    val pendingReports = reports.count { it.status == "pending" }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricCard("Usuários ativos", "$activeUsers/${users.size}", Icons.Filled.People, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        MetricCard("Conversas E2EE", convs.size.toString(), Icons.Filled.Forum, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        MetricCard("Mensagens cifradas", totalMessages.toString(), Icons.Filled.Lock, extras.verifiedBlue, Modifier.weight(1f))
                        MetricCard("Denúncias abertas", pendingReports.toString(), Icons.Filled.Flag, extras.warning, Modifier.weight(1f))
                    }
                }
                item {
                    InfoBanner(
                        icon = Icons.Filled.Lock,
                        text = "Privacidade E2EE preservada: o administrador gerencia contas, selos, denúncias e metadados de entrega, mas não possui as chaves privadas para ler mensagens."
                    )
                }
                item { SectionTitle("Logs de Auditoria Recentes") }
                if (logs.isEmpty()) {
                    item {
                        Text(
                            "Nenhuma ação administrativa registrada ainda.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(logs.take(15), key = { it.id }) { log ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(log.action, style = MaterialTheme.typography.titleSmall)
                                    Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("${log.adminEmail} • ${formatFullDateTime(log.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }

            // ---------- 1. Users ----------
            1 -> Column(modifier = Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = userQuery,
                    onValueChange = { userQuery = it },
                    placeholder = { Text("Buscar por nome, @handle ou e-mail") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("admin_user_search")
                )
                val filtered = users.filter {
                    userQuery.isBlank() ||
                        it.displayName.contains(userQuery, ignoreCase = true) ||
                        it.email.contains(userQuery, ignoreCase = true) ||
                        it.username.contains(userQuery, ignoreCase = true)
                }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.userId }) { u ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    UserAvatar(u.displayName, u.avatarColorHex, size = 46.dp, verifiedBadge = u.verifiedBadge)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(u.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(u.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                                            StatusPill(
                                                text = if (u.status == "active") "Ativo" else "Suspenso",
                                                containerColor = if (u.status == "active") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                                                contentColor = if (u.status == "active") MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                            )
                                            StatusPill(
                                                text = if (u.phoneVerified) "Tel. OK" else "Sem tel.",
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (u.hasAdminAccess()) {
                                                StatusPill("Admin", extras.warningContainer, extras.warning)
                                            }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { onToggleVerified(u) },
                                        modifier = Modifier.weight(1f).testTag("admin_verify_${u.userId}")
                                    ) {
                                        Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text(if (u.verifiedBadge) "Remover selo" else "Verificar")
                                    }
                                    if (u.userId != adminProfile.userId) {
                                        Button(
                                            onClick = { onToggleSuspend(u) },
                                            modifier = Modifier.weight(1f).testTag("admin_suspend_${u.userId}")
                                        ) {
                                            Icon(
                                                if (u.status == "active") Icons.Filled.Block else Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.size(4.dp))
                                            Text(if (u.status == "active") "Suspender" else "Reativar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }

            // ---------- 2. Messages & Envelopes ----------
            2 -> if (selectedConvId == null) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        InfoBanner(
                            icon = Icons.Filled.Lock,
                            text = "Toque em uma conversa para inspecionar metadados e envelopes criptografados (AES-256-GCM). O texto original é inacessível ao servidor."
                        )
                    }
                    items(convs, key = { it.id }) { conv ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { onInspectConversation(conv.id) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(conv.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${conv.memberUids.size} participantes • ${conv.messageCount} msgs • ${conv.reportedCount} denúncias",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(
                                    text = conv.convType,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Envelopes E2EE: ${selectedConvId.take(16)}...", style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = onClearInspection) {
                            Icon(Icons.Filled.Close, contentDescription = "Fechar inspeção")
                        }
                    }
                    when (selectedConvMessages) {
                        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        is UiState.Error -> Text(selectedConvMessages.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                        is UiState.Success -> LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(selectedConvMessages.data, key = { it.id }) { m ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${m.senderName} (${m.messageType})", style = MaterialTheme.typography.titleSmall)
                                            StatusPill(
                                                text = m.moderationStatus,
                                                containerColor = when (m.moderationStatus) {
                                                    "removed" -> MaterialTheme.colorScheme.errorContainer
                                                    "flagged" -> extras.warningContainer
                                                    else -> MaterialTheme.colorScheme.primaryContainer
                                                },
                                                contentColor = when (m.moderationStatus) {
                                                    "removed" -> MaterialTheme.colorScheme.onErrorContainer
                                                    "flagged" -> extras.warning
                                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                                }
                                            )
                                        }
                                        Text(
                                            "Ciphertext: ${m.ciphertext.take(36)}...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "Algo: ${m.encryptionAlgo} • Denúncias: ${m.reportCount}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { onModerateMessage(selectedConvId, m.id, if (m.moderationStatus == "removed") "clean" else "removed") },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(if (m.moderationStatus == "removed") "Restaurar" else "Ocultar")
                                            }
                                            IconButton(onClick = { onDeleteMessage(selectedConvId, m.id) }) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Excluir mensagem", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---------- 3. Reports ----------
            3 -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (reports.isEmpty()) {
                    item {
                        Text(
                            "Nenhuma denúncia na fila de moderação.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    items(reports, key = { it.id }) { rep ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Por ${rep.reporterName}", style = MaterialTheme.typography.titleSmall)
                                    StatusPill(
                                        text = rep.status,
                                        containerColor = if (rep.status == "pending") extras.warningContainer else MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = if (rep.status == "pending") extras.warning else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Text(rep.reason, style = MaterialTheme.typography.bodyMedium)
                                if (rep.adminNote.isNotBlank()) {
                                    Text("Nota admin: ${rep.adminNote}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        onInspectConversation(rep.conversationId)
                                        activeTab = 2
                                    }) { Text("Inspecionar") }
                                    Button(onClick = {
                                        activeReport = rep
                                        adminNote = rep.adminNote
                                    }) { Text("Resolver") }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }

            // ---------- 4. System Policies ----------
            4 -> {
                var maxMb by remember(systemConfig.maxAttachmentMb) { mutableFloatStateOf(systemConfig.maxAttachmentMb.toFloat()) }
                var requirePhone by remember(systemConfig.requirePhoneVerification) { mutableStateOf(systemConfig.requirePhoneVerification) }
                var e2eeMandatory by remember(systemConfig.e2eeMandatory) { mutableStateOf(systemConfig.e2eeMandatory) }
                var pushGlobal by remember(systemConfig.pushAlertsEnabled) { mutableStateOf(systemConfig.pushAlertsEnabled) }
                var maintenance by remember(systemConfig.maintenanceMode) { mutableStateOf(systemConfig.maintenanceMode) }
                var defaultFreq by remember(systemConfig.autoBackupDefaultFreq) { mutableStateOf(systemConfig.autoBackupDefaultFreq) }

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SectionTitle("Políticas Globais do CifraChat")
                                Text("Tamanho máximo de anexo: ${maxMb.toInt()} MB", style = MaterialTheme.typography.bodyMedium)
                                Slider(value = maxMb, onValueChange = { maxMb = it }, valueRange = 1f..50f)
                                PolicyToggle("E2EE obrigatório em todas as salas", e2eeMandatory) { e2eeMandatory = it }
                                PolicyToggle("Exigir telefone cadastrado", requirePhone) { requirePhone = it }
                                PolicyToggle("Alertas push globais ativos", pushGlobal) { pushGlobal = it }
                                PolicyToggle("Modo manutenção", maintenance) { maintenance = it }
                                Text("Frequência padrão de backup:", style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("daily" to "Diário", "weekly" to "Semanal", "monthly" to "Mensal").forEach { (k, l) ->
                                        FilterChip(selected = defaultFreq == k, onClick = { defaultFreq = k }, label = { Text(l) })
                                    }
                                }
                                Button(
                                    onClick = {
                                        onSaveSystemConfig(
                                            systemConfig.copy(
                                                maxAttachmentMb = maxMb.toLong(),
                                                requirePhoneVerification = requirePhone,
                                                e2eeMandatory = e2eeMandatory,
                                                autoBackupDefaultFreq = defaultFreq,
                                                pushAlertsEnabled = pushGlobal,
                                                maintenanceMode = maintenance
                                            )
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("save_system_config_btn")
                                ) { Text("Aplicar políticas") }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    activeReport?.let { rep ->
        AlertDialog(
            onDismissRequest = { activeReport = null },
            title = { Text("Resolver denúncia") },
            text = {
                OutlinedTextField(
                    value = adminNote,
                    onValueChange = { adminNote = it },
                    label = { Text("Nota de moderação") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onResolveReport(rep.id, "resolved", adminNote)
                    activeReport = null
                }) { Text("Marcar resolvida") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onResolveReport(rep.id, "dismissed", adminNote)
                    activeReport = null
                }) { Text("Descartar") }
            }
        )
    }
}

@Composable
private fun PolicyToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
