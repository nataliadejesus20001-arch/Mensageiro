package com.example.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

data class UserKeyMaterial(
    val publicKeyBase64: String,
    val safetyFingerprint: String,
    val privateKey: PrivateKey
)

data class EncryptedEnvelope(
    val ciphertextBase64: String,
    val ivBase64: String,
    val encryptedKeys: Map<String, String>,
    val mediaInlineCipherBase64: String?,
    val algo: String = ALGO_LABEL
) {
    companion object {
        const val ALGO_LABEL = "AES-256-GCM+RSA-OAEP"
    }
}

/**
 * Real End-to-End Encryption manager backed by Android Keystore wrapping.
 * - Each user generates an RSA-2048 identity keypair on-device.
 * - Private key bytes are encrypted with a hardware-backed Android Keystore AES-256-GCM key before storing privately.
 * - Each message is encrypted with a fresh AES-256-GCM session key and random 12-byte IV.
 * - That AES key is individually wrapped with every recipient's RSA-2048 OAEP-SHA256 public key.
 * - Firestore only ever stores ciphertext, IV, and wrapped session keys.
 */
class E2EECryptoManager(private val context: Context) {

    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val secureRandom = SecureRandom()

    fun getOrCreateUserKeys(userId: String): UserKeyMaterial {
        val pubKeyName = "pub_$userId"
        val privCipherName = "priv_cipher_$userId"
        val privIvName = "priv_iv_$userId"

        val storedPub = prefs.getString(pubKeyName, null)
        val storedPrivCipher = prefs.getString(privCipherName, null)
        val storedPrivIv = prefs.getString(privIvName, null)

        if (!storedPub.isNullOrBlank() && !storedPrivCipher.isNullOrBlank() && !storedPrivIv.isNullOrBlank()) {
            return try {
                val privBytes = unwrapWithKeystore(storedPrivCipher, storedPrivIv)
                val privKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privBytes))
                UserKeyMaterial(
                    publicKeyBase64 = storedPub,
                    safetyFingerprint = computeSafetyFingerprint(storedPub),
                    privateKey = privKey
                )
            } catch (_: Exception) {
                generateAndPersistKeyPair(userId)
            }
        }
        return generateAndPersistKeyPair(userId)
    }

    private fun generateAndPersistKeyPair(userId: String): UserKeyMaterial {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048, secureRandom)
        val pair: KeyPair = generator.generateKeyPair()

        val pubBase64 = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val (privCipher, privIv) = wrapWithKeystore(pair.private.encoded)

        prefs.edit()
            .putString("pub_$userId", pubBase64)
            .putString("priv_cipher_$userId", privCipher)
            .putString("priv_iv_$userId", privIv)
            .apply()

        return UserKeyMaterial(
            publicKeyBase64 = pubBase64,
            safetyFingerprint = computeSafetyFingerprint(pubBase64),
            privateKey = pair.private
        )
    }

    fun rotateKeys(userId: String): UserKeyMaterial = generateAndPersistKeyPair(userId)

    fun encryptForParticipants(
        plaintext: String,
        participantPublicKeys: Map<String, String>,
        inlineMediaBytes: ByteArray? = null
    ): EncryptedEnvelope {
        val aesKeyGen = KeyGenerator.getInstance("AES")
        aesKeyGen.init(256, secureRandom)
        val sessionKey: SecretKey = aesKeyGen.generateKey()

        val iv = ByteArray(12)
        secureRandom.nextBytes(iv)

        val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
        aesCipher.init(Cipher.ENCRYPT_MODE, sessionKey, GCMParameterSpec(128, iv))
        val cipherBytes = aesCipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val mediaInlineCipher = inlineMediaBytes?.let { bytes ->
            val mediaCipher = Cipher.getInstance("AES/GCM/NoPadding")
            mediaCipher.init(Cipher.ENCRYPT_MODE, sessionKey, GCMParameterSpec(128, iv))
            Base64.encodeToString(mediaCipher.doFinal(bytes), Base64.NO_WRAP)
        }

        val wrappedKeys = mutableMapOf<String, String>()
        for ((uid, pubBase64) in participantPublicKeys) {
            if (pubBase64.isBlank()) continue
            runCatching {
                val pubKey = decodePublicKey(pubBase64)
                val rsaCipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
                val oaepSpec = OAEPParameterSpec(
                    "SHA-256",
                    "MGF1",
                    MGF1ParameterSpec.SHA1,
                    PSource.PSpecified.DEFAULT
                )
                rsaCipher.init(Cipher.ENCRYPT_MODE, pubKey, oaepSpec)
                val wrapped = rsaCipher.doFinal(sessionKey.encoded)
                wrappedKeys[uid] = Base64.encodeToString(wrapped, Base64.NO_WRAP)
            }
        }

        return EncryptedEnvelope(
            ciphertextBase64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            encryptedKeys = wrappedKeys,
            mediaInlineCipherBase64 = mediaInlineCipher
        )
    }

    fun decryptMessage(
        userId: String,
        ciphertextBase64: String,
        ivBase64: String,
        encryptedKeys: Map<String, String>,
        mediaInlineCipherBase64: String? = null
    ): Pair<String, ByteArray?>? {
        val wrappedKeyBase64 = encryptedKeys[userId] ?: return null
        return try {
            val keys = getOrCreateUserKeys(userId)
            val rsaCipher = Cipher.getInstance("RSA/ECB/OAEPPadding")
            val oaepSpec = OAEPParameterSpec(
                "SHA-256",
                "MGF1",
                MGF1ParameterSpec.SHA1,
                PSource.PSpecified.DEFAULT
            )
            rsaCipher.init(Cipher.DECRYPT_MODE, keys.privateKey, oaepSpec)
            val rawSessionKey = rsaCipher.doFinal(Base64.decode(wrappedKeyBase64, Base64.NO_WRAP))
            val sessionKey = SecretKeySpec(rawSessionKey, "AES")

            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
            aesCipher.init(Cipher.DECRYPT_MODE, sessionKey, GCMParameterSpec(128, iv))
            val plainBytes = aesCipher.doFinal(Base64.decode(ciphertextBase64, Base64.NO_WRAP))

            val mediaBytes = if (!mediaInlineCipherBase64.isNullOrBlank()) {
                runCatching {
                    val mCipher = Cipher.getInstance("AES/GCM/NoPadding")
                    mCipher.init(Cipher.DECRYPT_MODE, sessionKey, GCMParameterSpec(128, iv))
                    mCipher.doFinal(Base64.decode(mediaInlineCipherBase64, Base64.NO_WRAP))
                }.getOrNull()
            } else {
                null
            }
            plainBytes.toString(Charsets.UTF_8) to mediaBytes
        } catch (_: Exception) {
            null
        }
    }

    fun encryptBackupArchive(jsonPlaintext: String, passphrase: String): String {
        require(passphrase.length >= 6) { "A senha de backup deve ter pelo menos 6 caracteres." }
        val salt = ByteArray(16).also(secureRandom::nextBytes)
        val iv = ByteArray(12).also(secureRandom::nextBytes)
        val secretKey = deriveBackupKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(jsonPlaintext.toByteArray(Charsets.UTF_8))

        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return """{"format":"cifrachat-backup-v1","kdf":"PBKDF2-SHA256","salt":"$saltB64","iv":"$ivB64","payload":"$dataB64"}"""
    }

    fun decryptBackupArchive(encryptedJson: String, passphrase: String): String? {
        return runCatching {
            val obj = org.json.JSONObject(encryptedJson)
            val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
            val payload = Base64.decode(obj.getString("payload"), Base64.NO_WRAP)
            val secretKey = deriveBackupKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            cipher.doFinal(payload).toString(Charsets.UTF_8)
        }.getOrNull()
    }

    fun computeSafetyFingerprint(publicKeyBase64: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBase64.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02X".format(it) }
            .chunked(4)
            .joinToString("-")
    }

    fun computePairSafetyNumber(localFingerprint: String, peerFingerprint: String): String {
        val sorted = listOf(localFingerprint, peerFingerprint).sorted().joinToString(":")
        val digest = MessageDigest.getInstance("SHA-256").digest(sorted.toByteArray(Charsets.UTF_8))
        return digest.take(15).joinToString("") { "%02d".format((it.toInt() and 0xFF) % 100) }
            .chunked(5)
            .take(6)
            .joinToString(" ")
    }

    fun sha256Hex(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun decodePublicKey(base64: String): PublicKey {
        val bytes = Base64.decode(base64, Base64.NO_WRAP)
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
    }

    private fun deriveBackupKey(passphrase: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 65536, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun wrapWithKeystore(plainBytes: ByteArray): Pair<String, String> {
        val key = getOrCreateKeystoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(plainBytes)
        return Base64.encodeToString(encrypted, Base64.NO_WRAP) to
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    }

    private fun unwrapWithKeystore(cipherBase64: String, ivBase64: String): ByteArray {
        val key = getOrCreateKeystoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(Base64.decode(cipherBase64, Base64.NO_WRAP))
    }

    companion object {
        private const val PREFS_NAME = "cifrachat_e2ee_keystore_prefs"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "cifrachat_identity_master_v1"
    }
}
