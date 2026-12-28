package com.example.auth

import android.app.Activity
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

object PhoneAuthHelper {

    fun normalizePhoneE164(raw: String): String {
        val trimmed = raw.trim()
        val digitsOnly = trimmed.filter { it.isDigit() }
        return if (trimmed.startsWith("+")) {
            "+$digitsOnly"
        } else if (digitsOnly.length in 10..11) {
            "+55$digitsOnly"
        } else if (digitsOnly.isNotEmpty()) {
            "+$digitsOnly"
        } else {
            ""
        }
    }

    fun isValidE164(phone: String): Boolean =
        Regex("^\\+[1-9][0-9]{7,14}$").matches(phone)

    fun sendSmsCode(
        activity: Activity,
        rawPhone: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken, normalizedPhone: String) -> Unit,
        onAutoVerified: (credential: PhoneAuthCredential, normalizedPhone: String) -> Unit,
        onError: (String) -> Unit
    ) {
        val normalized = normalizePhoneE164(rawPhone)
        if (!isValidE164(normalized)) {
            onError("Informe um número válido com código do país e DDD (ex.: +5511999990000).")
            return
        }

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                onAutoVerified(credential, normalized)
            }

            override fun onVerificationFailed(e: FirebaseException) {
                onError(mapPhoneAuthError(e))
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                onCodeSent(verificationId, token, normalized)
            }
        }

        val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
            .setPhoneNumber(normalized)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        if (resendToken != null) {
            builder.setForceResendingToken(resendToken)
        }

        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    }

    suspend fun verifySmsCodeAndLink(
        verificationId: String,
        smsCode: String
    ): Result<Unit> {
        val cleanCode = smsCode.trim()
        if (cleanCode.length != 6 || !cleanCode.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Digite o código de 6 dígitos enviado por SMS."))
        }
        val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
        return linkOrUpdatePhoneCredential(credential)
    }

    suspend fun linkOrUpdatePhoneCredential(credential: PhoneAuthCredential): Result<Unit> {
        return try {
            val user = Firebase.auth.currentUser
                ?: return Result.failure(IllegalStateException("Sessão expirada. Entre novamente com o Google."))

            val alreadyHasPhone = user.providerData.any { it.providerId == PhoneAuthProvider.PROVIDER_ID }
            if (alreadyHasPhone) {
                user.updatePhoneNumber(credential).await()
            } else {
                try {
                    user.linkWithCredential(credential).await()
                } catch (e: FirebaseAuthUserCollisionException) {
                    if (e.errorCode == "ERROR_PROVIDER_ALREADY_LINKED") {
                        user.updatePhoneNumber(credential).await()
                    } else {
                        throw e
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception(mapPhoneAuthError(e)))
        }
    }

    private fun mapPhoneAuthError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            e is FirebaseTooManyRequestsException ->
                "Muitas tentativas de SMS para este número. Aguarde alguns minutos e tente novamente."
            e is FirebaseAuthInvalidCredentialsException ->
                "Código SMS ou número de telefone inválido."
            e is FirebaseAuthUserCollisionException && e.errorCode == "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
                "Este número de telefone já está vinculado a outra conta."
            raw.contains("BILLING_NOT_ENABLED", ignoreCase = true) ->
                "O envio real de SMS exige ativar o faturamento (plano Blaze) no Console do Firebase ou usar um número de teste."
            raw.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ->
                "Provedor de Telefone desativado no Firebase ou região SMS bloqueada nas configurações."
            raw.contains("MISSING_CLIENT_IDENTIFIER", ignoreCase = true) ||
                raw.contains("SHA", ignoreCase = true) ->
                "Verifique o Play Integrity / SHA-256 do app no Console do Firebase."
            e is FirebaseAuthException ->
                e.localizedMessage ?: "Falha na verificação por SMS (${e.errorCode})."
            else -> e.localizedMessage ?: "Não foi possível verificar o número por SMS."
        }
    }
}
