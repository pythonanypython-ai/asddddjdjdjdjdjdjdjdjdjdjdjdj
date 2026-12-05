package ir.pinbom.app.ui.components.fx

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ir.pinbom.app.ui.theme.PinBomTheme

/**
 * Formerly an animated mesh of coloured blobs and drifting dust.
 * The refined design uses a calm, flat canvas; the signature is kept so every
 * screen that placed a background keeps compiling.
 */
@Composable
fun MeshBackground(
    modifier: Modifier = Modifier,
    dust: Boolean = false,
) {
    val background = PinBomTheme.colors.background
    Canvas(modifier) { drawRect(background) }
}
