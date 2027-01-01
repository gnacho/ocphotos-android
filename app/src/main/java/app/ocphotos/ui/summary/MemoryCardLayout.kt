package app.ocphotos.ui.summary

/** Size of the "On this day" cards on the Summary, in dp. */
internal data class MemoryCardSize(val widthDp: Float, val heightDp: Float, val scrollable: Boolean)

internal const val MEMORY_CARD_MAX_WIDTH_DP = 400f
internal const val MEMORY_CARD_ASPECT = 5f / 4f
internal const val MEMORY_CARD_SPACING_DP = 12f
private const val MEMORY_CARD_PEEK_DP = 48f

/**
 * Near-square cards with a bounded width: on a narrow phone the card takes the row
 * minus a peek of the next one, on wide screens (unfolded foldables, tablets) several
 * cards sit side by side instead of one wide banner. [scrollable] is false when every
 * card already fits, so the page indicator can be dropped.
 */
internal fun memoryCardSize(availableDp: Float, count: Int): MemoryCardSize {
    val room = if (count > 1) availableDp - MEMORY_CARD_PEEK_DP else availableDp
    val width = room.coerceIn(0f, MEMORY_CARD_MAX_WIDTH_DP)
    val total = count * width + (count - 1).coerceAtLeast(0) * MEMORY_CARD_SPACING_DP
    return MemoryCardSize(width, width / MEMORY_CARD_ASPECT, scrollable = count > 1 && total > availableDp)
}
