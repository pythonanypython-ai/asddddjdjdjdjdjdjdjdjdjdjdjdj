package ir.pinbom.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.pinbom.app.R
import ir.pinbom.app.data.chat.CHAT_SEND_FAILED
import ir.pinbom.app.data.chat.CHAT_SEND_PENDING
import ir.pinbom.app.data.chat.ChatForwardedPin
import ir.pinbom.app.data.chat.ChatMedia
import ir.pinbom.app.data.chat.ChatMessage
import ir.pinbom.app.ui.components.PinImage
import ir.pinbom.app.ui.components.TelegramAnimatedEmoji
import ir.pinbom.app.ui.components.icons.ChatIcons
import ir.pinbom.app.ui.components.icons.PinBomIcons
import ir.pinbom.app.ui.components.imageUrl
import ir.pinbom.app.ui.components.isSingleTelegramAnimatedEmoji
import ir.pinbom.app.ui.theme.Dimens
import ir.pinbom.app.ui.theme.Localizer
import ir.pinbom.app.ui.theme.PinBomShape
import ir.pinbom.app.ui.theme.PinBomText
import ir.pinbom.app.ui.theme.PinBomTheme
import ir.pinbom.app.ui.theme.faDigits
import ir.pinbom.app.ui.theme.pinbomClick
import ir.pinbom.app.ui.theme.reduceMotion
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.launch

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · chat bubbles
 *
 *  What changed and why (the old bubble was the main source of lag):
 *   • no shadow() and no per-bubble gradient + hairline stack — a soft shadow on
 *     every row of a LazyColumn forces an offscreen layer per item; a flat fill
 *     costs nothing. Own bubbles are one cheap two-stop gradient.
 *   • the swipe-to-reply offset is read only inside graphicsLayer, so dragging a
 *     bubble no longer recomposes it on every pixel.
 *   • the clock and the grouping flags arrive precomputed on the row; the bubble
 *     never parses a date.
 *   • no BoxWithConstraints (a sub-composition per row): the width cap is a plain
 *     layout modifier.
 *   • time + ticks live on the last line of the text when it fits (inline
 *     placeholder), like Telegram, instead of always costing a line of their own.
 *   • the text lays out in ITS OWN direction, so an English message in a Persian
 *     UI keeps its time on the correct side instead of overlapping the words.
 *   • every glyph that used to be an emoji in the chrome — reactions, empty
 *     states, send marks — is a vector.
 * ──────────────────────────────────────────────────────────────────────────── */

private val BubbleRadius = 16.dp
private val BubbleTail = 4.dp

/** Reactions are real emoji, exactly as typed: they are content, not interface. */
@Composable
internal fun ChatReactionIcon(emoji: String, size: Dp, modifier: Modifier = Modifier) {
    Text(text = emoji, fontSize = (size.value * 0.86f).sp, modifier = modifier)
}

/** Caps the width at [fraction] of what the parent offers (and at [cap]) without a sub-composition. */
private fun Modifier.maxWidthFraction(fraction: Float, cap: Dp): Modifier = layout { measurable, constraints ->
    val limit = minOf((constraints.maxWidth * fraction).toInt(), cap.roundToPx()).coerceAtLeast(0)
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = limit))
    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
}

/* ── Day pill ─────────────────────────────────────────────────────────────── */

@Composable
private fun chatDayLabel(dayKey: String): String {
    val todayKey = remember { chatDayKey(chatNowIso()) }
    val daysAgo = remember(dayKey, todayKey) { chatDaysBetween(dayKey, todayKey) }
    val persian = Localizer.isPersian
    val dateLabel = remember(dayKey, persian) {
        chatDayDate(dayKey, if (persian) java.util.Locale("fa", "IR") else java.util.Locale.ENGLISH)
    }
    return when (daysAgo) {
        0 -> stringResource(R.string.chat_day_today)
        1 -> stringResource(R.string.time_yesterday)
        else -> dateLabel
    }
}

@Composable
internal fun ChatDayPill(dayKey: String, modifier: Modifier = Modifier) {
    val label = chatDayLabel(dayKey)
    Row(modifier.fillMaxWidth().padding(top = Dimens.md, bottom = Dimens.xs), horizontalArrangement = Arrangement.Center) {
        Text(
            text = label,
            style = ChatType.label(chatFontFor(null, Localizer.isPersian)),
            color = PinBomTheme.colors.textSecondary,
            modifier = Modifier
                .clip(PinBomShape.pill)
                .background(PinBomTheme.colors.surfaceGrey)
                .padding(horizontal = 11.dp, vertical = 3.dp),
        )
    }
}

/** The day chip that floats at the top while the list is being scrolled, like Telegram's. */
@Composable
internal fun ChatFloatingDay(dayKey: String, modifier: Modifier = Modifier) {
    val colors = PinBomTheme.colors
    Text(
        text = chatDayLabel(dayKey),
        style = ChatType.label(chatFontFor(null, Localizer.isPersian)),
        color = colors.textPrimary,
        modifier = modifier
            .clip(PinBomShape.pill)
            .background(colors.surface)
            .border(1.dp, colors.divider, PinBomShape.pill)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/* ── Typing bubble ────────────────────────────────────────────────────────── */

@Composable
internal fun ChatTypingBubble(modifier: Modifier = Modifier) {
    val colors = PinBomTheme.colors
    val still = reduceMotion()
    val transition = rememberInfiniteTransition(label = "chatTyping")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "chatTypingPhase",
    )
    val dot = colors.textTertiary
    Box(modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier
                .clip(RoundedCornerShape(BubbleRadius, BubbleRadius, BubbleRadius, BubbleTail))
                .background(colors.surface)
                .border(1.dp, colors.divider, RoundedCornerShape(BubbleRadius, BubbleRadius, BubbleRadius, BubbleTail))
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            Canvas(Modifier.size(width = 30.dp, height = 12.dp)) {
                val radius = 3.dp.toPx()
                val gap = (size.width - radius * 6f) / 2f
                for (index in 0..2) {
                    val t = if (still) 0f else ((phase.value - index * 0.18f) % 1f + 1f) % 1f
                    val lift = if (t < 0.5f) sin(t * 2f * PI.toFloat()) * 3.dp.toPx() else 0f
                    drawCircle(
                        color = dot.copy(alpha = if (still) 0.7f else 0.45f + 0.55f * (lift / 3.dp.toPx()).coerceIn(0f, 1f)),
                        radius = radius,
                        center = Offset(radius + index * (radius * 2f + gap), size.height / 2f - lift),
                    )
                }
            }
        }
    }
}

/* ── Message row ──────────────────────────────────────────────────────────── */

@Composable
internal fun ChatMessageRow(
    row: ChatTimelineRow.Message,
    mine: Boolean,
    baseUrl: String,
    accessToken: String?,
    voice: ChatVoiceController,
    highlighted: Boolean,
    onLongPress: (ChatMessage) -> Unit,
    onSwipeReply: (ChatMessage) -> Unit,
    onDoubleTap: (ChatMessage) -> Unit,
    onReplyPreviewClick: (String) -> Unit,
    onPinClick: (Long) -> Unit,
    onReaction: (ChatMessage, String) -> Unit,
    onRetry: (ChatMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val message = row.message
    val colors = PinBomTheme.colors
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val persian = Localizer.isPersian
    val clock = remember(row.clock, persian) { chatLocalizedClock(row.clock, persian) }
    val uiFont = chatFontFor(null, persian)

    /* Swipe-to-reply: [pull] is how far the bubble has travelled toward the
     * reading start (left in English, right in Persian). It is only ever read
     * inside graphicsLayer lambdas, so a drag never recomposes this bubble. */
    val threshold = with(density) { 60.dp.toPx() }
    val maxPull = with(density) { 88.dp.toPx() }
    var pull by remember(message.id) { mutableFloatStateOf(0f) }
    var armed by remember(message.id) { mutableStateOf(false) }
    val direction = if (rtl) 1f else -1f

    /* Double-tap = quick heart: the heart floats up from the bubble. */
    var burstKey by remember(message.id) { mutableIntStateOf(0) }
    val burst = remember(message.id) { Animatable(0f) }
    LaunchedEffect(burstKey) {
        if (burstKey > 0) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(650))
        }
    }

    val flash by animateFloatAsState(
        targetValue = if (highlighted) 1f else 0f,
        animationSpec = tween(if (highlighted) 120 else 700),
        label = "chatFlash",
    )

    val emojiCount = remember(message.body) { chatEmojiOnlyCount(message.body) }
    val bare = emojiCount > 0 &&
        message.reply_preview == null &&
        message.forwarded_pin == null &&
        !message.forwarded_pin_removed &&
        message.media.isEmpty() &&
        message.reactions.isEmpty()

    val bubbleColor = if (mine) colors.primary else colors.surface
    val textColor = if (mine) onPrimary else colors.textPrimary
    val metaColor = if (mine) onPrimary.copy(alpha = 0.74f) else colors.textTertiary
    val linkColor = if (mine) onPrimary else colors.primary

    val shape = remember(mine, row.joinedAbove) {
        /* The sender's side keeps a small corner at the bottom (the tail) and, when
         * the bubble continues a group, at the top too. Start/End mirror with RTL. */
        val senderTop = if (row.joinedAbove) BubbleTail else BubbleRadius
        if (mine) {
            RoundedCornerShape(topStart = BubbleRadius, topEnd = senderTop, bottomEnd = BubbleTail, bottomStart = BubbleRadius)
        } else {
            RoundedCornerShape(topStart = senderTop, topEnd = BubbleRadius, bottomEnd = BubbleRadius, bottomStart = BubbleTail)
        }
    }
    val brush = remember(bubbleColor, mine) {
        if (mine) Brush.verticalGradient(listOf(lerp(bubbleColor, Color.White, 0.10f), bubbleColor)) else null
    }

    Box(
        modifier
            .fillMaxWidth()
            .padding(top = if (row.joinedAbove) 2.dp else 6.dp),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        /* The reply glyph waits at the end side and fades in as the bubble slides. */
        Icon(
            imageVector = PinBomIcons.Reply,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(horizontal = Dimens.md)
                .size(20.dp)
                .graphicsLayer {
                    val unit = (pull / threshold).coerceIn(0f, 1f)
                    alpha = unit
                    val scale = 0.6f + 0.4f * unit
                    scaleX = scale
                    scaleY = scale
                },
        )

        Column(
            Modifier
                .maxWidthFraction(0.80f, 360.dp)
                .graphicsLayer { translationX = pull * direction }
                .pointerInput(message.id) {
                    detectTapGestures(
                        onDoubleTap = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            burstKey += 1
                            onDoubleTap(message)
                        },
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPress(message)
                        },
                    )
                }
                .pointerInput(message.id, rtl) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            val towardStart = dragAmount * direction
                            pull = (pull + towardStart).coerceIn(0f, maxPull)
                            if (!armed && pull >= threshold) {
                                armed = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            } else if (armed && pull < threshold) {
                                armed = false
                            }
                            change.consume()
                        },
                        onDragEnd = {
                            val fire = pull >= threshold
                            armed = false
                            scope.launch { animate(pull, 0f, animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f)) { value, _ -> pull = value } }
                            if (fire) onSwipeReply(message)
                        },
                        onDragCancel = {
                            armed = false
                            scope.launch { animate(pull, 0f) { value, _ -> pull = value } }
                        },
                    )
                }
                .then(
                    if (bare) Modifier
                    else Modifier
                        .clip(shape)
                        .then(if (brush != null) Modifier.background(brush) else Modifier.background(bubbleColor))
                        .then(if (mine) Modifier else Modifier.border(1.dp, colors.divider, shape))
                        .drawWithContent {
                            drawContent()
                            if (flash > 0.01f) drawRect(colors.primary.copy(alpha = 0.26f * flash))
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ),
        ) {
            message.forwarded_pin?.let { pin ->
                ChatPinCard(pin = pin, baseUrl = baseUrl, mine = mine, onClick = { onPinClick(pin.id) })
                if (message.body.isNotBlank() || message.reactions.isNotEmpty()) Spacer(Modifier.height(6.dp))
            }
            if (message.forwarded_pin_removed) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(PinBomIcons.PushPin, contentDescription = null, tint = metaColor, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.chat_deleted_pin), style = ChatType.small(uiFont), color = metaColor)
                }
                Spacer(Modifier.height(4.dp))
            }
            message.reply_preview?.let { preview ->
                val quoteBg = if (mine) onPrimary.copy(alpha = 0.16f) else colors.primary.copy(alpha = 0.08f)
                val accent = if (mine) onPrimary else colors.primary
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(quoteBg)
                        .pinbomClick(pressedScale = 0.99f, onClick = { onReplyPreviewClick(preview.id) })
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(2.5.dp).height(32.dp).background(accent))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                        Text(
                            text = preview.sender_name,
                            style = ChatType.label(uiFont),
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = preview.body.ifBlank { stringResource(R.string.chat_reply_preview) },
                            style = ChatType.small(uiFont),
                            color = if (mine) onPrimary.copy(alpha = 0.86f) else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
            }
            message.media.forEach { media ->
                if (media.type == "voice") {
                    ChatVoiceBubble(media = media, baseUrl = baseUrl, token = accessToken, voice = voice, mine = mine)
                    Spacer(Modifier.height(2.dp))
                }
            }

            val hasBody = message.body.isNotBlank()
            val standaloneMeta = !hasBody || bare
            val meta: @Composable (Modifier) -> Unit = { metaModifier ->
                ChatMeta(
                    clock = clock,
                    edited = message.edited_at.isNotBlank(),
                    mine = mine,
                    sendState = message.send_state,
                    read = message.read_by_peer,
                    tint = metaColor,
                    font = uiFont,
                    readTint = if (mine) onPrimary else colors.primary,
                    onRetry = { onRetry(message) },
                    modifier = metaModifier,
                )
            }

            if (hasBody) {
                when {
                    bare && emojiCount == 1 && isSingleTelegramAnimatedEmoji(message.body) -> TelegramAnimatedEmoji(
                        emoji = message.body.trim(),
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        size = 72.dp,
                    )

                    bare -> Text(
                        text = message.body.trim(),
                        fontSize = 34.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )

                    else -> ChatBodyText(
                        body = message.body,
                        textColor = textColor,
                        linkColor = linkColor,
                        meta = meta,
                        reserve = metaReserve(clock, message.edited_at.isNotBlank(), mine),
                        fillWidth = message.reply_preview != null || message.forwarded_pin != null,
                    )
                }
            }

            if (message.reactions.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                ChatReactionRow(message = message, mine = mine, onReaction = onReaction)
            }

            if (standaloneMeta) {
                Spacer(Modifier.height(if (bare) 2.dp else 3.dp))
                meta(Modifier.align(Alignment.End))
            }
        }

        Text(
            text = "\u2764\uFE0F",
            fontSize = 46.sp,
            modifier = Modifier
                .align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 28.dp)
                .graphicsLayer {
                    val t = burst.value
                    alpha = if (t <= 0f || t >= 1f) 0f else 1f - ((t - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    val scale = 0.4f + 0.9f * (t * 2.2f).coerceAtMost(1f)
                    scaleX = scale
                    scaleY = scale
                    translationY = -t * 36.dp.toPx()
                },
        )
    }
}

/** Width the clock, the "edited" label and the tick need, so the text can leave room for them. */
private fun metaReserve(clock: String, edited: Boolean, mine: Boolean): Dp {
    /* Leave a small safety margin for Persian/Arabic numerals and font scaling.
     * Metadata is rendered inside this exact inline slot, never over the text. */
    var width = 11f + clock.length * 6.2f
    if (edited) width += 38f
    if (mine) width += 21f
    return width.dp
}

/* ── Body text with the time on its last line ─────────────────────────────── */

@Composable
private fun ChatBodyText(
    body: String,
    textColor: Color,
    linkColor: Color,
    meta: @Composable (Modifier) -> Unit,
    reserve: Dp,
    fillWidth: Boolean,
) {
    val density = LocalDensity.current
    val outer = LocalLayoutDirection.current
    val direction = when (chatTextIsRtl(body)) {
        true -> LayoutDirection.Rtl
        false -> LayoutDirection.Ltr
        null -> outer
    }
    val reserveSp = with(density) { reserve.toSp() }
    val font = chatFontFor(chatTextIsRtl(body), outer == LayoutDirection.Rtl)
    val annotated = remember(body, linkColor) {
        buildAnnotatedString {
            var cursor = 0
            chatLinkRanges(body).forEach { range ->
                if (range.first > cursor) append(body.substring(cursor, range.first))
                val raw = body.substring(range.first, range.last + 1)
                withLink(
                    LinkAnnotation.Url(
                        url = chatLinkTarget(raw),
                        styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                    ),
                ) { append(raw) }
                cursor = range.last + 1
            }
            if (cursor < body.length) append(body.substring(cursor))
            append(' ')
            appendInlineContent("meta", "·")
        }
    }
    val inline = mapOf(
        "meta" to InlineTextContent(
            Placeholder(width = reserveSp, height = 16.sp, placeholderVerticalAlign = PlaceholderVerticalAlign.TextBottom),
        ) {
            /* Draw the actual time/ticks inside the reserved text slot. Overlaying
             * a second Row at BottomEnd let long Persian words run underneath it. */
            meta(Modifier)
        },
    )
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(if (fillWidth) Modifier.fillMaxWidth() else Modifier) {
            Text(
                text = annotated,
                inlineContent = inline,
                style = ChatType.body(font),
                color = textColor,
            )
        }
    }
}

/* ── Meta: edited, time, delivery state ───────────────────────────────────── */

@Composable
private fun ChatMeta(
    clock: String,
    edited: Boolean,
    mine: Boolean,
    sendState: Int,
    read: Boolean,
    tint: Color,
    font: androidx.compose.ui.text.font.FontFamily,
    readTint: Color,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (edited) {
            Text(stringResource(R.string.chat_edited), style = ChatType.meta(font), color = tint, maxLines = 1)
            Spacer(Modifier.width(3.dp))
        }
        Text(
            text = clock.ifBlank { stringResource(R.string.chat_now) },
            style = ChatType.meta(font),
            color = tint,
            maxLines = 1,
        )
        if (mine) {
            Spacer(Modifier.width(2.dp))
            when (sendState) {
                CHAT_SEND_PENDING -> Icon(
                    imageVector = ChatIcons.Clock,
                    contentDescription = stringResource(R.string.chat_sending),
                    tint = tint,
                    modifier = Modifier.size(12.dp),
                )

                CHAT_SEND_FAILED -> Icon(
                    imageVector = ChatIcons.AlertCircle,
                    contentDescription = stringResource(R.string.chat_retry),
                    tint = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .pinbomClick(pressedScale = 0.85f, role = Role.Button, onClick = onRetry),
                )

                else -> Icon(
                    imageVector = if (read) ChatIcons.TickDouble else ChatIcons.TickSingle,
                    contentDescription = if (read) stringResource(R.string.chat_read) else stringResource(R.string.chat_sent),
                    tint = if (read) readTint else tint,
                    modifier = Modifier.size(if (read) 16.dp else 14.dp),
                )
            }
        }
    }
}

/* ── Reactions ────────────────────────────────────────────────────────────── */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatReactionRow(message: ChatMessage, mine: Boolean, onReaction: (ChatMessage, String) -> Unit) {
    val colors = PinBomTheme.colors
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        message.reactions.forEach { reaction ->
            val chipBg = when {
                reaction.mine && mine -> onPrimary.copy(alpha = 0.30f)
                reaction.mine -> colors.primary.copy(alpha = 0.16f)
                mine -> onPrimary.copy(alpha = 0.14f)
                else -> colors.surfaceGrey
            }
            val chipText = when {
                mine -> onPrimary
                reaction.mine -> colors.primary
                else -> colors.textSecondary
            }
            Row(
                Modifier
                    .clip(PinBomShape.pill)
                    .background(chipBg)
                    .pinbomClick(pressedScale = 0.92f, role = Role.Button, onClick = { onReaction(message, reaction.emoji) })
                    .padding(start = 5.dp, end = 7.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChatReactionIcon(reaction.emoji, size = 15.dp)
                if (reaction.count > 1) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = Localizer.number(reaction.count),
                        style = ChatType.meta(chatFontFor(null, Localizer.isPersian)),
                        color = chipText,
                        fontWeight = if (reaction.mine) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/* ── Forwarded pin ────────────────────────────────────────────────────────── */

@Composable
private fun ChatPinCard(pin: ChatForwardedPin, baseUrl: String, mine: Boolean, onClick: () -> Unit) {
    val colors = PinBomTheme.colors
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val cardShape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .widthIn(max = 280.dp)
            .fillMaxWidth()
            .clip(cardShape)
            .background(if (mine) onPrimary.copy(alpha = 0.14f) else colors.surfaceGrey)
            .pinbomClick(pressedScale = 0.985f, role = Role.Button, onClick = onClick)
            .padding(6.dp),
    ) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PinBomIcons.PushPin, contentDescription = null, tint = if (mine) onPrimary else colors.primary, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.chat_pin_forwarded),
                style = ChatType.meta(chatFontFor(null, Localizer.isPersian)),
                color = if (mine) onPrimary else colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (pin.image_url.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            PinImage(
                url = imageUrl(baseUrl, pin.image_url),
                seed = pin.id,
                contentDescription = pin.title,
                modifier = Modifier.fillMaxWidth().aspectRatio(1.3f),
                shape = RoundedCornerShape(10.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = pin.title,
            style = ChatType.body(chatFontFor(null, Localizer.isPersian)).copy(fontWeight = FontWeight.SemiBold),
            color = if (mine) onPrimary else colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = "@${pin.author_username}",
            style = ChatType.meta(chatFontFor(null, Localizer.isPersian)),
            color = if (mine) onPrimary.copy(alpha = 0.74f) else colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
        )
    }
}

/* ── Voice note ───────────────────────────────────────────────────────────── */

@Composable
private fun ChatVoiceBubble(
    media: ChatMedia,
    baseUrl: String,
    token: String?,
    voice: ChatVoiceController,
    mine: Boolean,
) {
    val colors = PinBomTheme.colors
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val accent = if (mine) onPrimary else colors.primary
    val idle = accent.copy(alpha = if (mine) 0.42f else 0.30f)
    val buttonBg = accent.copy(alpha = if (mine) 0.22f else 0.14f)
    val bars = remember(media.url) { chatWaveform(media.url) }
    val fullUrl = remember(baseUrl, media.url) { imageUrl(baseUrl, media.url) }

    val active = voice.isActive(media.url)
    val playing = active && voice.playing
    val preparing = active && voice.preparing
    val failed = active && voice.failed

    Row(
        Modifier.widthIn(min = 188.dp, max = 224.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(buttonBg)
                .pinbomClick(
                    enabled = media.url.isNotBlank(),
                    pressedScale = 0.9f,
                    role = Role.Button,
                    onClick = { voice.toggle(media.url, fullUrl, token, media.duration_ms) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                preparing -> CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = accent)
                failed -> Icon(PinBomIcons.Refresh, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                playing -> Icon(PinBomIcons.Pause, contentDescription = stringResource(R.string.chat_playing), tint = accent, modifier = Modifier.size(18.dp))
                else -> Icon(PinBomIcons.Play, contentDescription = stringResource(R.string.chat_voice_playback), tint = accent, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            /* The waveform is always drawn left-to-right: it is a time axis, and
             * mirroring it in RTL would make the progress run backwards. */
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .pointerInput(media.url) {
                            detectTapGestures { tap ->
                                if (voice.isActive(media.url)) {
                                    voice.seek(media.url, tap.x / size.width)
                                } else {
                                    voice.toggle(media.url, fullUrl, token, media.duration_ms)
                                }
                            }
                        }
                        .pointerInput(media.url) {
                            detectHorizontalDragGestures { change, _ ->
                                if (voice.isActive(media.url)) voice.seek(media.url, change.position.x / size.width)
                                change.consume()
                            }
                        },
                ) {
                    val count = bars.size
                    val slot = size.width / count
                    val barWidth = slot * 0.56f
                    /* progress is read here, in the draw phase: a playback tick
                     * redraws this canvas and recomposes nothing. */
                    val progress = if (voice.isActive(media.url)) voice.progress else 0f
                    bars.forEachIndexed { index, level ->
                        val barHeight = (0.2f + 0.8f * level) * size.height
                        drawRoundRect(
                            color = if ((index + 0.5f) / count <= progress) accent else idle,
                            topLeft = Offset(index * slot + (slot - barWidth) / 2f, (size.height - barHeight) / 2f),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2f),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChatVoiceClock(media = media, voice = voice, color = if (mine) onPrimary.copy(alpha = 0.82f) else colors.textSecondary)
                if (active) {
                    Spacer(Modifier.width(8.dp))
                    ChatSpeedChip(voice = voice, accent = accent, background = buttonBg)
                }
            }
        }
    }
}

/** Its own recomposition scope: the 80 ms tick redraws only this label. */
@Composable
private fun ChatVoiceClock(media: ChatMedia, voice: ChatVoiceController, color: Color) {
    val persian = Localizer.isPersian
    val active = voice.isActive(media.url)
    val shown = if (active && (voice.playing || voice.positionMs > 0)) voice.positionMs else {
        if (active && voice.durationMs > 0) voice.durationMs else media.duration_ms
    }
    Text(
        text = chatLocalizedClock(chatDuration(shown), persian),
        style = ChatType.meta(chatFontFor(null, persian)),
        color = color,
        maxLines = 1,
    )
}

@Composable
private fun ChatSpeedChip(voice: ChatVoiceController, accent: Color, background: Color) {
    val persian = Localizer.isPersian
    val label = when {
        voice.speed >= 1.9f -> "2×"
        voice.speed >= 1.4f -> "1.5×"
        else -> "1×"
    }
    Text(
        text = if (persian) faDigits(label) else label,
        style = ChatType.meta(chatFontFor(null, persian)),
        color = accent,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(PinBomShape.pill)
            .background(background)
            .pinbomClick(pressedScale = 0.9f, role = Role.Button, onClick = { voice.cycleSpeed() })
            .padding(horizontal = 7.dp, vertical = 1.dp),
    )
}
