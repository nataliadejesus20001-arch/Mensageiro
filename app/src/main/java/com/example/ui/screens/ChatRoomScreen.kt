package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.crypto.E2EECryptoManager
import com.example.data.Conversation
import com.example.data.DecryptedMessage
import com.example.data.EncryptedMessage
import com.example.data.PendingAttachment
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatBytes
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.LocalCipherExtras
import java.io.ByteArrayOutputStream

@Composable
fun ChatRoomScreen(
    conversation: Conversation,
    currentUser: UserProfile,
    messagesState: UiState<List<DecryptedMessage>>,
    crypto: E2EECryptoManager,
    isSending: Boolean,
    onBack: () -> Unit,
    onSendMessage: (String, PendingAttachment?) -> Unit,
    onMarkRead: (EncryptedMessage) -> Unit,
    onReportMessage: (EncryptedMessage, String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val extras = LocalCipherExtras.current
    val listState = rememberLazyListState()

    var composerText by remember { mutableStateOf("") }
    var pendingAttachment by remember { mutableStateOf<PendingAttachment?>(null) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var reportingMessage by remember { mutableStateOf<EncryptedMessage?>(null) }
    var reportReason by remember { mutableStateOf("") }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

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

    val messageList = (messagesState as? UiState.Success)?.data.orEmpty()
    LaunchedEffect(messageList.size) {
        if (messageList.isNotEmpty()) {
            listState.animateScrollToItem(messageList.lastIndex)
            messageList.takeLast(5).forEach { dec -> onMarkRead(dec.message) }
        }
    }

    val title = conversation.displayTitleFor(currentUser.userId)
    val peerUid = conversation.peerUidFor(currentUser.userId)
    val peerPubKey = peerUid?.let { conversation.memberPublicKeys[it] }.orEmpty()
    val peerFingerprint = if (peerPubKey.isNotBlank()) crypto.computeSafetyFingerprint(peerPubKey) else "Grupo multi-chaves"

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
                    .padding(horizontal = 6.dp, vertical = 8.dp),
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
                UserAvatar(
                    name = title,
                    colorHex = conversation.peerColorFor(currentUser.userId),
                    size = 40.dp,
                    isGroup = conversation.convType == "group",
                    groupIcon = Icons.Filled.Groups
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
                            text = "Criptografia ponta a ponta",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { showKeyDialog = true },
                    modifier = Modifier.testTag("verify_safety_key_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = stringResource(R.string.cd_verify_key),
                        tint = MaterialTheme.colorScheme.primary
                    )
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
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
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
                                        text = "Mensagens e arquivos desta conversa são cifrados com AES-256-GCM e chaves RSA-2048. Nem o administrador pode ler o conteúdo.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        if (messageList.isEmpty()) {
                            item {
                                Text(
                                    text = "Envie a primeira mensagem criptografada abaixo.",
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
                                isMine = dec.message.senderId == currentUser.userId,
                                showSenderName = conversation.convType == "group",
                                otherMemberCount = (conversation.memberUids.size - 1).coerceAtLeast(1),
                                onImageClick = { bmp -> previewBitmap = bmp },
                                onReportClick = { reportingMessage = dec.message }
                            )
                        }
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
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                    }
                }

                OutlinedTextField(
                    value = composerText,
                    onValueChange = { composerText = it },
                    placeholder = { Text("Mensagem cifrada...") },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("message_input_field")
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (composerText.isNotBlank() || pendingAttachment != null) {
                                onSendMessage(composerText, pendingAttachment)
                                composerText = ""
                                pendingAttachment = null
                            }
                        },
                        enabled = !isSending && (composerText.isNotBlank() || pendingAttachment != null),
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
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.cd_send),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    // Safety Key Verification Dialog
    if (showKeyDialog) {
        val pairNumber = if (peerPubKey.isNotBlank()) {
            crypto.computePairSafetyNumber(currentUser.safetyFingerprint, peerFingerprint)
        } else {
            "Grupo com ${conversation.memberUids.size} chaves públicas"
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
    isMine: Boolean,
    showSenderName: Boolean,
    otherMemberCount: Int,
    onImageClick: (Bitmap) -> Unit,
    onReportClick: () -> Unit
) {
    val extras = LocalCipherExtras.current
    val msg = item.message
    val bubbleColor = if (isMine) extras.bubbleOutgoing else extras.bubbleIncoming
    val textColor = if (isMine) extras.onBubbleOutgoing else extras.onBubbleIncoming
    val metaColor = if (isMine) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    val bitmap = remember(item.decryptedMediaBytes) {
        item.decryptedMediaBytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMine) 18.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 18.dp
            ),
            color = if (msg.moderationStatus == "removed") MaterialTheme.colorScheme.errorContainer else bubbleColor,
            border = if (!isMine) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!isMine && showSenderName) {
                    Text(
                        text = msg.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }

                if (bitmap != null && msg.moderationStatus != "removed") {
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
                } else if (msg.messageType == "file" && msg.mediaName.isNotBlank() && msg.moderationStatus != "removed") {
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
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(22.dp)
                            )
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
                }

                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (msg.moderationStatus == "removed") MaterialTheme.colorScheme.onErrorContainer else textColor
                )

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (msg.moderationStatus == "flagged") {
                        Icon(
                            imageVector = Icons.Filled.Flag,
                            contentDescription = "Em revisão",
                            tint = extras.warning,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = metaColor,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = formatRelativeTime(msg.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = metaColor
                    )
                    if (isMine) {
                        val isReadByAll = (msg.readBy.size - 1) >= otherMemberCount
                        Icon(
                            imageVector = if (isReadByAll) Icons.Filled.DoneAll else Icons.Filled.Done,
                            contentDescription = if (isReadByAll) "Lida" else "Enviada",
                            tint = if (isReadByAll) Color(0xFF6EE7B7) else metaColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        if (!isMine && msg.moderationStatus != "removed") {
            IconButton(
                onClick = onReportClick,
                modifier = Modifier.testTag("report_msg_${msg.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Flag,
                    contentDescription = "Denunciar mensagem",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp)
                )
            }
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
