package app.ocphotos.ui.viewer

import app.ocphotos.data.local.AssetEntity

// Photo sets the viewer can swipe through instead of the whole timeline: the list it was
// opened from (a map place, an album, a folder, favourites, the archive, a tag, search
// results, memories or a duplicate group, #89 #107). A list of assets does not fit in a
// navigation route, so the route
// carries a key into this in-memory table. After a process death the key is gone and the
// viewer falls back to the timeline.
object ViewerSets {
    private const val MAX_SETS = 8
    private val sets = LinkedHashMap<String, List<AssetEntity>>()
    private var next = 0L

    @Synchronized
    fun put(assets: List<AssetEntity>): String {
        val key = "s${next++}"
        sets[key] = assets
        while (sets.size > MAX_SETS) sets.remove(sets.keys.first())
        return key
    }

    @Synchronized
    fun get(key: String?): List<AssetEntity>? = key?.let { sets[it] }
}

// Route of the viewer on [id]. Without a set it swipes through the timeline.
fun viewerRoute(id: Long, set: List<AssetEntity>? = null): String =
    if (set == null) "viewer/$id" else "viewer/$id?set=${ViewerSets.put(set)}"

// The set in its own order, each photo taken from the timeline when it is there so a
// favourite or archive toggle in the viewer shows up at once. Photos the timeline does
// not hold (archived ones) keep the copy the set came with.
fun scopedAssets(set: List<AssetEntity>, timeline: List<AssetEntity>): List<AssetEntity> {
    if (timeline.isEmpty()) return set
    val wanted = set.mapTo(HashSet()) { it.id }
    val fresh = HashMap<Long, AssetEntity>(set.size * 2)
    for (a in timeline) if (a.id in wanted) fresh[a.id] = a
    return set.map { fresh[it.id] ?: it }
}
