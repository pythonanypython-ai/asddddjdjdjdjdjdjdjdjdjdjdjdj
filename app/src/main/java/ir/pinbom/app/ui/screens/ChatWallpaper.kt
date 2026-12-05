package ir.pinbom.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import ir.pinbom.app.R
import ir.pinbom.app.ui.components.PinBomBottomSheet
import ir.pinbom.app.ui.components.PrimaryPillButton
import ir.pinbom.app.ui.components.SecondaryPillButton
import ir.pinbom.app.ui.components.SheetHeader
import ir.pinbom.app.ui.theme.Dimens
import ir.pinbom.app.ui.theme.PinBomText
import ir.pinbom.app.ui.theme.PinBomTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/* ────────────────────────────────────────────────────────────────────────────
 *  Chat background
 *  One picture for every conversation, chosen from the gallery with the in-app
 *  picker. The picture is copied into the app's own storage (scaled down, EXIF
 *  rotation applied), so it survives the gallery moving or deleting the original.
 *  A dimming layer sits on top so message bubbles stay readable on any photo.
 * ──────────────────────────────────────────────────────────────────────────── */

@Stable
class ChatWallpaperState internal constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("pinbom_chat_wallpaper", Context.MODE_PRIVATE)
    val file: File = File(appContext.filesDir, "chat_wallpaper.jpg")

    /** Bumped on every change so image caches never show the previous picture. */
    var version by mutableIntStateOf(prefs.getInt("version", 0))
        private set

    /**
     * Backing state for [dim]. Kept private and named `dimState` so the JVM
     * setter it generates (`setDimState`) never clashes with the public
     * [setDim] function below.
     */
    private var dimState by mutableFloatStateOf(prefs.getFloat("dim", 0.25f))

    /** 0f = picture as is, up to [MaxDim] = strongly covered. */
    val dim: Float get() = dimState

    val hasWallpaper: Boolean get() = version > 0 && file.isFile

    fun setDim(value: Float) {
        dimState = value.coerceIn(0f, MaxDim)
        prefs.edit().putFloat("dim", dimState).apply()
    }

    fun clear() {
        file.delete()
        version = 0
        prefs.edit().putInt("version", 0).apply()
    }

    /** Returns false when the picture could not be read or saved; the old one is kept then. */
    suspend fun set(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = appContext.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MaxSidePx) sample *= 2
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching false

            val rotation = runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    when (
                        ExifInterface(stream).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL,
                        )
                    ) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            }.getOrDefault(0f)
            val bitmap = if (rotation != 0f) {
                Bitmap.createBitmap(
                    decoded, 0, 0, decoded.width, decoded.height,
                    Matrix().apply { postRotate(rotation) }, true,
                )
            } else {
                decoded
            }

            val temp = File(appContext.filesDir, "chat_wallpaper.tmp")
            temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
            val next = prefs.getInt("version", 0) + 1
            prefs.edit().putInt("version", next).apply()
            version = next
            true
        }.getOrDefault(false)
    }

    companion object {
        const val MaxDim = 0.7f
        private const val MaxSidePx = 2048
    }
}

@Composable
fun rememberChatWallpaper(): ChatWallpaperState {
    val context = LocalContext.current
    return remember { ChatWallpaperState(context) }
}

/** Draws the picture and the dimming layer; draws nothing when no background is set. */
@Composable
fun ChatWallpaperLayer(state: ChatWallpaperState, modifier: Modifier = Modifier) {
    if (!state.hasWallpaper) return
    val context = LocalContext.current
    val colors = PinBomTheme.colors
    val version = state.version
    val request = remember(version) {
        ImageRequest.Builder(context)
            .data(Uri.fromFile(state.file))
            .memoryCacheKey("chat-wallpaper-$version")
            .build()
    }
    Box(modifier) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background((if (colors.isDark) Color.Black else Color.White).copy(alpha = state.dim)),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatWallpaperSheet(
    state: ChatWallpaperState,
    onDismiss: () -> Unit,
    onChoose: () -> Unit,
) {
    val colors = PinBomTheme.colors
    PinBomBottomSheet(onDismissRequest = onDismiss) {
        SheetHeader(title = stringResource(R.string.chat_wallpaper_title))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceGrey),
            contentAlignment = Alignment.Center,
        ) {
            ChatWallpaperLayer(state, Modifier.fillMaxSize())
            if (!state.hasWallpaper) {
                Text(
                    text = stringResource(R.string.chat_wallpaper_empty),
                    style = PinBomText.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }

        if (state.hasWallpaper) {
            Spacer(Modifier.height(Dimens.lg))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.chat_wallpaper_dim),
                    style = PinBomText.bodySmall,
                    color = colors.textSecondary,
                )
            }
            Slider(
                value = state.dim,
                onValueChange = state::setDim,
                valueRange = 0f..ChatWallpaperState.MaxDim,
                colors = SliderDefaults.colors(
                    thumbColor = colors.textPrimary,
                    activeTrackColor = colors.textPrimary,
                    inactiveTrackColor = colors.surfaceGrey,
                ),
            )
        }

        Spacer(Modifier.height(Dimens.lg))
        Column {
            PrimaryPillButton(
                text = stringResource(R.string.chat_wallpaper_choose),
                onClick = onChoose,
                fillWidth = true,
            )
            if (state.hasWallpaper) {
                Spacer(Modifier.height(Dimens.sm))
                SecondaryPillButton(
                    text = stringResource(R.string.chat_wallpaper_remove),
                    onClick = {
                        state.clear()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().padding(0.dp),
                )
            }
        }
    }
}
