package app.ocphotos.ui.map

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ocphotos.R
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.remote.dto.PlaceDto
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.ui.components.AssetThumb
import app.ocphotos.ui.components.StatusBox
import app.ocphotos.ui.components.asText
import app.ocphotos.util.UiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView

// The map no longer downloads /geo (3 MB on a 64k library) up front: that list was only
// used to find the photos of the tapped place, which the server now resolves per place
// (#103). The cached places are painted first and the fresh list replaces them.
class MapViewModel(
    private val cachedPlaces: suspend () -> List<PlaceDto>?,
    private val fetchPlaces: suspend () -> List<PlaceDto>,
    private val fetchPlaceAssets: suspend (PlaceDto) -> List<AssetEntity>,
) : ViewModel() {

    private val _places = MutableStateFlow<List<PlaceDto>>(emptyList())
    val places: StateFlow<List<PlaceDto>> = _places.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<UiError?>(null)
    val error: StateFlow<UiError?> = _error.asStateFlow()

    private val _selected = MutableStateFlow<PlaceDto?>(null)
    val selected: StateFlow<PlaceDto?> = _selected.asStateFlow()

    private val _selectedAssets = MutableStateFlow<List<AssetEntity>>(emptyList())
    val selectedAssets: StateFlow<List<AssetEntity>> = _selectedAssets.asStateFlow()

    private val _selectedLoading = MutableStateFlow(false)
    val selectedLoading: StateFlow<Boolean> = _selectedLoading.asStateFlow()

    private val _selectedError = MutableStateFlow<UiError?>(null)
    val selectedError: StateFlow<UiError?> = _selectedError.asStateFlow()

    // The place sheet is collapsed (name, count, ribbon) or expanded (grid with every
    // photo of the place). Only meaningful while a place is selected.
    private val _sheetExpanded = MutableStateFlow(false)
    val sheetExpanded: StateFlow<Boolean> = _sheetExpanded.asStateFlow()

    // Set once the server answered, so a slow cache read never paints an older list
    // over a fresh one.
    private var fresh = false
    private var selectJob: Job? = null

    init {
        viewModelScope.launch {
            val cached = try {
                cachedPlaces()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (!fresh && !cached.isNullOrEmpty()) _places.value = cached
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            _loading.value = true
            try {
                _places.value = fetchPlaces()
                fresh = true
                _error.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The cached places, if any, stay on screen.
                _error.value = app.ocphotos.util.friendlyError(e)
            } finally {
                _loading.value = false
            }
        }
    }

    fun select(place: PlaceDto) {
        selectJob?.cancel()
        _selected.value = place
        _sheetExpanded.value = false
        _selectedAssets.value = emptyList()
        _selectedError.value = null
        _selectedLoading.value = true
        selectJob = viewModelScope.launch {
            try {
                _selectedAssets.value = fetchPlaceAssets(place)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _selectedError.value = app.ocphotos.util.friendlyError(e)
            } finally {
                _selectedLoading.value = false
            }
        }
    }

    fun clearSelection() {
        selectJob?.cancel()
        _selected.value = null
        _sheetExpanded.value = false
        _selectedAssets.value = emptyList()
        _selectedError.value = null
        _selectedLoading.value = false
    }

    fun expandSheet() {
        if (_selected.value != null) _sheetExpanded.value = true
    }

    fun collapseSheet() {
        _sheetExpanded.value = false
    }

    // Back steps down one level: expanded -> collapsed -> closed. False when there was
    // nothing to close, so the caller lets the system handle it.
    fun back(): Boolean = when {
        _selected.value == null -> false
        _sheetExpanded.value -> { collapseSheet(); true }
        else -> { clearSelection(); true }
    }

    companion object {
        fun factory(repository: PhotosRepository) = viewModelFactory {
            initializer {
                MapViewModel(
                    cachedPlaces = repository::cachedPlaces,
                    fetchPlaces = repository::places,
                    fetchPlaceAssets = repository::placeAssets,
                )
            }
        }
    }
}

// Zoom range the OSM tiles exist for. 2 fits the whole world on a phone.
const val MAP_MIN_ZOOM = 2.0
const val MAP_MAX_ZOOM = 19.0

// Label of a place on the map and in its panel: its name, or the coordinates while
// the server has not named it yet.
fun placeLabel(place: PlaceDto): String =
    place.name?.takeIf { it.isNotBlank() } ?: "%.3f, %.3f".format(java.util.Locale.ROOT, place.lat, place.lon)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    viewModel: MapViewModel,
    // The tapped photo and the set the viewer swipes through: every photo of the place.
    onOpenAsset: (Long, List<AssetEntity>) -> Unit,
) {
    val places by viewModel.places.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val selectedAssets by viewModel.selectedAssets.collectAsState()
    val selectedLoading by viewModel.selectedLoading.collectAsState()
    val selectedError by viewModel.selectedError.collectAsState()
    val sheetExpanded by viewModel.sheetExpanded.collectAsState()
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val pointColor = MaterialTheme.colorScheme.primary.toArgb()
    val selectedColor = MaterialTheme.colorScheme.tertiary.toArgb()
    val textColor = MaterialTheme.colorScheme.onPrimary.toArgb()
    val onSelect by rememberUpdatedState<(PlaceDto) -> Unit>(viewModel::select)

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            // Keep zoom inside the range the OSM tiles exist for: beyond 19 osmdroid
            // only stretches tiles, which reads as a broken pinch.
            minZoomLevel = MAP_MIN_ZOOM
            maxZoomLevel = MAP_MAX_ZOOM
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        }
    }
    DisposableEffect(Unit) {
        onDispose { mapView.onDetach() }
    }
    // Frame the places once, when the first list arrives (cached or fresh): a later
    // list must not undo the user's panning and zooming.
    val framed = remember { booleanArrayOf(false) }
    val overlayHolder = remember { arrayOfNulls<PlaceClustersOverlay>(1) }

    // The overlay is rebuilt only when the list changes, not on every recomposition.
    DisposableEffect(places, pointColor, selectedColor, textColor) {
        val overlay = PlaceClustersOverlay(places, density, pointColor, selectedColor, textColor) { onSelect(it) }
        overlay.selected = viewModel.selected.value
        mapView.overlays.add(overlay)
        overlayHolder[0] = overlay
        if (places.isNotEmpty() && !framed[0]) {
            framed[0] = true
            val points = places.map { GeoPoint(it.drawLat, it.drawLon) }
            val frame = {
                val box = BoundingBox.fromGeoPoints(points)
                if (box.latitudeSpan < 1e-4 && box.longitudeSpanWithDateLine < 1e-4) {
                    mapView.controller.setZoom(15.0)
                    mapView.controller.setCenter(box.centerWithDateLine)
                } else {
                    mapView.zoomToBoundingBox(box.increaseByScale(1.3f), false)
                }
            }
            if (mapView.isLayoutOccurred) frame() else mapView.addOnFirstLayoutListener { _, _, _, _, _ -> frame() }
        }
        mapView.invalidate()
        onDispose {
            mapView.overlays.remove(overlay)
            overlay.onDetach(mapView)
            if (overlayHolder[0] === overlay) overlayHolder[0] = null
            mapView.invalidate()
        }
    }
    // Keep the highlighted point in step with the panel (closing it, or a new list).
    LaunchedEffect(selected, places) {
        val overlay = overlayHolder[0] ?: return@LaunchedEffect
        overlay.selected = selected
        mapView.invalidate()
    }

    val sheetState = rememberStandardBottomSheetState(
        initialValue = sheetValue(selected != null, sheetExpanded),
        skipHiddenState = false,
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    // ViewModel -> sheet: a new place, back, or the close accessibility action.
    LaunchedEffect(selected != null, sheetExpanded) {
        val target = sheetValue(selected != null, sheetExpanded)
        if (sheetState.currentValue != target || sheetState.targetValue != target) {
            when (target) {
                SheetValue.Hidden -> sheetState.hide()
                SheetValue.Expanded -> sheetState.expand()
                SheetValue.PartiallyExpanded -> sheetState.partialExpand()
            }
        }
    }
    // Sheet -> ViewModel: the user dragged it up, down, or off the screen.
    LaunchedEffect(sheetState) {
        snapshotFlow { sheetState.currentValue }.collect { value ->
            when (value) {
                SheetValue.Hidden -> if (viewModel.selected.value != null) viewModel.clearSelection()
                SheetValue.Expanded -> viewModel.expandSheet()
                SheetValue.PartiallyExpanded -> viewModel.collapseSheet()
            }
        }
    }
    BackHandler(enabled = selected != null) { viewModel.back() }

    // While the sheet slides away after closing, it keeps showing the last place.
    val lastShown = remember { arrayOfNulls<Any>(2) }
    if (selected != null) {
        lastShown[0] = selected
        lastShown[1] = selectedAssets
    }
    val shownPlace = selected ?: lastShown[0] as PlaceDto?
    @Suppress("UNCHECKED_CAST")
    val shownAssets = if (selected != null) selectedAssets else (lastShown[1] as List<AssetEntity>?).orEmpty()

    var headerHeight by remember { mutableIntStateOf(0) }
    var bodyHeight by remember { mutableIntStateOf(0) }
    val ribbonPx = with(LocalDensity.current) { PLACE_RIBBON_HEIGHT.toPx() }
    // Until the header is measured, a guess close to its real height.
    val peek = if (headerHeight == 0) PLACE_PEEK_FALLBACK else with(LocalDensity.current) { headerHeight.toDp() } + PLACE_RIBBON_HEIGHT
    // 0 collapsed .. 1 expanded, read in the layout phase so dragging does not recompose.
    val expandFraction: () -> Float = {
        val collapsedOffset = bodyHeight - (headerHeight + ribbonPx)
        val offset = runCatching { sheetState.requireOffset() }.getOrNull()
        if (offset == null || collapsedOffset <= 0f) 0f else ((collapsedOffset - offset) / collapsedOffset).coerceIn(0f, 1f)
    }

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        sheetPeekHeight = peek,
        sheetDragHandle = null,
        sheetContent = {
            val place = shownPlace
            if (place != null) {
                PlaceSheet(
                    place = place,
                    assets = shownAssets,
                    loading = selectedLoading,
                    error = selectedError,
                    expanded = sheetExpanded,
                    expandFraction = expandFraction,
                    onHeaderHeight = { headerHeight = it },
                    onToggle = { if (sheetExpanded) viewModel.collapseSheet() else viewModel.expandSheet() },
                    onClose = viewModel::clearSelection,
                    onOpen = { onOpenAsset(it, shownAssets) },
                )
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .onSizeChanged { bodyHeight = it.height },
        ) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        if (!loading && places.isEmpty()) {
            Surface(Modifier.fillMaxSize()) {
                StatusBox(loading = false, error = error, empty = error == null, emptyLabel = R.string.empty_geo)
            }
        }
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        } else if (error != null && places.isNotEmpty()) {
            Surface(
                tonalElevation = 4.dp,
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
            ) {
                Text(
                    text = error!!.asText(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        }
    }
}

private val PLACE_RIBBON_HEIGHT = 112.dp

private val PLACE_PEEK_FALLBACK = 200.dp

// Where the sheet should be for a selection state: no place -> gone.
@OptIn(ExperimentalMaterial3Api::class)
internal fun sheetValue(hasPlace: Boolean, expanded: Boolean): SheetValue = when {
    !hasPlace -> SheetValue.Hidden
    expanded -> SheetValue.Expanded
    else -> SheetValue.PartiallyExpanded
}

// The place sheet: handle, name and count, then the ribbon while collapsed, which
// shrinks away as the sheet is dragged up and gives way to the grid with every photo.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceSheet(
    place: PlaceDto,
    assets: List<AssetEntity>,
    loading: Boolean,
    error: UiError?,
    expanded: Boolean,
    expandFraction: () -> Float,
    onHeaderHeight: (Int) -> Unit,
    onToggle: () -> Unit,
    onClose: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val toggleLabel = stringResource(if (expanded) R.string.place_sheet_collapse else R.string.place_sheet_expand)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.onSizeChanged { onHeaderHeight(it.height) }) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = toggleLabel, onClick = onToggle)
                    .semantics { contentDescription = toggleLabel },
            ) {
                BottomSheetDefaults.DragHandle()
            }
            // No close button: dragging the sheet down or Back dismisses it. The
            // action stays reachable for TalkBack as a custom action.
            val closeLabel = stringResource(R.string.action_close)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .semantics { customActions = listOf(CustomAccessibilityAction(closeLabel) { onClose(); true }) },
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(onClickLabel = toggleLabel, onClick = onToggle)
                        .padding(vertical = 4.dp),
                ) {
                    Text(text = placeLabel(place), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = pluralStringResource(R.plurals.place_photos, place.count, place.count),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!expanded && assets.isNotEmpty()) {
                    TextButton(onClick = onToggle) { Text(stringResource(R.string.place_see_all)) }
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val height = (placeable.height * (1f - expandFraction())).roundToInt()
                    layout(placeable.width, height) { placeable.place(0, 0) }
                }
                .graphicsLayer { alpha = 1f - expandFraction() },
        ) {
            Box(Modifier.fillMaxWidth().height(PLACE_RIBBON_HEIGHT).padding(8.dp)) {
                when {
                    loading -> LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.Center))
                    error != null -> Text(
                        text = error.asText(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(assets, key = { it.id }) { asset ->
                            AssetThumb(
                                asset = asset,
                                modifier = Modifier.size(96.dp).clickable { onOpen(asset.id) },
                            )
                        }
                    }
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(2.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer { alpha = expandFraction() },
        ) {
            items(assets, key = { it.id }) { asset ->
                AssetThumb(
                    asset = asset,
                    modifier = Modifier.aspectRatio(1f).clickable { onOpen(asset.id) },
                )
            }
        }
    }
}
