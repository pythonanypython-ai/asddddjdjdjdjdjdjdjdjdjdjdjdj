package ir.pinbom.app.ui.components

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import ir.pinbom.app.R
import ir.pinbom.app.ui.components.icons.PinBomIcons
import ir.pinbom.app.ui.theme.Dimens
import ir.pinbom.app.ui.theme.PinBomShape
import ir.pinbom.app.ui.theme.PinBomText
import ir.pinbom.app.ui.theme.PinBomTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* ────────────────────────────────────────────────────────────────────────────
 *  In-app image picker — a sheet that rises from the bottom, like Telegram.
 *
 *  Drop-in for `rememberLauncherForActivityResult(GetContent())`:
 *      val picker = rememberImagePicker { uri -> … }
 *      picker.launch()            // the mime-type argument is optional and ignored
 *
 *  Shows the phone's photos in a grid, lets the user switch folder (album), and
 *  asks for the photo permission itself. Android 14 "selected photos only" access
 *  is supported. The system file picker stays one tap away as a fallback.
 * ──────────────────────────────────────────────────────────────────────────── */

@Stable
class ImagePickerLauncher internal constructor(private val open: () -> Unit) {
    @Suppress("UNUSED_PARAMETER")
    fun launch(mimeType: String = "image/*") = open()
}

@Composable
fun rememberImagePicker(onPicked: (Uri?) -> Unit): ImagePickerLauncher {
    var visible by remember { mutableStateOf(false) }
    val currentOnPicked by rememberUpdatedState(onPicked)
    val system = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) currentOnPicked(uri)
    }
    if (visible) {
        MediaPickerSheet(
            onDismiss = { visible = false },
            onPicked = { uri ->
                visible = false
                currentOnPicked(uri)
            },
            onOpenSystemPicker = {
                visible = false
                system.launch("image/*")
            },
        )
    }
    return remember { ImagePickerLauncher { visible = true } }
}

private enum class MediaAccess { None, Partial, Full }

private const val ALL_ALBUM_ID = Long.MIN_VALUE

private class MediaImage(val uri: Uri, val id: Long, val bucketId: Long, val bucket: String)

private class Album(val id: Long, val name: String, val cover: Uri, val images: List<MediaImage>)

private fun readAccess(context: Context): MediaAccess {
    fun granted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 33 -> when {
            granted(Manifest.permission.READ_MEDIA_IMAGES) -> MediaAccess.Full
            Build.VERSION.SDK_INT >= 34 &&
                granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.Partial
            else -> MediaAccess.None
        }
        granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.Full
        else -> MediaAccess.None
    }
}

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** Newest first; capped so a huge gallery never stalls the sheet. */
private fun queryImages(context: Context, limit: Int = 4000): List<MediaImage> {
    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.BUCKET_ID,
        MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
    )
    val result = ArrayList<MediaImage>()
    runCatching {
        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val bucketIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            while (cursor.moveToNext() && result.size < limit) {
                val id = cursor.getLong(idColumn)
                result += MediaImage(
                    uri = ContentUris.withAppendedId(collection, id),
                    id = id,
                    bucketId = cursor.getLong(bucketIdColumn),
                    bucket = cursor.getString(bucketNameColumn).orEmpty(),
                )
            }
        }
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaPickerSheet(
    onDismiss: () -> Unit,
    onPicked: (Uri) -> Unit,
    onOpenSystemPicker: () -> Unit,
) {
    val colors = PinBomTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var access by remember { mutableStateOf(readAccess(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var albumsOpen by remember { mutableStateOf(false) }
    var albumId by rememberSaveable { mutableStateOf(ALL_ALBUM_ID) }
    var images by remember { mutableStateOf<List<MediaImage>?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        asked = true
        access = readAccess(context)
    }

    // First time the sheet opens without access: ask straight away, like a messenger would.
    LaunchedEffect(Unit) {
        if (access == MediaAccess.None && !asked) permissionLauncher.launch(requiredPermissions())
    }

    // Coming back from Settings (or changing the "selected photos") refreshes everything.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = readAccess(context)
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(access, refreshKey) {
        images = if (access == MediaAccess.None) {
            null
        } else {
            withContext(Dispatchers.IO) { queryImages(context) }
        }
    }

    val allLabel = stringResource(R.string.picker_all_photos)
    val otherLabel = stringResource(R.string.picker_other_album)
    val albums = remember(images, allLabel, otherLabel) {
        val list = images.orEmpty()
        if (list.isEmpty()) {
            emptyList()
        } else {
            val folders = list.groupBy { it.bucketId }
                .map { (id, items) ->
                    Album(id, items.first().bucket.ifBlank { otherLabel }, items.first().uri, items)
                }
                .sortedByDescending { it.images.size }
            listOf(Album(ALL_ALBUM_ID, allLabel, list.first().uri, list)) + folders
        }
    }
    val current = albums.firstOrNull { it.id == albumId } ?: albums.firstOrNull()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        shape = PinBomShape.sheet,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim,
        dragHandle = { PinBomDragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f),
        ) {
            PickerHeader(
                title = if (access == MediaAccess.None) stringResource(R.string.picker_title) else current?.name
                    ?: stringResource(R.string.picker_title),
                canExpand = albums.size > 1,
                expanded = albumsOpen,
                onToggleAlbums = { albumsOpen = !albumsOpen },
                onClose = onDismiss,
                onSystemPicker = onOpenSystemPicker,
            )

            if (access == MediaAccess.Partial) {
                PartialAccessBanner(onManage = { permissionLauncher.launch(requiredPermissions()) })
            }

            when {
                access == MediaAccess.None -> PermissionPanel(
                    asked = asked,
                    onAllow = { permissionLauncher.launch(requiredPermissions()) },
                    onSettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                    onSystemPicker = onOpenSystemPicker,
                )
                images == null -> PlaceholderGrid()
                current == null -> EmptyPicker(onSystemPicker = onOpenSystemPicker)
                else -> Crossfade(targetState = albumsOpen, label = "pickerBody") { showAlbums ->
                    if (showAlbums) {
                        AlbumList(
                            albums = albums,
                            selectedId = current.id,
                            onSelect = {
                                albumId = it.id
                                albumsOpen = false
                            },
                        )
                    } else {
                        PhotoGrid(images = current.images, onPick = { onPicked(it.uri) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerHeader(
    title: String,
    canExpand: Boolean,
    expanded: Boolean,
    onToggleAlbums: () -> Unit,
    onClose: () -> Unit,
    onSystemPicker: () -> Unit,
) {
    val colors = PinBomTheme.colors
    val arrow by animateFloatAsState(if (expanded) 180f else 0f, label = "albumArrow")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.md, vertical = Dimens.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconCircleButton(
            icon = PinBomIcons.Close,
            contentDescription = stringResource(R.string.picker_close),
            onClick = onClose,
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(PinBomShape.pill)
                .clickable(enabled = canExpand, onClick = onToggleAlbums)
                .padding(horizontal = Dimens.md, vertical = Dimens.sm),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = PinBomText.title,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (canExpand) {
                Spacer(Modifier.size(Dimens.xs))
                Icon(
                    imageVector = PinBomIcons.ArrowDown,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(arrow),
                )
            }
        }
        IconCircleButton(
            icon = PinBomIcons.Upload,
            contentDescription = stringResource(R.string.picker_files),
            onClick = onSystemPicker,
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
        )
    }
}

@Composable
private fun PartialAccessBanner(onManage: () -> Unit) {
    val colors = PinBomTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.lg, vertical = Dimens.xs)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceGrey)
            .padding(start = Dimens.md, top = Dimens.xs, bottom = Dimens.xs, end = Dimens.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.picker_partial_hint),
            style = PinBomText.caption,
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        TextPillButton(text = stringResource(R.string.picker_manage), onClick = onManage)
    }
}

@Composable
private fun PhotoGrid(images: List<MediaImage>, onPick: (MediaImage) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items(images, key = { it.id }) { image ->
            PhotoCell(image = image, onClick = { onPick(image) })
        }
    }
}

@Composable
private fun PhotoCell(image: MediaImage, onClick: () -> Unit) {
    val colors = PinBomTheme.colors
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, label = "cellScale")
    val request = remember(image.uri) {
        ImageRequest.Builder(context)
            .data(image.uri)
            .size(300)
            .crossfade(true)
            .build()
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surfaceGrey)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun PlaceholderGrid() {
    val colors = PinBomTheme.colors
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        userScrollEnabled = false,
    ) {
        items(List(18) { it }) {
            Box(
                Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surfaceGrey),
            )
        }
    }
}

@Composable
private fun AlbumList(albums: List<Album>, selectedId: Long, onSelect: (Album) -> Unit) {
    val colors = PinBomTheme.colors
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Dimens.lg, vertical = Dimens.sm),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelect(album) }
                    .padding(vertical = Dimens.sm, horizontal = Dimens.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = remember(album.cover) {
                        ImageRequest.Builder(context).data(album.cover).size(160).crossfade(true).build()
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceGrey),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = Dimens.md),
                ) {
                    Text(
                        text = album.name,
                        style = PinBomText.title,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = album.images.size.toString(),
                        style = PinBomText.caption,
                        color = colors.textSecondary,
                    )
                }
                if (album.id == selectedId) {
                    Icon(
                        imageVector = PinBomIcons.Check,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionPanel(
    asked: Boolean,
    onAllow: () -> Unit,
    onSettings: () -> Unit,
    onSystemPicker: () -> Unit,
) {
    val colors = PinBomTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = Dimens.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(colors.surfaceGrey),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = PinBomIcons.Image,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(Dimens.lg))
        Text(
            text = stringResource(R.string.picker_permission_title),
            style = PinBomText.titleLarge,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Dimens.sm))
        Text(
            text = stringResource(R.string.picker_permission_body),
            style = PinBomText.body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Dimens.xl))
        PrimaryPillButton(
            text = stringResource(if (asked) R.string.picker_open_settings else R.string.picker_allow),
            onClick = if (asked) onSettings else onAllow,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Dimens.sm))
        TextPillButton(text = stringResource(R.string.picker_use_files), onClick = onSystemPicker)
    }
}

@Composable
private fun EmptyPicker(onSystemPicker: () -> Unit) {
    val colors = PinBomTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = Dimens.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.picker_empty),
            style = PinBomText.body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Dimens.md))
        TextPillButton(text = stringResource(R.string.picker_use_files), onClick = onSystemPicker)
    }
}
