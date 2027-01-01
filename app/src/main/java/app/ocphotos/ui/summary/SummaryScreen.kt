package app.ocphotos.ui.summary

import android.text.format.DateUtils
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ocphotos.R
import app.ocphotos.ui.components.AssetThumb
import app.ocphotos.ui.components.asText
import app.ocphotos.util.TimeFormat
import java.text.NumberFormat
import java.util.Locale

/** A shortcut to one of the app sections, drawn as a tile on the Summary. */
data class SummaryTile(val route: String, @StringRes val labelRes: Int, val icon: ImageVector)

@Composable
fun SummaryScreen(
    state: SummaryUiState,
    tiles: List<SummaryTile>,
    onOpenSection: (String) -> Unit,
    onOpenAsset: (Long) -> Unit,
    onRetry: () -> Unit,
    onSync: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // A fixed head slot: if the banner were added as a new first item, the grid would
        // keep the previous first item anchored and scroll the banner out of view.
        fullWidth("head") {
            Column {
                if (state.showingCached) OfflineBanner(state, onRetry)
                SectionHeader(R.string.summary_library)
            }
        }
        figures(state, onRetry)

        if (state.onThisDay.isNotEmpty()) {
            fullWidth("memories") {
                OnThisDayStrip(state, onSeeAll = { onOpenSection("memories") }, onOpenAsset = onOpenAsset)
            }
        }

        fullWidth("sections-header") { SectionHeader(R.string.summary_sections) }
        items(tiles.size, key = { "tile-" + tiles[it].route }) { index ->
            SectionTile(tiles[index]) { onOpenSection(tiles[index].route) }
        }

        fullWidth("sync") { SyncCard(state, onSync) }
    }
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

private fun LazyGridScope.figures(state: SummaryUiState, onRetry: () -> Unit) {
    val figures = state.figures
    when {
        figures == null && state.loading -> fullWidth("figures-loading") {
            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        figures == null -> fullWidth("figures-error") {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = state.error?.asText() ?: stringResource(R.string.summary_no_figures),
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
        }
        else -> {
            if (figures.total == 0L) {
                fullWidth("figures-empty") {
                    Text(
                        stringResource(R.string.summary_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            val stats = buildList {
                add(Triple("photos", figures.photos, R.plurals.summary_photos))
                add(Triple("videos", figures.videos, R.plurals.summary_videos))
                add(Triple("favorites", figures.favorites, R.plurals.summary_favorites))
                add(Triple("geo", figures.geotagged, R.plurals.summary_geotagged))
                add(Triple("albums", state.albums.toLong(), R.plurals.summary_albums))
                state.tags?.let { add(Triple("tags", it.toLong(), R.plurals.summary_tags)) }
            }
            stats.forEach { (key, value, label) ->
                item(key = "stat-$key") { StatCell(value, label) }
            }
        }
    }
}

@Composable
private fun SectionHeader(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .padding(top = 8.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun StatCell(value: Long, @PluralsRes label: Int) {
    val number = NumberFormat.getIntegerInstance().format(value)
    val quantity = value.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    Card(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Column(Modifier.padding(12.dp)) {
            Text(number, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            Text(
                pluralStringResource(label, quantity),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionTile(tile: SummaryTile, onClick: () -> Unit) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(tile.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(tile.labelRes),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OfflineBanner(state: SummaryUiState, onRetry: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CloudOff, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(
                text = state.figuresAt?.let {
                    stringResource(R.string.summary_offline_since, TimeFormat.formatShortDate(it))
                } ?: stringResource(R.string.summary_offline),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        }
    }
}

@Composable
private fun OnThisDayStrip(state: SummaryUiState, onSeeAll: () -> Unit, onOpenAsset: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.memories_on_this_day),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = onSeeAll) { Text(stringResource(R.string.summary_see_all)) }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(state.onThisDay, key = { it.id }) { asset ->
                AssetThumb(
                    asset = asset,
                    modifier = Modifier
                        .size(96.dp)
                        .clickable(role = Role.Image) { onOpenAsset(asset.id) },
                )
            }
        }
    }
}

@Composable
private fun SyncCard(state: SummaryUiState, onSync: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.lastSyncAt?.let {
                        val now = System.currentTimeMillis()
                        val at = minOf(it * 1000, now)
                        if (now - at < DateUtils.MINUTE_IN_MILLIS) {
                            stringResource(R.string.summary_synced_just_now)
                        } else {
                            val relative = DateUtils.getRelativeTimeSpanString(
                                at,
                                now,
                                DateUtils.MINUTE_IN_MILLIS,
                            ).toString().replaceFirstChar { c -> c.lowercase(Locale.getDefault()) }
                            stringResource(R.string.summary_last_sync, relative)
                        }
                    } ?: stringResource(R.string.summary_never_synced),
                    style = MaterialTheme.typography.bodyMedium,
                )
                state.syncError?.let {
                    Text(it.asText(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.width(12.dp))
            Button(onClick = onSync, enabled = !state.syncing) {
                if (state.syncing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (state.syncing) R.string.summary_syncing else R.string.summary_sync_now))
            }
        }
    }
}
