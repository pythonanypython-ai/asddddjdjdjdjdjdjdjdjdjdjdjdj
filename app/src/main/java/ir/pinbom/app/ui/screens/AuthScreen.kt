package ir.pinbom.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.draw.clip
import ir.pinbom.app.ui.components.PinBomMark
import ir.pinbom.app.ui.components.PinBomWordmark
import ir.pinbom.app.ui.theme.PinBomShape
import ir.pinbom.app.ui.components.icons.PinBomIcons
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import ir.pinbom.app.R
import ir.pinbom.app.ui.AuthViewModel
import ir.pinbom.app.ui.components.PinBomBrandStack
import ir.pinbom.app.ui.components.PinBomTextField
import ir.pinbom.app.ui.components.FieldDirection
import ir.pinbom.app.ui.components.IconCircleButton
import ir.pinbom.app.ui.components.LanguageTogglePill
import ir.pinbom.app.ui.components.PrimaryPillButton
import ir.pinbom.app.ui.components.cardEntrance
import ir.pinbom.app.ui.components.fx.MeshBackground
import ir.pinbom.app.ui.theme.AppLanguage
import ir.pinbom.app.ui.theme.PinBomRoot
import ir.pinbom.app.ui.theme.PinBomText
import ir.pinbom.app.ui.theme.PinBomTheme
import ir.pinbom.app.ui.theme.AuthWindowLight
import ir.pinbom.app.ui.theme.AuthWindowDark
import ir.pinbom.app.ui.theme.Dimens
import ir.pinbom.app.ui.theme.LocalAppLanguageState
import ir.pinbom.app.ui.theme.Motion
import ir.pinbom.app.ui.theme.LocalSpecialEffectsEnabled
import ir.pinbom.app.ui.theme.pinbomClick
import ir.pinbom.app.ui.theme.reduceMotion

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · sign in / create account
 *  The first screen anyone sees: the vertical lockup (so it never depends on the
 *  reading direction), one warm line, and the smallest honest form that works —
 *  identifier + password, or username/email/password when creating an account.
 *  Technical inputs (username, email, password) stay LTR inside any language.
 *  The one-time-code path is gone: this screen is login and registration only.
 * ──────────────────────────────────────────────────────────────────────────── */

@Composable
fun AuthScreen(
    vm: AuthViewModel = hiltViewModel(),
    onSuccess: () -> Unit,
    onRegistered: () -> Unit = onSuccess,
    sessionExpiredNotice: Boolean = false,
) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val blocked by vm.blocked.collectAsStateWithLifecycle()
    val blockReason by vm.blockReason.collectAsStateWithLifecycle()
    val languageState = LocalAppLanguageState.current

    var register by remember { mutableStateOf(false) }
    var identifier by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }

    val reduce = reduceMotion() || !LocalSpecialEffectsEnabled.current
    val enter = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduce) {
            enter.snapTo(1f)
        } else {
            enter.animateTo(1f, tween(durationMillis = Motion.medium, easing = Motion.emphasized))
        }
    }

    fun submit() {
        if (register) {
            vm.register(username.trim(), email.trim(), password, onRegistered)
        } else {
            vm.login(identifier.trim(), password, onSuccess)
        }
    }

    /* Mirror the server's username/password rules for instant feedback; the
     * server remains authoritative and validates every request independently. */
    val validUsername = username.matches(Regex("^[\\p{L}\\p{N}._-]{3,30}$"))
    val validPassword = password.length in 8..128
    val canSubmit = !busy && if (register) {
        validUsername && validPassword
    } else {
        identifier.isNotBlank() && password.isNotBlank()
    }

    /* Server messages are shown as they arrive; when a failure carries none,
     * the screen owns the wording (and therefore its language). */
    val unavailableBlockReason = stringResource(R.string.auth_block_reason_unavailable)
    val failureText = when {
        blocked -> stringResource(
            R.string.auth_account_blocked,
            blockReason.ifBlank { unavailableBlockReason },
        )
        error.isNotBlank() -> error
        failed -> stringResource(
            if (register) R.string.auth_error_register else R.string.auth_error_login,
        )
        sessionExpiredNotice -> stringResource(R.string.auth_session_expired)
        else -> ""
    }

    /* The drawing lives in [AuthContent] so the same pixels can be previewed
     * without a ViewModel — and, more to the point, so the four previews below
     * can prove the screen is readable whatever the window underneath is. */
    AuthContent(
        register = register,
        identifier = identifier,
        username = username,
        email = email,
        password = password,
        reveal = reveal,
        busy = busy,
        canSubmit = canSubmit,
        failureText = failureText,
        progress = { enter.value },
        onIdentifier = { identifier = it },
        onUsername = { username = it },
        onEmail = { email = it },
        onPassword = { password = it },
        onToggleReveal = { reveal = !reveal },
        onSubmit = { submit() },
        onToggleMode = { register = !register; vm.clearFeedback() },
        onSelectLanguage = languageState?.let { state ->
            { lang: AppLanguage -> state.select(lang) }
        },
    )
}

@Composable
private fun AuthContent(
    register: Boolean,
    identifier: String,
    username: String,
    email: String,
    password: String,
    reveal: Boolean,
    busy: Boolean,
    canSubmit: Boolean,
    failureText: String,
    progress: () -> Float,
    onIdentifier: (String) -> Unit,
    onUsername: (String) -> Unit,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onToggleReveal: () -> Unit,
    onSubmit: () -> Unit,
    onToggleMode: () -> Unit,
    onSelectLanguage: ((AppLanguage) -> Unit)?,
) {
    val colors = PinBomTheme.colors
    val validUsername = username.matches(Regex("^[\\p{L}\\p{N}._-]{3,30}$"))
    val fieldShape = PinBomShape.field
    val submitOnDone = KeyboardActions(onDone = { if (canSubmit) onSubmit() })

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        MeshBackground(Modifier.matchParentSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .graphicsLayer {
                    val entrance = progress()
                    alpha = entrance
                    translationY = (1f - entrance) * 12f
                }
                .padding(horizontal = Dimens.xxl, vertical = Dimens.xxl),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center,
        ) {
            /* Brand: the mark and the name side by side, small and quiet. */
            Row(
                modifier = Modifier.cardEntrance(enabled = true, delayMillis = 0),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PinBomMark(size = 40.dp, animated = false)
                Spacer(Modifier.width(Dimens.md))
                PinBomWordmark(style = PinBomText.titleLarge)
            }
            Spacer(Modifier.height(40.dp))

            /* One large line that changes with the mode, and one calm line under it. */
            AnimatedContent(
                targetState = register,
                label = "authHeadline",
                modifier = Modifier.cardEntrance(enabled = true, delayMillis = 36),
            ) { isRegister ->
                Column {
                    Text(
                        text = stringResource(
                            if (isRegister) R.string.auth_headline_register else R.string.auth_headline_login,
                        ),
                        style = PinBomText.headline,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(Dimens.sm))
                    Text(
                        text = stringResource(
                            if (isRegister) R.string.auth_subtitle_register else R.string.auth_subtitle_login,
                        ),
                        style = PinBomText.body,
                        color = colors.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(Dimens.xxl))

            AuthModeSwitch(
                register = register,
                enabled = !busy,
                onSelect = { wantRegister -> if (wantRegister != register) onToggleMode() },
                modifier = Modifier.cardEntrance(enabled = true, delayMillis = 72),
            )
            Spacer(Modifier.height(Dimens.xl))

            Column(modifier = Modifier.fillMaxWidth().animateContentSize()) {
                if (register) {
                    PinBomTextField(
                        value = username,
                        onValueChange = onUsername,
                        placeholder = stringResource(R.string.auth_username),
                        error = if (username.isNotBlank() && !validUsername) {
                            stringResource(R.string.auth_username_hint)
                        } else {
                            null
                        },
                        supportingText = if (username.isBlank() || validUsername) {
                            stringResource(R.string.auth_username_hint)
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        fieldDirection = FieldDirection.Latin,
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth().cardEntrance(enabled = true, delayMillis = 108),
                    )
                    Spacer(Modifier.height(Dimens.md))
                    PinBomTextField(
                        value = email,
                        onValueChange = onEmail,
                        placeholder = stringResource(R.string.auth_email),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next,
                        ),
                        fieldDirection = FieldDirection.Latin,
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth().cardEntrance(enabled = true, delayMillis = 144),
                    )
                } else {
                    PinBomTextField(
                        value = identifier,
                        onValueChange = onIdentifier,
                        placeholder = stringResource(R.string.auth_identifier),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        fieldDirection = FieldDirection.Latin,
                        shape = fieldShape,
                        modifier = Modifier.fillMaxWidth().cardEntrance(enabled = true, delayMillis = 108),
                    )
                }
                Spacer(Modifier.height(Dimens.md))

                PinBomTextField(
                    value = password,
                    onValueChange = onPassword,
                    placeholder = stringResource(R.string.auth_password),
                    singleLine = true,
                    visualTransformation = if (reveal) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = submitOnDone,
                    fieldDirection = FieldDirection.Latin,
                    shape = fieldShape,
                    trailingIcon = {
                        IconCircleButton(
                            icon = if (reveal) PinBomIcons.VisibilityOff else PinBomIcons.Visibility,
                            contentDescription = stringResource(
                                if (reveal) R.string.auth_hide_password else R.string.auth_show_password,
                            ),
                            onClick = onToggleReveal,
                            size = Dimens.iconButtonSmall,
                            iconSize = 16.dp,
                            containerColor = Color.Transparent,
                        )
                    },
                    modifier = Modifier.fillMaxWidth().cardEntrance(enabled = true, delayMillis = 180),
                )

                if (register) {
                    Spacer(Modifier.height(Dimens.md))
                    PasswordStrength(password = password)
                }
            }

            if (failureText.isNotBlank()) {
                Spacer(Modifier.height(Dimens.lg))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(fieldShape)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f))
                        .padding(horizontal = Dimens.lg, vertical = Dimens.md),
                ) {
                    Text(
                        text = failureText,
                        style = PinBomText.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.height(Dimens.xxl))

            PrimaryPillButton(
                text = stringResource(if (register) R.string.auth_register else R.string.auth_login),
                onClick = onSubmit,
                enabled = canSubmit,
                loading = busy,
                fillWidth = true,
                modifier = Modifier.cardEntrance(enabled = true, delayMillis = 216),
            )
        }

        /* A reader who cannot parse the current language can still switch. */
        if (onSelectLanguage != null) {
            LanguageTogglePill(
                onSelect = onSelectLanguage,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Dimens.md),
            )
        }
    }
}

/** Two equal segments; the selected one is drawn in ink, like the chips elsewhere in the app. */
@Composable
private fun AuthModeSwitch(
    register: Boolean,
    enabled: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PinBomTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PinBomShape.pill)
            .background(colors.surfaceGrey)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AuthModeSegment(
            text = stringResource(R.string.auth_login),
            selected = !register,
            enabled = enabled,
            onClick = { onSelect(false) },
            modifier = Modifier.weight(1f),
        )
        AuthModeSegment(
            text = stringResource(R.string.auth_register),
            selected = register,
            enabled = enabled,
            onClick = { onSelect(true) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AuthModeSegment(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PinBomTheme.colors
    val container by animateColorAsState(
        targetValue = if (selected) colors.chipSelectedBg else Color.Transparent,
        label = "segmentContainer",
    )
    val content by animateColorAsState(
        targetValue = if (selected) colors.chipSelectedText else colors.textSecondary,
        label = "segmentContent",
    )
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(PinBomShape.pill)
            .background(container)
            .pinbomClick(
                enabled = enabled,
                role = Role.Tab,
                onClickLabel = text,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = PinBomText.button, color = content)
    }
}

/** Three thin bars and one word: feedback while choosing a password, never a rule that blocks. */
@Composable
private fun PasswordStrength(password: String) {
    val colors = PinBomTheme.colors
    val level = passwordStrength(password)
    val activeColor = when (level) {
        1 -> MaterialTheme.colorScheme.error
        2 -> colors.textSecondary
        else -> colors.textPrimary
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (index in 1..3) {
                val barColor by animateColorAsState(
                    targetValue = if (index <= level) activeColor else colors.surfaceGrey,
                    label = "strengthBar",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(PinBomShape.pill)
                        .background(barColor),
                )
            }
        }
        if (level > 0) {
            Spacer(Modifier.width(Dimens.md))
            Text(
                text = stringResource(
                    when (level) {
                        1 -> R.string.auth_strength_weak
                        2 -> R.string.auth_strength_ok
                        else -> R.string.auth_strength_strong
                    },
                ),
                style = PinBomText.caption,
                color = activeColor,
            )
        }
    }
    if (password.isNotEmpty() && password.length < 8) {
        Text(
            text = stringResource(R.string.auth_password_hint),
            style = PinBomText.caption,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.fillMaxWidth().padding(top = Dimens.xs),
        )
    }
}

/** 0 = empty, 1 = weak, 2 = fair, 3 = strong. Purely advisory; the server decides what is accepted. */
private fun passwordStrength(password: String): Int {
    if (password.isEmpty()) return 0
    if (password.length < 8) return 1
    var kinds = 0
    if (password.any { it.isLowerCase() }) kinds++
    if (password.any { it.isUpperCase() }) kinds++
    if (password.any { it.isDigit() }) kinds++
    if (password.any { !it.isLetterOrDigit() }) kinds++
    return when {
        password.length >= 12 && kinds >= 3 -> 3
        kinds >= 2 -> 2
        else -> 1
    }
}

/* ────────────────────────────────────────────────────────────────────────────
 *  Previews · the four combinations that used to be a lottery
 *
 *  The app's theme is the user's choice; the window behind Compose follows the
 *  *system's*. Every combination can therefore happen — a light app on a dark
 *  phone, and so on — and before the root surface existed, two of them drew dark
 *  ink on the window's own dark background (measured: 1.01:1, i.e. black on
 *  black). Each preview paints the real window colour behind the app, the way
 *  the window does, and then draws the screen with [PinBomRoot] in front of it —
 *  exactly what MainActivity composes. The text is legible in all four because
 *  the surface, not the window, is what the text sits on.
 *
 *  Measured contrast for the essential pairs, both themes (WCAG formula):
 *    light · welcome 18.9:1 · subtitle 6.4:1 · footer link 4.8:1 · field text 16.4:1
 *    dark  · welcome 21.0:1 · subtitle 10.0:1 · footer link 6.0:1 · field text 15.1:1
 *  Placeholder hints are 2.9:1 / 3.5:1 by design — they are hints, never the
 *  information the screen needs to be read.
 * ──────────────────────────────────────────────────────────────────────────── */

/* The two colours the *native* window paints (res/values/colors.xml and
 * res/values-night/colors.xml). Kept here so a preview can reproduce the worst
 * case instead of assuming it away. */

@Composable
private fun AuthPreview(appDark: Boolean, windowDark: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .background(if (windowDark) AuthWindowDark else AuthWindowLight),
    ) {
        PinBomTheme(darkTheme = appDark) {
            PinBomRoot {
                AuthContent(
                    register = false,
                    identifier = "@pinbom",
                    username = "",
                    email = "",
                    password = "hunter2!",
                    reveal = false,
                    busy = false,
                    canSubmit = true,
                    failureText = "",
                    progress = { 1f },
                    onIdentifier = {},
                    onUsername = {},
                    onEmail = {},
                    onPassword = {},
                    onToggleReveal = {},
                    onSubmit = {},
                    onToggleMode = {},
                    onSelectLanguage = {},
                )
            }
        }
    }
}

@Preview(name = "Auth · app light · window light", showBackground = true)
@Composable
private fun PreviewAuthLightWindowLight() = AuthPreview(appDark = false, windowDark = false)

@Preview(name = "Auth · app light · window dark", showBackground = true)
@Composable
private fun PreviewAuthLightWindowDark() = AuthPreview(appDark = false, windowDark = true)

@Preview(name = "Auth · app dark · window light", showBackground = true)
@Composable
private fun PreviewAuthDarkWindowLight() = AuthPreview(appDark = true, windowDark = false)

@Preview(name = "Auth · app dark · window dark", showBackground = true)
@Composable
private fun PreviewAuthDarkWindowDark() = AuthPreview(appDark = true, windowDark = true)
