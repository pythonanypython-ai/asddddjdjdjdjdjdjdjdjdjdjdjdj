package ir.pinbom.app.ui.components.fx

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/* ────────────────────────────────────────────────────────────────────────────
 *  PinBom · Ember Noir — glass surface
 *  A translucent fill with a light-catching hairline (bright on the top edge,
 *  fading down). No blur and no RenderEffect, so it is free while scrolling and
 *  works on API 24. Use it for floating chips and badges that sit on photos.
 * ──────────────────────────────────────────────────────────────────────────── */
fun Modifier.glassSurface(
    shape: Shape,
    dark: Boolean,
    tint: Color = Color.Unspecified,
): Modifier {
    val base = if (tint != Color.Unspecified) tint
    else if (dark) Color(0x66141219) else Color(0x80FFFFFF)
    val edgeTop = if (dark) Color(0x4DFFFFFF) else Color(0xCCFFFFFF)
    val edgeBottom = if (dark) Color(0x0DFFFFFF) else Color(0x1A14101A)
    return this
        .background(base, shape)
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(listOf(edgeTop, edgeBottom)),
            shape = shape,
        )
}
