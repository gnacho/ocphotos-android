package app.ocphotos.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.util.UiError

// Generic asset grid with loading/error/empty handling, used by Favorites, Archive,
// tag results and album contents.
@Composable
fun AssetGridScreen(
    assets: List<AssetEntity>,
    loading: Boolean,
    error: UiError?,
    @StringRes emptyLabel: Int,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    // Errors used to be swallowed whenever the list was non-empty, so stale cached
    // content looked healthy. Keep showing the content, but say it is stale (#33).
    var dismissed by remember(error) { mutableStateOf(false) }

    when {
        loading && assets.isEmpty() ->
            StatusBox(loading = true, error = null, empty = false, modifier = modifier)
        assets.isEmpty() && error != null ->
            StatusBox(loading = false, error = error, empty = false, modifier = modifier)
        assets.isEmpty() ->
            StatusBox(loading = false, error = null, empty = true, emptyLabel = emptyLabel, modifier = modifier)
        else -> Column(modifier) {
            if (error != null && !dismissed) {
                StaleDataBanner(
                    error = error,
                    onRetry = onRetry,
                    onDismiss = { dismissed = true },
                )
            }
            PhotoGrid(assets = assets, onOpen = onOpen, modifier = Modifier.fillMaxSize())
        }
    }
}
