package app.ocphotos.ui.summary

import kotlin.math.floor

/**
 * Size of the "On this day" cards on the Summary, in dp. [visible] is how many whole
 * cards fit in the row and [dots] how many scroll positions the pager can reach.
 */
internal data class MemoryCardSize(val widthDp: Float, val heightDp: Float, val visible: Int, val dots: Int) {
    /** False when every card already fits, so the page indicator can be dropped. */
    val scrollable: Boolean get() = dots > 1
}

internal const val MEMORY_CARD_MAX_WIDTH_DP = 400f
internal const val MEMORY_CARD_ASPECT = 5f / 4f
internal const val MEMORY_CARD_SPACING_DP = 12f
private const val MEMORY_CARD_PEEK_DP = 48f

/**
 * Near-square cards with a bounded width: on a narrow phone the card takes the row
 * minus a peek of the next one, on wide screens (unfolded foldables, tablets) several
 * cards sit side by side instead of one wide banner.
 */
internal fun memoryCardSize(availableDp: Float, count: Int): MemoryCardSize {
    val room = if (count > 1) availableDp - MEMORY_CARD_PEEK_DP else availableDp
    val width = room.coerceIn(0f, MEMORY_CARD_MAX_WIDTH_DP)
    val fit = if (width <= 0f) count else floor((availableDp + MEMORY_CARD_SPACING_DP) / (width + MEMORY_CARD_SPACING_DP)).toInt()
    val visible = fit.coerceIn(1, count.coerceAtLeast(1))
    val dots = (count - visible + 1).coerceAtLeast(1)
    return MemoryCardSize(width, width / MEMORY_CARD_ASPECT, visible, dots)
}

/**
 * Dot to highlight: the first visible card, bounded to the reachable positions, and the
 * last dot once the pager cannot scroll any further.
 */
internal fun memoryDotIndex(firstVisible: Int, dots: Int, atEnd: Boolean): Int =
    if (atEnd) dots - 1 else firstVisible.coerceIn(0, dots - 1)
