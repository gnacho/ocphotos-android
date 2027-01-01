package app.ocphotos.ui.viewer

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.ocphotos.data.local.AlbumEntity
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.ui.components.LocalRepository
import app.ocphotos.util.ByteFormat
import app.ocphotos.util.TimeFormat
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.res.stringResource
import app.ocphotos.R
import app.ocphotos.ui.components.asText

@Composable
fun ViewerScreen(
    viewModel: ViewerViewModel,
    onClose: () -> Unit,
) {
    val assets by viewModel.assets.collectAsState()
    val ready by viewModel.ready.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val repo = LocalRepository.current
    val origin by repo.serverOrigin.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    // The one zoomed photo of the pager, by asset id. Every other page is at 1x.
    var zoom by remember { mutableStateOf<Pair<Long, ViewerTransform>?>(null) }
    var savedPath by remember { mutableStateOf<String?>(null) }
    // A single tap on the photo hides the top and bottom bars and the system bars (#96).
    var barsVisible by remember { mutableStateOf(true) }
    var downloadError by remember { mutableStateOf<app.ocphotos.util.UiError?>(null) }

    // The viewer is black whatever the theme: light system bar icons while it
    // is open, and whatever was there before once it closes.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = controller?.isAppearanceLightStatusBars
        val lightNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (controller != null && lightStatus != null && lightNav != null) {
                controller.isAppearanceLightStatusBars = lightStatus
                controller.isAppearanceLightNavigationBars = lightNav
            }
        }
    }

    LaunchedEffect(view, barsVisible) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (barsVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // The opened photo is looked up once. If it later leaves the list (archived from the
    // timeline) the pager stays on the same index, which is now its neighbour.
    var startIndex by remember { mutableStateOf<Int?>(null) }
    if (startIndex == null && ready && assets.isNotEmpty()) {
        startIndex = assets.indexOfFirst { it.id == viewModel.assetId }
    }
    val opened = startIndex?.let { it >= 0 } == true
    LaunchedEffect(opened, assets.isEmpty()) { if (opened && assets.isEmpty()) onClose() }

    val start = startIndex
    if (assets.isEmpty() || start == null || start < 0) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            if (ready && !opened) {
                Text(stringResource(R.string.viewer_not_found), color = Color.White)
            } else {
                CircularProgressIndicator(color = Color.White)
            }
        }
        return
    }
    val pagerState = rememberPagerState(initialPage = start, pageCount = { assets.size })
    val currentAsset = assets[pagerState.currentPage.coerceAtMost(assets.lastIndex)]

    var showTags by remember { mutableStateOf(false) }
    var showAlbums by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    LaunchedEffect(currentAsset.id) {
        viewModel.loadTags(currentAsset)
    }
    val settledId = assets.getOrNull(pagerState.settledPage)?.id
    LaunchedEffect(settledId) { if (zoom?.first != settledId) zoom = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val asset = assets[page]
            if (asset.mediaType == "video") {
                VideoPlayer(viewModel = viewModel, asset = asset, origin = origin)
            } else {
                // JPEG preview from the backend instead of the original: a HEIC
                // original can fail to decode and a multi-MB file is unnecessary
                // for the screen. This is what the web viewer requests too.
                ZoomableImage(
                    model = origin?.let { repo.thumbUrl(asset.id, 2048) },
                    contentDescription = asset.filename,
                    transform = { zoom?.takeIf { it.first == asset.id }?.second ?: ViewerTransform() },
                    onTransform = {
                        if (it.isZoomed) zoom = asset.id to it else if (zoom?.first == asset.id) zoom = null
                    },
                    pagerMoving = { pagerState.isScrollInProgress },
                    onTap = { barsVisible = !barsVisible },
                )
            }
        }

        // Top bar
        AnimatedVisibility(visible = barsVisible, enter = fadeIn(), exit = fadeOut()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .statusBarsPadding()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_close), tint = Color.White)
                }
                Text(
                    text = currentAsset.filename,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
            }
        }

        // Bottom bar and caption
        AnimatedVisibility(
            visible = barsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .navigationBarsPadding()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    IconButton(onClick = { viewModel.toggleFavorite(currentAsset) }) {
                        Icon(
                            if (currentAsset.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (currentAsset.favorite) Color(0xFFFF4081) else Color.White,
                        )
                    }
                    IconButton(onClick = { viewModel.toggleArchived(currentAsset) }) {
                        Icon(
                            if (currentAsset.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                            contentDescription = stringResource(
                                if (currentAsset.archived) R.string.viewer_unarchive else R.string.viewer_archive,
                            ),
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = { showTags = true }) {
                        Icon(Icons.Filled.Sell, contentDescription = stringResource(R.string.viewer_tags), tint = Color.White)
                    }
                    IconButton(onClick = { showAlbums = true }) {
                        Icon(Icons.Filled.PhotoAlbum, contentDescription = stringResource(R.string.viewer_add_to_album), tint = Color.White)
                    }
                    IconButton(onClick = {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)
                                        ?: context.cacheDir
                                    repo.downloadOriginal(currentAsset.id, File(dir, currentAsset.filename))
                                }
                            }
                            result.fold(
                                onSuccess = { savedPath = it.parent.toString() },
                                onFailure = { downloadError = app.ocphotos.util.friendlyError(it) },
                            )
                        }
                    }) {
                        Icon(Icons.Filled.FileDownload, contentDescription = stringResource(R.string.viewer_download), tint = Color.White)
                    }
                    IconButton(onClick = { showInfo = true }) {
                        Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.viewer_info), tint = Color.White)
                    }
                }

                // Caption
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = TimeFormat.formatShortDate(currentAsset.takenAt) +
                            if (currentAsset.camera != null) " \u00B7 ${currentAsset.camera}" else "",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // Messages are resolved in composition (stringResource) so they follow the
        // current configuration, then shown once.
        val savedMessage = savedPath?.let { stringResource(R.string.viewer_saved_to, it) }
        val errorMessage = downloadError?.let {
            stringResource(R.string.viewer_download_failed, it.asText())
        }
        // Failed actions (#90). Resolved when shown, the flow outlives any composition.
        val resources by rememberUpdatedState(LocalResources.current)
        LaunchedEffect(viewModel) {
            viewModel.messages.collect { message ->
                val res = resources
                val error = message.error
                val detail = if (error.arg == null) res.getString(error.messageRes) else res.getString(error.messageRes, error.arg)
                snackbarHostState.showSnackbar(res.getString(message.messageRes, detail))
            }
        }
        LaunchedEffect(savedMessage, errorMessage) {
            val message = savedMessage ?: errorMessage
            if (message != null) {
                snackbarHostState.showSnackbar(message)
                savedPath = null
                downloadError = null
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 104.dp),
        )
    }

    if (showTags) {
        TagDialog(
            tags = tags,
            onAdd = { viewModel.addTag(currentAsset, it) },
            onRemove = { viewModel.removeTag(currentAsset, it) },
            onDismiss = { showTags = false },
        )
    }

    if (showAlbums) {
        AlbumPickerDialog(
            albums = albums,
            onPick = { id ->
                viewModel.addToAlbum(currentAsset, id)
                showAlbums = false
            },
            onDismiss = { showAlbums = false },
        )
    }

    if (showInfo) {
        InfoDialog(asset = currentAsset, onDismiss = { showInfo = false })
    }
}

@Composable
private fun ZoomableImage(
    model: Any?,
    contentDescription: String,
    transform: () -> ViewerTransform,
    onTransform: (ViewerTransform) -> Unit,
    pagerMoving: () -> Boolean,
    onTap: () -> Unit,
) {
    var viewport by remember { mutableStateOf(Size.Zero) }
    var decodedSize by remember(model) { mutableStateOf<Size?>(null) }
    // Until the image is decoded the whole page counts as image.
    val contentSize = decodedSize?.let { fittedSize(it, viewport) } ?: viewport
    val currentContentSize by rememberUpdatedState(contentSize)
    // The gesture is read outside the graphicsLayer, so deltas are in screen pixels
    // whatever the zoom.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewport = it.toSize() }
            .pointerInput(model) {
                detectZoomAndPan(transform, onTransform, { currentContentSize }, pagerMoving, onTap)
            },
    ) {
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = transform()
                    scaleX = t.scale
                    scaleY = t.scale
                    translationX = t.offsetX
                    translationY = t.offsetY
                },
            onSuccess = { decodedSize = it.painter.intrinsicSize.takeIf { size -> size.isSpecified } },
            contentScale = ContentScale.Fit,
        )
    }
}

/**
 * Pinch zooms and pans. A one-finger drag pans the zoomed image in both axes; at 1x, or
 * when the zoomed image is already at its horizontal edge, it is left to the pager so the
 * swipe between photos keeps working.
 *
 * A press that neither moves past the touch slop nor adds a finger is a tap (#96): a
 * second one within the double tap timeout zooms, otherwise [onTap] runs. A press that
 * lands while the pager is still moving only stops the fling and is not a tap.
 */
private suspend fun PointerInputScope.detectZoomAndPan(
    transform: () -> ViewerTransform,
    onTransform: (ViewerTransform) -> Unit,
    contentSize: () -> Size,
    pagerMoving: () -> Boolean,
    onTap: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val stoppedFling = pagerMoving()
        var pinched = false
        var owner: DragOwner? = null
        var dragged = Offset.Zero
        var lastUptime = down.uptimeMillis
        do {
            val event = awaitPointerEvent()
            val pressed = event.changes.count { it.pressed }
            lastUptime = event.changes.maxOf { it.uptimeMillis }
            val viewport = size.toSize()
            if (pressed > 1) {
                pinched = true
                val focus = event.calculateCentroid(useCurrent = false)
                if (focus.isSpecified) {
                    onTransform(
                        transform()
                            .zoomBy(event.calculateZoom(), focus, viewport, contentSize())
                            .panBy(event.calculatePan(), viewport, contentSize()),
                    )
                }
                event.changes.forEach { it.consume() }
            } else if (pressed == 1 && owner != DragOwner.PAGER) {
                val pan = event.calculatePan()
                // The finger left over from a pinch must not swipe the pager.
                if (pinched || owner == DragOwner.IMAGE) {
                    onTransform(transform().panBy(pan, viewport, contentSize()))
                    event.changes.forEach { it.consume() }
                } else {
                    dragged += pan
                    if (dragged.getDistance() > viewConfiguration.touchSlop) {
                        owner = oneFingerDragOwner(dragged, transform(), viewport, contentSize())
                        if (owner == DragOwner.IMAGE) {
                            onTransform(transform().panBy(dragged, viewport, contentSize()))
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }
        } while (pressed > 0)

        val tapped = !stoppedFling && !pinched && owner == null &&
            lastUptime - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
        if (!tapped) return@awaitEachGesture

        val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
            awaitFirstDown(requireUnconsumed = false)
        }
        if (second == null) {
            onTap()
            return@awaitEachGesture
        }
        // The second press only zooms if it is a tap too; a drag is left to the pager.
        var secondIsTap = true
        do {
            val event = awaitPointerEvent()
            if (event.changes.size > 1 ||
                event.changes.any { (it.position - second.position).getDistance() > viewConfiguration.touchSlop }
            ) {
                secondIsTap = false
            }
        } while (event.changes.any { it.pressed })
        if (secondIsTap) {
            onTransform(transform().toggleZoom(second.position, size.toSize(), contentSize()))
        }
    }
}

@Composable
private fun TagDialog(
    tags: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newTag by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viewer_tags)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                tags.forEach { tag ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tag, Modifier.weight(1f))
                        TextButton(onClick = { onRemove(tag) }) { Text(stringResource(R.string.action_remove)) }
                    }
                    HorizontalDivider()
                }
                if (tags.isEmpty()) Text(stringResource(R.string.empty_tags))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newTag,
                    onValueChange = { newTag = it },
                    label = { Text(stringResource(R.string.viewer_new_tag)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onAdd(newTag)
                newTag = ""
            }) { Text(stringResource(R.string.action_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

@Composable
private fun AlbumPickerDialog(
    albums: List<AlbumEntity>,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viewer_add_to_album)) },
        text = {
            if (albums.isEmpty()) {
                Text(stringResource(R.string.empty_albums))
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    albums.forEach { album ->
                        Text(
                            text = "${album.name} (${album.count})",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(album.id) }
                                .padding(vertical = 10.dp),
                        )
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun InfoDialog(asset: AssetEntity, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(asset.filename) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                InfoRow(stringResource(R.string.info_date), TimeFormat.formatFullDate(asset.takenAt))
                asset.camera?.let { InfoRow(stringResource(R.string.info_camera), it) }
                asset.lens?.let { InfoRow(stringResource(R.string.info_lens), it) }
                asset.iso?.let { InfoRow(stringResource(R.string.info_iso), it.toString()) }
                asset.aperture?.let { InfoRow(stringResource(R.string.info_aperture), it) }
                asset.shutter?.let { InfoRow(stringResource(R.string.info_shutter), it) }
                asset.focal?.let { InfoRow(stringResource(R.string.info_focal), it) }
                if (asset.width > 0) InfoRow(stringResource(R.string.info_dimensions), stringResource(R.string.info_dimensions_value, asset.width, asset.height))
                InfoRow(stringResource(R.string.info_size), ByteFormat.human(asset.size))
                if (asset.lat != null && asset.lon != null) {
                    InfoRow(stringResource(R.string.info_location), "%.5f, %.5f".format(asset.lat, asset.lon))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, Modifier.width(100.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(value, Modifier.weight(1f))
    }
}

// In-app video playback: ExoPlayer (Media3) fed with the signed stream URL.
@Composable
private fun VideoPlayer(viewModel: ViewerViewModel, asset: AssetEntity, origin: String?) {
    val context = LocalContext.current
    val player = remember(asset.id) { ExoPlayer.Builder(context).build() }

    LaunchedEffect(asset.id, origin) {
        val url = viewModel.videoUrl(asset)
        if (url != null) {
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = true
        }
    }

    DisposableEffect(asset.id) {
        onDispose { player.release() }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply { this.player = player }
        },
        modifier = Modifier.fillMaxSize(),
    )
}
