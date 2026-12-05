package ir.pinbom.app.ui.screens

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ir.pinbom.app.ui.theme.PinBomFontFamily
import ir.pinbom.app.ui.theme.PinBomLatinFontFamily

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · chat typography
 *
 *  The chat is deliberately quieter than the rest of the app: 13sp message text,
 *  ~9.5sp time, 15sp title — the sizes messengers use — instead of the 14–16sp
 *  reading sizes of pin descriptions, which made the screen feel zoomed in.
 *
 *  Fonts follow the TEXT, not the UI language: Persian/Arabic text is set in
 *  Vazirmatn, everything else in Inter, whatever language the app is in. So an
 *  English message in the Persian UI is no longer drawn in Vazirmatn's Latin
 *  glyphs, and a Persian message in the English UI is no longer drawn in a system
 *  fallback font. Vazirmatn carries its own Latin glyphs and digits, so a Persian
 *  sentence with a few English words stays in one consistent face.
 * ──────────────────────────────────────────────────────────────────────────── */

/** Vazirmatn for right-to-left text, Inter for the rest; [fallbackRtl] decides when the text has no letters yet. */
internal fun chatFontFor(rtl: Boolean?, fallbackRtl: Boolean): FontFamily =
    if (rtl ?: fallbackRtl) PinBomFontFamily else PinBomLatinFontFamily

internal object ChatType {
    /** Message text, composer input. */
    fun body(font: FontFamily) = TextStyle(
        fontFamily = font,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    )

    /** Quoted text, link previews, hints. */
    fun small(font: FontFamily) = TextStyle(
        fontFamily = font,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    )

    /** Time, "edited", counters. */
    fun meta(font: FontFamily) = TextStyle(
        fontFamily = font,
        fontSize = 9.5.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    )

    /** Sender names in quotes, chips. */
    fun label(font: FontFamily) = TextStyle(
        fontFamily = font,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    )

    /** The conversation name in the header. */
    fun title(font: FontFamily) = TextStyle(
        fontFamily = font,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    )
}
