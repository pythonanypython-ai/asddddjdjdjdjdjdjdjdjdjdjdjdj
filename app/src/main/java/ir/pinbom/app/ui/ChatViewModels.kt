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
