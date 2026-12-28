package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.crypto.E2EECryptoManager
import com.example.data.BackupRecord
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.InfoBanner
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusPill
import com.example.ui.components.formatBytes
import com.example.ui.components.formatFullDateTime

@Composable
fun BackupScreen(
    profile: UserProfile?,
    backupsState: UiState<List<BackupRecord>>,
    crypto: E2EECryptoManager,
    isBusy: Boolean,
    onCreateBackup: (passphrase: String, includeMedia: Boolean, onArchiveReady: (String) -> Unit) -> Unit,
    onSavePreferences: (autoEnabled: Boolean, freq: String, includeMedia: Boolean, wifiOnly: Boolean) -> Unit,
    onDeleteBackup: (String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showPassphraseDialog by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var pendingArchiveToSave by remember { mutableStateOf<String?>(null) }

    var showRestoreDialog by remember { mutableStateOf(false) }
    var restorePassphrase by remember { mutableStateOf("") }
    var pendingRestoreRaw by remember { mutableStateOf<String?>(null) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val content = pendingArchiveToSave
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            }.onSuccess {
                onNotify("Arquivo cifrado salvo com sucesso (compatível com Google Drive).")
            }.onFailure {
                onNotify("Não foi possível salvar o arquivo selecionado.")
            }
        }
        pendingArchiveToSave = null
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.onSuccess { raw ->
                if (!raw.isNullOrBlank()) {
                    pendingRestoreRaw = raw
                    showRestoreDialog = true
                }
            }.onFailure {
                onNotify("Não foi possível abrir o arquivo de backup.")
            }
        }
    }

    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_backup_vault) else null

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Backup Criptografado",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Cofre protegido por senha antes de sair do dispositivo",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column {
                    AsyncImage(
                        model = R.drawable.img_backup_vault,
                        contentDescription = stringResource(R.string.cd_backup_vault),
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    )
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text("Google Drive / Cofre Local SAF", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Último backup: ${profile?.lastBackupAt?.let { formatFullDateTime(it) } ?: "Nenhum realizado ainda"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Button(
                                onClick = { showPassphraseDialog = true },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).testTag("create_backup_button")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                } else {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Fazer backup")
                                }
                            }
                            OutlinedButton(
                                onClick = { openBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                                modifier = Modifier.weight(1f).testTag("restore_backup_button")
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Validar")
                            }
                        }
                    }
                }
            }
        }

        item {
            InfoBanner(
                icon = Icons.Filled.Info,
                text = "Ao tocar em Fazer backup, o app gera um pacote PBKDF2-SHA256 + AES-256-GCM e abre o seletor do Android para salvar diretamente na sua pasta do Google Drive. Para upload automático em segundo plano, ative a Google Drive API (OAuth) no Google Cloud Console."
            )
        }

        if (profile != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionTitle("Agendamento automático")
                        BackupToggleRow(
                            label = "Backup automático",
                            checked = profile.autoBackupEnabled,
                            onCheckedChange = {
                                onSavePreferences(it, profile.backupFrequency, profile.backupIncludeMedia, profile.backupWifiOnly)
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("daily" to "Diário", "weekly" to "Semanal", "monthly" to "Mensal", "manual" to "Manual").forEach { (key, label) ->
                                FilterChip(
                                    selected = profile.backupFrequency == key,
                                    onClick = {
                                        onSavePreferences(profile.autoBackupEnabled, key, profile.backupIncludeMedia, profile.backupWifiOnly)
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("backup_freq_$key")
                                )
                            }
                        }
                        BackupToggleRow(
                            label = "Incluir mídias e arquivos",
                            checked = profile.backupIncludeMedia,
                            onCheckedChange = {
                                onSavePreferences(profile.autoBackupEnabled, profile.backupFrequency, it, profile.backupWifiOnly)
                            }
                        )
                        BackupToggleRow(
                            label = "Somente via Wi-Fi",
                            checked = profile.backupWifiOnly,
                            onCheckedChange = {
                                onSavePreferences(profile.autoBackupEnabled, profile.backupFrequency, profile.backupIncludeMedia, it)
                            }
                        )
                    }
                }
            }
        }

        item {
            SectionTitle("Histórico de backups", "Registros salvos com checksum SHA-256")
        }

        when (backupsState) {
            is UiState.Loading -> item { CircularProgressIndicator() }
            is UiState.Error -> item { Text(backupsState.message, color = MaterialTheme.colorScheme.error) }
            is UiState.Success -> {
                if (backupsState.data.isEmpty()) {
                    item {
                        Text(
                            "Nenhum backup registrado ainda. Crie seu primeiro cofre criptografado acima.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(backupsState.data, key = { it.id }) { bk ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bk.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${formatFullDateTime(bk.createdAt)} • ${formatBytes(bk.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    StatusPill(
                                        text = "SHA-256: ${bk.checksumSha256.take(12)}...",
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteBackup(bk.id) },
                                    modifier = Modifier.testTag("delete_backup_${bk.id}")
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Excluir registro de backup")
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }

    if (showPassphraseDialog) {
        AlertDialog(
            onDismissRequest = {
                showPassphraseDialog = false
                passphrase = ""
            },
            title = { Text("Senha do Backup E2EE") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Defina uma senha forte (mín. 6 caracteres) para criptografar seu backup antes de salvar no Google Drive ou armazenamento local.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Senha do cofre") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("backup_passphrase_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pwd = passphrase
                        showPassphraseDialog = false
                        passphrase = ""
                        onCreateBackup(pwd, profile?.backupIncludeMedia ?: false) { archiveJson ->
                            pendingArchiveToSave = archiveJson
                            saveDocumentLauncher.launch("cifrachat_backup_${System.currentTimeMillis()}.cifra.json")
                        }
                    },
                    enabled = passphrase.length >= 6,
                    modifier = Modifier.testTag("confirm_backup_btn")
                ) { Text("Gerar e salvar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPassphraseDialog = false
                    passphrase = ""
                }) { Text("Cancelar") }
            }
        )
    }

    if (showRestoreDialog && pendingRestoreRaw != null) {
        AlertDialog(
            onDismissRequest = {
                showRestoreDialog = false
                restorePassphrase = ""
                pendingRestoreRaw = null
            },
            title = { Text("Validar backup criptografado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Informe a senha usada para gerar o backup:", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = restorePassphrase,
                        onValueChange = { restorePassphrase = it },
                        label = { Text("Senha do backup") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val decrypted = crypto.decryptBackupArchive(pendingRestoreRaw.orEmpty(), restorePassphrase)
                        if (decrypted != null) {
                            val count = runCatching {
                                org.json.JSONObject(decrypted).getJSONArray("conversations").length()
                            }.getOrDefault(0)
                            onNotify("Backup válido! $count conversas íntegras verificadas.")
                        } else {
                            onNotify("Senha incorreta ou arquivo corrompido.")
                        }
                        showRestoreDialog = false
                        restorePassphrase = ""
                        pendingRestoreRaw = null
                    },
                    enabled = restorePassphrase.length >= 6
                ) { Text("Descriptografar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreDialog = false
                    restorePassphrase = ""
                    pendingRestoreRaw = null
                }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun BackupToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
