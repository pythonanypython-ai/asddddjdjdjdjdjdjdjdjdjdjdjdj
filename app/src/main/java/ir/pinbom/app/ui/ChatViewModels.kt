package ir.pinbom.app.ui

import androidx.lifecycle.ViewModel
import android.util.Log
import androidx.lifecycle.viewModelScope
import android.os.SystemClock
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pinbom.app.data.chat.CHAT_SEND_FAILED
import ir.pinbom.app.data.chat.CHAT_SEND_PENDING
import ir.pinbom.app.data.chat.ChatConversation
import ir.pinbom.app.ui.screens.chatNowIso
import ir.pinbom.app.data.chat.ChatMessage
import ir.pinbom.app.data.chat.ChatMedia
import ir.pinbom.app.data.chat.ChatPeer
import ir.pinbom.app.data.chat.ChatRepository
import ir.pinbom.app.data.PinBomRepository
import ir.pinbom.app.data.remote.Pin
import ir.pinbom.app.data.remote.SearchUser
import javax.inject.Inject
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.HttpException


private const val CHAT_LOG_TAG = "PinBomChat"
private const val REALTIME_STABLE_CONNECTION_MS = 20_000L

private suspend fun bestEffortChatCache(description: String, block: suspend () -> Unit) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (cacheError: Exception) {
        Log.w(CHAT_LOG_TAG, description, cacheError)
    }
}

private fun Throwable.isTransientChatFailure(): Boolean {
    var cause: Throwable? = this
    while (cause != null) {
        if (cause is IOException) return true
        if (cause is HttpException && (cause.code() == 408 || cause.code() == 429 || cause.code() >= 500)) return true
        cause = cause.cause
    }
    return false
}

/** Retry only transient transport/server failures; never retry auth or validation errors. */
private suspend fun <T> retryChatRequest(block: suspend () -> T): T {
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (attempt >= 2 || !error.isTransientChatFailure()) throw error
            delay(350L * (1L shl attempt))
            attempt++
        }
    }
}

@HiltViewModel
class ChatInboxViewModel @Inject constructor(private val repository: ChatRepository) : ViewModel() {
    private val _items = MutableStateFlow<List<ChatConversation>>(emptyList())
    val items = _items.asStateFlow()
    private val _people = MutableStateFlow<List<SearchUser>>(emptyList())
    val people = _people.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _error = MutableStateFlow("")
    val error = _error.asStateFlow()
    private var realtimeJob: Job? = null
    private var realtimeSocket: WebSocket? = null
    private var reloadJob: Job? = null
    private val loadMutex = Mutex()

    private var loadJob: Job? = null

    /** Called when the screen comes back to the foreground: forget dead sockets. */
    fun onForeground() = repository.resetConnections()

    /** A new load replaces a stuck one instead of queueing behind it on the mutex. */
    fun load(): Job {
        loadJob?.cancel()
        return viewModelScope.launch { loadNow() }.also { loadJob = it }
    }

    private suspend fun loadNow() {
        // Paint the last inbox before anything can block: it needs no network and no lock.
        if (_items.value.isEmpty()) {
            try {
                val cached = repository.cachedConversations()
                if (cached.isNotEmpty() && _items.value.isEmpty()) _items.value = cached
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cacheError: Exception) {
                Log.w(CHAT_LOG_TAG, "Could not read the cached inbox", cacheError)
            }
        }
        fetchInbox()
    }

    private suspend fun fetchInbox() = loadMutex.withLock {
        _loading.value = true
        try {
            val page = retryChatRequest { repository.conversations() }
            // Render server data first. Room is only an offline fallback, never a
            // prerequisite for displaying a successful response.
            _items.value = page.items
            _error.value = ""
            bestEffortChatCache("Could not cache the inbox") {
                repository.cacheConversations(page.items)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            // Keep cached rows visible while offline or while the server is waking up.
            _error.value = error.message.orEmpty()
        } finally {
            _loading.value = false
        }
    }

    private fun scheduleLoad() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(280)
            loadNow()
        }
    }

    fun startRealtime() {
        if (realtimeJob?.isActive == true) return
        realtimeJob = viewModelScope.launch {
            var retryMs = 1_000L
            var connectedBefore = false
            while (isActive) {
                val disconnected = CompletableDeferred<Unit>()
                var connectedAt = 0L
                try {
                    realtimeSocket = repository.openRealtime(object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            connectedAt = SystemClock.elapsedRealtime()
                            if (connectedBefore) scheduleLoad()
                            connectedBefore = true
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val event = runCatching { repository.decodeRealtimeEvent(text) }.getOrNull() ?: return
                            if (event.type in setOf(
                                    "conversation.created", "message.created", "message.updated",
                                    "message.deleted", "reaction.updated", "receipt.read",
                                )) {
                                scheduleLoad()
                            }
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            disconnected.complete(Unit)
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            disconnected.complete(Unit)
                        }
                    })
                    disconnected.await()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // Reconnect below. The next successful connection reloads the inbox.
                } finally {
                    realtimeSocket?.cancel()
                    realtimeSocket = null
                }
                if (isActive) {
                    val connectionDuration = if (connectedAt > 0L) {
                        SystemClock.elapsedRealtime() - connectedAt
                    } else 0L
                    val waitMs = retryMs
                    delay(waitMs)
                    // Reset only after a genuinely stable session. Resetting on every
                    // onOpen made rapid connect/disconnect loops retry every second.
                    retryMs = if (connectionDuration >= REALTIME_STABLE_CONNECTION_MS) {
                        1_000L
                    } else {
                        (retryMs * 2).coerceAtMost(30_000L)
                    }
                }
            }
        }
    }

    fun stopRealtime() {
        realtimeJob?.cancel()
        realtimeJob = null
        reloadJob?.cancel()
        reloadJob = null
        realtimeSocket?.close(1000, "inbox closed")
        realtimeSocket = null
    }

    fun search(query: String) = viewModelScope.launch { searchNow(query) }

    /** Runs the people search now and reports whether it succeeded, so the
     *  screen can show an honest failure instead of "no people found". */
    suspend fun searchNow(query: String): Boolean {
        if (query.isBlank()) {
            _people.value = emptyList()
            return true
        }
        return runCatching { repository.searchPeople(query) }
            .onSuccess { _people.value = it.items }
            .onFailure { _error.value = it.message.orEmpty() }
            .isSuccess
    }

    suspend fun openDirect(userId: Long): String = repository.createDirect(userId)
    suspend fun forward(conversationId: String, pinId: Long) { repository.sendForwardedPin(conversationId, pinId) }
}

@HiltViewModel
class ChatConversationViewModel @Inject constructor(private val repository: ChatRepository) : ViewModel() {
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages = _messages.asStateFlow()
    private val _typing = MutableStateFlow(false)
    val typing = _typing.asStateFlow()
    private val _peer = MutableStateFlow<ChatPeer?>(null)
    val peer = _peer.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _loadingOlder = MutableStateFlow(false)
    val loadingOlder = _loadingOlder.asStateFlow()
    private val _error = MutableStateFlow("")
    val error = _error.asStateFlow()

    /** The message a reply is aimed at, kept here rather than in the screen so
     *  the quote survives rotation and is cleared exactly once the send lands. */
    private val _replyTo = MutableStateFlow<ChatMessage?>(null)
    val replyTo = _replyTo.asStateFlow()

    private var nextCursor = ""
    private val refreshMutex = Mutex()
    private var realtimeJob: Job? = null
    private var realtimeSocket: WebSocket? = null
    private var typingResetJob: Job? = null
    private var lastTypingSentAt = 0L
    private var realtimeConversationId = ""

    /** Called when the screen comes back to the foreground: forget dead sockets. */
    fun onForeground() = repository.resetConnections()

    suspend fun refresh(conversationId: String) = refreshMutex.withLock {
        // Offline-first: Room is local and fast, so it is rendered before REST starts.
        if (_messages.value.isEmpty()) {
            try {
                val cached = repository.cachedMessages(conversationId)
                if (cached.isNotEmpty()) _messages.value = cached
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cacheError: Exception) {
                Log.w(CHAT_LOG_TAG, "Could not read cached messages for $conversationId", cacheError)
            }
        }
        try {
            val page = retryChatRequest { repository.messages(conversationId) }
            _peer.value = page.peer.takeIf { it.id > 0L || it.username.isNotBlank() }
            val existing = _messages.value
            val pageIds = page.items.mapTo(HashSet()) { it.id }
            val serverClientIds = page.items.mapNotNullTo(HashSet()) { it.client_message_id.ifBlank { null } }
            _messages.value = (existing.filterNot { old ->
                old.id in pageIds ||
                    (old.id.startsWith("local:") && old.send_state == CHAT_SEND_PENDING && old.client_message_id in serverClientIds)
            } + page.items)
                .distinctBy { it.id }
                .sortedByMessageTime()
            // Anchor pagination to the oldest locally cached server message,
            // not merely the oldest row in the latest REST page. This prevents
            // re-downloading hundreds of messages already present in Room.
            nextCursor = if (page.next_cursor.isBlank()) "" else {
                _messages.value.firstOrNull { !it.id.startsWith("local:") }
                    ?.let { "${it.created_at}|${it.id}" }
                    ?.takeIf { it.isNotBlank() }
                    ?: page.next_cursor
            }
            bestEffortChatCache("Could not cache messages for $conversationId") {
                repository.cacheMessages(conversationId, page.items)
            }
            _typing.value = page.typing_users.isNotEmpty()
            page.items.lastOrNull()?.let { last ->
                viewModelScope.launch { runCatching { repository.markRead(conversationId, last.id) } }
            }
            _error.value = ""
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            // Keep the locally cached timeline; only surface the network failure.
            _error.value = error.message.orEmpty()
        }
    }

    /** Load an older page when the reader reaches the top of the timeline. */
    suspend fun loadOlder(conversationId: String): Int {
        if (nextCursor.isBlank() || _loadingOlder.value) return 0
        _loadingOlder.value = true
        return try {
            val page = retryChatRequest { repository.messages(conversationId, nextCursor) }
            val existing = _messages.value.mapTo(HashSet()) { it.id }
            val older = page.items.filterNot { it.id in existing }
            if (older.isNotEmpty()) _messages.value = (older + _messages.value).sortedByMessageTime()
            nextCursor = if (page.next_cursor.isBlank()) "" else {
                _messages.value.firstOrNull { !it.id.startsWith("local:") }
                    ?.let { "${it.created_at}|${it.id}" }
                    ?.takeIf { it.isNotBlank() }
                    ?: page.next_cursor
            }
            bestEffortChatCache("Could not cache older messages for $conversationId") {
                repository.cacheMessages(conversationId, page.items)
            }
            older.size
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            _error.value = error.message.orEmpty()
            0
        } finally {
            _loadingOlder.value = false
        }
    }

    fun startRealtime(conversationId: String) {
        if (realtimeJob?.isActive == true && realtimeConversationId == conversationId) return
        stopRealtime()
        realtimeConversationId = conversationId
        realtimeJob = viewModelScope.launch {
            var retryMs = 1_000L
            var connectedBefore = false
            while (isActive) {
                val disconnected = CompletableDeferred<Unit>()
                var connectedAt = 0L
                try {
                    realtimeSocket = repository.openRealtime(object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            connectedAt = SystemClock.elapsedRealtime()
                            if (connectedBefore) viewModelScope.launch { refresh(conversationId) }
                            connectedBefore = true
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            val event = runCatching { repository.decodeRealtimeEvent(text) }.getOrNull() ?: return
                            if (event.conversation_id != conversationId) return
                            if (event.type == "typing") {
                                _typing.value = true
                                typingResetJob?.cancel()
                                typingResetJob = viewModelScope.launch {
                                    delay(3_600)
                                    _typing.value = false
                                }
                            } else if (event.type == "message.deleted") {
                                removeMessage(event.message_id)
                            } else if (event.type in setOf(
                                    "message.created", "message.updated", "reaction.updated", "receipt.read",
                                ) && event.message_id.isNotBlank()) {
                                viewModelScope.launch { refreshOne(conversationId, event.message_id, event.type) }
                            }
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            disconnected.complete(Unit)
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            disconnected.complete(Unit)
                        }
                    })
                    disconnected.await()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    _error.value = error.message.orEmpty()
                } finally {
                    realtimeSocket?.cancel()
                    realtimeSocket = null
                }
                if (isActive) {
                    val connectionDuration = if (connectedAt > 0L) {
                        SystemClock.elapsedRealtime() - connectedAt
                    } else 0L
                    val waitMs = retryMs
                    delay(waitMs)
                    retryMs = if (connectionDuration >= REALTIME_STABLE_CONNECTION_MS) {
                        1_000L
                    } else {
                        (retryMs * 2).coerceAtMost(30_000L)
                    }
                }
            }
        }
    }

    private suspend fun refreshOne(conversationId: String, messageId: String, eventType: String) {
        // Our own sent message is already in the list (optimistically or from
        // the POST response), so its WebSocket echo does not need another GET.
        val alreadyPresent = _messages.value.any { it.id == messageId }
        if (eventType == "message.created" && alreadyPresent) return
        val incoming = try {
            retryChatRequest { repository.message(conversationId, messageId) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (eventType == "message.created") _error.value = error.message.orEmpty()
            return
        }
        upsertMessage(incoming)
        if (eventType == "message.created") {
            runCatching { repository.markRead(conversationId, incoming.id) }
        } else if (eventType == "receipt.read" && incoming.read_by_peer) {
            // A read receipt applies to every earlier message from the
            // same sender, not only the final message in the read batch.
            _messages.value = _messages.value.map { current ->
                if (current.sender_id == incoming.sender_id && current.created_at <= incoming.created_at) {
                    current.copy(read_by_peer = true)
                } else current
            }
        }
        _error.value = ""
    }

    private fun upsertMessage(message: ChatMessage) {
        _messages.value = (_messages.value.filterNot {
            it.id == message.id || (message.client_message_id.isNotBlank() && it.client_message_id == message.client_message_id)
        } + message).sortedByMessageTime()
        if (message.conversation_id.isNotBlank() && !message.id.startsWith("local:")) {
            viewModelScope.launch { runCatching { repository.cacheMessages(message.conversation_id, listOf(message)) } }
        }
    }

    private fun removeMessage(messageId: String) {
        if (messageId.isBlank()) return
        _messages.value = _messages.value.filterNot { it.id == messageId }.map { message ->
            if (message.reply_to == messageId) {
                message.copy(reply_preview = message.reply_preview?.copy(body = "این پیام حذف شده است", deleted = true))
            } else message
        }
        val conversationId = realtimeConversationId
        if (conversationId.isNotBlank()) {
            viewModelScope.launch { runCatching { repository.removeCachedMessage(conversationId, messageId) } }
        }
    }

    fun stopRealtime() {
        realtimeJob?.cancel()
        realtimeJob = null
        typingResetJob?.cancel()
        typingResetJob = null
        realtimeSocket?.close(1000, "conversation closed")
        realtimeSocket = null
        realtimeConversationId = ""
        _typing.value = false
    }

    /**
     * Sends [text]. A non-blank [replyTo] wins; otherwise the message picked
     * through [setReply] is quoted, so a reply written in two passes (or after
     * a rotation) still carries its quote. The pointer is cleared on success.
     */
    suspend fun sendText(conversationId: String, text: String, replyTo: String = "", username: String): Boolean {
        val body = text.trim()
        if (body.isEmpty()) return false
        val clientId = java.util.UUID.randomUUID().toString()
        val quoted = replyTo.ifBlank { _replyTo.value?.id.orEmpty() }
        /* The quote is consumed the moment the message is queued, not when the
         * network answers, so the composer is free immediately. */
        _replyTo.value = null
        val optimistic = ChatMessage(
            id = "local:$clientId",
            conversation_id = conversationId,
            sender = ir.pinbom.app.data.chat.ChatPeer(username = username, display_name = username),
            client_message_id = clientId,
            body = body,
            reply_to = quoted,
            created_at = chatNowIso(),
            send_state = CHAT_SEND_PENDING,
        )
        _messages.value = _messages.value + optimistic
        return deliver(conversationId, optimistic)
    }

    /** Sends an already-queued local message; on failure it stays, marked, so it can be retried. */
    private suspend fun deliver(conversationId: String, local: ChatMessage): Boolean = try {
        val sent = repository.sendText(conversationId, local.body, local.reply_to, local.client_message_id)
        upsertMessage(sent)
        _error.value = ""
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        setSendState(local.id, CHAT_SEND_FAILED)
        _error.value = error.message.orEmpty()
        false
    }

    private fun setSendState(id: String, state: Int) {
        _messages.value = _messages.value.map { if (it.id == id) it.copy(send_state = state) else it }
    }

    /** Re-sends a failed local message with its original client id (the server dedupes on it). */
    suspend fun retrySend(conversationId: String, localId: String): Boolean {
        val local = _messages.value.firstOrNull { it.id == localId && it.send_state == CHAT_SEND_FAILED } ?: return false
        setSendState(localId, CHAT_SEND_PENDING)
        return deliver(conversationId, local.copy(send_state = CHAT_SEND_PENDING))
    }

    /** Drops a local message that never reached the server. */
    fun discardLocal(localId: String) {
        _messages.value = _messages.value.filterNot { it.id == localId }
    }

    suspend fun sendVoice(conversationId: String, file: java.io.File, durationMs: Int): Boolean {
        _busy.value = true
        return try {
            val media: ChatMedia = repository.uploadVoice(file, durationMs)
            val sent = repository.sendVoice(conversationId, media)
            upsertMessage(sent)
            _error.value = ""
            true
        } catch (error: Throwable) {
            _error.value = error.message.orEmpty()
            false
        } finally {
            _busy.value = false
            discard(file)
        }
    }

    /** Points replies at [message], or cancels the quote with null. */
    fun setReply(message: ChatMessage?) {
        _replyTo.value = message
    }

    fun clearReply() {
        _replyTo.value = null
    }

    /**
     * Forwards a pin into this conversation. Returns the message on success so
     * the screen can close its picker; the optimistic gap is deliberately not
     * shown — a pin card cannot be rendered before the server resolves it.
     */
    suspend fun forwardPin(conversationId: String, pinId: Long): Boolean {
        _busy.value = true
        return try {
            upsertMessage(repository.sendForwardedPin(conversationId, pinId))
            _error.value = ""
            true
        } catch (error: Throwable) {
            _error.value = error.message.orEmpty()
            false
        } finally {
            _busy.value = false
        }
    }

    suspend fun typing(conversationId: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTypingSentAt < 1_200L) return
        lastTypingSentAt = now
        if (!repository.sendTypingRealtime(realtimeSocket, conversationId)) {
            runCatching { repository.typing(conversationId) }
        }
    }

    suspend fun markConversationRead(conversationId: String) {
        val last = _messages.value.lastOrNull() ?: return
        runCatching { repository.markRead(conversationId, last.id) }
    }

    suspend fun react(conversationId: String, messageId: String, emoji: String) {
        runCatching { repository.react(conversationId, messageId, emoji) }
            .onSuccess { runCatching { repository.message(conversationId, messageId) }.onSuccess(::upsertMessage) }
            .onFailure { _error.value = it.message.orEmpty() }
    }

    suspend fun edit(conversationId: String, messageId: String, body: String) {
        runCatching { repository.edit(conversationId, messageId, body) }
            .onSuccess(::upsertMessage)
            .onFailure { _error.value = it.message.orEmpty() }
    }

    suspend fun delete(conversationId: String, messageId: String) {
        runCatching { repository.delete(conversationId, messageId) }
            .onSuccess { removeMessage(messageId) }
            .onFailure { _error.value = it.message.orEmpty() }
    }

    /* No voice file is left behind: the cache copy is removed here, after the
     * upload, so a killed screen cannot orphan it in the app cache. */
    private fun discard(file: java.io.File) {
        runCatching { if (file.exists()) file.delete() }
    }
}

/**
 * The "attach a pin" sheet: the newest pins from the home feed, nothing else.
 * It is a separate ViewModel so opening the picker never disturbs the
 * conversation's own state.
 */
@HiltViewModel
class ChatPinPickerViewModel @Inject constructor(private val repo: PinBomRepository) : ViewModel() {
    private val _pins = MutableStateFlow<List<Pin>>(emptyList())
    val pins = _pins.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    fun load(force: Boolean = false) {
        if (_loading.value) return
        if (_pins.value.isNotEmpty() && !force) return
        viewModelScope.launch {
            _loading.value = true
            runCatching { repo.feed("home") }.onSuccess { _pins.value = it.items }
            _loading.value = false
        }
    }
}

private fun List<ChatMessage>.sortedByMessageTime(): List<ChatMessage> =
    sortedWith(compareBy<ChatMessage>({ it.created_at }, { it.id }))
