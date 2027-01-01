package app.ocphotos.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.ocphotos.data.local.AssetEntity
import app.ocphotos.data.repo.PhotosRepository
import app.ocphotos.data.toEntity
import app.ocphotos.util.TimeFormat
import app.ocphotos.util.UiError
import app.ocphotos.util.friendlyError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the highlights endpoint fell back to: same day, same month, or the oldest photos. */
enum class MemoryScope { DAY, MONTH, OLDEST }

/** One carousel page: the photos of one year, shown through the first of them. */
data class MemoryGroup(
    val year: Int,
    val yearsAgo: Int,
    val cover: AssetEntity,
    val count: Int,
)

data class SummaryUiState(
    val loading: Boolean = true,
    val scope: MemoryScope? = null,
    val groups: List<MemoryGroup> = emptyList(),
    val error: UiError? = null,
)

class SummaryViewModel(
    private val repository: PhotosRepository,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) : ViewModel() {

    private val _state = MutableStateFlow(SummaryUiState())
    val state: StateFlow<SummaryUiState> = _state.asStateFlow()

    init {
        load()
        // The timeline used to be the start screen and synced on open. The periodic worker
        // is scheduled before any sign-in, so without this a fresh session stays empty and
        // a memory opens as "not found". Once per process, silently: errors surface in Photos.
        if (repository.syncGeneration.value == 0L) {
            viewModelScope.launch {
                try {
                    repository.sync()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }

    // The highlights endpoint takes seconds on a big library. Only the memories card
    // waits for it: the section tiles are drawn straight away.
    fun load() {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            _state.value = try {
                val response = repository.highlights()
                val scope = when (response.scope) {
                    "day" -> MemoryScope.DAY
                    "month" -> MemoryScope.MONTH
                    else -> MemoryScope.OLDEST
                }
                SummaryUiState(
                    loading = false,
                    scope = scope,
                    groups = groupByYear(response.assets.map { it.toEntity() }, scope, nowSeconds()),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SummaryUiState(loading = false, error = friendlyError(e))
            }
        }
    }

    companion object {
        /** More pages than this turns the carousel into a second timeline. */
        const val MAX_GROUPS = 12

        private const val SECONDS_PER_YEAR = 365.2425 * 24 * 3600

        // Elapsed years, rounded: a photo from last week is "this year" even when the
        // calendar year changed in between, and ±3 days around an anniversary still
        // read as a whole year.
        internal fun yearsAgo(takenAt: Long, nowSeconds: Long): Int =
            Math.round((nowSeconds - takenAt) / SECONDS_PER_YEAR).toInt().coerceAtLeast(0)

        internal fun groupByYear(assets: List<AssetEntity>, scope: MemoryScope, nowSeconds: Long): List<MemoryGroup> {
            val byYear = assets
                .sortedByDescending { it.takenAt }
                .groupBy { TimeFormat.year(it.takenAt) }
            // Most recent year first ("1 year ago" leads), except for the oldest photos,
            // which read better from the very first one.
            val years = if (scope == MemoryScope.OLDEST) byYear.keys.sorted() else byYear.keys.sortedDescending()
            return years.take(MAX_GROUPS).map { year ->
                val items = byYear.getValue(year)
                MemoryGroup(
                    year = year,
                    yearsAgo = yearsAgo(items.first().takenAt, nowSeconds),
                    cover = items.first(),
                    count = items.size,
                )
            }
        }

        fun factory(repository: PhotosRepository) = viewModelFactory {
            initializer { SummaryViewModel(repository) }
        }
    }
}
