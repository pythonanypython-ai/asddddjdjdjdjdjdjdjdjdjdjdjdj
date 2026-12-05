package ir.pinbom.app.ui.screens

import androidx.compose.runtime.Immutable
import ir.pinbom.app.data.chat.ChatMessage
import ir.pinbom.app.ui.components.isSingleTelegramAnimatedEmoji
import ir.pinbom.app.ui.theme.faDigits
import ir.pinbom.app.ui.theme.parseTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.SimpleTimeZone
import java.util.TimeZone

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · chat timeline (pure, unit-tested)
 *
 *  Everything here is plain Kotlin with no Compose in it, so it runs in a unit
 *  test and — more importantly — runs *once per message list change* instead of
 *  once per recomposition. The previous version built a SimpleDateFormat and
 *  compiled a Regex for every message every time the list changed; that is where
 *  a long conversation started to stutter. Now:
 *
 *   • formatters are cached per thread and zone,
 *   • regexes are compiled once,
 *   • an instant is parsed once per timestamp string (small LRU),
 *   • the clock label and the grouping flags are computed here and carried on the
 *     row, so a bubble never parses a date while it is being drawn.
 * ──────────────────────────────────────────────────────────────────────────── */

/** Consecutive messages from one sender closer than this share a visual group. */
internal const val CHAT_GROUP_WINDOW_MS = 5 * 60 * 1000L

internal sealed interface ChatTimelineRow {
    val key: String

    data class Day(val dayKey: String) : ChatTimelineRow {
        override val key: String get() = "day:$dayKey"
    }

    /**
     * [joinedAbove] / [joinedBelow]: the neighbour in that direction is from the
     * same sender within [CHAT_GROUP_WINDOW_MS] on the same day, so the bubbles
     * tighten up and only the last one of a group keeps its tail.
     * [clock] is the local "HH:mm" (ASCII digits); the bubble localises it.
     */
    @Immutable
    data class Message(
        val message: ChatMessage,
        val joinedAbove: Boolean = false,
        val joinedBelow: Boolean = false,
        val clock: String = "",
    ) : ChatTimelineRow {
        /* The optimistic copy ("local:<client id>") and the confirmed copy share a
         * client id, so the row keeps its identity — no flicker, no lost scroll
         * anchor — when the server answers. */
        override val key: String get() = "msg:${message.client_message_id.ifBlank { message.id }}"
    }
}

/** Inserts one day pill wherever the local calendar day changes, and groups bubbles. */
internal fun chatTimeline(messages: List<ChatMessage>): List<ChatTimelineRow> {
    val zone = TimeZone.getDefault()
    val out = ArrayList<ChatTimelineRow>(messages.size + 4)
    var lastDay: String? = null
    var prevIndex = -1
    var prevInstant = Long.MIN_VALUE
    var prevSender = ""
    var prevDayOfPrev = ""

    messages.forEach { message ->
        val instant = chatInstantMillis(message.created_at)
        val day = if (instant == null) "" else formatDay(instant, zone)
        val clock = if (instant == null) legacyClock(message.created_at) else formatClock(instant, zone)
        val sender = senderKey(message)

        val newDay = day.isNotBlank() && day != lastDay
        if (newDay) {
            out += ChatTimelineRow.Day(day)
            lastDay = day
        }

        val joined = !newDay &&
            prevIndex >= 0 &&
            sender.isNotEmpty() &&
            sender == prevSender &&
            instant != null &&
            prevInstant != Long.MIN_VALUE &&
            day == prevDayOfPrev &&
            instant - prevInstant in 0..CHAT_GROUP_WINDOW_MS

        if (joined) {
            val previous = out[prevIndex] as ChatTimelineRow.Message
            out[prevIndex] = previous.copy(joinedBelow = true)
        }
        out += ChatTimelineRow.Message(message, joinedAbove = joined, clock = clock)
        prevIndex = out.lastIndex
        prevInstant = instant ?: Long.MIN_VALUE
        prevSender = sender
        prevDayOfPrev = day
    }
    return out
}

private fun senderKey(message: ChatMessage): String = when {
    message.sender_id > 0L -> "id:${message.sender_id}"
    message.sender.id > 0L -> "id:${message.sender.id}"
    message.sender.username.isNotBlank() -> "u:${message.sender.username.lowercase(Locale.ROOT)}"
    else -> ""
}

/* ── Formatting ───────────────────────────────────────────────────────────── */

private val dayFormats = ThreadLocal<HashMap<String, SimpleDateFormat>>()
private val clockFormats = ThreadLocal<HashMap<String, SimpleDateFormat>>()

private fun cachedFormat(
    holder: ThreadLocal<HashMap<String, SimpleDateFormat>>,
    pattern: String,
    zone: TimeZone,
): SimpleDateFormat {
    val map = holder.get() ?: HashMap<String, SimpleDateFormat>().also { holder.set(it) }
    return map.getOrPut(zone.id) { SimpleDateFormat(pattern, Locale.ROOT).apply { timeZone = zone } }
}

private fun formatDay(instant: Long, zone: TimeZone): String =
    cachedFormat(dayFormats, "yyyy-MM-dd", zone).format(Date(instant))

private fun formatClock(instant: Long, zone: TimeZone): String =
    cachedFormat(clockFormats, "HH:mm", zone).format(Date(instant))

/** The local calendar day ("2026-11-30") of an API timestamp, or "" if unknown. */
internal fun chatDayKey(value: String, zone: TimeZone = TimeZone.getDefault()): String {
    val instant = chatInstantMillis(value) ?: return ""
    return formatDay(instant, zone)
}

/** "10:04" in the given zone, or "" when the timestamp is not parseable. */
internal fun chatClockOf(value: String, zone: TimeZone = TimeZone.getDefault()): String {
    val instant = chatInstantMillis(value) ?: return legacyClock(value)
    return formatClock(instant, zone)
}

/** The current instant as the ISO string the API uses; safe on API 24 (no java.time). */
internal fun chatNowIso(): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date())

/** A clock label in the app's digits. */
internal fun chatLocalizedClock(clock: String, persian: Boolean): String =
    if (persian) faDigits(clock) else clock

/** «۲۰ آبان ۱۴۰۵» / “30 Nov 2026”; the ISO day if the platform cannot format it. */
internal fun chatDayDate(dayKey: String, locale: Locale): String {
    val parts = chatDateParts(dayKey) ?: return dayKey
    val date = GregorianCalendar(parts[0], parts[1] - 1, parts[2], 12, 0, 0).time
    val formatted = formatChatDay(date, locale) ?: return dayKey
    return if (locale.language == "fa") faDigits(formatted) else formatted
}

/** ICU first (fa-IR gives the Persian calendar), java.text only as a fallback. */
private fun formatChatDay(date: Date, locale: Locale): String? = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= 26) {
        android.icu.text.SimpleDateFormat("d MMM yyyy", android.icu.util.ULocale.forLocale(locale)).apply {
            timeZone = android.icu.util.TimeZone.getDefault()
        }.format(date)
    } else {
        SimpleDateFormat("d MMM yyyy", locale).format(date)
    }
}.getOrNull()

/**
 * Whole days from [dayKey] to [todayKey]; null when either is not a day.
 * Counted on the decoded calendar — difference between the two local
 * midnights — so a DST switch inside the span cannot turn 1 day into 0.
 */
internal fun chatDaysBetween(dayKey: String, todayKey: String): Int? {
    val from = chatDateParts(dayKey) ?: return null
    val to = chatDateParts(todayKey) ?: return null
    val zone = TimeZone.getDefault()
    fun midnight(parts: IntArray): Long =
        GregorianCalendar(zone).apply {
            clear()
            set(parts[0], parts[1] - 1, parts[2], 0, 0, 0)
        }.timeInMillis
    return Math.round((midnight(to) - midnight(from)) / 86_400_000.0).toInt()
}

private val DAY_KEY = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

/** "2026-11-30" → [2026, 11, 30]; null for anything else. */
internal fun chatDateParts(dayKey: String): IntArray? {
    val match = DAY_KEY.matchEntire(dayKey.trim()) ?: return null
    val (year, month, day) = match.destructured
    return intArrayOf(year.toInt(), month.toInt(), day.toInt())
}

/* ── Timestamps ───────────────────────────────────────────────────────────── */

private val CHAT_INSTANT = Regex(
    "^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[T ](\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:[.,](\\d{1,9}))?)?\\s*(Z|[+-]\\d{2}(?::?\\d{2})?)?$",
    RegexOption.IGNORE_CASE,
)

private const val UNPARSEABLE = Long.MIN_VALUE

/* A timestamp string always maps to the same instant, so parse each one once. A
 * chat page is ~30 messages and a long conversation a few hundred; 1024 entries
 * covers the realistic working set. Access is synchronised because tests and
 * Compose can touch it from different threads. */
private val instantCache = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 1024
}

/** The instant in epoch milliseconds, or null when [value] is not a timestamp. */
internal fun chatInstantMillis(value: String): Long? {
    if (value.isBlank()) return null
    val cached = synchronized(instantCache) { instantCache[value] }
    if (cached != null) return cached.takeIf { it != UNPARSEABLE }
    val parsed = parseChatInstant(value)?.time
    synchronized(instantCache) { instantCache[value] = parsed ?: UNPARSEABLE }
    return parsed
}

/**
 * Parses the API's timestamps and returns the real instant.
 *
 * Accepted: `2026-11-30T10:04:05Z`, the same with `+03:30`, `+0330` or `+03`,
 * with 0-9 fractional digits (Go's RFC3339Nano and `Instant.toString()` both
 * print more than three), and the bare `2026-11-30 09:05:07` / `2026-11-30`.
 *
 * A timestamp with no offset is UTC. That is what the server's database writes
 * and what the rest of the app assumes (see `parseTimestamp`). Anything the
 * strict regex rejects falls back to the app-wide [parseTimestamp].
 */
private fun parseChatInstant(value: String): Date? {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return null
    val match = CHAT_INSTANT.matchEntire(trimmed)
        ?: return parseTimestamp(trimmed)?.let { Date(it) }
    val g = match.groupValues
    val offset = g[8]
    val parsedZone: TimeZone = when {
        offset.isBlank() || offset.equals("Z", ignoreCase = true) -> TimeZone.getTimeZone("UTC")
        else -> {
            /* A fixed-offset zone is built from the digits themselves: a lookup
             * by id would silently fall back to GMT. */
            val digits = offset.drop(1).replace(":", "")
            val minutes = digits.take(2).toInt() * 60 + digits.drop(2).take(2).ifBlank { "0" }.toInt()
            val sign = if (offset.startsWith("-")) -1 else 1
            SimpleTimeZone(sign * minutes * 60_000, "chat-offset")
        }
    }
    val calendar = GregorianCalendar(parsedZone)
    calendar.isLenient = false
    calendar.clear()
    calendar.set(
        g[1].toInt(), g[2].toInt() - 1, g[3].toInt(),
        g[4].ifBlank { "0" }.toInt(),
        g[5].ifBlank { "0" }.toInt(),
        g[6].ifBlank { "0" }.toInt(),
    )
    if (g[7].isNotBlank()) calendar.set(Calendar.MILLISECOND, g[7].take(3).padEnd(3, '0').toInt())
    return runCatching { calendar.time }.getOrNull()
}

private val LEGACY_CLOCK = Regex("^\\d{1,2}:\\d{2}$")

/** A bare "HH:mm" (very old servers) has no date to convert, so it is shown as sent. */
private fun legacyClock(value: String): String {
    val bare = value.trim()
    return if (LEGACY_CLOCK.matches(bare)) bare else ""
}

/* ── Voice ────────────────────────────────────────────────────────────────── */

/** Stable waveform for a voice note: 26 bars, 0.25…1.0, derived from the URL. */
internal fun chatWaveform(seed: String, bars: Int = 26): List<Float> {
    var state = seed.fold(7L) { acc, char -> acc * 31 + char.code }
    if (state == 0L) state = 11L
    return List(bars) {
        state = state * 6364136223846793005L + 1442695040888963407L
        val unit = ((state ushr 33).toInt() and 0x7FFF).toFloat() / 0x7FFF.toFloat()
        (0.25f + unit * 0.75f)
    }
}

/** "1:05" for 65 000 ms. */
internal fun chatDuration(durationMs: Int): String {
    val totalSeconds = (durationMs / 1000).coerceAtLeast(0)
    return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

/**
 * The next playback speed in the 1× → 1.5× → 2× → 1× cycle of the voice speed
 * chip. Pure so the cycle is testable.
 */
internal fun chatNextSpeed(current: Float): Float = when {
    current < 1.25f -> 1.5f
    current < 1.75f -> 2f
    else -> 1f
}

/**
 * Loudness 0…1 from a MediaRecorder `maxAmplitude` sample (0…32767). The curve
 * is deliberately not linear: speech sits low on the raw scale, and a linear map
 * would draw a near-flat line.
 */
internal fun chatAmplitudeLevel(raw: Int): Float {
    val unit = (raw.coerceIn(0, 32_767) / 32_767f)
    return Math.pow(unit.toDouble(), 0.45).toFloat().coerceIn(0.06f, 1f)
}

/* ── Text ─────────────────────────────────────────────────────────────────── */

/**
 * The direction of the first strongly-directional character: true for RTL
 * (Persian/Arabic/Hebrew), false for LTR, null when the text has none (digits,
 * emoji, punctuation). The bubble lays itself out in that direction so an
 * English message inside a Persian UI keeps its time and ticks on the correct
 * side of the text instead of overlapping it.
 */
internal fun chatTextIsRtl(text: String): Boolean? {
    var index = 0
    while (index < text.length) {
        val cp = text.codePointAt(index)
        when (Character.getDirectionality(cp)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            -> return true

            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            else -> Unit
        }
        index += Character.charCount(cp)
    }
    return null
}

private val CHAT_URL = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>\"']+")
private const val URL_TRAILING = ".,;:!?)]}»«،؛؟…"

/** The character ranges of web links in [text], without trailing punctuation. */
internal fun chatLinkRanges(text: String): List<IntRange> {
    if (text.length < 4 || (!text.contains("http", ignoreCase = true) && !text.contains("www.", ignoreCase = true))) {
        return emptyList()
    }
    return CHAT_URL.findAll(text).mapNotNull { match ->
        var end = match.range.last
        while (end > match.range.first && text[end] in URL_TRAILING) end--
        (match.range.first..end).takeIf { it.last - it.first >= 4 }
    }.toList()
}

/** A link as the browser needs it: `www.` gets a scheme. */
internal fun chatLinkTarget(raw: String): String =
    if (raw.startsWith("www.", ignoreCase = true)) "https://$raw" else raw

/**
 * How many emoji a message is made of when it contains nothing else (1–3), else
 * 0. Such a message is drawn large, without a bubble, like every messenger does.
 * A grapheme counts as an emoji by the same rule the animated-emoji renderer
 * uses, so flags, keycaps and ZWJ sequences stay one unit.
 */
internal fun chatEmojiOnlyCount(value: String): Int {
    val text = value.trim()
    if (text.isEmpty() || text.length > 24) return 0
    val iterator = android.icu.text.BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(text)
    var count = 0
    var start = iterator.first()
    var end = iterator.next()
    while (end != android.icu.text.BreakIterator.DONE) {
        val grapheme = text.substring(start, end)
        if (grapheme.isNotBlank()) {
            if (!isSingleTelegramAnimatedEmoji(grapheme)) return 0
            count++
            if (count > 3) return 0
        }
        start = end
        end = iterator.next()
    }
    return count
}

/* ── Drafts ───────────────────────────────────────────────────────────────── */

/**
 * Unsent text per conversation, kept for the life of the process so leaving a chat
 * (or the app being backgrounded and the screen recreated) does not eat what was
 * being typed. A blank draft removes the entry.
 */
internal object ChatDraftStore {
    private val drafts = HashMap<String, String>()

    @Synchronized
    fun get(conversationId: String): String = drafts[conversationId].orEmpty()

    @Synchronized
    fun put(conversationId: String, text: String) {
        if (text.isBlank()) drafts.remove(conversationId) else drafts[conversationId] = text
    }
}
