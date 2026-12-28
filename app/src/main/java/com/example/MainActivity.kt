package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutWithCleanup
import com.example.crypto.E2EECryptoManager
import com.example.data.ChatRepository
import com.example.data.PreferencesManager
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.notifications.RealtimeNotificationHelper
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BackupScreen
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.ConversationsScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.theme.CifraChatTheme
import com.example.viewmodel.AdminViewModel
import com.example.viewmodel.ChatViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class MainTab(
    val route: String,
    val labelRes: Int,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector
) {
    CHATS("chats", R.string.nav_chats, Icons.Filled.Chat, Icons.Outlined.ChatBubbleOutline),
    CONTACTS("contacts", R.string.nav_contacts, Icons.Filled.People, Icons.Outlined.PeopleOutline),
    BACKUP("backup", R.string.nav_backup, Icons.Filled.CloudUpload, Icons.Outlined.CloudUpload),
    ADMIN("admin", R.string.nav_admin, Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Person, Icons.Outlined.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RealtimeNotificationHelper.ensureChannel(this)

        setContent {
            val context = LocalContext.current
            val prefs = remember { PreferencesManager(context) }
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle(initialValue = "system")
            val isDark = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            val scope = rememberCoroutineScope()

            CifraChatTheme(darkTheme = isDark) {
                CifraChatAppRoot(
                    themeMode = themeMode,
                    onChangeTheme = { mode ->
                        scope.launch { prefs.setThemeMode(mode) }
                    }
                )
            }
        }
    }
}

@Composable
private fun CifraChatAppRoot(
    themeMode: String,
    onChangeTheme: (String) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedShell(
                currentUserId = user.uid,
                themeMode = themeMode,
                onChangeTheme = onChangeTheme
            )
        }
    }
}

@Composable
private fun AuthenticatedShell(
    currentUserId: String,
    themeMode: String,
    onChangeTheme: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val chatViewModel: ChatViewModel = viewModel(
        key = "chat_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val crypto = E2EECryptoManager(app.applicationContext)
                ChatViewModel(ChatRepository(db, crypto), currentUserId, app.applicationContext)
            }
        }
    )

    val profileState by chatViewModel.profileState.collectAsStateWithLifecycle()
    val conversationsState by chatViewModel.conversationsState.collectAsStateWithLifecycle()
    val publicChannelsState by chatViewModel.publicChannelsState.collectAsStateWithLifecycle()
    val directoryState by chatViewModel.directoryState.collectAsStateWithLifecycle()
    val activeConvId by chatViewModel.activeConversationId.collectAsStateWithLifecycle()
    val activeMessagesState by chatViewModel.activeMessagesState.collectAsStateWithLifecycle()
    val backupsState by chatViewModel.backupsState.collectAsStateWithLifecycle()
    val systemConfig by chatViewModel.systemConfigState.collectAsStateWithLifecycle()
    val isBusy by chatViewModel.isBusy.collectAsStateWithLifecycle()

    LaunchedEffect(chatViewModel) {
        chatViewModel.snackbarEvents.collectLatest { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val currentProfile: UserProfile? = (profileState as? UiState.Success)?.data
    val isAdmin = currentProfile?.hasAdminAccess() == true ||
        Firebase.auth.currentUser?.email.equals(UserProfile.ADMIN_BOOTSTRAP_EMAIL, ignoreCase = true)

    var currentTab by remember { mutableStateOf(MainTab.CHATS) }

    val visibleTabs = remember(isAdmin) {
        if (isAdmin) {
            listOf(MainTab.CHATS, MainTab.CONTACTS, MainTab.BACKUP, MainTab.ADMIN, MainTab.SETTINGS)
        } else {
            listOf(MainTab.CHATS, MainTab.CONTACTS, MainTab.BACKUP, MainTab.SETTINGS)
        }
    }

    // Map of userId -> inline avatarBase64 for rendering peer photos across chats
    val avatarsByUid = remember(directoryState) {
        (directoryState as? UiState.Success)?.data
            ?.associate { it.userId to it.avatarBase64 }
            .orEmpty()
    }

    // Active conversation full-screen E2EE chat view
    val allConversations = (conversationsState as? UiState.Success)?.data.orEmpty()
    val activeConversation = allConversations.firstOrNull { it.id == activeConvId }

    if (activeConversation != null && currentProfile != null) {
        val peerAvatar = activeConversation.peerUidFor(currentUserId)?.let { avatarsByUid[it] }.orEmpty()
        ChatRoomScreen(
            conversation = activeConversation,
            allConversations = allConversations,
            currentUser = currentProfile,
            messagesState = activeMessagesState,
            crypto = chatViewModel.repository.crypto,
            isSending = isBusy,
            peerAvatarBase64 = peerAvatar,
            onBack = { chatViewModel.selectConversation(null) },
            onSendMessage = { text, attachment, replyToId, replyToSender, audioSec, sticker, pollDraft ->
                chatViewModel.sendMessage(
                    conversation = activeConversation,
                    text = text,
                    attachment = attachment,
                    replyToId = replyToId,
                    replyToSender = replyToSender,
                    audioDurationSec = audioSec,
                    stickerEmoji = sticker,
                    pollDraft = pollDraft
                )
            },
            onEditMessage = { msg, newText ->
                chatViewModel.editMessage(activeConversation, msg, newText)
            },
            onDeleteMessage = { msgId ->
                chatViewModel.deleteMessage(activeConversation.id, msgId)
            },
            onToggleReaction = { msg, emoji ->
                chatViewModel.toggleReaction(activeConversation.id, msg, emoji)
            },
            onVotePoll = { msg, idx ->
                chatViewModel.votePoll(activeConversation.id, msg, idx)
            },
            onPinMessage = { msgId, label ->
                chatViewModel.pinMessage(activeConversation.id, msgId, label)
            },
            onUnpinMessage = {
                chatViewModel.unpinMessage(activeConversation.id)
            },
            onTogglePinChat = { chatViewModel.togglePinChat(activeConversation) },
            onToggleMuteChat = { chatViewModel.toggleMuteChat(activeConversation) },
            onToggleArchiveChat = { chatViewModel.toggleArchiveChat(activeConversation) },
            onSetAutoDeleteSeconds = { sec ->
                chatViewModel.setAutoDeleteSeconds(activeConversation.id, sec)
            },
            onTyping = { typing -> chatViewModel.setTyping(activeConversation, typing) },
            onForwardMessage = { target, text, sender ->
                chatViewModel.forwardMessage(target, text, sender)
            },
            onMarkRead = { msg -> chatViewModel.markRead(activeConversation.id, msg) },
            onReportMessage = { msg, reason ->
                chatViewModel.reportMessage(activeConversation.id, msg, reason)
            },
            onNotify = { msg -> chatViewModel.emitMessage(msg) }
        )
        return
    }

    if (currentTab != MainTab.CHATS) {
        BackHandler { currentTab = MainTab.CHATS }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            floatingActionButton = {
                if (currentTab == MainTab.CHATS) {
                    FloatingActionButton(
                        onClick = { currentTab = MainTab.CONTACTS },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_new_chat")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddComment,
                            contentDescription = stringResource(R.string.cd_new_chat)
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        visibleTabs.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.activeIcon else tab.inactiveIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        visibleTabs.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.activeIcon else tab.inactiveIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        MainTab.CHATS -> ConversationsScreen(
                            currentUserId = currentUserId,
                            conversationsState = conversationsState,
                            publicChannelsState = publicChannelsState,
                            avatarsByUid = avatarsByUid,
                            onOpenConversation = { conv -> chatViewModel.selectConversation(conv.id) },
                            onOpenSavedMessages = { chatViewModel.openSavedMessages() },
                            onCreateChannel = { title, handle, desc ->
                                chatViewModel.createChannel(title, handle, desc)
                            },
                            onJoinChannel = { channel -> chatViewModel.joinChannel(channel) },
                            onTogglePin = { conv -> chatViewModel.togglePinChat(conv) },
                            onToggleMute = { conv -> chatViewModel.toggleMuteChat(conv) },
                            onToggleArchive = { conv -> chatViewModel.toggleArchiveChat(conv) },
                            onGoToContacts = { currentTab = MainTab.CONTACTS }
                        )

                        MainTab.CONTACTS -> ContactsScreen(
                            currentUserId = currentUserId,
                            directoryState = directoryState,
                            onStartDirectChat = { peer ->
                                chatViewModel.startDirectChat(peer) { _ ->
                                    currentTab = MainTab.CHATS
                                }
                            },
                            onCreateGroup = { title, peers ->
                                chatViewModel.createGroupChat(title, peers) { _ ->
                                    currentTab = MainTab.CHATS
                                }
                            },
                            onCreateChannel = { title, handle, desc ->
                                chatViewModel.createChannel(title, handle, desc) { _ ->
                                    currentTab = MainTab.CHATS
                                }
                            },
                            onOpenSavedMessages = {
                                chatViewModel.openSavedMessages { _ ->
                                    currentTab = MainTab.CHATS
                                }
                            }
                        )

                        MainTab.BACKUP -> BackupScreen(
                            profile = currentProfile,
                            backupsState = backupsState,
                            crypto = chatViewModel.repository.crypto,
                            isBusy = isBusy,
                            onCreateBackup = { passphrase, includeMedia, onReady ->
                                chatViewModel.createEncryptedBackup(passphrase, includeMedia, onReady)
                            },
                            onSavePreferences = { auto, freq, media, wifi ->
                                val p = currentProfile ?: return@BackupScreen
                                chatViewModel.saveProfilePreferences(
                                    displayName = p.displayName,
                                    username = p.username,
                                    bio = p.bio,
                                    pushEnabled = p.pushEnabled,
                                    readReceiptsEnabled = p.readReceiptsEnabled,
                                    autoBackupEnabled = auto,
                                    backupFrequency = freq,
                                    backupIncludeMedia = media,
                                    backupWifiOnly = wifi
                                )
                            },
                            onDeleteBackup = { id -> chatViewModel.deleteBackup(id) },
                            onNotify = { msg -> chatViewModel.emitMessage(msg) }
                        )

                        MainTab.ADMIN -> {
                            if (isAdmin && currentProfile != null) {
                                val adminViewModel: AdminViewModel = viewModel(
                                    key = "admin_$currentUserId",
                                    factory = viewModelFactory {
                                        initializer {
                                            AdminViewModel(chatViewModel.repository, currentUserId)
                                        }
                                    }
                                )
                                val usersState by adminViewModel.usersState.collectAsStateWithLifecycle()
                                val allConvsState by adminViewModel.conversationsState.collectAsStateWithLifecycle()
                                val reportsState by adminViewModel.reportsState.collectAsStateWithLifecycle()
                                val auditState by adminViewModel.auditLogsState.collectAsStateWithLifecycle()
                                val selectedConvId by adminViewModel.selectedConvId.collectAsStateWithLifecycle()
                                val selectedConvMsgs by adminViewModel.selectedConvMessages.collectAsStateWithLifecycle()

                                LaunchedEffect(adminViewModel) {
                                    adminViewModel.events.collectLatest { msg ->
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }

                                AdminPanelScreen(
                                    adminProfile = currentProfile,
                                    usersState = usersState,
                                    conversationsState = allConvsState,
                                    reportsState = reportsState,
                                    auditLogsState = auditState,
                                    systemConfig = systemConfig,
                                    selectedConvId = selectedConvId,
                                    selectedConvMessages = selectedConvMsgs,
                                    onInspectConversation = { adminViewModel.inspectConversation(it) },
                                    onClearInspection = { adminViewModel.clearInspection() },
                                    onToggleSuspend = { adminViewModel.toggleUserSuspension(currentProfile, it) },
                                    onToggleVerified = { adminViewModel.toggleVerifiedBadge(currentProfile, it) },
                                    onModerateMessage = { cid, mid, st -> adminViewModel.moderateMessage(currentProfile, cid, mid, st) },
                                    onDeleteMessage = { cid, mid -> adminViewModel.deleteMessage(currentProfile, cid, mid) },
                                    onResolveReport = { rid, st, note -> adminViewModel.resolveReport(currentProfile, rid, st, note) },
                                    onSaveSystemConfig = { cfg -> adminViewModel.updateSystemConfig(currentProfile, cfg) }
                                )
                            } else {
                                currentTab = MainTab.CHATS
                            }
                        }

                        MainTab.SETTINGS -> ProfileSettingsScreen(
                            profile = currentProfile,
                            themeMode = themeMode,
                            isBusy = isBusy,
                            onChangeTheme = onChangeTheme,
                            onSaveProfile = { name, handle, bio, push, read ->
                                val p = currentProfile ?: return@ProfileSettingsScreen
                                chatViewModel.saveProfilePreferences(
                                    displayName = name,
                                    username = handle,
                                    bio = bio,
                                    pushEnabled = push,
                                    readReceiptsEnabled = read,
                                    autoBackupEnabled = p.autoBackupEnabled,
                                    backupFrequency = p.backupFrequency,
                                    backupIncludeMedia = p.backupIncludeMedia,
                                    backupWifiOnly = p.backupWifiOnly
                                )
                            },
                            onUpdateAvatar = { avatarBase64 -> chatViewModel.updateProfilePhoto(avatarBase64) },
                            onRotateKeys = { chatViewModel.rotateMyKeys() },
                            onSignOut = {
                                signOutWithCleanup(credentialManager, scope)
                            }
                        )
                    }
                }
            }
        }
    }
}
