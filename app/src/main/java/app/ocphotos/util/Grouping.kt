package app.ocphotos.util

import app.ocphotos.data.local.AssetEntity
import java.time.LocalDate
import java.util.TimeZone

data class DaySection(val epochDay: Long, val assets: List<AssetEntity>)
data class MonthRef(val month: Int, val itemIndex: Int)
data class YearRef(val year: Int, val itemIndex: Int, val months: List<MonthRef>)

// Everything the timeline needs to draw, computed off the main thread (#94).
data class TimelineSections(
    val assets: List<AssetEntity>,
    val days: List<DaySection>,
    val years: List<YearRef>,
)

// Local calendar day of a Unix-seconds timestamp, as days since 1970-01-01.
fun localEpochDay(epochSeconds: Long, zone: TimeZone): Long {
    val millis = epochSeconds * 1000
    return Math.floorDiv(millis + zone.getOffset(millis), 86_400_000L)
}

// Groups a timeline-ordered asset list (takenAt DESC) into local day buckets, preserving
// order. Linear: one offset lookup per asset and one mutable list per day.
fun groupByDay(assets: List<AssetEntity>, zone: TimeZone = TimeZone.getDefault()): List<DaySection> {
    val result = ArrayList<DaySection>()
    var currentDay = Long.MIN_VALUE
    var current: ArrayList<AssetEntity>? = null
    for (a in assets) {
        val day = localEpochDay(a.takenAt, zone)
        if (current == null || day != currentDay) {
            current = ArrayList()
            currentDay = day
            result += DaySection(day, current)
        }
        current += a
    }
    return result
}

// Year -> month tree with the grid item index of the first day header of each
// (one header item plus one item per asset per day).
fun buildScrubber(days: List<DaySection>): List<YearRef> {
    val years = ArrayList<YearRef>()
    var lastYear = Int.MIN_VALUE
    var lastMonth = Int.MIN_VALUE
    var months: ArrayList<MonthRef>? = null
    val seen = HashMap<Int, ArrayList<MonthRef>>()
    val seenMonths = HashSet<Int>()
    var itemIndex = 0
    for (section in days) {
        val date = LocalDate.ofEpochDay(section.epochDay)
        val year = date.year
        val month = date.monthValue
        if (year != lastYear) {
            months = seen[year] ?: ArrayList<MonthRef>().also {
                seen[year] = it
                years += YearRef(year, itemIndex, it)
            }
            lastYear = year
            lastMonth = Int.MIN_VALUE
        }
        if (month != lastMonth) {
            if (seenMonths.add(year * 100 + month)) months!! += MonthRef(month, itemIndex)
            lastMonth = month
        }
        itemIndex += 1 + section.assets.size
    }
    return years
}

fun groupTimeline(assets: List<AssetEntity>, zone: TimeZone = TimeZone.getDefault()): TimelineSections {
    val days = groupByDay(assets, zone)
    return TimelineSections(assets, days, buildScrubber(days))
}
