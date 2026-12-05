package ir.pinbom.app.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.pinbom.app.R
import ir.pinbom.app.ui.components.ChatEmojiPalette
import ir.pinbom.app.ui.components.icons.ChatIcons
import ir.pinbom.app.ui.components.icons.PinBomIcons
import ir.pinbom.app.ui.theme.Dimens
import ir.pinbom.app.ui.theme.Localizer
import ir.pinbom.app.ui.theme.PinBomShape
import ir.pinbom.app.ui.theme.PinBomText
import ir.pinbom.app.ui.theme.PinBomTheme
import ir.pinbom.app.ui.theme.pinbomClick
import java.util.Locale

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · emoji panel
 *
 *  The category tabs are line icons (no text, no emoji used as a label), the
 *  grid is the one place real emoji glyphs belong — they are the content being
 *  picked. A backspace key sits in the tab row, like every messenger, so a
 *  mistaken emoji never forces the keyboard back up just to delete it.
 *
 *  The panel has no height of its own: the composer host gives it exactly the
 *  height of the keyboard it replaces (see ChatComposer.kt), which is what makes
 *  the swap between keyboard and panel jump-free.
 * ──────────────────────────────────────────────────────────────────────────── */

private const val RECENT_PREFS = "pinbom_chat_emoji"
private const val RECENT_KEY = "recent"
private const val RECENT_SEPARATOR = '\u001F'
private const val RECENT_LIMIT = 32

/** Removes the last user-visible character (a whole emoji sequence counts as one). */
internal fun chatDeleteLastGrapheme(text: String): String {
    if (text.isEmpty()) return text
    val iterator = android.icu.text.BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(text)
    iterator.last()
    val previous = iterator.previous()
    return if (previous == android.icu.text.BreakIterator.DONE) "" else text.substring(0, previous)
}

private fun categoryIcon(id: String): ImageVector = when (id) {
    "recent" -> ChatIcons.Clock
    "smileys" -> PinBomIcons.Emoji
    "gestures" -> ChatIcons.Hand
    "hearts" -> PinBomIcons.FavoriteBorder
    "animals" -> ChatIcons.Paw
    "food" -> ChatIcons.Cup
    "activities" -> ChatIcons.Ball
    "travel" -> ChatIcons.Car
    "objects" -> ChatIcons.Bulb
    "symbols" -> PinBomIcons.Tag
    "flags" -> ChatIcons.Flag
    else -> PinBomIcons.Emoji
}

@Composable
private fun categoryLabel(id: String): String = stringResource(
    when (id) {
        "recent" -> R.string.chat_emoji_cat_recent
        "smileys" -> R.string.chat_emoji_cat_smileys
        "gestures" -> R.string.chat_emoji_cat_gestures
        "hearts" -> R.string.chat_emoji_cat_hearts
        "animals" -> R.string.chat_emoji_cat_animals
        "food" -> R.string.chat_emoji_cat_food
        "activities" -> R.string.chat_emoji_cat_activities
        "travel" -> R.string.chat_emoji_cat_travel
        "objects" -> R.string.chat_emoji_cat_objects
        "symbols" -> R.string.chat_emoji_cat_symbols
        else -> R.string.chat_emoji_cat_flags
    },
)

@Composable
internal fun ChatEmojiPanel(
    onEmoji: (String) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PinBomTheme.colors
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences(RECENT_PREFS, Context.MODE_PRIVATE)
    }
    var recent by remember {
        mutableStateOf(
            preferences.getString(RECENT_KEY, "")
                .orEmpty()
                .split(RECENT_SEPARATOR)
                .filter(String::isNotBlank)
                .distinct()
                .take(RECENT_LIMIT),
        )
    }
    var category by remember { mutableStateOf(if (recent.isEmpty()) "smileys" else "recent") }

    val tabs = remember(recent.isEmpty()) {
        buildList {
            if (recent.isNotEmpty()) add("recent")
            addAll(ChatEmojiPalette.categories.map { it.id })
        }
    }
    val emojis = if (category == "recent") {
        recent
    } else {
        ChatEmojiPalette.categories.firstOrNull { it.id == category }?.emojis
            ?: ChatEmojiPalette.categories.first().emojis
    }

    Column(modifier.fillMaxSize().background(colors.surface)) {
        HorizontalDivider(color = colors.divider)

        Row(
            Modifier.fillMaxWidth().height(40.dp).padding(horizontal = Dimens.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                tabs.forEach { id ->
                    val selected = id == category
                    val label = categoryLabel(id)
                    Box(
                        Modifier
                            .size(width = 38.dp, height = 30.dp)
                            .clip(PinBomShape.pill)
                            .background(if (selected) colors.primary.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
                            .pinbomClick(pressedScale = 0.92f, role = Role.Tab, onClickLabel = label, onClick = { category = id }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = categoryIcon(id),
                            contentDescription = label,
                            tint = if (selected) colors.primary else colors.textTertiary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(Dimens.xs))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .pinbomClick(pressedScale = 0.88f, role = Role.Button, onClick = onBackspace),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ChatIcons.Backspace,
                    contentDescription = stringResource(R.string.chat_emoji_backspace),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        HorizontalDivider(color = colors.divider.copy(alpha = 0.7f))

        /* `key(category)` gives each tab its own grid state, so switching tabs
         * starts at the top without any manual scroll call. */
        key(category) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(8),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = categoryLabel(category),
                        style = ChatType.label(chatFontFor(null, Localizer.isPersian)),
                        color = colors.textTertiary,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.sm, vertical = Dimens.xs),
                    )
                }
                items(emojis) { emoji ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(CircleShape)
                            .pinbomClick(
                                pressedScale = 0.8f,
                                role = Role.Button,
                                onClick = {
                                    recent = (listOf(emoji) + recent.filterNot { it == emoji }).take(RECENT_LIMIT)
                                    preferences.edit().putString(RECENT_KEY, recent.joinToString(RECENT_SEPARATOR.toString())).apply()
                                    onEmoji(emoji)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = emoji, fontSize = 22.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
