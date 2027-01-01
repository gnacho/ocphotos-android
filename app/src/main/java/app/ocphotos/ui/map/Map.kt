package app.ocphotos.ui.map

import android.graphics.Paint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import org.osmdroid.api.IGeoPoint
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.simplefastpoint.LabelledGeoPoint
import org.osmdroid.views.overlay.simplefastpoint.SimpleFastPointOverlay
import org.osmdroid.views.overlay.simplefastpoint.SimpleFastPointOverlayOptions
import org.osmdroid.views.overlay.simplefastpoint.SimplePointTheme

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
        _selectedAssets.value = emptyList()
        _selectedError.value = null
        _selectedLoading.value = false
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

// Zoom range the OSM tiles exist for.
const val MAP_MIN_ZOOM = 3.0
const val MAP_MAX_ZOOM = 19.0

// Label of a place on the map and in its panel: its name, or the coordinates while
// the server has not named it yet.
fun placeLabel(place: PlaceDto): String =
    place.name?.takeIf { it.isNotBlank() } ?: "%.3f, %.3f".format(java.util.Locale.ROOT, place.lat, place.lon)

// One overlay that draws every place as a point. Hundreds of osmdroid Markers (one
// View-like object each, rebuilt on every recomposition) were what made the map
// crawl; this overlay decimates points that fall in the same screen cell.
private fun placesOverlay(
    places: List<PlaceDto>,
    density: Float,
    pointColor: Int,
    selectedColor: Int,
    textColor: Int,
    onClick: (Int) -> Unit,
): SimpleFastPointOverlay {
    val points: List<IGeoPoint> = places.map { LabelledGeoPoint(it.lat, it.lon, placeLabel(it)) }
    val options = SimpleFastPointOverlayOptions.getDefaultStyle()
        .setAlgorithm(SimpleFastPointOverlayOptions.RenderingAlgorithm.MEDIUM_OPTIMIZATION)
        .setSymbol(SimpleFastPointOverlayOptions.Shape.CIRCLE)
        .setCellSize((24 * density).toInt())
        .setRadius(7 * density)
        .setSelectedRadius(10 * density)
        .setIsClickable(true)
        .setPointStyle(Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = pointColor })
        .setSelectedPointStyle(Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = selectedColor })
        .setTextStyle(
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                textSize = 12 * density
                textAlign = Paint.Align.CENTER
            },
        )
        .setLabelPolicy(SimpleFastPointOverlayOptions.LabelPolicy.DENSITY_THRESHOLD)
        .setMaxNShownLabels(40)
    return SimpleFastPointOverlay(SimplePointTheme(points, true), options).apply {
        setOnClickListener { _, index -> if (index != null) onClick(index) }
    }
}

@Composable
fun MapScreen(
    viewModel: MapViewModel,
    onOpenAsset: (Long) -> Unit,
) {
    val places by viewModel.places.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val selectedAssets by viewModel.selectedAssets.collectAsState()
    val selectedLoading by viewModel.selectedLoading.collectAsState()
    val selectedError by viewModel.selectedError.collectAsState()
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val pointColor = MaterialTheme.colorScheme.primary.toArgb()
    val selectedColor = MaterialTheme.colorScheme.tertiary.toArgb()
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val onSelect by rememberUpdatedState<(PlaceDto) -> Unit>(viewModel::select)

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            // Keep zoom inside the range the OSM tiles exist for: beyond 19 osmdroid
            // only stretches tiles, which reads as a broken pinch.
            minZoomLevel = MAP_MIN_ZOOM
            maxZoomLevel = MAP_MAX_ZOOM
            isTilesScaledToDpi = true
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        }
    }
    DisposableEffect(Unit) {
        onDispose { mapView.onDetach() }
    }
    // Frame the places once, when the first list arrives (cached or fresh): a later
    // list must not undo the user's panning and zooming.
    val framed = remember { booleanArrayOf(false) }
    val overlayHolder = remember { arrayOfNulls<SimpleFastPointOverlay>(1) }

    // The overlay is rebuilt only when the list changes, not on every recomposition.
    DisposableEffect(places, pointColor, selectedColor, textColor) {
        val overlay = placesOverlay(places, density, pointColor, selectedColor, textColor) { index ->
            places.getOrNull(index)?.let(onSelect)
        }
        mapView.overlays.add(overlay)
        overlayHolder[0] = overlay
        if (places.isNotEmpty() && !framed[0]) {
            framed[0] = true
            val points = places.map { GeoPoint(it.lat, it.lon) }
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
            if (overlayHolder[0] === overlay) overlayHolder[0] = null
            mapView.invalidate()
        }
    }
    // Keep the highlighted point in step with the panel (closing it, or a new list).
    LaunchedEffect(selected, places) {
        val overlay = overlayHolder[0] ?: return@LaunchedEffect
        val index = selected?.let { s -> places.indexOfFirst { it.lat == s.lat && it.lon == s.lon } }
        overlay.selectedPoint = index?.takeIf { it >= 0 }
        mapView.invalidate()
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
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

        val place = selected
        if (place != null) {
            Surface(tonalElevation = 4.dp) {
                Column(Modifier.padding(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(text = placeLabel(place), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = pluralStringResource(R.plurals.place_photos, place.count, place.count),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(R.string.action_close),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { viewModel.clearSelection() }.padding(4.dp),
                        )
                    }
                    when {
                        selectedLoading -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                        selectedError != null -> Text(
                            text = selectedError!!.asText(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        else -> Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            selectedAssets.forEach { asset ->
                                AssetThumb(
                                    asset = asset,
                                    modifier = Modifier
                                        .size(96.dp)
                                        .clickable { onOpenAsset(asset.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
