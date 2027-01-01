package app.ocphotos.ui.timeline

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.ui.components.AssetThumb
import app.ocphotos.ui.components.StaleDataBanner
import app.ocphotos.ui.components.StatusBox
import app.ocphotos.util.TimeFormat
import app.ocphotos.util.TimelineSections
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import app.ocphotos.R
import app.ocphotos.util.UiError

@Composable
fun TimelineScreen(
    sections: TimelineSections?,
    syncing: Boolean,
    syncError: UiError?,
    onOpen: (Long) -> Unit,
    onToggleFavorite: (AssetEntity) -> Unit,
    onSync: () -> Unit,
    onRescan: () -> Unit,
    sessionExpired: Boolean = false,
    onSignIn: () -> Unit = {},
) {
    // Grouped off the main thread by the view model (#94); null until the first pass.
    if (sections == null) {
        StatusBox(loading = true, error = null, empty = false)
        return
    }
    val assets = sections.assets
    val grouped = sections.days
    val scrubberYears = sections.years

    if (assets.isEmpty() && syncing) {
        StatusBox(loading = true, error = null, empty = false)
        return
    }
    if (assets.isEmpty() && syncError != null) {
        StatusBox(loading = false, error = syncError, empty = false)
        return
    }
    if (assets.isEmpty()) {
        StatusBox(
            loading = false,
            error = null,
            empty = true,
            emptyLabel = R.string.empty_timeline,
            actionLabel = R.string.action_rescan,
            onAction = onRescan,
        )
        return
    }

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    var expandedYear by remember { mutableStateOf<Int?>(null) }
    // Sync failures were only visible on an empty list, so a device stuck on a stale
    // mirror showed an apparently healthy grid of unloadable photos (#33).
    var errorDismissed by remember(syncError) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        if (syncError != null && !errorDismissed) {
            StaleDataBanner(
                error = syncError,
                // Retrying a rejected credential can only fail again (#35).
                onRetry = if (sessionExpired) onSignIn else onSync,
                onDismiss = { errorDismissed = true },
                retryLabel = if (sessionExpired) R.string.action_sign_in_again else R.string.action_retry,
            )
        }
        Row(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxSize(),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                grouped.forEach { day ->
                    val list = day.assets
                    val first = list.first()
                    item(span = { GridItemSpan(maxLineSpan) }, key = "day-${first.takenAt}") {
                        Text(
                            text = TimeFormat.formatFullDate(first.takenAt),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    items(list, key = { it.id }) { asset ->
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clickable { onOpen(asset.id) },
                        ) {
                            AssetThumb(asset = asset, modifier = Modifier.fillMaxSize())
                            if (asset.favorite) {
                                Icon(
                                    Icons.Filled.Favorite,
                                    contentDescription = stringResource(R.string.cd_favorite),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(2.dp),
                                )
                            }
                            if (asset.mediaType == "video") {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_video),
                                    tint = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Rewind scrubber: years expand to months; both jump the grid to the first
            // day header of that year/month.
            Column(
                modifier = Modifier
                    .width(56.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                scrubberYears.forEach { yearRef ->
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clickable {
                                scope.launch { gridState.scrollToItem(yearRef.itemIndex) }
                                expandedYear = if (expandedYear == yearRef.year) null else yearRef.year
                            },
                    ) {
                        Text(
                            text = yearRef.year.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (expandedYear == yearRef.year) {
                        yearRef.months.forEach { monthRef ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clickable {
                                        scope.launch { gridState.scrollToItem(monthRef.itemIndex) }
                                    },
                            ) {
                                Text(
                                    text = TimeFormat.monthShortName(monthRef.month),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
