package app.ocphotos.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ocphotos.R
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.util.UiError
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

// CompositionLocal so composables can build authenticated image URLs via the repo.
val LocalRepository = staticCompositionLocalOf<PhotosRepository> {
    error("PhotosRepository not provided")
}

@Composable
fun AssetThumb(
    asset: AssetEntity,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val repo = LocalRepository.current
    // Recompose (and let Coil fetch) as soon as the session origin is known.
    val origin by repo.serverOrigin.collectAsState()
    if (origin == null) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
        return
    }
    // A cell that renders nothing is indistinguishable from a genuinely dark photo,
    // which is exactly how a stale local mirror looked (#33). Always paint a
    // placeholder behind the image and a broken-image marker when the fetch fails.
    var failed by remember(asset.id) { mutableStateOf(false) }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = repo.thumbUrl(asset.id),
            contentDescription = asset.filename,
            modifier = Modifier.fillMaxSize(),
            contentScale = contentScale,
            onState = { state ->
                failed = state is AsyncImagePainter.State.Error
            },
        )
        if (failed) {
            Icon(
                Icons.Filled.BrokenImage,
                contentDescription = stringResource(R.string.cd_thumb_failed),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize(0.4f),
            )
        }
    }
}

// Non-blocking banner shown ABOVE cached content when a refresh failed. The
// previous code only surfaced sync errors on an empty list, so a device that
// could not sync kept showing a months-old mirror with no warning at all (#33).
@Composable
fun StaleDataBanner(
    error: UiError,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    @StringRes retryLabel: Int = R.string.action_retry,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.sync_stale_title),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = error.asText(),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (onRetry != null) {
                TextButton(onClick = onRetry) { Text(stringResource(retryLabel)) }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_dismiss))
                }
            }
        }
    }
}

@Composable
fun PhotoGrid(
    assets: List<AssetEntity>,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(4.dp),
    showVideoBadge: Boolean = true,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 110.dp),
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(assets, key = { it.id }) { asset ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onOpen(asset.id) },
            ) {
                AssetThumb(asset = asset, modifier = Modifier.fillMaxSize())
                if (showVideoBadge && asset.mediaType == "video") {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_video),
                        tint = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
                if (asset.favorite) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = stringResource(R.string.cd_favorite),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
            }
        }
    }
}

@Composable
fun StatusBox(
    loading: Boolean,
    error: UiError?,
    empty: Boolean,
    @StringRes emptyLabel: Int = 0,
    modifier: Modifier = Modifier,
    @StringRes actionLabel: Int? = null,
    onAction: (() -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            loading -> CircularProgressIndicator()
            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = error.asText(), color = MaterialTheme.colorScheme.error)
            }
            empty -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = stringResource(emptyLabel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onAction) { Text(stringResource(actionLabel)) }
                }
            }
        }
    }
}
