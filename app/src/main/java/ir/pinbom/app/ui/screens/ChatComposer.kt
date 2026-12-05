package ir.pinbom.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.pinbom.app.R
import ir.pinbom.app.data.chat.ChatMessage
import ir.pinbom.app.ui.components.ChatEnterAction
import ir.pinbom.app.ui.components.chatEnterAction
import ir.pinbom.app.ui.components.icons.ChatIcons
import ir.pinbom.app.ui.components.icons.PinBomIcons
import ir.pinbom.app.ui.theme.Dimens
import ir.pinbom.app.ui.theme.Localizer
import ir.pinbom.app.ui.theme.PinBomShape
import ir.pinbom.app.ui.theme.PinBomText
import ir.pinbom.app.ui.theme.PinBomTheme
import ir.pinbom.app.ui.theme.pinbomClick
import ir.pinbom.app.ui.theme.reduceMotion

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · composer
 *
 *  • one flat capsule (no 16dp shadow stack, no gradient layers),
 *  • the round button is send when there is text and mic otherwise,
 *  • voice: HOLD the mic and release to send, slide toward the start side to
 *    cancel; a quick tap latches the recording instead (then tap again to send,
 *    or press the bin to throw it away),
 *  • while recording, the capsule becomes a live level meter with a timer,
 *  • the emoji panel is NOT here: the screen owns it so it can match the keyboard
 *    height exactly (see ChatScreens.kt).
 * ──────────────────────────────────────────────────────────────────────────── */

/** A press shorter than this on the mic latches the recording; longer is hold-to-talk. */
private const val HOLD_TO_TALK_MS = 380L

@Composable
internal fun ChatComposer(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    reply: ChatMessage?,
    onCancelReply: () -> Unit,
    panelOpen: Boolean,
    onToggleEmoji: () -> Unit,
    onAttach: () -> Unit,
    recording: Boolean,
    latched: Boolean,
    elapsedMs: Long,
    levels: List<Float>,
    onMicDown: () -> Unit,
    onMicLatch: () -> Unit,
    onMicSend: () -> Unit,
    onMicCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PinBomTheme.colors
    val hasText = draft.isNotBlank()
    /* 0…1: how far the finger has slid toward "cancel". Read only in lambdas. */
    var slide by remember { mutableFloatStateOf(0f) }

    Column(modifier.fillMaxWidth().background(colors.background)) {
        HorizontalDivider(color = colors.divider)

        AnimatedVisibility(
            visible = reply != null,
            enter = fadeIn(tween(120)) + expandVertically(tween(160)),
            exit = fadeOut(tween(90)) + shrinkVertically(tween(120)),
        ) {
            if (reply != null) ChatReplyBar(reply = reply, onCancel = onCancelReply)
        }

        Row(
            Modifier.fillMaxWidth().padding(start = Dimens.sm, end = Dimens.sm, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(Modifier.weight(1f)) {
                Crossfade(targetState = recording, animationSpec = if (reduceMotion()) snap() else tween(140), label = "chatBarSwap") { isRecording ->
                    if (isRecording) {
                        ChatRecordingBar(
                            latched = latched,
                            elapsedMs = elapsedMs,
                            levels = levels,
                            slide = { slide },
                            onCancel = onMicCancel,
                        )
                    } else {
                        ChatInputPill(
                            draft = draft,
                            onDraftChange = onDraftChange,
                            onSend = onSend,
                            panelOpen = panelOpen,
                            onToggleEmoji = onToggleEmoji,
                            onAttach = onAttach,
                        )
                    }
                }
            }

            Spacer(Modifier.width(Dimens.sm))

            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Crossfade(
                    targetState = hasText && !recording,
                    animationSpec = if (reduceMotion()) snap() else tween(120),
                    label = "chatSendMorph",
                ) { showSend ->
                    if (showSend) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(colors.primary)
                                .pinbomClick(pressedScale = 0.9f, role = Role.Button, onClick = onSend),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ChatIcons.SendUp,
                                contentDescription = stringResource(R.string.chat_send),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    } else {
                        ChatMicButton(
                            recording = recording,
                            latched = latched,
                            onDown = onMicDown,
                            onLatch = onMicLatch,
                            onSend = onMicSend,
                            onCancel = onMicCancel,
                            onSlide = { slide = it },
                        )
                    }
                }
            }
        }
    }
}

/* ── Reply bar ────────────────────────────────────────────────────────────── */

@Composable
private fun ChatReplyBar(reply: ChatMessage, onCancel: () -> Unit) {
    val colors = PinBomTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = Dimens.md, end = Dimens.sm, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PinBomIcons.Reply, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(Dimens.sm))
        Box(Modifier.width(2.5.dp).height(28.dp).clip(CircleShape).background(colors.primary))
        Spacer(Modifier.width(Dimens.sm))
        Column(Modifier.weight(1f)) {
            Text(
                text = reply.sender.display_name.ifBlank { reply.sender.username },
                style = ChatType.label(chatFontFor(null, Localizer.isPersian)),
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = reply.body.ifBlank { stringResource(R.string.chat_reply_preview) },
                style = ChatType.small(chatFontFor(chatTextIsRtl(reply.body), Localizer.isPersian)),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.size(28.dp).clip(CircleShape).pinbomClick(pressedScale = 0.88f, role = Role.Button, onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            Icon(PinBomIcons.Close, contentDescription = stringResource(R.string.chat_reply_cancel), tint = colors.textSecondary, modifier = Modifier.size(14.dp))
        }
    }
}

/* ── Text capsule ─────────────────────────────────────────────────────────── */

@Composable
private fun ChatInputPill(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    panelOpen: Boolean,
    onToggleEmoji: () -> Unit,
    onAttach: () -> Unit,
) {
    val colors = PinBomTheme.colors
    val uiFont = chatFontFor(null, Localizer.isPersian)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(1.dp, colors.divider, RoundedCornerShape(22.dp))
            .heightIn(min = 40.dp, max = 140.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        ComposerIconButton(
            icon = if (panelOpen) PinBomIcons.Keyboard else ChatIcons.Smile,
            contentDescription = stringResource(if (panelOpen) R.string.chat_emoji_close else R.string.chat_emoji_open),
            onClick = onToggleEmoji,
        )
        Box(
            Modifier
                .weight(1f)
                .padding(horizontal = 2.dp, vertical = 10.dp)
                /* Hardware Enter sends (Shift+Enter or an empty field keeps the newline). */
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || event.key != Key.Enter) return@onPreviewKeyEvent false
                    if (chatEnterAction(event.isShiftPressed, draft.isNotBlank()) == ChatEnterAction.Send) {
                        onSend()
                        true
                    } else {
                        false
                    }
                },
        ) {
            if (draft.isEmpty()) {
                Text(
                    text = stringResource(R.string.chat_composer_hint),
                    style = ChatType.body(uiFont),
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = ChatType.body(chatFontFor(chatTextIsRtl(draft), Localizer.isPersian)).copy(color = colors.textPrimary, textAlign = TextAlign.Start),
                cursorBrush = SolidColor(colors.primary),
                maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            )
        }
        ComposerIconButton(
            icon = ChatIcons.Attach,
            contentDescription = stringResource(R.string.chat_attach_pin),
            onClick = onAttach,
        )
    }
}

@Composable
private fun ComposerIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String, onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).clip(CircleShape).pinbomClick(pressedScale = 0.88f, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = PinBomTheme.colors.textSecondary, modifier = Modifier.size(23.dp))
    }
}

/* ── Recording bar ────────────────────────────────────────────────────────── */

@Composable
private fun ChatRecordingBar(
    latched: Boolean,
    elapsedMs: Long,
    levels: List<Float>,
    slide: () -> Float,
    onCancel: () -> Unit,
) {
    val colors = PinBomTheme.colors
    val danger = MaterialTheme.colorScheme.error
    val persian = Localizer.isPersian
    val still = reduceMotion()
    val pulse = rememberInfiniteTransition(label = "recPulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "recPulseAlpha",
    )
    val towardStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f

    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(1.dp, danger.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(horizontal = Dimens.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ChatIcons.Mic,
            contentDescription = null,
            tint = danger,
            modifier = Modifier.size(18.dp).graphicsLayer { alpha = if (still) 1f else pulse.value },
        )
        Spacer(Modifier.width(Dimens.sm))
        Text(
            text = chatLocalizedClock(chatDuration(elapsedMs.toInt()), persian),
            style = ChatType.label(chatFontFor(null, persian)),
            color = danger,
            maxLines = 1,
        )
        Spacer(Modifier.width(Dimens.md))
        ChatLevelMeter(levels = levels, color = danger, modifier = Modifier.weight(1f).height(26.dp))
        Spacer(Modifier.width(Dimens.sm))
        if (latched) {
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(colors.surfaceGrey)
                    .pinbomClick(pressedScale = 0.88f, role = Role.Button, onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) {
                Icon(ChatIcons.Trash, contentDescription = stringResource(R.string.chat_cancel_recording), tint = danger, modifier = Modifier.size(17.dp))
            }
        } else {
            /* The hint drifts with the finger and fades as the cancel point nears. */
            Row(
                Modifier.graphicsLayer {
                    translationX = slide() * 40.dp.toPx() * towardStart
                    alpha = 1f - slide() * 0.9f
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(ChatIcons.ArrowBackSlide, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text(
                    text = stringResource(R.string.chat_slide_cancel),
                    style = ChatType.meta(chatFontFor(null, persian)),
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The live microphone level: newest sample at the reading end, like a scrolling scope. */
@Composable
private fun ChatLevelMeter(levels: List<Float>, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Canvas(modifier) {
        val barWidth = 2.5.dp.toPx()
        val gap = 2.dp.toPx()
        val slots = (size.width / (barWidth + gap)).toInt().coerceAtLeast(1)
        val visible = levels.takeLast(slots)
        visible.forEachIndexed { index, level ->
            val h = (size.height * level).coerceAtLeast(3.dp.toPx())
            /* Draw right-aligned so growth appears at the end of the bar. */
            val x = size.width - (visible.size - index) * (barWidth + gap)
            drawRoundRect(
                color = color.copy(alpha = 0.35f + 0.65f * level),
                topLeft = Offset(x, (size.height - h) / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

/* ── Mic ──────────────────────────────────────────────────────────────────── */

/**
 * One stable pointer handler owns the whole gesture, so the recorder never
 * restarts mid-press when `recording` flips:
 *   down            → start recording (the screen asks for the permission first),
 *   slide to start  → past ~90dp cancels,
 *   up after a hold → send,
 *   up after a tap  → latch (keep recording; the next tap sends).
 */
@Composable
private fun ChatMicButton(
    recording: Boolean,
    latched: Boolean,
    onDown: () -> Unit,
    onLatch: () -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    onSlide: (Float) -> Unit,
) {
    val colors = PinBomTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val downNow by rememberUpdatedState(onDown)
    val latchNow by rememberUpdatedState(onLatch)
    val sendNow by rememberUpdatedState(onSend)
    val cancelNow by rememberUpdatedState(onCancel)
    val slideNow by rememberUpdatedState(onSlide)
    val recordingNow by rememberUpdatedState(recording)
    val latchedNow by rememberUpdatedState(latched)
    val label = stringResource(if (recording) R.string.chat_record_stop else R.string.chat_record_start)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = if (recordingNow) 1.18f else 1f
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(if (recording) MaterialTheme.colorScheme.error else colors.primary)
            .pointerInput(rtl) {
                val cancelDistance = 90.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val wasLatched = recordingNow && latchedNow
                    if (!recordingNow) downNow()
                    var cancelled = false
                    var releasedAt = down.uptimeMillis
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!wasLatched) {
                            val dx = change.position.x - down.position.x
                            val toward = if (rtl) dx else -dx
                            val fraction = (toward / cancelDistance).coerceIn(0f, 1f)
                            slideNow(fraction)
                            if (fraction >= 1f) cancelled = true
                        }
                        if (!change.pressed) {
                            releasedAt = change.uptimeMillis
                            break
                        }
                        change.consume()
                    }
                    slideNow(0f)
                    when {
                        cancelled -> cancelNow()
                        wasLatched -> sendNow()
                        releasedAt - down.uptimeMillis >= HOLD_TO_TALK_MS -> sendNow()
                        else -> latchNow()
                    }
                }
            }
            .semantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (recording) PinBomIcons.Stop else ChatIcons.Mic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(23.dp),
        )
    }
}
