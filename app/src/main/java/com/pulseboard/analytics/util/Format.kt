package com.pulseboard.analytics.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private val grouping = java.text.NumberFormat.getIntegerInstance(Locale.getDefault())

fun formatInt(value: Long): String = grouping.format(value)

fun formatInt(value: Double): String = formatInt(value.toLong())

fun formatCompact(value: Double): String {
    val v = value
    val sign = if (v < 0) "-" else ""
    val abs = abs(v)
    return when {
        abs >= 1_000_000_000 -> sign + trim(abs / 1_000_000_000.0) + "B"
        abs >= 1_000_000 -> sign + trim(abs / 1_000_000.0) + "M"
        abs >= 10_000 -> sign + trim(abs / 1_000.0) + "K"
        abs >= 1_000 -> sign + trim(abs / 1_000.0) + "K"
        else -> sign + if (abs % 1.0 == 0.0) grouping.format(abs.toLong()) else String.format(Locale.US, "%.1f", abs)
    }
}

fun formatCompact(value: Long): String = formatCompact(value.toDouble())

private fun trim(value: Double): String {
    val rounded = Math.round(value * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString()
    else String.format(Locale.US, "%.1f", rounded)
}

fun formatMoney(cents: Long, currency: String = "USD"): String {
    val symbol = when (currency.uppercase()) {
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        "CAD" -> "CA$"
        "AUD" -> "A$"
        "INR" -> "₹"
        "BRL" -> "R$"
        else -> ""
    }
    val amount = cents / 100.0
    val body = if (abs(amount) >= 10_000) formatCompact(amount) else String.format(Locale.US, "%,.2f", amount)
    return if (symbol.isEmpty()) "$body ${currency.uppercase()}" else "$symbol$body"
}

fun formatPercentDelta(pct: Double?): String {
    if (pct == null || pct.isNaN()) return "—"
    val rounded = Math.round(pct * 10.0) / 10.0
    val sign = if (rounded > 0) "+" else ""
    return "$sign${trim(rounded)}%"
}

fun formatPercent(pct: Double?, digits: Int = 1): String {
    if (pct == null || pct.isNaN()) return "—"
    return String.format(Locale.US, "%.${digits}f%%", pct)
}

fun parseInstantOrNull(raw: String?): Instant? {
    if (raw.isNullOrBlank()) return null
    return runCatching { Instant.parse(raw) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(raw).atZone(ZoneId.systemDefault()).toInstant() }.getOrNull()
}

fun formatSyncTime(raw: String?): String {
    val instant = parseInstantOrNull(raw) ?: return "Never synced"
    val minutes = ChronoUnit.MINUTES.between(instant, Instant.now())
    return when {
        minutes < 1 -> "Synced just now"
        minutes < 60 -> "Synced ${minutes}m ago"
        minutes < 60 * 24 -> "Synced ${minutes / 60}h ago"
        else -> "Synced ${minutes / (60 * 24)}d ago"
    }
}

fun formatAbsoluteTime(raw: String?): String {
    val instant = parseInstantOrNull(raw) ?: return "—"
    val formatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault())
    return formatter.format(instant.atZone(ZoneId.systemDefault()))
}

fun formatShortDate(isoDate: String): String {
    val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
    return DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()).format(date)
}

fun formatMediumDate(isoDate: String): String {
    val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
    return DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()).format(date)
}

fun formatRangeLabel(from: String, to: String): String = "${formatMediumDate(from)} – ${formatMediumDate(to)}"
