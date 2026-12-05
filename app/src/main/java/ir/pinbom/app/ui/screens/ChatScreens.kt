package ir.pinbom.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import ir.pinbom.app.R
import ir.pinbom.app.data.SessionManager
import ir.pinbom.app.data.chat.CHAT_SEND_FAILED
import ir.pinbom.app.data.chat.ChatConversation
import ir.pinbom.app.data.chat.ChatMessage
import ir.pinbom.app.data.remote.Pin
import ir.pinbom.app.data.remote.SearchUser
import ir.pinbom.app.ui.ChatConversationViewModel
import ir.pinbom.app.ui.ChatInboxViewModel
import ir.pinbom.app.ui.ChatPinPickerViewModel
import ir.pinbom.app.ui.components.ActionToastHost
import ir.pinbom.app.ui.components.Avatar
import ir.pinbom.app.ui.components.CHAT_BODY_LIMIT
import ir.pinbom.app.ui.components.ChatEmojiPalette
import ir.pinbom.app.ui.components.EmptyState
import ir.pinbom.app.ui.components.IconCircleButton
import ir.pinbom.app.ui.components.PillButtonSize
import ir.pinbom.app.ui.components.PinBomBottomSheet
import ir.pinbom.app.ui.components.rememberImagePicker
import ir.pinbom.app.ui.components.PinBomDialog
import ir.pinbom.app.ui.components.PinBomDialogContent
import ir.pinbom.app.ui.components.PinBomSearchBar
import ir.pinbom.app.ui.components.PinBomTextField
import ir.pinbom.app.ui.components.PinImage
import ir.pinbom.app.ui.components.PrimaryPillButton
import ir.pinbom.app.ui.components.SecondaryPillButton
import ir.pinbom.app.ui.components.SheetHeader
import ir.pinbom.app.ui.components.icons.ChatIcons
import ir.pinbom.app.ui.components.icons.PinBomIcons
import ir.pinbom.app.ui.components.imageUrl
import ir.pinbom.app.ui.components.rememberPinBomToastState
import ir.pinbom.app.ui.nav.Routes
import ir.pinbom.app.ui.theme.Dimens
import ir.pinbom.app.ui.theme.Localizer
import ir.pinbom.app.ui.theme.PinBomShape
import ir.pinbom.app.ui.theme.PinBomText
import ir.pinbom.app.ui.theme.PinBomTheme
import ir.pinbom.app.ui.theme.pinbomClick
import ir.pinbom.app.ui.theme.reduceMotion
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · chat screens
 *
 *  This file holds the two screens (inbox, conversation). The pieces live next to
 *  it: ChatBubbles (messages), ChatComposer (input, voice), ChatEmojiPanel,
 *  ChatVoice (player + recorder) and ChatTimeline (pure logic). Icons are in
 *  ui/components/icons/ChatIcons.kt. Run time-sensitive work off composition:
 *  the list is a reverseLayout LazyColumn, rows are skippable, and nothing here
 *  uses shadow().
 * ──────────────────────────────────────────────────────────────────────────── */

@Composable
fun ChatInboxScreen(
    nav: NavHostController,
    session: SessionManager,
    initialUserId: Long = 0L,
    forwardedPinId: Long = 0L,
    vm: ChatInboxViewModel = hiltViewModel(),
) {
    val items by vm.items.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var searchOpen by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var searchFailed by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()


    // Tie sockets to the visible screen, not merely to the composable's lifetime.
    // Android may keep a destination composed while the app is backgrounded.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.onForeground()
            vm.load()
            vm.startRealtime()
            try {
                awaitCancellation()
            } finally {
                vm.stopRealtime()
            }
        }
    }
    LaunchedEffect(search) {
        delay(320)
        if (search.isBlank()) {
            searchFailed = false
            searching = false
            return@LaunchedEffect
        }
        searching = true
        searchFailed = !vm.searchNow(search)
        searching = false
    }
    LaunchedEffect(initialUserId, forwardedPinId) {
        if (initialUserId > 0L) {
            runCatching { vm.openDirect(initialUserId) }
                .onSuccess { id ->
                    if (forwardedPinId > 0L) runCatching { vm.forward(id, forwardedPinId) }
                    nav.navigate(Routes.chat(id)) { launchSingleTop = true }
                }
        }
    }

    val openChat: (String) -> Unit = remember(nav, forwardedPinId) {
        { id ->
            if (forwardedPinId > 0L) scope.launch { runCatching { vm.forward(id, forwardedPinId) } }
            nav.navigate(Routes.chat(id)) { launchSingleTop = true }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            /* Header: back, title, search toggle. The inbox is a pushed screen
             * inside the root Scaffold, so the status bar is already clear. */
            Row(
                Modifier.fillMaxWidth().heightIn(min = 70.dp).padding(horizontal = Dimens.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconCircleButton(
                    icon = PinBomIcons.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = { nav.popBackStack() },
                    containerColor = PinBomTheme.colors.surfaceGrey,
                )
                Spacer(Modifier.width(Dimens.sm))
                Column(Modifier.weight(1f).widthIn(min = 0.dp)) {
                    Text(
                        text = stringResource(R.string.chat_messages),
                        style = PinBomText.titleLarge,
                        color = PinBomTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.chat_subtitle),
                        style = PinBomText.caption,
                        color = PinBomTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (loading) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(Dimens.xs))
                }
                IconCircleButton(
                    icon = if (searchOpen) PinBomIcons.Close else PinBomIcons.Search,
                    contentDescription = stringResource(R.string.chat_search),
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) search = ""
                    },
                    containerColor = PinBomTheme.colors.surfaceGrey,
                )
            }

            if (forwardedPinId > 0L) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.screen, vertical = Dimens.xs)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PinBomTheme.colors.primary.copy(alpha = 0.10f))
                        .padding(horizontal = Dimens.md, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(PinBomIcons.PushPin, contentDescription = null, tint = PinBomTheme.colors.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(Dimens.sm))
                    Text(
                        text = stringResource(R.string.chat_forward_picker_subtitle),
                        style = PinBomText.caption,
                        color = PinBomTheme.colors.primary,
                        maxLines = 2,
                    )
                }
            }

            AnimatedVisibility(visible = searchOpen) {
                PinBomSearchBar(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.padding(horizontal = Dimens.screen, vertical = Dimens.xs),
                    placeholder = stringResource(R.string.chat_search),
                    autoFocus = true,
                )
            }

            if (searchFailed) {
                Text(
                    text = stringResource(R.string.chat_search_failed),
                    style = PinBomText.caption,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screen, vertical = Dimens.xs),
                )
            }
            if (error.isNotBlank() && items.isEmpty() && !loading) {
                Text(
                    text = stringResource(R.string.chat_error),
                    style = PinBomText.caption,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screen, vertical = Dimens.xs),
                )
            }

            when {
                items.isEmpty() && loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }

                items.isEmpty() && search.isNotBlank() && people.isEmpty() && !searching -> Box(
                    Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = stringResource(R.string.chat_no_people),
                        description = stringResource(R.string.chat_start_hint),
                        icon = PinBomIcons.Search,
                        compact = true,
                    )
                }

                items.isEmpty() && search.isBlank() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    EmptyState(
                        title = stringResource(R.string.chat_no_conversations),
                        description = stringResource(R.string.chat_start_hint),
                        icon = PinBomIcons.ChatBubble,
                        actionLabel = stringResource(R.string.chat_search),
                        onAction = { searchOpen = true },
                        compact = true,
                    )
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = Dimens.sm, end = Dimens.sm, top = Dimens.xxs, bottom = Dimens.huge),
                    verticalArrangement = Arrangement.spacedBy(Dimens.xxs),
                ) {
                    if (search.isNotBlank()) {
                        item(key = "people-header", contentType = "header") {
                            Text(
                                text = stringResource(R.string.chat_people),
                                style = PinBomText.caption,
                                color = PinBomTheme.colors.textSecondary,
                                modifier = Modifier.padding(start = Dimens.md, top = Dimens.md, bottom = Dimens.xs),
                            )
                        }
                        if (people.isEmpty()) {
                            if (!searching) {
                                item(key = "people-empty", contentType = "header") {
                                    Text(
                                        text = stringResource(R.string.chat_no_people),
                                        style = PinBomText.caption,
                                        color = PinBomTheme.colors.textTertiary,
                                        modifier = Modifier.padding(horizontal = Dimens.md, vertical = Dimens.sm),
                                    )
                                }
                            }
                        } else {
                            items(people, key = { "person-${it.id}" }, contentType = { "person" }) { person ->
                                PersonRow(
                                    person = person,
                                    baseUrl = session.baseUrl,
                                    onClick = {
                                        scope.launch {
                                            runCatching { vm.openDirect(person.id) }
                                                .onSuccess { id -> openChat(id) }
                                                .onFailure { vm.load() }
                                        }
                                    },
                                )
                            }
                        }
                        if (items.isNotEmpty()) {
                            item(key = "conversations-header", contentType = "header") {
                                Text(
                                    text = stringResource(R.string.chat_conversations),
                                    style = PinBomText.caption,
                                    color = PinBomTheme.colors.textSecondary,
                                    modifier = Modifier.padding(start = Dimens.md, top = Dimens.lg, bottom = Dimens.xs),
                                )
                            }
                        }
                    }
                    items(items, key = { it.id }, contentType = { "conversation" }) { conversation ->
                        ConversationRow(
                            conversation = conversation,
                            baseUrl = session.baseUrl,
                            onClick = { openChat(conversation.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(person: SearchUser, baseUrl: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .pinbomClick(onClick = onClick, pressedScale = 0.99f, role = Role.Button)
            .padding(horizontal = Dimens.md, vertical = Dimens.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(person.display_name.ifBlank { person.username }, url = person.avatar_url, baseUrl = baseUrl, size = 42.dp)
        Spacer(Modifier.width(Dimens.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = person.display_name.ifBlank { person.username },
                style = PinBomText.pinTitle,
                color = PinBomTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${person.username}",
                style = PinBomText.caption,
                color = PinBomTheme.colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(R.string.chat_send_message),
            style = PinBomText.caption,
            color = PinBomTheme.colors.primary,
        )
    }
}

@Composable
private fun ConversationRow(conversation: ChatConversation, baseUrl: String, onClick: () -> Unit) {
    val colors = PinBomTheme.colors
    val name = conversation.peer.display_name.ifBlank {
        conversation.peer.username.ifBlank { conversation.title }
    }
    val defaultName = stringResource(R.string.chat_default_name)
    val rawPreview = conversation.last_message.ifBlank { stringResource(R.string.chat_start_conversation) }
    /* The API prefixes system-generated previews with emoji. Those are UI markers,
     * not user-authored emoji, so draw the matching vector glyph and keep the text.
     * Actual emoji written by a person are left untouched. */
    val normalizedPreview = rawPreview.trimStart()
    val voiceCandidate = listOf("🎙️", "🎙", "🎤").firstOrNull { normalizedPreview.startsWith(it) }
    val voiceLabel = voiceCandidate?.let { normalizedPreview.removePrefix(it).trimStart() }.orEmpty()
    val voiceMarker = voiceCandidate?.takeIf {
        voiceLabel.startsWith("پیام صوتی") || voiceLabel.startsWith("Voice message", ignoreCase = true)
    }
    val pinCandidate = if (voiceMarker == null && normalizedPreview.startsWith("📌")) "📌" else null
    val pinLabel = pinCandidate?.let { normalizedPreview.removePrefix(it).trimStart() }.orEmpty()
    val pinMarker = pinCandidate?.takeIf {
        pinLabel.startsWith("پین ارسال شد") ||
            pinLabel.startsWith("پین فوروارد شده") ||
            pinLabel.startsWith("Forwarded pin", ignoreCase = true) ||
            pinLabel.startsWith("Pin forwarded", ignoreCase = true)
    }
    val previewIcon = when {
        voiceMarker != null -> ChatIcons.Mic
        pinMarker != null -> PinBomIcons.PushPin
        else -> null
    }
    val preview = when {
        voiceMarker != null -> normalizedPreview.removePrefix(voiceMarker).trimStart()
        pinMarker != null -> normalizedPreview.removePrefix(pinMarker).trimStart()
        else -> rawPreview
    }
    val unread = conversation.unread_count > 0

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .pinbomClick(onClick = onClick, pressedScale = 0.99f, role = Role.Button)
            .padding(horizontal = Dimens.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, url = conversation.peer.avatar_url, baseUrl = baseUrl, size = 48.dp)
        Spacer(Modifier.width(Dimens.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = name.ifBlank { defaultName },
                style = PinBomText.pinTitle,
                color = colors.textPrimary,
                fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (previewIcon != null) {
                    Icon(
                        imageVector = previewIcon,
                        contentDescription = null,
                        tint = if (unread) colors.textPrimary else colors.textSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = preview,
                    modifier = Modifier.weight(1f),
                    style = PinBomText.bodySmall,
                    color = if (unread) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(Dimens.sm))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = rememberConversationStamp(conversation.last_message_at),
                style = PinBomText.micro,
                color = if (unread) colors.primary else colors.textTertiary,
            )
            Spacer(Modifier.height(Dimens.xs))
            if (unread) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(colors.primary)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = Localizer.number(conversation.unread_count.coerceAtMost(99)),
                        style = PinBomText.micro,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            } else {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}


/** Today shows the clock; anything older shows its date, like every messenger inbox. */
@Composable
private fun rememberConversationStamp(value: String): String {
    val persian = Localizer.isPersian
    return remember(value, persian) {
        val day = chatDayKey(value)
        val today = chatDayKey(chatNowIso())
        if (day.isBlank() || day == today) {
            chatLocalizedClock(chatClockOf(value), persian)
        } else {
            chatDayDate(day, if (persian) java.util.Locale("fa", "IR") else java.util.Locale.ENGLISH)
        }
    }
}


/* ── Conversation ─────────────────────────────────────────────────────────── */

@Composable
fun ChatConversationScreen(
    nav: NavHostController,
    conversationId: String,
    session: SessionManager,
    vm: ChatConversationViewModel = hiltViewModel(),
) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    val typing by vm.typing.collectAsStateWithLifecycle()
    val peerFromServer by vm.peer.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val loadingOlder by vm.loadingOlder.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val replyTarget by vm.replyTo.collectAsStateWithLifecycle()

    val colors = PinBomTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val toast = rememberPinBomToastState()
    val reduce = reduceMotion()
    val voice = rememberChatVoiceController()
    val recorder = remember(context) { ChatVoiceRecorder(context.applicationContext) }

    var draft by remember(conversationId) { mutableStateOf(ChatDraftStore.get(conversationId)) }
    var actionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var editingTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var editingText by remember { mutableStateOf("") }
    var pinPickerOpen by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var highlightedId by remember { mutableStateOf<String?>(null) }
    var unseen by remember(conversationId) { mutableIntStateOf(0) }

    /* The day of the topmost visible row, shown as a chip while scrolling. */
    var floatingDay by remember { mutableStateOf<String?>(null) }
    var showFloatingDay by remember { mutableStateOf(false) }
    val scrolling = listState.isScrollInProgress

    /* ── Voice capture ── */
    var recording by remember { mutableStateOf(false) }
    var latched by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableStateOf(0L) }
    var levels by remember { mutableStateOf<List<Float>>(emptyList()) }

    /* ── Emoji panel ──
     * The panel takes exactly the keyboard's height, and while the keyboard
     * animates the panel shrinks by the same amount, so the list above never moves
     * when you switch between them (see ChatEmojiPanelHost). */
    val ime = WindowInsets.ime
    val emojiPrefs = remember(context) { context.getSharedPreferences("pinbom_chat_emoji", android.content.Context.MODE_PRIVATE) }
    var panelWanted by remember { mutableStateOf(false) }
    var panelMounted by remember { mutableStateOf(false) }
    var panelPx by remember {
        mutableIntStateOf(emojiPrefs.getInt("ime_px", 0).takeIf { it > 0 } ?: with(density) { 300.dp.roundToPx() })
    }

    val peer = peerFromServer ?: remember(messages, session.username) {
        messages.firstOrNull { !it.sender.username.equals(session.username, ignoreCase = true) }?.sender
    }
    val peerTitle = peer?.let { it.display_name.ifBlank { it.username } }
        .orEmpty().ifBlank { stringResource(R.string.chat_open_conversation) }
    val peerUsername = peer?.username.orEmpty()
    val openProfileLabel = stringResource(R.string.chat_open_profile)
    val openPeerProfile: () -> Unit = {
        if (peerUsername.isNotBlank()) nav.navigate(Routes.profile(peerUsername))
    }

    val wallpaper = rememberChatWallpaper()
    var wallpaperSheet by remember { mutableStateOf(false) }
    val wallpaperSaved = stringResource(R.string.chat_wallpaper_saved)
    val wallpaperFailed = stringResource(R.string.chat_wallpaper_failed)
    val pickWallpaper = rememberImagePicker { uri ->
        if (uri != null) {
            scope.launch {
                toast.show(if (wallpaper.set(uri)) wallpaperSaved else wallpaperFailed)
            }
        }
    }

    val visibleMessages = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) messages else messages.filter { it.body.contains(searchQuery, ignoreCase = true) }
    }
    val timeline = remember(visibleMessages) { chatTimeline(visibleMessages) }
    /* Newest first: the list is drawn with reverseLayout, so the bottom of the chat
     * is index 0. That is what keeps the view glued to the newest message when the
     * keyboard opens or an image above it finishes loading. */
    val rows = remember(timeline) { timeline.asReversed() }

    val atBottom by remember { derivedStateOf { listState.firstVisibleItemIndex <= 1 } }
    val atBottomNow by rememberUpdatedState(atBottom)

    fun isMine(message: ChatMessage) = message.sender.username.isNotBlank() &&
        message.sender.username.equals(session.username, ignoreCase = true)

    // Re-open realtime on every foreground return, then reconcile from REST.
    // Stopping while backgrounded avoids a stale half-open socket and long backoff.
    LaunchedEffect(lifecycleOwner, conversationId) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.onForeground()
            vm.startRealtime(conversationId)
            vm.refresh(conversationId)
            try {
                awaitCancellation()
            } finally {
                vm.stopRealtime()
            }
        }
    }
    DisposableEffect(Unit) { onDispose { recorder.cancel() } }
    DisposableEffect(conversationId) { onDispose { ChatDraftStore.put(conversationId, draft) } }

    /* A new newest message: follow it when the reader is at the bottom or wrote it;
     * otherwise count it on the jump button. */
    val newest = messages.lastOrNull()
    val newestKey = newest?.let { it.client_message_id.ifBlank { it.id } }
    var seenFirst by remember(conversationId) { mutableStateOf(false) }
    LaunchedEffect(newestKey) {
        if (newest == null) return@LaunchedEffect
        if (!seenFirst) {
            seenFirst = true
            return@LaunchedEffect
        }
        if (isMine(newest) || atBottomNow) {
            if (reduce) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        } else {
            unseen += 1
        }
    }
    LaunchedEffect(atBottom) { if (atBottom) unseen = 0 }

    /* Older history: when the oldest loaded rows scroll into view. With reverseLayout
     * the scroll position is anchored to the newest end, so a prepend needs no fix-up. */
    LaunchedEffect(conversationId, listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            (info.totalItemsCount > 0 && last >= info.totalItemsCount - 4) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (near, _) -> if (near && searchQuery.isBlank()) vm.loadOlder(conversationId) }
    }

    LaunchedEffect(listState, rows) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { top ->
                var found: String? = null
                var index = top.coerceAtLeast(0)
                while (top >= 0 && index < rows.size) {
                    val row = rows[index]
                    if (row is ChatTimelineRow.Day) {
                        found = row.dayKey
                        break
                    }
                    index++
                }
                floatingDay = found
            }
    }
    LaunchedEffect(scrolling) {
        if (scrolling) {
            showFloatingDay = true
        } else {
            delay(1100)
            showFloatingDay = false
        }
    }

    /* ── Recording ── */
    fun stopRecordingUi() {
        recording = false
        latched = false
        elapsedMs = 0L
        levels = emptyList()
    }

    fun startRecording(latch: Boolean) {
        if (!recorder.start()) {
            toast.show(context.getString(R.string.chat_error_recording))
            return
        }
        voice.pause()
        recording = true
        latched = latch
        elapsedMs = 0L
        levels = emptyList()
        keyboard?.hide()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun finishRecording(send: Boolean) {
        if (!recording) return
        stopRecordingUi()
        if (!send) {
            recorder.cancel()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            return
        }
        val recorded = recorder.stop() ?: return
        if (recorded.durationMs < ChatVoiceRecorder.MIN_DURATION_MS) {
            recorded.file.delete()
            return
        }
        /* The view model deletes the temp file when the upload ends, success or not. */
        scope.launch { vm.sendVoice(conversationId, recorded.file, recorded.durationMs) }
    }

    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        while (true) {
            elapsedMs = recorder.elapsedMs()
            levels = (levels + chatAmplitudeLevel(recorder.amplitude())).takeLast(90)
            if (elapsedMs >= ChatVoiceRecorder.MAX_DURATION_MS) {
                finishRecording(true)
                break
            }
            delay(80)
        }
    }

    val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording(latch = true) else toast.show(context.getString(R.string.chat_record_permission))
    }

    /* ── Emoji panel: follow the keyboard height ── */
    LaunchedEffect(Unit) {
        var previous = 0
        val minimum = with(density) { 120.dp.roundToPx() }
        snapshotFlow { ime.getBottom(density) }.collectLatest { value ->
            val rising = value > previous
            previous = value
            /* The keyboard came up by itself (a tap in the field): the panel steps aside. */
            if (panelWanted && rising && value > panelPx / 2) panelWanted = false
            if (value > minimum) {
                delay(160)
                if (ime.getBottom(density) == value) {
                    if (value != panelPx) {
                        panelPx = value
                        emojiPrefs.edit().putInt("ime_px", value).apply()
                    }
                    if (!panelWanted) panelMounted = false
                }
            }
        }
    }
    /* No keyboard ever appeared (hardware keyboard): do not leave an empty panel behind. */
    LaunchedEffect(panelWanted, panelMounted) {
        if (!panelWanted && panelMounted) {
            delay(900)
            if (!panelWanted) panelMounted = false
        }
    }
    BackHandler(enabled = panelMounted && panelWanted) {
        panelWanted = false
        panelMounted = false
    }
    fun toggleEmoji() {
        if (panelMounted && panelWanted) {
            panelWanted = false
            keyboard?.show()
        } else {
            panelWanted = true
            panelMounted = true
            keyboard?.hide()
        }
    }

    /* Opt-in: the pin picker's view model exists only while the sheet is open. */
    val pickerVm: ChatPinPickerViewModel? = if (pinPickerOpen) hiltViewModel() else null
    val emptyPickerPins = remember { MutableStateFlow(emptyList<Pin>()) }
    val noPickerLoading = remember { MutableStateFlow(false) }
    val pickerPins by (pickerVm?.pins ?: emptyPickerPins).collectAsStateWithLifecycle()
    val pickerLoading by (pickerVm?.loading ?: noPickerLoading).collectAsStateWithLifecycle()
    LaunchedEffect(pinPickerOpen) { if (pinPickerOpen) pickerVm?.load() }

    fun sendDraft() {
        val text = draft.trim()
        if (text.isBlank()) return
        /* Optimistic: the composer clears at once and the bubble shows a clock until
         * the server answers, so a slow network never freezes typing. */
        draft = ""
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch { vm.sendText(conversationId, text, replyTarget?.id.orEmpty(), session.username) }
    }

    val onLongPress = remember { { message: ChatMessage -> actionTarget = message } }
    val onSwipeReply = remember(vm) { { message: ChatMessage -> vm.setReply(message) } }
    val onDoubleTap = remember(vm, conversationId) {
        { message: ChatMessage ->
            val heart = ChatEmojiPalette.quick.first()
            /* One tap-pair adds the heart; it never removes one the reader already gave. */
            if (!message.id.startsWith("local:") && message.reactions.none { it.emoji == heart && it.mine }) {
                scope.launch { vm.react(conversationId, message.id, heart) }
            }
            Unit
        }
    }
    val onPinClick = remember(nav) { { pinId: Long -> nav.navigate(Routes.pin(pinId)) } }
    val onReaction = remember(vm, conversationId) {
        { message: ChatMessage, emoji: String -> scope.launch { vm.react(conversationId, message.id, emoji) }; Unit }
    }
    val onRetry = remember(vm, conversationId) {
        { message: ChatMessage -> scope.launch { vm.retrySend(conversationId, message.id) }; Unit }
    }
    val onReplyPreviewClick = remember(rows) {
        { replyId: String ->
            val index = rows.indexOfFirst { it is ChatTimelineRow.Message && it.message.id == replyId }
            if (index >= 0) {
                scope.launch {
                    listState.animateScrollToItem(index)
                    highlightedId = replyId
                    delay(1300)
                    highlightedId = null
                }
            }
            Unit
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .keyboardAwareHeight(ime, WindowInsets.navigationBars),
    ) root@ {
        /* ── Header ── */
        Column(Modifier.fillMaxWidth().background(colors.background)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = Dimens.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconCircleButton(
                    icon = PinBomIcons.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = { nav.popBackStack() },
                    size = 34.dp,
                    containerColor = colors.surfaceGrey,
                    iconSize = 16.dp,
                )
                Spacer(Modifier.width(Dimens.sm))
                if (searchOpen) {
                    Row(
                        Modifier.weight(1f).height(36.dp).clip(PinBomShape.pill).background(colors.surfaceGrey).padding(horizontal = Dimens.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(PinBomIcons.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Dimens.sm))
                        Box(Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(stringResource(R.string.chat_search_messages), style = ChatType.body(chatFontFor(null, Localizer.isPersian)), color = colors.textTertiary, maxLines = 1)
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = ChatType.body(chatFontFor(chatTextIsRtl(searchQuery), Localizer.isPersian)).copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.primary),
                            )
                        }
                        if (searchQuery.isNotBlank()) {
                            Text(Localizer.number(visibleMessages.size), style = PinBomText.micro, color = colors.textTertiary)
                        }
                    }
                } else {
                    Avatar(
                        peerTitle,
                        modifier = Modifier.clip(CircleShape).pinbomClick(
                            onClick = openPeerProfile,
                            onClickLabel = openProfileLabel,
                            role = Role.Button,
                        ),
                        url = peer?.avatar_url,
                        baseUrl = session.baseUrl,
                        size = 34.dp,
                    )
                    Spacer(Modifier.width(Dimens.sm))
                    Column(
                        Modifier.weight(1f).widthIn(min = 0.dp).pinbomClick(
                            onClick = openPeerProfile,
                            onClickLabel = openProfileLabel,
                            role = Role.Button,
                        ),
                    ) {
                        Text(
                            text = peerTitle,
                            style = ChatType.title(chatFontFor(chatTextIsRtl(peerTitle), Localizer.isPersian)),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(if (typing) R.string.chat_typing else R.string.chat_private_message),
                            style = ChatType.meta(chatFontFor(null, Localizer.isPersian)),
                            color = if (typing) colors.primary else colors.textTertiary,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.width(Dimens.xs))
                IconCircleButton(
                    icon = if (searchOpen) PinBomIcons.Close else PinBomIcons.Search,
                    contentDescription = stringResource(if (searchOpen) R.string.chat_close else R.string.chat_search_messages),
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    },
                    size = 34.dp,
                    containerColor = colors.surfaceGrey,
                    iconSize = 16.dp,
                )
                Spacer(Modifier.width(Dimens.xs))
                Box {
                    IconCircleButton(
                        icon = PinBomIcons.MoreHoriz,
                        contentDescription = stringResource(R.string.chat_more),
                        onClick = { moreMenuExpanded = true },
                        size = 34.dp,
                        containerColor = colors.surfaceGrey,
                        iconSize = 16.dp,
                    )
                    DropdownMenu(expanded = moreMenuExpanded, onDismissRequest = { moreMenuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_mark_read), style = PinBomText.bodySmall) },
                            leadingIcon = { Icon(PinBomIcons.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { moreMenuExpanded = false; scope.launch { vm.markConversationRead(conversationId) } },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_wallpaper_title), style = PinBomText.bodySmall) },
                            leadingIcon = { Icon(PinBomIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { moreMenuExpanded = false; wallpaperSheet = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_refresh), style = PinBomText.bodySmall) },
                            leadingIcon = { Icon(PinBomIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = { moreMenuExpanded = false; scope.launch { vm.refresh(conversationId) } },
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.divider)
        }

        /* ── Timeline ── */
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ChatWallpaperLayer(wallpaper, Modifier.matchParentSize())
            Column(Modifier.fillMaxSize()) {
                if (error.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f)).padding(horizontal = Dimens.screen, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(ChatIcons.AlertCircle, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.chat_error), style = ChatType.meta(chatFontFor(null, Localizer.isPersian)), color = MaterialTheme.colorScheme.error)
                    }
                }
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = Dimens.sm, vertical = Dimens.sm),
                ) {
                    if (typing) {
                        item(key = "typing", contentType = "typing") { ChatTypingBubble() }
                    }
                    items(rows, key = { it.key }, contentType = { if (it is ChatTimelineRow.Day) 0 else 1 }) { row ->
                        val animate = if (reduce) Modifier else Modifier.animateItem()
                        when (row) {
                            is ChatTimelineRow.Day -> ChatDayPill(row.dayKey, animate)
                            is ChatTimelineRow.Message -> ChatMessageRow(
                                row = row,
                                mine = isMine(row.message),
                                baseUrl = session.baseUrl,
                                accessToken = session.accessToken,
                                voice = voice,
                                highlighted = highlightedId == row.message.id,
                                onLongPress = onLongPress,
                                onSwipeReply = onSwipeReply,
                                onDoubleTap = onDoubleTap,
                                onReplyPreviewClick = onReplyPreviewClick,
                                onPinClick = onPinClick,
                                onReaction = onReaction,
                                onRetry = onRetry,
                                modifier = animate,
                            )
                        }
                    }
                    if (loadingOlder) {
                        item(key = "older-loading", contentType = "loading") {
                            Box(Modifier.fillMaxWidth().padding(Dimens.sm), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }

            if (messages.isEmpty() && !busy && searchQuery.isBlank()) {
                ChatEmptyGreeting(peerTitle = peerTitle, avatarUrl = peer?.avatar_url, baseUrl = session.baseUrl, onOpenProfile = openPeerProfile, openProfileLabel = openProfileLabel, modifier = Modifier.align(Alignment.Center))
            }
            if (visibleMessages.isEmpty() && searchQuery.isNotBlank()) {
                Text(
                    text = stringResource(R.string.chat_no_search_matches),
                    style = PinBomText.bodySmall,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(Dimens.xxl),
                )
            }

            this@root.AnimatedVisibility(
                visible = !atBottom && visibleMessages.isNotEmpty() && searchQuery.isBlank(),
                enter = if (reduce) EnterTransition.None else fadeIn(tween(120)) + scaleIn(initialScale = 0.8f),
                exit = if (reduce) ExitTransition.None else fadeOut(tween(90)) + scaleOut(targetScale = 0.8f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = Dimens.md, bottom = Dimens.md),
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.surface)
                            .border(1.dp, colors.divider, CircleShape)
                            .pinbomClick(pressedScale = 0.9f, role = Role.Button, onClick = {
                                scope.launch { if (reduce) listState.scrollToItem(0) else listState.animateScrollToItem(0) }
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(PinBomIcons.ArrowDown, contentDescription = stringResource(R.string.chat_new_messages), tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                    }
                    if (unseen > 0) {
                        Box(
                            Modifier
                                .offset(x = 4.dp, y = (-4).dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text(Localizer.number(unseen.coerceAtMost(99)), style = ChatType.meta(chatFontFor(null, Localizer.isPersian)), color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }

            this@root.AnimatedVisibility(
                visible = showFloatingDay && floatingDay != null && searchQuery.isBlank() && !atBottom,
                enter = if (reduce) EnterTransition.None else fadeIn(tween(120)),
                exit = if (reduce) ExitTransition.None else fadeOut(tween(220)),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = Dimens.sm),
            ) {
                ChatFloatingDay(dayKey = floatingDay.orEmpty())
            }

            ActionToastHost(state = toast, modifier = Modifier.align(Alignment.BottomCenter), baseUrl = session.baseUrl)
        }

        /* ── Composer + emoji panel ── */
        ChatComposer(
            draft = draft,
            onDraftChange = { value ->
                draft = value.take(CHAT_BODY_LIMIT)
                if (value.isNotBlank()) scope.launch { vm.typing(conversationId) }
            },
            onSend = { sendDraft() },
            reply = replyTarget,
            onCancelReply = { vm.clearReply() },
            panelOpen = panelMounted && panelWanted,
            onToggleEmoji = { toggleEmoji() },
            onAttach = { pinPickerOpen = true },
            recording = recording,
            latched = latched,
            elapsedMs = elapsedMs,
            levels = levels,
            onMicDown = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (granted) startRecording(latch = false) else audioPermission.launch(Manifest.permission.RECORD_AUDIO)
            },
            onMicLatch = { if (recording) latched = true },
            onMicSend = { finishRecording(true) },
            onMicCancel = { finishRecording(false) },
        )
        ChatEmojiPanelHost(mounted = panelMounted, heightPx = panelPx, ime = ime, nav = WindowInsets.navigationBars) {
            ChatEmojiPanel(
                onEmoji = { emoji -> draft = ChatEmojiPalette.append(draft, emoji) },
                onBackspace = { draft = chatDeleteLastGrapheme(draft) },
            )
        }
    }

    /* ── Dialogs and sheets ── */
    editingTarget?.let { target ->
        PinBomDialog(onDismissRequest = { editingTarget = null }) {
            Text(stringResource(R.string.chat_edit_message), style = PinBomText.title, color = colors.textPrimary)
            Spacer(Modifier.height(Dimens.md))
            PinBomTextField(
                value = editingText,
                onValueChange = { editingText = it.take(CHAT_BODY_LIMIT) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 2,
                maxLines = 6,
            )
            Spacer(Modifier.height(Dimens.lg))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.sm, Alignment.End)) {
                SecondaryPillButton(text = stringResource(R.string.chat_close), onClick = { editingTarget = null }, size = PillButtonSize.Small)
                PrimaryPillButton(
                    text = stringResource(R.string.chat_save),
                    onClick = {
                        val edited = editingText.trim()
                        if (edited.isNotBlank()) scope.launch { vm.edit(conversationId, target.id, edited) }
                        editingTarget = null
                    },
                    size = PillButtonSize.Small,
                )
            }
        }
    }

    deleteTarget?.let { target ->
        PinBomDialog(onDismissRequest = { deleteTarget = null }) {
            PinBomDialogContent(
                title = stringResource(R.string.chat_delete),
                body = stringResource(R.string.chat_delete_confirm),
                confirmLabel = stringResource(R.string.chat_delete),
                onConfirm = {
                    deleteTarget = null
                    scope.launch { vm.delete(conversationId, target.id) }
                },
                onDismiss = { deleteTarget = null },
                dismissLabel = stringResource(R.string.chat_close),
                destructive = true,
            )
        }
    }

    if (wallpaperSheet) {
        ChatWallpaperSheet(
            state = wallpaper,
            onDismiss = { wallpaperSheet = false },
            onChoose = {
                wallpaperSheet = false
                pickWallpaper.launch()
            },
        )
    }

    actionTarget?.let { target ->
        val copiedLabel = stringResource(R.string.chat_copied)
        val local = target.id.startsWith("local:")
        val mineTarget = isMine(target)
        PinBomBottomSheet(onDismissRequest = { actionTarget = null }) {
            if (!local) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = Dimens.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatEmojiPalette.quick.forEach { emoji ->
                        val picked = target.reactions.any { it.emoji == emoji && it.mine }
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (picked) colors.primary.copy(alpha = 0.16f) else colors.surfaceGrey)
                                .pinbomClick(pressedScale = 0.8f, role = Role.Button, onClick = {
                                    actionTarget = null
                                    scope.launch { vm.react(conversationId, target.id, emoji) }
                                }),
                            contentAlignment = Alignment.Center,
                        ) { ChatReactionIcon(emoji, size = 24.dp) }
                    }
                }
                HorizontalDivider(color = colors.divider)
                Spacer(Modifier.height(Dimens.xs))
                ChatSheetAction(PinBomIcons.Reply, stringResource(R.string.chat_reply)) {
                    vm.setReply(target)
                    actionTarget = null
                }
            } else if (target.send_state == CHAT_SEND_FAILED) {
                ChatSheetAction(PinBomIcons.Refresh, stringResource(R.string.chat_retry)) {
                    actionTarget = null
                    scope.launch { vm.retrySend(conversationId, target.id) }
                }
            }
            if (target.body.isNotBlank()) {
                ChatSheetAction(PinBomIcons.ContentCopy, stringResource(R.string.chat_copy)) {
                    clipboard.setText(AnnotatedString(target.body))
                    actionTarget = null
                    toast.show(copiedLabel)
                }
            }
            if (mineTarget && !local) {
                if (target.body.isNotBlank()) {
                    ChatSheetAction(PinBomIcons.Edit, stringResource(R.string.chat_edit)) {
                        editingText = target.body
                        editingTarget = target
                        actionTarget = null
                    }
                }
                ChatSheetAction(ChatIcons.Trash, stringResource(R.string.chat_delete), destructive = true) {
                    deleteTarget = target
                    actionTarget = null
                }
            } else if (local) {
                ChatSheetAction(ChatIcons.Trash, stringResource(R.string.chat_delete), destructive = true) {
                    vm.discardLocal(target.id)
                    actionTarget = null
                }
            }
        }
    }

    if (pinPickerOpen) {
        PinBomBottomSheet(onDismissRequest = { pinPickerOpen = false }) {
            SheetHeader(title = stringResource(R.string.chat_attach_pin), subtitle = stringResource(R.string.chat_attach_pin_hint))
            when {
                pickerLoading && pickerPins.isEmpty() -> Box(Modifier.fillMaxWidth().padding(Dimens.xl), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                }

                pickerPins.isEmpty() -> Text(
                    text = stringResource(R.string.chat_attach_pin_empty),
                    style = PinBomText.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(vertical = Dimens.lg),
                )

                else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                    items(pickerPins, key = { it.id }) { pin ->
                        Column(
                            Modifier
                                .width(96.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .pinbomClick(enabled = !busy, pressedScale = 0.96f, role = Role.Button, onClick = {
                                    scope.launch { if (vm.forwardPin(conversationId, pin.id)) pinPickerOpen = false }
                                })
                                .padding(Dimens.xxs),
                        ) {
                            PinImage(
                                url = imageUrl(session.baseUrl, pin.image_url),
                                seed = pin.id,
                                contentDescription = pin.title,
                                modifier = Modifier.fillMaxWidth().height(120.dp),
                                shape = PinBomShape.pin,
                            )
                            Spacer(Modifier.height(Dimens.xs))
                            Text(pin.title, style = PinBomText.micro, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lifts the screen above the keyboard WITHOUT counting the navigation bar twice.
 *
 * The app shell already pads this destination by the navigation-bar inset. The
 * stock imePadding() then adds the whole keyboard height, and that height already
 * contains the navigation bar, so the composer floated one navigation-bar above
 * the keys (the gap in the screenshot). Here only the part of the keyboard that
 * sits ABOVE the navigation bar is taken off the height, so the composer rests
 * flush on the keyboard. Read in the layout phase: the keyboard animation never
 * recomposes anything.
 */
private fun Modifier.keyboardAwareHeight(ime: WindowInsets, nav: WindowInsets): Modifier =
    layout { measurable, constraints ->
        val lift = (ime.getBottom(this) - nav.getBottom(this)).coerceAtLeast(0)
        val contentHeight = (constraints.maxHeight - lift).coerceAtLeast(0)
        val placeable = measurable.measure(constraints.copy(minHeight = contentHeight, maxHeight = contentHeight))
        /* Keep the outer layout at the full viewport height. Returning only
         * contentHeight made NavHost center the shortened screen when the IME
         * opened, leaving a large dead area above the conversation header. The
         * child itself still ends exactly at the keyboard edge. */
        layout(placeable.width, constraints.maxHeight) { placeable.placeRelative(0, 0) }
    }

/** The room the emoji panel occupies: exactly the keyboard's height minus whatever of the keyboard is currently visible. */
@Composable
private fun ChatEmojiPanelHost(
    mounted: Boolean,
    heightPx: Int,
    ime: WindowInsets,
    nav: WindowInsets,
    content: @Composable () -> Unit,
) {
    if (!mounted) return
    Box(
        Modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                /* Read in the layout phase: the keyboard animation re-runs this block
                 * every frame without recomposing anything. */
                val navPx = nav.getBottom(this)
                val shown = (heightPx - navPx - (ime.getBottom(this) - navPx).coerceAtLeast(0)).coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, heightPx))
                layout(placeable.width, shown) { placeable.placeRelative(0, 0) }
            },
    ) { content() }
}

@Composable
private fun ChatEmptyGreeting(
    peerTitle: String,
    avatarUrl: String?,
    baseUrl: String,
    onOpenProfile: () -> Unit,
    openProfileLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = PinBomTheme.colors
    Column(modifier.padding(horizontal = Dimens.xxl), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Avatar(
                peerTitle,
                modifier = Modifier.clip(CircleShape).pinbomClick(
                    onClick = onOpenProfile,
                    onClickLabel = openProfileLabel,
                    role = Role.Button,
                ),
                url = avatarUrl,
                baseUrl = baseUrl,
                size = 64.dp,
            )
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(colors.primary).border(2.dp, colors.background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(ChatIcons.Sparkles, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.height(Dimens.md))
        Text(peerTitle, style = ChatType.title(chatFontFor(chatTextIsRtl(peerTitle), Localizer.isPersian)), color = colors.textPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(Dimens.xs))
        Text(
            text = stringResource(R.string.chat_first_message),
            style = ChatType.body(chatFontFor(null, Localizer.isPersian)),
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChatSheetAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = PinBomTheme.colors
    val tint = if (destructive) MaterialTheme.colorScheme.error else colors.textPrimary
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .pinbomClick(onClick = onClick, pressedScale = 0.99f, role = Role.Button)
            .padding(horizontal = Dimens.sm, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(Dimens.md))
        Text(text = label, style = ChatType.body(chatFontFor(null, Localizer.isPersian)).copy(fontSize = 14.sp), color = tint)
    }
}
