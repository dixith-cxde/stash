package app.stash.bookmarks.domain.format

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToLong

object Formatters {
    private val monthDayFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val monthDayYearFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    fun relativeTime(
        dateMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val s = ((nowMillis - dateMillis) / 1000.0).roundToLong()
        if (s < 60) return "just now"
        val m = (s / 60.0).roundToLong()
        if (m < 60) return "${m}m ago"
        val h = (m / 60.0).roundToLong()
        if (h < 24) return "${h}h ago"
        val d = (h / 24.0).roundToLong()
        if (d < 7) return "${d}d ago"
        val date = Instant.ofEpochMilli(dateMillis).atZone(zoneId).toLocalDate()
        val fmt = if (d > 300) monthDayYearFmt else monthDayFmt
        return date.format(fmt)
    }

    fun fileSize(bytes: Long?): String? {
        if (bytes == null || bytes == 0L) return null
        val units = arrayOf("B", "KB", "MB", "GB")
        var n = bytes.toDouble()
        var i = 0
        while (n >= 1024.0 && i < units.size - 1) {
            n /= 1024.0
            i++
        }
        val num = if (n < 10.0 && i > 0) {
            String.format(Locale.US, "%.1f", n)
        } else {
            String.format(Locale.US, "%.0f", n)
        }
        return "$num ${units[i]}"
    }

    fun plural(n: Int, one: String, many: String = "${one}s"): String =
        "$n ${if (n == 1) one else many}"

    /** "today", "yesterday", "on Nov 2", "on Nov 2, 2025": when something was saved. */
    fun savedOn(
        dateMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val date = Instant.ofEpochMilli(dateMillis).atZone(zoneId).toLocalDate()
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val diff = ChronoUnit.DAYS.between(date, now)
        if (diff <= 0) return "today"
        if (diff == 1L) return "yesterday"
        val sameYear = date.year == now.year
        val formatted = date.format(if (sameYear) monthDayFmt else monthDayYearFmt)
        return "on $formatted"
    }
}
