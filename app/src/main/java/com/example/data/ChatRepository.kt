package com.example.data

import com.example.crypto.E2EECryptoManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

class ChatRepository(
    private val db: FirebaseFirestore,
    val crypto: E2EECryptoManager
) {
    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Usuário precisa entrar com Google antes de acessar o Firestore.")

    private fun sanitizeHandle(raw: String, fallbackUid: String): String {
        val cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9_]+"), "")
            .take(28)
        return if (cleaned.length >= 2) cleaned else "user_${fallbackUid.take(6).lowercase()}"
    }

    private fun pickAvatarColor(uid: String): String {
        val palette = listOf("#0F513E", "#10B981", "#0284C7", "#6366F1", "#D97706", "#E11D48", "#0D9488")
        return palette[Math.floorMod(uid.hashCode(), palette.size)]
    }

    // ---------- Profile & Directory ----------

    suspend fun ensureUserProfile(user: FirebaseUser): Result<UserProfile> {
        val path = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Sessão alterada durante a inicialização do perfil." }
            val keys = crypto.getOrCreateUserKeys(uid)
            val userRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val snap = userRef.get().await()

            if (!snap.exists()) {
                val email = (user.email ?: "usuario@users.cifrachat.app").take(160)
                val chosenName = com.example.auth.UsernameAuthHelper.pendingDisplayName
                val chosenAvatar = com.example.auth.UsernameAuthHelper.pendingAvatarBase64.orEmpty()
                com.example.auth.UsernameAuthHelper.pendingDisplayName = null
                com.example.auth.UsernameAuthHelper.pendingAvatarBase64 = null
                val displayName = (chosenName?.takeIf { it.isNotBlank() }
                    ?: user.displayName?.takeIf { it.isNotBlank() }
                    ?: email.substringBefore("@").replaceFirstChar { it.uppercase() })
                    .take(80)
                val username = sanitizeHandle(email.substringBefore("@"), uid)
                val color = pickAvatarColor(uid)
                val isBootstrapAdmin = email.equals(UserProfile.ADMIN_BOOTSTRAP_EMAIL, ignoreCase = true) &&
                    user.isEmailVerified

                val userPayload = mapOf(
                    "userId" to uid,
                    "email" to email,
                    "displayName" to displayName,
                    "username" to username,
                    "bio" to "Protegido com criptografia ponta a ponta",
                    "phoneNumber" to "",
                    "phoneVerified" to false,
                    "verifiedBadge" to false,
                    "avatarColorHex" to color,
                    "avatarBase64" to chosenAvatar,
                    "publicKeyBase64" to keys.publicKeyBase64,
                    "safetyFingerprint" to keys.safetyFingerprint,
                    "role" to if (isBootstrapAdmin) "admin" else "user",
                    "status" to "active",
                    "pushEnabled" to true,
                    "readReceiptsEnabled" to true,
                    "autoBackupEnabled" to true,
                    "backupFrequency" to "daily",
                    "backupIncludeMedia" to false,
                    "backupWifiOnly" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRef.set(userPayload).await()

                val dirPayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "username" to username,
                    "bio" to "Protegido com criptografia ponta a ponta",
                    "avatarColorHex" to color,
                    "avatarBase64" to chosenAvatar,
                    "publicKeyBase64" to keys.publicKeyBase64,
                    "safetyFingerprint" to keys.safetyFingerprint,
                    "verifiedBadge" to false,
                    "phoneVerified" to false,
                    "status" to "active",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                dirRef.set(dirPayload).await()
            } else {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null && existing.publicKeyBase64 != keys.publicKeyBase64) {
                    userRef.update(
                        mapOf(
                            "publicKeyBase64" to keys.publicKeyBase64,
                            "safetyFingerprint" to keys.safetyFingerprint,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    if (dirRef.get().await().exists()) {
                        dirRef.update(
                            mapOf(
                                "publicKeyBase64" to keys.publicKeyBase64,
                                "safetyFingerprint" to keys.safetyFingerprint,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }

            val finalSnap = userRef.get().await()
            val profile = finalSnap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: error("Não foi possível carregar o perfil do usuário.")
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeCurrentUser(uid: String): Flow<UserProfile?> =
        db.collection("users").document(uid)
            .snapshots()
            .map { snap -> snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                logIfFirestoreError(error, OperationType.GET, "users/$uid", uid)
                throw error
            }

    fun observeDirectory(uid: String): Flow<List<DirectoryEntry>> =
        db.collection("directory")
            .whereEqualTo("status", "active")
            .snapshots()
            .map { snap ->
                snap.toObjects(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.displayName.lowercase() }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "directory", uid)
                throw error
            }

    suspend fun updateAvatar(uid: String, avatarBase64: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(avatarBase64.length <= 80_000) { "A imagem selecionada ficou grande demais." }
            db.collection("users").document(uid).update(
                mapOf(
                    "avatarBase64" to avatarBase64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "avatarBase64" to avatarBase64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileAndPreferences(
        uid: String,
        displayName: String,
        username: String,
        bio: String,
        pushEnabled: Boolean,
        readReceiptsEnabled: Boolean,
        autoBackupEnabled: Boolean,
        backupFrequency: String,
        backupIncludeMedia: Boolean,
        backupWifiOnly: Boolean
    ): Result<Unit> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val safeName = displayName.trim().take(80)
            require(safeName.isNotEmpty()) { "O nome não pode ficar vazio." }
            val safeHandle = sanitizeHandle(username, uid)
            val safeBio = bio.trim().take(200)

            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "username" to safeHandle,
                    "bio" to safeBio,
                    "pushEnabled" to pushEnabled,
                    "readReceiptsEnabled" to readReceiptsEnabled,
                    "autoBackupEnabled" to autoBackupEnabled,
                    "backupFrequency" to backupFrequency,
                    "backupIncludeMedia" to backupIncludeMedia,
                    "backupWifiOnly" to backupWifiOnly,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("directory").document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "username" to safeHandle,
                    "bio" to safeBio,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun rotateEncryptionKeys(uid: String): Result<String> {
        val path = "users/$uid"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val newKeys = crypto.rotateKeys(uid)
            db.collection("users").document(uid).update(
                mapOf(
                    "publicKeyBase64" to newKeys.publicKeyBase64,
                    "safetyFingerprint" to newKeys.safetyFingerprint,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "publicKeyBase64" to newKeys.publicKeyBase64,
                    "safetyFingerprint" to newKeys.safetyFingerprint,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(newKeys.safetyFingerprint)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---------- Conversations & E2EE Messages ----------

    fun observeConversations(uid: String): Flow<List<Conversation>> =
        db.collection("conversations")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "conversations", uid)
                throw error
            }

    fun observePublicChannels(uid: String): Flow<List<Conversation>> =
        db.collection("conversations")
            .whereEqualTo("convType", "channel")
            .snapshots()
            .map { snap ->
                snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "conversations_channels", uid)
                throw error
            }

    fun observeMessages(convId: String, uid: String): Flow<List<DecryptedMessage>> = flow {
        val path = "conversations/$convId/messages"
        emitAll(
            db.collection("conversations").document(convId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(EncryptedMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                        .map { msg ->
                            if (msg.moderationStatus == "removed") {
                                DecryptedMessage(
                                    message = msg,
                                    text = "Mensagem removida pela moderação",
                                    decryptionOk = true
                                )
                            } else {
                                val decrypted = crypto.decryptMessage(
                                    userId = uid,
                                    ciphertextBase64 = msg.ciphertext,
                                    ivBase64 = msg.iv,
                                    encryptedKeys = msg.encryptedKeys,
                                    mediaInlineCipherBase64 = msg.mediaInlineCipher.ifBlank { null }
                                )
                                if (decrypted != null) {
                                    DecryptedMessage(
                                        message = msg,
                                        text = decrypted.first,
                                        decryptedMediaBytes = decrypted.second,
                                        decryptionOk = true
                                    )
                                } else {
                                    DecryptedMessage(
                                        message = msg,
                                        text = "🔒 Mensagem cifrada para outra chave de dispositivo",
                                        decryptionOk = false
                                    )
                                }
                            }
                        }
                }
                .catch { error ->
                    logIfFirestoreError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun openOrCreateSavedMessages(currentUser: UserProfile): Result<Conversation> {
        val convId = "saved_${currentUser.userId}".take(128)
        val path = "conversations/$convId"
        return try {
            val uid = requireUserId()
            check(uid == currentUser.userId)
            val convRef = db.collection("conversations").document(convId)
            val snap = convRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: error("Falha ao abrir Mensagens Salvas.")
                val updatedKeys = existing.memberPublicKeys.toMutableMap().apply {
                    put(currentUser.userId, currentUser.publicKeyBase64)
                }
                if (updatedKeys != existing.memberPublicKeys) {
                    convRef.update(
                        mapOf(
                            "memberPublicKeys" to updatedKeys,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                return Result.success(existing.copy(memberPublicKeys = updatedKeys))
            }

            val payload = mapOf(
                "title" to "Mensagens Salvas",
                "convType" to "saved",
                "createdBy" to uid,
                "memberUids" to listOf(uid),
                "memberNames" to mapOf(uid to currentUser.displayName),
                "memberColors" to mapOf(uid to "#0284C7"),
                "memberPublicKeys" to mapOf(uid to currentUser.publicKeyBase64),
                "description" to "Seu cofre pessoal de notas, links e arquivos cifrados.",
                "lastMessageLabel" to "Cofre pessoal pronto",
                "lastMessageType" to "system",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "messageCount" to 0L,
                "reportedCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            convRef.set(payload).await()
            val created = convRef.get().await()
                .toObject(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: error("Falha ao criar Mensagens Salvas.")
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createChannel(
        currentUser: UserProfile,
        title: String,
        handle: String,
        description: String
    ): Result<Conversation> {
        val convRef = db.collection("conversations").document()
        return try {
            val uid = requireUserId()
            check(uid == currentUser.userId)
            val safeTitle = title.trim().take(100)
            require(safeTitle.isNotEmpty()) { "Informe um nome para o canal." }
            val cleanHandle = sanitizeHandle(handle.ifBlank { safeTitle }, uid).take(40)
            val safeDesc = description.trim().take(300)

            val payload = mapOf(
                "title" to safeTitle,
                "convType" to "channel",
                "createdBy" to uid,
                "memberUids" to listOf(uid),
                "memberNames" to mapOf(uid to currentUser.displayName),
                "memberColors" to mapOf(uid to "#6366F1"),
                "memberPublicKeys" to mapOf(uid to currentUser.publicKeyBase64),
                "adminUids" to listOf(uid),
                "handle" to cleanHandle,
                "description" to safeDesc,
                "lastMessageLabel" to "Canal de transmissão criado",
                "lastMessageType" to "system",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "messageCount" to 0L,
                "reportedCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            convRef.set(payload).await()
            val created = convRef.get().await()
                .toObject(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: error("Falha ao criar canal.")
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, convRef.path)
            Result.failure(e)
        }
    }

    suspend fun joinChannel(currentUser: UserProfile, channel: Conversation): Result<Conversation> {
        val path = "conversations/${channel.id}"
        return try {
            val uid = requireUserId()
            check(uid == currentUser.userId)
            if (channel.memberUids.contains(uid)) return Result.success(channel)

            val updatedUids = (channel.memberUids + uid).distinct().take(50)
            val updatedNames = channel.memberNames.toMutableMap().apply {
                put(uid, currentUser.displayName.take(80))
            }
            val updatedColors = channel.memberColors.toMutableMap().apply {
                put(uid, currentUser.avatarColorHex)
            }
            val updatedKeys = channel.memberPublicKeys.toMutableMap().apply {
                put(uid, currentUser.publicKeyBase64)
            }

            db.document(path).update(
                mapOf(
                    "memberUids" to updatedUids,
                    "memberNames" to updatedNames,
                    "memberColors" to updatedColors,
                    "memberPublicKeys" to updatedKeys,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(
                channel.copy(
                    memberUids = updatedUids,
                    memberNames = updatedNames,
                    memberColors = updatedColors,
                    memberPublicKeys = updatedKeys
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun openOrCreateDirectConversation(
        currentUser: UserProfile,
        peer: DirectoryEntry
    ): Result<Conversation> {
        val sortedIds = listOf(currentUser.userId, peer.userId).sorted()
        val convId = "${sortedIds[0]}_${sortedIds[1]}".take(128)
        val path = "conversations/$convId"
        return try {
            val uid = requireUserId()
            check(uid == currentUser.userId)
            val convRef = db.collection("conversations").document(convId)
            val snap = convRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: error("Falha ao abrir conversa.")
                // Refresh public keys in case peer rotated keys
                val updatedKeys = existing.memberPublicKeys.toMutableMap().apply {
                    put(currentUser.userId, currentUser.publicKeyBase64)
                    put(peer.userId, peer.publicKeyBase64)
                }
                if (updatedKeys != existing.memberPublicKeys) {
                    convRef.update(
                        mapOf(
                            "memberPublicKeys" to updatedKeys,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                return Result.success(existing.copy(memberPublicKeys = updatedKeys))
            }

            val payload = mapOf(
                "title" to peer.displayName.take(100),
                "convType" to "direct",
                "createdBy" to uid,
                "memberUids" to sortedIds,
                "memberNames" to mapOf(
                    currentUser.userId to currentUser.displayName,
                    peer.userId to peer.displayName
                ),
                "memberColors" to mapOf(
                    currentUser.userId to currentUser.avatarColorHex,
                    peer.userId to peer.avatarColorHex
                ),
                "memberPublicKeys" to mapOf(
                    currentUser.userId to currentUser.publicKeyBase64,
                    peer.userId to peer.publicKeyBase64
                ),
                "lastMessageLabel" to "Canal E2EE pronto",
                "lastMessageType" to "system",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "messageCount" to 0L,
                "reportedCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            convRef.set(payload).await()
            val created = convRef.get().await()
                .toObject(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: error("Falha ao criar conversa.")
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createGroupConversation(
        currentUser: UserProfile,
        title: String,
        peers: List<DirectoryEntry>
    ): Result<Conversation> {
        val convRef = db.collection("conversations").document()
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().take(100)
            require(safeTitle.isNotEmpty()) { "Informe um nome para o grupo." }
            require(peers.isNotEmpty()) { "Selecione pelo menos um contato." }

            val allMembers = (listOf(currentUser.userId) + peers.map { it.userId }).distinct().take(50)
            val names = mutableMapOf(currentUser.userId to currentUser.displayName)
            val colors = mutableMapOf(currentUser.userId to currentUser.avatarColorHex)
            val pubKeys = mutableMapOf(currentUser.userId to currentUser.publicKeyBase64)
            peers.forEach { peer ->
                names[peer.userId] = peer.displayName
                colors[peer.userId] = peer.avatarColorHex
                pubKeys[peer.userId] = peer.publicKeyBase64
            }

            val payload = mapOf(
                "title" to safeTitle,
                "convType" to "group",
                "createdBy" to uid,
                "memberUids" to allMembers,
                "memberNames" to names,
                "memberColors" to colors,
                "memberPublicKeys" to pubKeys,
                "adminUids" to listOf(uid),
                "lastMessageLabel" to "Grupo cifrado criado",
                "lastMessageType" to "system",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "messageCount" to 0L,
                "reportedCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            convRef.set(payload).await()
            val created = convRef.get().await()
                .toObject(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: error("Falha ao criar grupo.")
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, convRef.path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedMessage(
        conversation: Conversation,
        sender: UserProfile,
        text: String,
        attachment: PendingAttachment? = null,
        replyToId: String = "",
        replyToSender: String = "",
        forwardedFrom: String = "",
        audioDurationSec: Long = 0L,
        stickerEmoji: String? = null,
        pollDraft: PollDraft? = null
    ): Result<Unit> {
        val convRef = db.collection("conversations").document(conversation.id)
        val msgRef = convRef.collection("messages").document()
        return try {
            val uid = requireUserId()
            check(uid == sender.userId)
            val cleanPollOptions = pollDraft?.options
                ?.map { it.trim().take(80) }
                ?.filter { it.isNotEmpty() }
                ?.take(6)
                .orEmpty()

            val messageBody = when {
                !stickerEmoji.isNullOrBlank() -> stickerEmoji
                pollDraft != null -> pollDraft.question.trim().take(240)
                text.trim().isNotEmpty() -> text.trim()
                attachment?.type == "audio" -> "Mensagem de voz (${audioDurationSec.coerceAtLeast(1L)}s)"
                attachment != null -> "Arquivo: ${attachment.name}"
                else -> ""
            }
            require(messageBody.isNotEmpty()) { "Digite uma mensagem ou selecione um arquivo." }
            if (pollDraft != null) {
                require(cleanPollOptions.size >= 2) { "Adicione pelo menos 2 opções na enquete." }
            }

            // Ensure sender key is included
            val participantKeys = conversation.memberPublicKeys.toMutableMap().apply {
                put(sender.userId, sender.publicKeyBase64)
            }

            val inlineBytes = attachment?.previewBytes?.takeIf { it.size <= 160_000 }
            val envelope = crypto.encryptForParticipants(
                plaintext = messageBody,
                participantPublicKeys = participantKeys,
                inlineMediaBytes = inlineBytes
            )
            val msgType = when {
                !stickerEmoji.isNullOrBlank() -> "sticker"
                pollDraft != null -> "poll"
                attachment?.type == "audio" -> "audio"
                attachment?.type == "image" -> "image"
                attachment != null -> "file"
                else -> "text"
            }
            val expiresAtMs = if (conversation.autoDeleteSeconds > 0L) {
                System.currentTimeMillis() + conversation.autoDeleteSeconds * 1000L
            } else 0L

            val rawMap = mutableMapOf<String, Any?>(
                "conversationId" to conversation.id,
                "senderId" to uid,
                "senderName" to sender.displayName.take(80),
                "memberUids" to conversation.memberUids,
                "messageType" to msgType,
                "ciphertext" to envelope.ciphertextBase64,
                "iv" to envelope.ivBase64,
                "encryptedKeys" to envelope.encryptedKeys,
                "encryptionAlgo" to envelope.algo,
                "keyFingerprint" to sender.safetyFingerprint,
                "mediaName" to attachment?.name?.take(160),
                "mediaMimeType" to attachment?.mimeType?.take(120),
                "mediaSizeBytes" to attachment?.sizeBytes?.coerceAtMost(52_428_800L),
                "mediaInlineCipher" to envelope.mediaInlineCipherBase64,
                "audioDurationSec" to audioDurationSec.coerceIn(0L, 600L).takeIf { msgType == "audio" },
                "replyToId" to replyToId.take(128).ifBlank { null },
                "replyToSender" to replyToSender.take(80).ifBlank { null },
                "forwardedFrom" to forwardedFrom.take(80).ifBlank { null },
                "expiresAtMs" to expiresAtMs.takeIf { it > 0L },
                "pollQuestion" to pollDraft?.question?.trim()?.take(240),
                "pollOptions" to cleanPollOptions.takeIf { msgType == "poll" },
                "pollVotesByUid" to if (msgType == "poll") emptyMap<String, Long>() else null,
                "moderationStatus" to "clean",
                "reportCount" to 0L,
                "readBy" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val payload = rawMap.filterValues { it != null } as Map<String, Any>
            msgRef.set(payload).await()

            // Generic privacy-preserving preview label (zero plaintext leak!)
            val genericLabel = when (msgType) {
                "image" -> "Imagem criptografada"
                "file" -> "Arquivo criptografado"
                "audio" -> "Áudio criptografado"
                "poll" -> "Enquete cifrada"
                "sticker" -> "Figurinha cifrada"
                else -> "Mensagem criptografada"
            }
            convRef.update(
                mapOf(
                    "lastMessageLabel" to genericLabel,
                    "lastMessageType" to msgType,
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "messageCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun editEncryptedMessage(
        conversation: Conversation,
        message: EncryptedMessage,
        sender: UserProfile,
        newText: String
    ): Result<Unit> {
        val path = "conversations/${conversation.id}/messages/${message.id}"
        return try {
            val uid = requireUserId()
            check(uid == sender.userId && message.senderId == uid)
            val clean = newText.trim()
            require(clean.isNotEmpty()) { "A mensagem editada não pode ficar vazia." }
            val participantKeys = conversation.memberPublicKeys.toMutableMap().apply {
                put(sender.userId, sender.publicKeyBase64)
            }
            val envelope = crypto.encryptForParticipants(
                plaintext = clean,
                participantPublicKeys = participantKeys,
                inlineMediaBytes = null
            )
            db.document(path).update(
                mapOf(
                    "ciphertext" to envelope.ciphertextBase64,
                    "iv" to envelope.ivBase64,
                    "encryptedKeys" to envelope.encryptedKeys,
                    "editedFlag" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(convId: String, messageId: String): Result<Unit> {
        val path = "conversations/$convId/messages/$messageId"
        return try {
            requireUserId()
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(
        convId: String,
        messageId: String,
        uid: String,
        emoji: String,
        currentReactions: Map<String, String>
    ): Result<Unit> {
        val path = "conversations/$convId/messages/$messageId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val updated = currentReactions.toMutableMap()
            if (updated[uid] == emoji) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji
            }
            db.document(path).update(
                mapOf(
                    "reactionsByUid" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun voteInPoll(
        convId: String,
        messageId: String,
        uid: String,
        optionIndex: Int,
        currentVotes: Map<String, Long>
    ): Result<Unit> {
        val path = "conversations/$convId/messages/$messageId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val updated = currentVotes.toMutableMap().apply {
                put(uid, optionIndex.toLong())
            }
            db.document(path).update(
                mapOf(
                    "pollVotesByUid" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleConversationFlag(
        convId: String,
        field: String, // pinnedBy | mutedBy | archivedBy
        uid: String,
        currentlyOn: Boolean
    ): Result<Unit> {
        val path = "conversations/$convId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            require(field in setOf("pinnedBy", "mutedBy", "archivedBy"))
            db.document(path).update(
                mapOf(
                    field to if (currentlyOn) FieldValue.arrayRemove(uid) else FieldValue.arrayUnion(uid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun pinMessage(convId: String, messageId: String, label: String): Result<Unit> {
        val path = "conversations/$convId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "pinnedMessageId" to messageId.take(128),
                    "pinnedMessageLabel" to label.trim().take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun unpinMessage(convId: String): Result<Unit> {
        val path = "conversations/$convId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "pinnedMessageId" to "",
                    "pinnedMessageLabel" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setAutoDeleteTimer(convId: String, seconds: Long): Result<Unit> {
        val path = "conversations/$convId"
        return try {
            requireUserId()
            db.document(path).update(
                mapOf(
                    "autoDeleteSeconds" to seconds.coerceIn(0L, 604_800L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTypingStatus(
        convId: String,
        uid: String,
        typing: Boolean,
        currentTypingMap: Map<String, Long>
    ): Result<Unit> {
        val path = "conversations/$convId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val updated = currentTypingMap.toMutableMap().apply {
                if (typing) put(uid, System.currentTimeMillis()) else remove(uid)
            }
            db.document(path).update(
                mapOf(
                    "typingByUid" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun forwardMessage(
        targetConversation: Conversation,
        sender: UserProfile,
        originalText: String,
        originalSenderName: String
    ): Result<Unit> = sendEncryptedMessage(
        conversation = targetConversation,
        sender = sender,
        text = originalText,
        forwardedFrom = originalSenderName.ifBlank { "Contato" }
    )

    suspend fun markMessageRead(convId: String, messageId: String, uid: String): Result<Unit> {
        val path = "conversations/$convId/messages/$messageId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            db.collection("conversations").document(convId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "readBy" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---------- Encrypted Backups ----------

    fun observeBackups(uid: String): Flow<List<BackupRecord>> =
        db.collection("users").document(uid).collection("backups")
            .snapshots()
            .map { snap ->
                snap.toObjects(BackupRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users/$uid/backups", uid)
                throw error
            }

    suspend fun buildEncryptedBackupArchive(
        uid: String,
        passphrase: String,
        includeMedia: Boolean
    ): Result<Triple<String, BackupRecord, Int>> {
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val convSnap = db.collection("conversations")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val conversations = convSnap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val exportJson = JSONObject()
            val convArray = JSONArray()
            var totalMessages = 0
            var totalMedia = 0

            for (conv in conversations) {
                val msgSnap = db.collection("conversations").document(conv.id)
                    .collection("messages")
                    .whereArrayContains("memberUids", uid)
                    .get()
                    .await()
                val msgs = msgSnap.toObjects(EncryptedMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val msgArr = JSONArray()
                for (m in msgs) {
                    totalMessages++
                    if (m.messageType == "image" || m.messageType == "file") totalMedia++
                    msgArr.put(JSONObject().apply {
                        put("id", m.id)
                        put("senderId", m.senderId)
                        put("type", m.messageType)
                        put("ciphertext", m.ciphertext)
                        put("iv", m.iv)
                        put("algo", m.encryptionAlgo)
                        if (includeMedia && m.mediaName.isNotBlank()) {
                            put("mediaName", m.mediaName)
                            put("mediaInlineCipher", m.mediaInlineCipher)
                        }
                    })
                }
                convArray.put(JSONObject().apply {
                    put("id", conv.id)
                    put("title", conv.title)
                    put("type", conv.convType)
                    put("messages", msgArr)
                })
            }

            exportJson.put("userId", uid)
            exportJson.put("exportedAtMs", System.currentTimeMillis())
            exportJson.put("conversations", convArray)

            val encryptedArchive = crypto.encryptBackupArchive(exportJson.toString(), passphrase)
            val checksum = crypto.sha256Hex(encryptedArchive).take(64)
            val sizeBytes = encryptedArchive.toByteArray(Charsets.UTF_8).size.toLong()

            val backupRef = db.collection("users").document(uid).collection("backups").document()
            val payload = mapOf(
                "userId" to uid,
                "label" to "Backup cifrado (${totalMessages} msgs)",
                "target" to "google_drive",
                "status" to "completed",
                "messageCount" to totalMessages.toLong(),
                "mediaCount" to totalMedia.toLong(),
                "sizeBytes" to sizeBytes,
                "checksumSha256" to checksum,
                "includeMedia" to includeMedia,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            backupRef.set(payload).await()
            db.collection("users").document(uid).update(
                mapOf(
                    "lastBackupAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val record = BackupRecord(
                id = backupRef.id,
                userId = uid,
                label = "Backup cifrado (${totalMessages} msgs)",
                target = "google_drive",
                status = "completed",
                messageCount = totalMessages.toLong(),
                mediaCount = totalMedia.toLong(),
                sizeBytes = sizeBytes,
                checksumSha256 = checksum,
                includeMedia = includeMedia
            )
            Result.success(Triple(encryptedArchive, record, totalMessages))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/backups")
            Result.failure(e)
        }
    }

    suspend fun deleteBackupRecord(uid: String, backupId: String): Result<Unit> {
        val path = "users/$uid/backups/$backupId"
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            db.document(path).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ---------- Moderation Reports ----------

    suspend fun reportMessage(
        reporter: UserProfile,
        conversationId: String,
        message: EncryptedMessage,
        reason: String
    ): Result<Unit> {
        val reportRef = db.collection("reports").document()
        return try {
            val uid = requireUserId()
            check(uid == reporter.userId)
            val safeReason = reason.trim().take(300)
            require(safeReason.length >= 3) { "Descreva o motivo da denúncia (mín. 3 caracteres)." }

            reportRef.set(
                mapOf(
                    "reporterId" to uid,
                    "reporterName" to reporter.displayName.take(80),
                    "conversationId" to conversationId,
                    "messageId" to message.id,
                    "targetUserId" to message.senderId,
                    "reason" to safeReason,
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reportCount" to FieldValue.increment(1L),
                        "moderationStatus" to "flagged",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            db.collection("conversations").document(conversationId)
                .update(
                    mapOf(
                        "reportedCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reportRef.path)
            Result.failure(e)
        }
    }

    // ---------- System Config ----------

    fun observeSystemConfig(uid: String): Flow<SystemConfig> =
        db.collection("system_config").document("global")
            .snapshots()
            .map { snap ->
                snap.toObject(SystemConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: SystemConfig(id = "global")
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.GET, "system_config/global", uid)
                throw error
            }

    // ---------- Admin Panel Operations ----------

    fun observeAllUsers(adminUid: String): Flow<List<UserProfile>> =
        db.collection("users")
            .snapshots()
            .map { snap ->
                snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users", adminUid)
                throw error
            }

    fun observeAllConversations(adminUid: String): Flow<List<Conversation>> =
        db.collection("conversations")
            .snapshots()
            .map { snap ->
                snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.lastMessageAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "conversations", adminUid)
                throw error
            }

    fun observeAllReports(adminUid: String): Flow<List<ModerationReport>> =
        db.collection("reports")
            .snapshots()
            .map { snap ->
                snap.toObjects(ModerationReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "reports", adminUid)
                throw error
            }

    fun observeAuditLogs(adminUid: String): Flow<List<AuditLog>> =
        db.collection("audit_logs")
            .snapshots()
            .map { snap ->
                snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "audit_logs", adminUid)
                throw error
            }

    suspend fun adminFetchConversationMessages(convId: String): Result<List<EncryptedMessage>> {
        val path = "conversations/$convId/messages"
        return try {
            requireUserId()
            val snap = db.collection("conversations").document(convId)
                .collection("messages")
                .get()
                .await()
            val list = snap.toObjects(EncryptedMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun adminSetUserStatus(admin: UserProfile, targetUid: String, newStatus: String): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            requireUserId()
            require(newStatus == "active" || newStatus == "suspended")
            db.collection("users").document(targetUid).update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(targetUid).update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAudit(
                admin = admin,
                action = if (newStatus == "suspended") "suspender_usuario" else "reativar_usuario",
                targetType = "user",
                targetId = targetUid,
                summary = "Status alterado para $newStatus"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminToggleVerifiedBadge(admin: UserProfile, targetUid: String, verified: Boolean): Result<Unit> {
        val path = "users/$targetUid"
        return try {
            requireUserId()
            db.collection("users").document(targetUid).update(
                mapOf(
                    "verifiedBadge" to verified,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(targetUid).update(
                mapOf(
                    "verifiedBadge" to verified,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAudit(
                admin = admin,
                action = if (verified) "conceder_selo" else "remover_selo",
                targetType = "user",
                targetId = targetUid,
                summary = if (verified) "Selo verificado ativado" else "Selo verificado removido"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminModerateMessage(
        admin: UserProfile,
        convId: String,
        messageId: String,
        newStatus: String
    ): Result<Unit> {
        val path = "conversations/$convId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(convId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "moderationStatus" to newStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            logAudit(
                admin = admin,
                action = "moderar_mensagem",
                targetType = "message",
                targetId = messageId,
                summary = "Status de moderação alterado para $newStatus"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteMessage(admin: UserProfile, convId: String, messageId: String): Result<Unit> {
        val path = "conversations/$convId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(convId)
                .collection("messages").document(messageId)
                .delete()
                .await()
            logAudit(
                admin = admin,
                action = "excluir_mensagem",
                targetType = "message",
                targetId = messageId,
                summary = "Mensagem removida da conversa $convId"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun adminResolveReport(
        admin: UserProfile,
        reportId: String,
        newStatus: String,
        note: String
    ): Result<Unit> {
        val path = "reports/$reportId"
        return try {
            requireUserId()
            val payload = mutableMapOf<String, Any>(
                "status" to newStatus,
                "adminNote" to note.trim().take(500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).update(payload).await()
            logAudit(
                admin = admin,
                action = "resolver_denuncia",
                targetType = "report",
                targetId = reportId,
                summary = "Denúncia marcada como $newStatus"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateSystemConfig(
        admin: UserProfile,
        config: SystemConfig
    ): Result<Unit> {
        val path = "system_config/global"
        return try {
            requireUserId()
            db.document(path).set(
                mapOf(
                    "maxAttachmentMb" to config.maxAttachmentMb.coerceIn(1L, 50L),
                    "requirePhoneVerification" to config.requirePhoneVerification,
                    "e2eeMandatory" to config.e2eeMandatory,
                    "autoBackupDefaultFreq" to config.autoBackupDefaultFreq,
                    "pushAlertsEnabled" to config.pushAlertsEnabled,
                    "maintenanceMode" to config.maintenanceMode,
                    "updatedBy" to admin.email.take(160),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAudit(
                admin = admin,
                action = "atualizar_politicas",
                targetType = "system",
                targetId = "global",
                summary = "Políticas globais atualizadas"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun logAudit(
        admin: UserProfile,
        action: String,
        targetType: String,
        targetId: String,
        summary: String
    ) {
        runCatching {
            db.collection("audit_logs").document().set(
                mapOf(
                    "adminUid" to admin.userId,
                    "adminEmail" to admin.email,
                    "action" to action.take(80),
                    "targetType" to targetType,
                    "targetId" to targetId.take(128),
                    "summary" to summary.take(300),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    private fun logIfFirestoreError(error: Throwable, op: OperationType, path: String, expectedUid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(ex, op, path)
        }
    }
}
