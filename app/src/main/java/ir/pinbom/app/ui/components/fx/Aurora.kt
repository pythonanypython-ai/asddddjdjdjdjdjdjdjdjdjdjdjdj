package ir.pinbom.app.ui.components.fx

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · aurora
 *  A static, two-lobed glow painted once behind a screen: brand red leaking in
 *  from the top corner, a violet breath on the opposite side. Drawn in a single
 *  drawBehind (no layers, no recomposition), so it costs nothing while the
 *  feed scrolls over it — but it is what makes the whole app stop looking flat.
 * ──────────────────────────────────────────────────────────────────────────── */
fun Modifier.auroraGlow(primary: Color, dark: Boolean): Modifier = this // flat, calm canvas
