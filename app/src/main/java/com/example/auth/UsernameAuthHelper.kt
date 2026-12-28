package com.example.auth

import com.google.firebase.Firebase
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

object UsernameAuthHelper {

    private const val INTERNAL_AUTH_DOMAIN = "users.cifrachat.app"

    @Volatile
    var pendingDisplayName: String? = null

    @Volatile
    var pendingAvatarBase64: String? = null

    fun sanitizeUsername(raw: String): String =
        raw.trim()
            .removePrefix("@")
            .lowercase()
            .replace(Regex("[^a-z0-9_]+"), "")
            .take(24)

    fun isValidUsername(username: String): Boolean =
        Regex("^[a-z0-9_]{3,24}$").matches(username)

    private fun toInternalAuthId(cleanUsername: String): String =
        "$cleanUsername@$INTERNAL_AUTH_DOMAIN"

    suspend fun signIn(rawUsername: String, password: String): Result<Unit> {
        val username = sanitizeUsername(rawUsername)
        if (!isValidUsername(username)) {
            return Result.failure(
                IllegalArgumentException("Usuário inválido. Use de 3 a 24 letras minúsculas, números ou _.")
            )
        }
        if (password.length < 6) {
            return Result.failure(
                IllegalArgumentException("A senha precisa ter pelo menos 6 caracteres.")
            )
        }
        return try {
            Firebase.auth.signInWithEmailAndPassword(toInternalAuthId(username), password).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception(mapAuthError(e, isSignUp = false)))
        }
    }

    suspend fun signUp(
        displayName: String,
        rawUsername: String,
        password: String,
        confirmPassword: String,
        avatarBase64: String = ""
    ): Result<Unit> {
        val cleanName = displayName.trim().take(80)
        val username = sanitizeUsername(rawUsername)
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Informe um nome de exibição (mín. 2 caracteres)."))
        }
        if (!isValidUsername(username)) {
            return Result.failure(
                IllegalArgumentException("O usuário deve ter de 3 a 24 caracteres (letras, números ou _).")
            )
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("A senha deve ter pelo menos 6 caracteres."))
        }
        if (password != confirmPassword) {
            return Result.failure(IllegalArgumentException("As senhas não conferem."))
        }
        return try {
            pendingDisplayName = cleanName
            pendingAvatarBase64 = avatarBase64.takeIf { it.isNotBlank() && it.length <= 80_000 }
            val result = Firebase.auth
                .createUserWithEmailAndPassword(toInternalAuthId(username), password)
                .await()
            val user = result.user
            if (user != null) {
                val updates = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .build()
                runCatching { user.updateProfile(updates).await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            pendingDisplayName = null
            pendingAvatarBase64 = null
            throw e
        } catch (e: Exception) {
            pendingDisplayName = null
            pendingAvatarBase64 = null
            Result.failure(Exception(mapAuthError(e, isSignUp = true)))
        }
    }

    suspend fun changePassword(newPassword: String, confirmPassword: String): Result<Unit> {
        if (newPassword.length < 6) {
            return Result.failure(IllegalArgumentException("A nova senha deve ter pelo menos 6 caracteres."))
        }
        if (newPassword != confirmPassword) {
            return Result.failure(IllegalArgumentException("As senhas não conferem."))
        }
        val user = Firebase.auth.currentUser
            ?: return Result.failure(IllegalStateException("Sessão expirada. Entre novamente."))
        return try {
            user.updatePassword(newPassword).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception(mapAuthError(e, isSignUp = false)))
        }
    }

    private fun mapAuthError(e: Exception, isSignUp: Boolean): String {
        val code = (e as? FirebaseAuthException)?.errorCode.orEmpty()
        val raw = e.message.orEmpty()
        return when {
            e is FirebaseTooManyRequestsException ->
                "Muitas tentativas seguidas. Aguarde alguns minutos e tente novamente."
            e is FirebaseAuthUserCollisionException || code == "ERROR_EMAIL_ALREADY_IN_USE" ->
                "Este nome de usuário já está em uso. Escolha outro."
            e is FirebaseAuthWeakPasswordException || code == "ERROR_WEAK_PASSWORD" ->
                "Senha muito fraca. Use pelo menos 6 caracteres."
            e is FirebaseAuthRecentLoginRequiredException || code == "ERROR_REQUIRES_RECENT_LOGIN" ->
                "Por segurança, saia e entre novamente antes de alterar a senha."
            code == "ERROR_OPERATION_NOT_ALLOWED" ||
                raw.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ||
                raw.contains("operation is not allowed", ignoreCase = true) ->
                "Login por usuário e senha ainda está desativado no Firebase. Ative o provedor E-mail/Senha em Authentication → Sign-in method."
            e is FirebaseAuthInvalidCredentialsException ||
                e is FirebaseAuthInvalidUserException ||
                code == "ERROR_INVALID_CREDENTIAL" ||
                code == "ERROR_WRONG_PASSWORD" ||
                code == "ERROR_USER_NOT_FOUND" ->
                if (isSignUp) "Não foi possível criar a conta com esses dados."
                else "Usuário ou senha incorretos."
            e is FirebaseAuthException ->
                "Erro de autenticação ($code). Tente novamente."
            else -> e.localizedMessage ?: "Não foi possível concluir a autenticação."
        }
    }
}
