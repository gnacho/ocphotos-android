package app.ocphotos.util

import app.ocphotos.data.local.AssetEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.Random
import java.util.TimeZone

class GroupingTest {

    private lateinit var savedZone: TimeZone

    @Before
    fun setUp() {
        savedZone = TimeZone.getDefault()
        // A zone with DST so day boundaries move during the year.
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"))
    }

    @After
    fun tearDown() = TimeZone.setDefault(savedZone)

    private fun asset(id: Long, takenAt: Long) = AssetEntity(
        id = id, path = "/p/$id.jpg", filename = "$id.jpg", mediaType = "image", takenAt = takenAt,
        width = 1, height = 1, camera = null, lens = null, iso = null, aperture = null, shutter = null,
        focal = null, lat = null, lon = null, size = 1, favorite = false, archived = false,
    )

    // A library shaped like the real one: 63,900 photos over ~3,000 days, takenAt DESC.
    private fun library(n: Int = 63_900, days: Int = 3_000, seed: Long = 94): List<AssetEntity> {
        val rnd = Random(seed)
        val end = 1_798_761_600L // 2027-01-01
        val span = days * 86_400L
        return (1..n).map { asset(it.toLong(), end - (rnd.nextDouble() * span).toLong()) }
            .sortedWith(compareByDescending<AssetEntity> { it.takenAt }.thenByDescending { it.id })
    }

    // The implementation before #94, kept verbatim as the reference for the result.
    private fun legacyGroupByDay(assets: List<AssetEntity>): List<Pair<String, List<AssetEntity>>> {
        val result = mutableListOf<Pair<String, List<AssetEntity>>>()
        for (a in assets) {
            val key = TimeFormat.dayKey(a.takenAt)
            val last = result.lastOrNull()
            if (last != null && last.first == key) {
                result[result.size - 1] = key to (last.second + a)
            } else {
                result += key to listOf(a)
            }
        }
        return result
    }

    private data class LegacyYear(val year: Int, val itemIndex: Int, val months: MutableList<Pair<Int, Int>>)

    private fun legacyScrubber(grouped: List<Pair<String, List<AssetEntity>>>): List<LegacyYear> {
        val years = LinkedHashMap<Int, LegacyYear>()
        val monthSeen = mutableSetOf<String>()
        var itemIndex = 0
        for ((_, list) in grouped) {
            val first = list.first()
            val year = TimeFormat.year(first.takenAt)
            val month = TimeFormat.month(first.takenAt)
            val ref = years.getOrPut(year) { LegacyYear(year, itemIndex, mutableListOf()) }
            val key = "$year-$month"
            if (key !in monthSeen) {
                monthSeen += key
                ref.months += month to itemIndex
            }
            itemIndex += 1 + list.size
        }
        return years.values.toList()
    }

    private fun assertSameAsLegacy(assets: List<AssetEntity>) {
        val legacy = legacyGroupByDay(assets)
        val sections = groupTimeline(assets)
        assertEquals(legacy.map { it.first }, sections.days.map { LocalDate.ofEpochDay(it.epochDay).toString() })
        assertEquals(legacy.map { it.second }, sections.days.map { it.assets })
        val legacyYears = legacyScrubber(legacy)
        assertEquals(
            legacyYears.map { Triple(it.year, it.itemIndex, it.months.toList()) },
            sections.years.map { y -> Triple(y.year, y.itemIndex, y.months.map { it.month to it.itemIndex }) },
        )
    }

    @Test
    fun `same days, order and scrubber as before on a real sized library`() = assertSameAsLegacy(library())

    @Test
    fun `day boundaries follow local time across DST changes`() {
        // 100 hours around the 2026 spring and autumn changes in Madrid, every 20 minutes.
        val spring = 1_774_652_400L // 2026-03-27 23:00 UTC
        val autumn = 1_792_792_800L // 2026-10-23 22:00 UTC
        val times = (0 until 300).map { spring + it * 1_200L } + (0 until 300).map { autumn + it * 1_200L }
        val assets = times.mapIndexed { i, t -> asset(i.toLong(), t) }.sortedByDescending { it.takenAt }
        assertSameAsLegacy(assets)
    }

    @Test
    fun `before 1970 and empty input`() {
        assertSameAsLegacy(listOf(asset(1, -86_399), asset(2, -86_400), asset(3, -86_401), asset(4, -1_000_000)))
        assertEquals(TimelineSections(emptyList(), emptyList(), emptyList()), groupTimeline(emptyList()))
    }

    @Test
    fun `one day with ten thousand photos stays one section`() {
        val day = 1_767_268_800L // 2026-01-01 12:00 UTC
        val assets = (0 until 10_000).map { asset(it.toLong(), day - it) }
        val sections = groupTimeline(assets)
        assertEquals(1, sections.days.size)
        assertEquals(assets, sections.days.single().assets)
        assertSameAsLegacy(assets)
    }

    // Not an assertion on speed (CI machines vary): prints ms per grouping for the PR.
    @Test
    fun `benchmark legacy vs new grouping`() {
        val cases = listOf(
            "63.9k over 3000 days" to library(),
            "63.9k, one day of 10k" to library(53_900) + (0 until 10_000).map { asset(1_000_000L + it, 1_700_000_000L - it) },
        )
        for ((name, assets) in cases) {
            val sorted = assets.sortedWith(compareByDescending<AssetEntity> { it.takenAt }.thenByDescending { it.id })
            val legacy = median { legacyScrubber(legacyGroupByDay(sorted)) }
            val new = median { groupTimeline(sorted) }
            // Room hands over fresh entity objects on every emission: compare against copies.
            val copies = sorted.map { it.copy() }
            val eq = median { copies == sorted }
            println("BENCH #94 [$name] legacy=%.1f ms new=%.1f ms list-equals=%.1f ms".format(legacy, new, eq))
        }
    }

    private fun median(block: () -> Any): Double {
        repeat(5) { block() }
        val runs = (1..11).map {
            val t = System.nanoTime()
            block()
            (System.nanoTime() - t) / 1e6
        }.sorted()
        return runs[runs.size / 2]
    }
}
