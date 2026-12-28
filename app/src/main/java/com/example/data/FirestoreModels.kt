package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val phoneNumber: String = "",
    val phoneVerified: Boolean = false,
    val verifiedBadge: Boolean = false,
    val avatarColorHex: String = "#10B981",
    val avatarBase64: String = "",
    val publicKeyBase64: String = "",
    val safetyFingerprint: String = "",
    val role: String = "user",
    val status: String = "active",
    val pushEnabled: Boolean = true,
    val readReceiptsEnabled: Boolean = true,
    val autoBackupEnabled: Boolean = true,
    val backupFrequency: String = "daily",
    val backupIncludeMedia: Boolean = false,
    val backupWifiOnly: Boolean = true,
    val lastBackupAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun hasAdminAccess(): Boolean =
        role == "admin" || email.equals(ADMIN_BOOTSTRAP_EMAIL, ignoreCase = true)

    companion object {
        const val ADMIN_BOOTSTRAP_EMAIL = "nataliadejesus20001@gmail.com"
    }
}

@Keep
@IgnoreExtraProperties
data class DirectoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val avatarColorHex: String = "#10B981",
    val avatarBase64: String = "",
    val publicKeyBase64: String = "",
    val safetyFingerprint: String = "",
    val verifiedBadge: Boolean = false,
    val phoneVerified: Boolean = false,
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val title: String = "",
    val convType: String = "direct", // direct | group | channel | saved
    val createdBy: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberColors: Map<String, String> = emptyMap(),
    val memberPublicKeys: Map<String, String> = emptyMap(),
    val description: String = "",
    val handle: String = "",
    val pinnedMessageId: String = "",
    val pinnedMessageLabel: String = "",
    val pinnedBy: List<String> = emptyList(),
    val mutedBy: List<String> = emptyList(),
    val archivedBy: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val typingByUid: Map<String, Long> = emptyMap(),
    val autoDeleteSeconds: Long = 0L,
    val lastMessageLabel: String = "",
    val lastMessageType: String = "text",
    val lastMessageSenderId: String = "",
    val lastMessageAt: Timestamp? = null,
    val messageCount: Long = 0L,
    val reportedCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun displayTitleFor(currentUid: String): String {
        if (convType == "saved") return "Mensagens Salvas"
        if (convType == "group" || convType == "channel") return title
        val peerUid = memberUids.firstOrNull { it != currentUid } ?: return title
        return memberNames[peerUid] ?: title
    }

    fun peerColorFor(currentUid: String): String {
        return when (convType) {
            "saved" -> "#0284C7"
            "channel" -> "#6366F1"
            "group" -> "#0F513E"
            else -> {
                val peerUid = memberUids.firstOrNull { it != currentUid } ?: return "#10B981"
                memberColors[peerUid] ?: "#10B981"
            }
        }
    }

    fun peerUidFor(currentUid: String): String? =
        if (convType == "direct") memberUids.firstOrNull { it != currentUid } else null

    fun canPost(uid: String): Boolean {
        if (convType != "channel") return true
        return createdBy == uid || adminUids.contains(uid)
    }
}

@Keep
@IgnoreExtraProperties
data class EncryptedMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val messageType: String = "text", // text | image | file | audio | system | poll | sticker
    val ciphertext: String = "",
    val iv: String = "",
    val encryptedKeys: Map<String, String> = emptyMap(),
    val encryptionAlgo: String = "AES-256-GCM+RSA-OAEP",
    val keyFingerprint: String = "",
    val mediaName: String = "",
    val mediaMimeType: String = "",
    val mediaSizeBytes: Long = 0L,
    val mediaInlineCipher: String = "",
    val audioDurationSec: Long = 0L,
    val replyToId: String = "",
    val replyToSender: String = "",
    val forwardedFrom: String = "",
    val editedFlag: Boolean = false,
    val expiresAtMs: Long = 0L,
    val reactionsByUid: Map<String, String> = emptyMap(),
    val pollQuestion: String = "",
    val pollOptions: List<String> = emptyList(),
    val pollVotesByUid: Map<String, Long> = emptyMap(),
    val moderationStatus: String = "clean",
    val reportCount: Long = 0L,
    val readBy: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PollDraft(
    val question: String,
    val options: List<String>
)

data class DecryptedMessage(
    val message: EncryptedMessage,
    val text: String,
    val decryptedMediaBytes: ByteArray? = null,
    val decryptionOk: Boolean = true
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecryptedMessage) return false
        return message == other.message && text == other.text && decryptionOk == other.decryptionOk
    }

    override fun hashCode(): Int {
        var result = message.hashCode()
        result = 31 * result + text.hashCode()
        result = 31 * result + decryptionOk.hashCode()
        return result
    }
}

@Keep
@IgnoreExtraProperties
data class BackupRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val target: String = "google_drive",
    val status: String = "completed",
    val messageCount: Long = 0L,
    val mediaCount: Long = 0L,
    val sizeBytes: Long = 0L,
    val checksumSha256: String = "",
    val includeMedia: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ModerationReport(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val reporterName: String = "",
    val conversationId: String = "",
    val messageId: String = "",
    val targetUserId: String = "",
    val reason: String = "",
    val status: String = "pending",
    val adminNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val action: String = "",
    val targetType: String = "system",
    val targetId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SystemConfig(
    @DocumentId val id: String = "",
    val maxAttachmentMb: Long = 25L,
    val requirePhoneVerification: Boolean = false,
    val e2eeMandatory: Boolean = true,
    val autoBackupDefaultFreq: String = "daily",
    val pushAlertsEnabled: Boolean = true,
    val maintenanceMode: Boolean = false,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PendingAttachment(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val type: String, // "image" or "file"
    val previewBytes: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PendingAttachment) return false
        return name == other.name && mimeType == other.mimeType && sizeBytes == other.sizeBytes && type == other.type
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + sizeBytes.hashCode()
        result = 31 * result + type.hashCode()
        return result
    }
}
