package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.KeyboardType
import com.example.auth.PhoneAuthHelper
import com.example.auth.findActivity
import com.example.data.UserProfile
import com.example.notifications.RealtimeNotificationHelper
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatusPill
import com.example.ui.components.UserAvatar
import com.example.ui.theme.LocalCipherExtras
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ProfileSettingsScreen(
    profile: UserProfile?,
    themeMode: String,
    isBusy: Boolean,
    onChangeTheme: (String) -> Unit,
    onSavePhone: (String, Boolean) -> Unit,
    onSaveProfile: (displayName: String, username: String, bio: String, pushEnabled: Boolean, readReceipts: Boolean) -> Unit,
    onRotateKeys: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extras = LocalCipherExtras.current

    var displayName by remember(profile?.displayName) { mutableStateOf(profile?.displayName.orEmpty()) }
    var username by remember(profile?.username) { mutableStateOf(profile?.username.orEmpty()) }
    var bio by remember(profile?.bio) { mutableStateOf(profile?.bio.orEmpty()) }
    var phoneInput by remember(profile?.phoneNumber) { mutableStateOf(profile?.phoneNumber.orEmpty()) }

    val scope = rememberCoroutineScope()
    var showSmsDialog by remember { mutableStateOf(false) }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var normalizedPhone by remember { mutableStateOf("") }
    var enteredCode by remember { mutableStateOf("") }
    var isSendingSms by remember { mutableStateOf(false) }
    var isVerifyingCode by remember { mutableStateOf(false) }
    var smsError by remember { mutableStateOf<String?>(null) }
    var resendSeconds by remember { mutableIntStateOf(0) }
    var showRotateConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(showSmsDialog, resendSeconds) {
        if (showSmsDialog && resendSeconds > 0) {
            delay(1000L)
            resendSeconds--
        }
    }

    fun triggerSendSms(isResend: Boolean) {
        val activity = context.findActivity() ?: run {
            smsError = "Não foi possível iniciar o envio de SMS sem uma Activity ativa."
            return
        }
        smsError = null
        isSendingSms = true
        PhoneAuthHelper.sendSmsCode(
            activity = activity,
            rawPhone = phoneInput,
            resendToken = if (isResend) resendToken else null,
            onCodeSent = { vId, token, normalized ->
                isSendingSms = false
                verificationId = vId
                resendToken = token
                normalizedPhone = normalized
                phoneInput = normalized
                enteredCode = ""
                resendSeconds = 60
                showSmsDialog = true
            },
            onAutoVerified = { credential, normalized ->
                normalizedPhone = normalized
                phoneInput = normalized
                scope.launch {
                    PhoneAuthHelper.linkOrUpdatePhoneCredential(credential)
                        .onSuccess {
                            isSendingSms = false
                            showSmsDialog = false
                            onSavePhone(normalized, true)
                        }
                        .onFailure { err ->
                            isSendingSms = false
                            smsError = err.message ?: "Erro ao vincular número verificado."
                        }
                }
            },
            onError = { msg ->
                isSendingSms = false
                smsError = msg
            }
        )
    }

    var hasNotifPerm by remember {
        mutableStateOf(RealtimeNotificationHelper.hasNotificationPermission(context))
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { hasNotifPerm = it }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Perfil & Segurança",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (profile != null) {
            // Identity Header Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        UserAvatar(
                            name = profile.displayName,
                            colorHex = profile.avatarColorHex,
                            size = 64.dp,
                            verifiedBadge = profile.verifiedBadge
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleLarge)
                            Text(profile.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (profile.hasAdminAccess()) {
                                    StatusPill(
                                        text = "Administrador",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                StatusPill(
                                    text = if (profile.status == "active") "Conta ativa" else "Suspensa",
                                    containerColor = if (profile.status == "active") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    contentColor = if (profile.status == "active") MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Phone Registration & SMS Verification Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Telefone & SMS", style = MaterialTheme.typography.titleMedium)
                            }
                            StatusPill(
                                text = if (profile.phoneVerified) "Verificado" else "Pendente",
                                containerColor = if (profile.phoneVerified) MaterialTheme.colorScheme.primaryContainer else extras.warningContainer,
                                contentColor = if (profile.phoneVerified) MaterialTheme.colorScheme.onPrimaryContainer else extras.warning
                            )
                        }
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = {
                                phoneInput = it
                                smsError = null
                            },
                            label = { Text("Número com DDD (E.164)") },
                            placeholder = { Text("+5511999990000") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("phone_number_input")
                        )
                        Text(
                            "Enviaremos um código real de 6 dígitos por SMS via Firebase Phone Auth para vincular este número à sua conta Google.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!smsError.isNullOrBlank() && !showSmsDialog) {
                            Text(
                                text = smsError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { triggerSendSms(isResend = false) },
                                enabled = phoneInput.trim().length >= 8 && !isBusy && !isSendingSms,
                                modifier = Modifier.weight(1f).testTag("verify_phone_sms_btn")
                            ) {
                                if (isSendingSms) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text("Enviar SMS")
                                }
                            }
                            OutlinedButton(
                                onClick = { onSavePhone(PhoneAuthHelper.normalizePhoneE164(phoneInput), false) },
                                enabled = phoneInput.trim().length >= 8 && !isBusy && !isSendingSms,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Salvar")
                            }
                        }
                    }
                }
            }

            // Profile Edit Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionTitle("Dados públicos")
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Nome") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("profile_name_input")
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("@usuario") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("profile_username_input")
                        )
                        OutlinedTextField(
                            value = bio,
                            onValueChange = { bio = it },
                            label = { Text("Recado") },
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth().testTag("profile_bio_input")
                        )
                        Button(
                            onClick = {
                                onSaveProfile(
                                    displayName,
                                    username,
                                    bio,
                                    profile.pushEnabled,
                                    profile.readReceiptsEnabled
                                )
                            },
                            enabled = !isBusy && displayName.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("save_profile_btn")
                        ) {
                            Text("Salvar perfil")
                        }
                    }
                }
            }

            // E2EE Key Management
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Chaves de Criptografia", style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Impressão digital SHA-256", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(profile.safetyFingerprint, style = MaterialTheme.typography.titleSmall, fontFamily = com.example.ui.theme.JetBrainsMonoFamily)
                                Text("RSA-2048 OAEP + AES-256-GCM (Android Keystore)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        OutlinedButton(
                            onClick = { showRotateConfirm = true },
                            modifier = Modifier.fillMaxWidth().testTag("rotate_keys_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Rotacionar par de chaves")
                        }
                    }
                }
            }

            // Notifications & Privacy
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Notificações e Privacidade", style = MaterialTheme.typography.titleMedium)
                        }
                        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(
                                onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Conceder permissão de notificações")
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Alertas de novas mensagens", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = profile.pushEnabled,
                                onCheckedChange = {
                                    onSaveProfile(displayName, username, bio, it, profile.readReceiptsEnabled)
                                }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Confirmação de leitura", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = profile.readReceiptsEnabled,
                                onCheckedChange = {
                                    onSaveProfile(displayName, username, bio, profile.pushEnabled, it)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Theme Selector
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle("Aparência")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "Sistema", "light" to "Claro", "dark" to "Escuro").forEach { (key, label) ->
                            FilterChip(
                                selected = themeMode == key,
                                onClick = { onChangeTheme(key) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("theme_chip_$key")
                            )
                        }
                    }
                }
            }
        }

        // Sign Out
        item {
            Button(
                onClick = onSignOut,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Sair da conta")
            }
            Spacer(Modifier.height(84.dp))
        }
    }

    if (showSmsDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isVerifyingCode) {
                    showSmsDialog = false
                    smsError = null
                }
            },
            icon = { Icon(Icons.Filled.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Digite o código SMS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enviamos um SMS de verificação para $normalizedPhone. Insira o código de 6 dígitos recebido:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = enteredCode,
                        onValueChange = {
                            enteredCode = it.filter { ch -> ch.isDigit() }.take(6)
                            smsError = null
                        },
                        label = { Text("Código de 6 dígitos") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("sms_code_input")
                    )
                    if (!smsError.isNullOrBlank()) {
                        Text(
                            text = smsError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    TextButton(
                        onClick = { triggerSendSms(isResend = true) },
                        enabled = resendSeconds == 0 && !isSendingSms && !isVerifyingCode,
                        modifier = Modifier.testTag("resend_sms_btn")
                    ) {
                        Text(
                            if (resendSeconds > 0) "Reenviar SMS em ${resendSeconds}s"
                            else "Reenviar código SMS"
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val vId = verificationId ?: return@Button
                        isVerifyingCode = true
                        smsError = null
                        scope.launch {
                            PhoneAuthHelper.verifySmsCodeAndLink(vId, enteredCode)
                                .onSuccess {
                                    isVerifyingCode = false
                                    showSmsDialog = false
                                    onSavePhone(normalizedPhone, true)
                                }
                                .onFailure { err ->
                                    isVerifyingCode = false
                                    smsError = err.message ?: "Código inválido."
                                }
                        }
                    },
                    enabled = enteredCode.length == 6 && !isVerifyingCode,
                    modifier = Modifier.testTag("confirm_sms_code_btn")
                ) {
                    if (isVerifyingCode) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Confirmar")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSmsDialog = false
                        smsError = null
                    },
                    enabled = !isVerifyingCode
                ) { Text("Cancelar") }
            }
        )
    }

    if (showRotateConfirm) {
        AlertDialog(
            onDismissRequest = { showRotateConfirm = false },
            icon = { Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Rotacionar chave RSA-2048?") },
            text = {
                Text(
                    "Mensagens antigas cifradas com sua chave anterior deixarão de ser decifradas neste dispositivo. Novas conversas usarão a nova chave imediatamente.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRotateConfirm = false
                    onRotateKeys()
                }) { Text("Rotacionar agora") }
            },
            dismissButton = {
                TextButton(onClick = { showRotateConfirm = false }) { Text("Cancelar") }
            }
        )
    }
}
