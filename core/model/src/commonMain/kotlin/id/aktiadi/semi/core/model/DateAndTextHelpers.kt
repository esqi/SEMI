package id.aktiadi.semi.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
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

private const val PICKER_MIN_YEAR = 1900
private const val PICKER_MAX_YEAR = 2100

/**
 * Converts an ISO-8601 date string (`YYYY-MM-DD`) to UTC midnight epoch millis
 * for Material 3 `DatePickerState`, falling back to [fallbackDate] if blank, invalid,
 * or outside the Material 3 default picker range (`1900..2100`).
 */
@OptIn(ExperimentalTime::class)
fun isoDateToUtcPickerMillis(
    isoDate: String,
    fallbackDate: LocalDate = todayLocalDate(),
): Long {
    val trimmed = isoDate.trim()
    val date = if (trimmed.isEmpty()) {
        fallbackDate
    } else {
        try {
            val parsed = LocalDate.parse(trimmed)
            if (parsed.year in PICKER_MIN_YEAR..PICKER_MAX_YEAR) parsed else fallbackDate
        } catch (_: IllegalArgumentException) {
            fallbackDate
        }
    }
    return date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
}

/**
 * Converts Material 3 `DatePickerState` UTC midnight epoch millis to an ISO-8601 date string (`YYYY-MM-DD`).
 */
@OptIn(ExperimentalTime::class)
fun utcPickerMillisToIsoDate(epochMillis: Long): String =
    Instant.fromEpochMilliseconds(epochMillis)
        .toLocalDateTime(TimeZone.UTC)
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

val Ingredient.unopenedBackupCount: Int
    get() = if (trackingMode == TrackingMode.LEVEL && stapleLevel != StapleLevel.OUT && activeBatchCount > 1) {
        activeBatchCount - 1
    } else {
        0
    }

fun formatLevelStockSummary(
    stapleLevel: StapleLevel?,
    cachedTotalQty: Double,
    baseUnit: UnitType,
    activeBatchCount: Int,
): String {
    if (stapleLevel == StapleLevel.OUT) return "Out"
    val level = when (stapleLevel) {
        StapleLevel.FULL -> "Full"
        StapleLevel.LOW -> "Low"
        StapleLevel.OUT -> "Out"
        null -> "Unknown"
    }
    val backups = if (activeBatchCount > 1) activeBatchCount - 1 else 0
    val qtyText = if (cachedTotalQty.isFinite() && cachedTotalQty > 1e-9) {
        QuantityFormatter.formatPretty(cachedTotalQty, baseUnit)
    } else {
        null
    }
    val backupLabel = if (backups == 1) "backup" else "backups"
    return when {
        backups > 0 && qtyText != null -> "$level • +$backups $backupLabel ($qtyText)"
        backups > 0 -> "$level • +$backups $backupLabel"
        qtyText != null -> "$level • $qtyText"
        else -> level
    }
}

fun Ingredient.isLowOrOut(): Boolean = when (trackingMode) {
    TrackingMode.LEVEL -> unopenedBackupCount == 0 &&
        (stapleLevel == null || stapleLevel == StapleLevel.LOW || stapleLevel == StapleLevel.OUT)
    TrackingMode.EXACT -> {
        val threshold = lowStockThreshold
        if (threshold != null) cachedTotalQty <= threshold else cachedTotalQty <= 1e-9
    }
}
