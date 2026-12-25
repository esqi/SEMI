package id.aktiadi.semi.core.model

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
fun formatEpochMillisDate(
    epochMillis: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String =
    Instant.fromEpochMilliseconds(epochMillis)
        .toLocalDateTime(timeZone)
        .date
        .toString()

fun truncateUtf8(text: String, maxBytes: Int): String {
    if (maxBytes <= 0) return ""
    if (text.encodeToByteArray().size <= maxBytes) return text
    val sb = StringBuilder()
    var bytes = 0
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        val end = if (ch.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            i + 2
        } else {
            i + 1
        }
        val chunk = text.substring(i, end)
        val len = chunk.encodeToByteArray().size
        if (bytes + len > maxBytes) break
        sb.append(chunk)
        bytes += len
        i = end
    }
    return sb.toString()
}

fun Ingredient.isLowOrOut(): Boolean = when (trackingMode) {
    TrackingMode.LEVEL -> stapleLevel == null || stapleLevel == StapleLevel.LOW || stapleLevel == StapleLevel.OUT
    TrackingMode.EXACT -> {
        val threshold = lowStockThreshold
        if (threshold != null) cachedTotalQty <= threshold else cachedTotalQty <= 1e-9
    }
}
