package ir.pinbom.app.ui.components

import android.icu.text.BreakIterator
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import java.util.Locale

/**
 * Resolves the default Telegram animated-emoji Lottie files by Unicode code
 * points. The message protocol deliberately remains plain Unicode text; only
 * the local renderer changes how a one-emoji message is displayed.
 *
 * The current data source is a public mirror of Telegram's animated-emoji
 * pack. Keep the base URL isolated here so it can be moved to PinBom's own CDN
 * without touching the message model or UI.
 */
private object TelegramAnimatedEmojiAssets {
    private const val BASE_URL =
        "https://saeedtahmtan.github.io/telemoji/lottie/animated/"

    fun urlFor(value: String): String? {
        val emoji = value.trim()
        if (!isSingleTelegramAnimatedEmoji(emoji)) return null

        // VS15/VS16 are presentation selectors, not separate artwork files.
        val codePoints = emoji.codePoints().toArray()
            .filterNot { it == 0xFE0E || it == 0xFE0F }
        if (codePoints.isEmpty()) return null

        val fileName = codePoints.joinToString("_") {
            "U+${it.toString(16).uppercase(Locale.ROOT)}"
        } + "_1.json"
        return BASE_URL + fileName
    }
}

/**
 * Returns true only for a single emoji grapheme (including flags, keycaps and
 * ZWJ sequences). Text such as "hello 😀" and two adjacent emoji are excluded.
 */
internal fun isSingleTelegramAnimatedEmoji(value: String): Boolean {
    val emoji = value.trim()
    if (emoji.isEmpty() || emoji.any(Char::isWhitespace)) return false

    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(emoji)
    if (iterator.first() != 0) return false
    if (iterator.next() != emoji.length) return false
    if (iterator.next() != BreakIterator.DONE) return false

    return emoji.codePoints().anyMatch { codePoint ->
        codePoint in 0x1F000..0x1FAFF ||
            codePoint in 0x2600..0x27BF ||
            codePoint in 0x2300..0x23FF ||
            codePoint in 0x2B00..0x2BFF ||
            codePoint == 0x20E3
    }
}

/**
 * Plays once when the message appears, like Telegram's default animated emoji.
 * Tapping the large emoji restarts the animation. If the remote animation is
 * unavailable, the original Unicode glyph remains visible as a safe fallback.
 */
@Composable
internal fun TelegramAnimatedEmoji(
    emoji: String,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
) {
    val url = remember(emoji) { TelegramAnimatedEmojiAssets.urlFor(emoji) }
    if (url == null) {
        Text(text = emoji, modifier = modifier, fontSize = (size.value * 0.72f).sp)
        return
    }

    val composition by rememberLottieComposition(LottieCompositionSpec.Url(url))
    var replayKey by remember(emoji) { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .size(size)
            .clickable { replayKey++ },
        contentAlignment = Alignment.Center,
    ) {
        if (composition == null) {
            Text(text = emoji, fontSize = (size.value * 0.72f).sp)
        } else {
            key(replayKey) {
                val progress by animateLottieCompositionAsState(
                    composition = composition,
                    iterations = 1,
                    isPlaying = true,
                    restartOnPlay = true,
                )
                LottieAnimation(
                    composition = composition,
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
