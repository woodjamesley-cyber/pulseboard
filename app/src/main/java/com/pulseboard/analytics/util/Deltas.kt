package com.pulseboard.analytics.util

/** Returns the percentage change between two periods, or null when no comparison is possible. */
fun percentChange(current: Long, previous: Long): Double? {
    if (previous <= 0L) return if (current > 0L) 100.0 else null
    return (current - previous).toDouble() / previous.toDouble() * 100.0
}

fun percentChange(current: Double, previous: Double): Double? {
    if (previous <= 0.0) return if (current > 0.0) 100.0 else null
    return (current - previous) / previous * 100.0
}

/** Engagement rate = (likes + comments + shares + saves) / views. */
fun engagementRate(likes: Long, comments: Long, shares: Long, saves: Long, views: Long): Double? {
    if (views <= 0L) return null
    return (likes + comments + shares + saves).toDouble() / views.toDouble() * 100.0
}
