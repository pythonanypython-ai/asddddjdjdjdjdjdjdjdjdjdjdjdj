package ir.pinbom.app.ui.screens

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · chat voice
 *
 *  Playback: ONE MediaPlayer for the whole conversation. The old bubble owned its
 *  own player, so tapping play on a second voice note played both at once, and the
 *  120 ms position tick recomposed every bar of the playing bubble. Now the
 *  controller is the single source of truth: only the bubble whose url is
 *  [ChatVoiceController.activeUrl] reads the moving values, and the waveform reads
 *  [ChatVoiceController.progress] inside its draw lambda, so a tick redraws one
 *  canvas and recomposes nothing.
 *
 *  Recording: [ChatVoiceRecorder] wraps MediaRecorder so the screen does not juggle
 *  the recorder, its file and its clock as four loose variables.
 * ──────────────────────────────────────────────────────────────────────────── */

@Stable
internal class ChatVoiceController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    /** The url of the note that is loaded (playing, paused or preparing), if any. */
    var activeUrl: String? by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var preparing by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    /** 0…1 position of the active note. Read it in a draw lambda, not in composition. */
    var progress by mutableFloatStateOf(0f)
        private set
    var positionMs by mutableIntStateOf(0)
        private set
    var durationMs by mutableIntStateOf(0)
        private set
    var speed by mutableFloatStateOf(1f)
        private set

    private var player: MediaPlayer? = null
    private var ticker: Job? = null

    fun isActive(url: String): Boolean = activeUrl == url

    /** Play, pause or resume [url]; switching to another note stops the current one. */
    fun toggle(url: String, fullUrl: String, token: String?, knownDurationMs: Int) {
        if (activeUrl == url) {
            val current = player
            if (current != null && !preparing) {
                if (playing) {
                    runCatching { current.pause() }
                    playing = false
                    stopTicker()
                    return
                }
                if (runCatching { current.start() }.isSuccess) {
                    playing = true
                    applySpeed()
                    startTicker()
                    return
                }
            } else if (preparing) {
                return
            }
        }
        load(url, fullUrl, token, knownDurationMs)
    }

    private fun load(url: String, fullUrl: String, token: String?, knownDurationMs: Int) {
        releasePlayer()
        activeUrl = url
        durationMs = knownDurationMs.coerceAtLeast(0)
        positionMs = 0
        progress = 0f
        failed = false
        preparing = true
        runCatching {
            val next = MediaPlayer()
            val headers = token?.takeIf { it.isNotBlank() }?.let { mapOf("Authorization" to "Bearer $it") } ?: emptyMap()
            next.setDataSource(context, Uri.parse(fullUrl), headers)
            next.setOnPreparedListener { mp ->
                preparing = false
                val real = mp.duration
                if (real > 0) durationMs = real
                mp.start()
                playing = true
                applySpeed()
                startTicker()
            }
            next.setOnCompletionListener {
                playing = false
                stopTicker()
                positionMs = 0
                progress = 0f
                runCatching { it.seekTo(0) }
            }
            next.setOnErrorListener { _, _, _ ->
                preparing = false
                playing = false
                failed = true
                stopTicker()
                true
            }
            next.prepareAsync()
            player = next
        }.onFailure {
            preparing = false
            failed = true
        }
    }

    /** Jump to [fraction] (0…1) of the active note; ignored for any other note. */
    fun seek(url: String, fraction: Float) {
        if (activeUrl != url || preparing) return
        val current = player ?: return
        val total = durationMs
        if (total <= 0) return
        val target = (fraction.coerceIn(0f, 1f) * total).toInt()
        runCatching { current.seekTo(target) }
        positionMs = target
        progress = target.toFloat() / total
    }

    fun cycleSpeed() {
        speed = chatNextSpeed(speed)
        if (playing) applySpeed()
    }

    /* Setting playback params on a *paused* player starts it on some releases, so the
     * speed is only pushed while playing and is re-applied on every start. */
    private fun applySpeed() {
        val current = player ?: return
        if (!playing) return
        runCatching { current.playbackParams = PlaybackParams().setSpeed(speed) }
    }

    fun pause() {
        if (!playing) return
        runCatching { player?.pause() }
        playing = false
        stopTicker()
    }

    fun release() {
        releasePlayer()
        activeUrl = null
        playing = false
        preparing = false
        positionMs = 0
        progress = 0f
    }

    private fun releasePlayer() {
        stopTicker()
        runCatching { player?.setOnPreparedListener(null) }
        runCatching { player?.release() }
        player = null
        playing = false
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                val current = player
                if (current != null && playing) {
                    val position = runCatching { current.currentPosition }.getOrDefault(0)
                    positionMs = position
                    if (durationMs > 0) progress = (position.toFloat() / durationMs).coerceIn(0f, 1f)
                }
                delay(80)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }
}

/** One controller for the conversation; paused when the app leaves the foreground, released on exit. */
@Composable
internal fun rememberChatVoiceController(): ChatVoiceController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember(context) { ChatVoiceController(context.applicationContext, scope) }
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) controller.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
        }
    }
    return controller
}

/* ── Recording ────────────────────────────────────────────────────────────── */

/** A finished recording: the m4a in the app cache and how long it ran. */
internal class ChatRecording(val file: File, val durationMs: Int)

internal class ChatVoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    val isRecording: Boolean get() = recorder != null

    fun elapsedMs(): Long = if (recorder == null) 0L else SystemClock.elapsedRealtime() - startedAt

    /** Raw 0…32767 loudness since the last call; 0 when idle. */
    fun amplitude(): Int = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)

    /** Starts capturing. False when the microphone or the encoder is unavailable. */
    fun start(): Boolean {
        if (recorder != null) return true
        val target = File(context.cacheDir, "pinbom-voice-${System.currentTimeMillis()}.m4a")
        val created = runCatching {
            @Suppress("DEPRECATION")
            val instance = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            try {
                instance.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(64_000)
                    setAudioSamplingRate(44_100)
                    setMaxDuration(MAX_DURATION_MS)
                    setOutputFile(target.absolutePath)
                    prepare()
                    start()
                }
            } catch (error: Throwable) {
                runCatching { instance.release() }
                throw error
            }
        }.getOrNull()
        if (created == null) {
            target.delete()
            return false
        }
        recorder = created
        file = target
        startedAt = SystemClock.elapsedRealtime()
        return true
    }

    /** Stops and returns the recording, or null when nothing usable was captured. */
    fun stop(): ChatRecording? {
        val active = recorder ?: return null
        val target = file
        val duration = (SystemClock.elapsedRealtime() - startedAt).toInt().coerceIn(0, MAX_DURATION_MS)
        recorder = null
        file = null
        /* stop() throws when the clip is too short to hold any audio; that is a
         * discard, not a crash. */
        val stopped = runCatching { active.stop() }.isSuccess
        runCatching { active.reset() }
        runCatching { active.release() }
        if (!stopped || target == null || !target.exists() || target.length() <= 0L) {
            target?.delete()
            return null
        }
        return ChatRecording(target, duration)
    }

    /** Throws the recording away and deletes its file. */
    fun cancel() {
        val active = recorder
        val target = file
        recorder = null
        file = null
        if (active != null) {
            runCatching { active.stop() }
            runCatching { active.reset() }
            runCatching { active.release() }
        }
        target?.delete()
    }

    companion object {
        const val MAX_DURATION_MS = 10 * 60 * 1000
        /** Shorter than this and a tap-and-release is treated as an accident. */
        const val MIN_DURATION_MS = 700
    }
}
