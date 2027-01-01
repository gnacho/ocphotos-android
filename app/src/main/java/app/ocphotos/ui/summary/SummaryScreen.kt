package app.ocphotos.ui.summary

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

/** A shortcut to one of the app sections, drawn as a tile on the Summary. */
data class SummaryTile(val route: String, @StringRes val labelRes: Int, val icon: ImageVector)

private val MemoryCardHeight = 260.dp
private val MemoryCardMaxWidth = 560.dp

@Composable
fun SummaryScreen(
    state: SummaryUiState,
    tiles: List<SummaryTile>,
    onOpenSection: (String) -> Unit,
    onOpenAsset: (Long) -> Unit,
    onRetry: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        fullWidth("memories") {
            Memories(state, onSeeAll = { onOpenSection("memories") }, onOpenAsset = onOpenAsset, onRetry = onRetry)
        }
        fullWidth("sections-header") { SectionHeader(R.string.summary_sections) }
        items(tiles.size, key = { "tile-" + tiles[it].route }) { index ->
            SectionTile(tiles[index]) { onOpenSection(tiles[index].route) }
        }
    }
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

@Composable
private fun Memories(
    state: SummaryUiState,
    onSeeAll: () -> Unit,
    onOpenAsset: (Long) -> Unit,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    when (state.scope) {
                        MemoryScope.MONTH -> R.string.memories_this_month
                        MemoryScope.OLDEST -> R.string.memories_oldest
                        else -> R.string.memories_on_this_day
                    },
                ),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = onSeeAll) { Text(stringResource(R.string.summary_see_all)) }
        }
        Spacer(Modifier.height(4.dp))
        when {
            state.loading && state.groups.isEmpty() -> MemoryPlaceholder()
            state.groups.isNotEmpty() -> MemoryCarousel(state.groups, onOpenAsset)
            state.error != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.error.asText(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
            else -> Text(
                stringResource(R.string.empty_memories),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun MemoryCarousel(groups: List<MemoryGroup>, onOpenAsset: (Long) -> Unit) {
    val pagerState = rememberPagerState { groups.size }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The next page peeks in from the edge so the card reads as swipeable; on wide
        // screens pages keep a card width instead of one photo stretched across.
        val single = groups.size == 1
        val pageWidth = if (single) minOf(maxWidth, MemoryCardMaxWidth) else minOf(maxWidth - 48.dp, MemoryCardMaxWidth)
        Column {
            HorizontalPager(
                state = pagerState,
                pageSize = PageSize.Fixed(pageWidth),
                pageSpacing = 12.dp,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                MemoryCard(groups[page], Modifier.width(pageWidth)) { onOpenAsset(groups[page].cover.id) }
            }
            if (!single) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    repeat(groups.size) { index ->
                        val selected = index == pagerState.currentPage
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .size(if (selected) 8.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryCard(group: MemoryGroup, modifier: Modifier, onClick: () -> Unit) {
    val title = if (group.yearsAgo == 0) {
        stringResource(R.string.summary_this_year)
    } else {
        pluralStringResource(R.plurals.summary_years_ago, group.yearsAgo, group.yearsAgo)
    }
    val detail = group.year.toString() + " · " + pluralStringResource(R.plurals.place_photos, group.count, group.count)
    Box(
        modifier
            .height(MemoryCardHeight)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.summary_open_memory),
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {},
    ) {
        AssetThumb(asset = group.cover, modifier = Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.7f),
                    ),
                ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall)
            Text(detail, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MemoryPlaceholder() {
    val transition = rememberInfiniteTransition(label = "memories-placeholder")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "memories-placeholder-alpha",
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .width(minOf(maxWidth - 48.dp, MemoryCardMaxWidth))
                .height(MemoryCardHeight)
                .clip(RoundedCornerShape(16.dp))
                .alpha(alpha)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
    }
}

@Composable
private fun SectionHeader(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .padding(top = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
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
