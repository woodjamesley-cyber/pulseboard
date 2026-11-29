package com.pulseboard.analytics.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pulseboard.analytics.ui.theme.Numeric
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatCompact
import com.pulseboard.analytics.util.formatShortDate

data class ChartSeries(
    val label: String,
    val color: Color,
    val values: List<Double>,
)

data class ChartData(
    val labels: List<String>,
    val series: List<ChartSeries>,
) {
    val isEmpty: Boolean get() = labels.isEmpty() || series.all { it.values.isEmpty() }
    val pointCount: Int get() = labels.size
}

/**
 * Smooth multi-series area chart. Values are animated into place and the user can tap or drag to
 * inspect any point; the tooltip shows the series values for that day/week.
 */
@Composable
fun TrendChart(
    data: ChartData,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    valueFormatter: (Double) -> String = { formatCompact(it) },
    showArea: Boolean = true,
    showLegend: Boolean = true,
) {
    val c = pulseColors()
    var selected by remember(data) { mutableIntStateOf(data.pointCount - 1) }
    var touching by remember(data) { mutableIntStateOf(0) }
    val progress = remember(data) { Animatable(0f) }

    LaunchedEffect(data) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(650, easing = FastOutSlowInEasing))
    }

    if (data.isEmpty) {
        Box(
            modifier = modifier.fillMaxWidth().height(height),
            contentAlignment = Alignment.Center,
        ) {
            Text("No data for this range", style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
        }
        return
    }

    val maxValue = data.series.flatMap { it.values }.maxOrNull() ?: 0.0
    val ceiling = if (maxValue <= 0.0) 1.0 else maxValue * 1.18

    Column(modifier = modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(height)) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(data) {
                        detectTapGestures { offset ->
                            touching = 1
                            selected = nearestIndex(offset.x, size.width, data.pointCount)
                        }
                    }
                    .pointerInput(data) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                touching = 1
                                selected = nearestIndex(offset.x, size.width, data.pointCount)
                            },
                            onDragEnd = { touching = 0 },
                            onDragCancel = { touching = 0 },
                        ) { change, _ ->
                            touching = 1
                            selected = nearestIndex(change.position.x, size.width, data.pointCount)
                            change.consume()
                        }
                    },
            ) {
                val padH = 6.dp.toPx()
                val padTop = 10.dp.toPx()
                val padBottom = 14.dp.toPx()
                val usableW = size.width - padH * 2
                val usableH = size.height - padTop - padBottom

                fun xAt(index: Int): Float =
                    if (data.pointCount == 1) size.width / 2f
                    else padH + usableW * (index.toFloat() / (data.pointCount - 1))

                fun yAt(value: Double): Float {
                    val ratio = (value.coerceAtLeast(0.0) / ceiling).toFloat().coerceIn(0f, 1f)
                    return size.height - padBottom - usableH * ratio * progress.value
                }

                // Grid
                repeat(4) { i ->
                    val y = padTop + usableH * (i / 3f)
                    drawLine(
                        color = c.grid,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                data.series.forEach { series ->
                    if (series.values.isEmpty()) return@forEach
                    val line = Path()
                    val area = Path()
                    val baseY = size.height - padBottom
                    series.values.forEachIndexed { index, value ->
                        val px = xAt(index)
                        val py = yAt(value)
                        when {
                            index == 0 -> {
                                line.moveTo(px, py)
                                area.moveTo(px, baseY)
                                area.lineTo(px, py)
                            }
                            else -> {
                                val prevX = xAt(index - 1)
                                val prevY = yAt(series.values[index - 1])
                                val midX = (prevX + px) / 2f
                                line.cubicTo(midX, prevY, midX, py, px, py)
                                area.cubicTo(midX, prevY, midX, py, px, py)
                            }
                        }
                    }
                    if (showArea) {
                        area.lineTo(xAt(series.values.lastIndex), baseY)
                        area.close()
                        drawPath(
                            path = area,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    series.color.copy(alpha = 0.30f * progress.value),
                                    series.color.copy(alpha = 0.02f * progress.value),
                                ),
                                startY = padTop,
                                endY = baseY,
                            ),
                        )
                    }
                    drawPath(
                        path = line,
                        color = series.color,
                        style = Stroke(
                            width = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }

                // Selection marker
                val clamped = selected.coerceIn(0, data.pointCount - 1)
                val markerX = xAt(clamped)
                drawLine(
                    color = c.textTertiary.copy(alpha = if (touching == 1) 0.55f else 0.22f),
                    start = Offset(markerX, padTop),
                    end = Offset(markerX, size.height - padBottom),
                    strokeWidth = 1.dp.toPx(),
                )
                data.series.forEach { series ->
                    val value = series.values.getOrNull(clamped) ?: return@forEach
                    val py = yAt(value)
                    drawCircle(color = c.card, radius = 5.dp.toPx(), center = Offset(markerX, py))
                    drawCircle(color = series.color, radius = 3.4.dp.toPx(), center = Offset(markerX, py))
                    if (touching == 1) {
                        drawCircle(
                            color = series.color.copy(alpha = 0.20f),
                            radius = 9.dp.toPx(),
                            center = Offset(markerX, py),
                        )
                    }
                }
            }

            if (touching == 1) {
                val label = data.labels.getOrNull(selected.coerceIn(0, data.pointCount - 1)) ?: ""
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.cardElevated)
                        .border(1.dp, c.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        formatShortDate(label),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                    )
                    data.series.forEach { series ->
                        val value = series.values.getOrNull(selected) ?: return@forEach
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(series.color)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                formatCompact(value),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (data.series.size > 1) {
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    series.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val firstLabel = data.labels.firstOrNull().orEmpty()
            val midLabel = data.labels.getOrNull(data.labels.size / 2).orEmpty()
            val lastLabel = data.labels.lastOrNull().orEmpty()
            listOf(firstLabel, midLabel, lastLabel).forEach { label ->
                Text(
                    formatShortDate(label),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                )
            }
        }

        if (showLegend && data.series.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                data.series.forEach { series ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(series.color))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            series.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                        )
                    }
                }
            }
        }
    }
}

private fun nearestIndex(x: Float, width: Int, count: Int): Int {
    if (count <= 1) return 0
    val pad = 0f
    val usable = width - pad * 2
    val ratio = ((x - pad) / usable).coerceIn(0f, 1f)
    return (ratio * (count - 1)).toInt().coerceIn(0, count - 1)
}

@Composable
fun Sparkline(
    values: List<Double>,
    modifier: Modifier = Modifier,
    color: Color? = null,
    height: Dp = 44.dp,
) {
    val c = pulseColors()
    val tint = color ?: c.accent
    val series = remember(values) { values.map { it.coerceAtLeast(0.0) } }
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        if (series.isEmpty()) return@Canvas
        val maxV = series.maxOrNull() ?: 0.0
        val ceiling = if (maxV <= 0.0) 1.0 else maxV
        val pad = 3.dp.toPx()
        fun xAt(i: Int) = if (series.size == 1) size.width / 2f else pad + (size.width - pad * 2) * i / (series.size - 1f)
        fun yAt(v: Double) = size.height - pad - ((v / ceiling).toFloat()) * (size.height - pad * 2)
        val path = Path()
        series.forEachIndexed { i, v ->
            if (i == 0) path.moveTo(xAt(i), yAt(v))
            else {
                val prevX = xAt(i - 1)
                val prevY = yAt(series[i - 1])
                val midX = (prevX + xAt(i)) / 2f
                path.cubicTo(midX, prevY, midX, yAt(v), xAt(i), yAt(v))
            }
        }
        val area = Path().apply {
            addPath(path)
            lineTo(xAt(series.lastIndex), size.height)
            lineTo(xAt(0), size.height)
            close()
        }
        drawPath(
            area,
            brush = Brush.verticalGradient(listOf(tint.copy(alpha = 0.28f), tint.copy(alpha = 0f))),
        )
        drawPath(
            path,
            color = tint,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

data class BarItem(
    val label: String,
    val value: Double,
    val color: Color,
    val caption: String? = null,
)

@Composable
fun BarComparison(
    items: List<BarItem>,
    modifier: Modifier = Modifier,
    valueFormatter: (Double) -> String = { formatCompact(it) },
) {
    val c = pulseColors()
    val maxValue = items.maxOfOrNull { it.value } ?: 0.0
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items.forEach { item ->
            val fraction = if (maxValue <= 0.0) 0f else (item.value / maxValue).toFloat().coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(item.color))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            item.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (item.caption != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                item.caption,
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textTertiary,
                            )
                        }
                    }
                    Text(
                        valueFormatter(item.value),
                        style = Numeric.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(c.border.copy(alpha = 0.55f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(item.color, item.color.copy(alpha = 0.45f))))
                    )
                }
            }
        }
    }
}

data class DonutSlice(val label: String, val value: Double, val color: Color)

@Composable
fun DonutChart(
    slices: List<DonutSlice>,
    modifier: Modifier = Modifier,
    centerLabel: String = "",
    centerValue: String = "",
    strokeWidth: Dp = 18.dp,
) {
    val c = pulseColors()
    val total = slices.sumOf { it.value }
    val progress = remember(slices) { Animatable(0f) }
    LaunchedEffect(slices) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            if (total <= 0.0) {
                drawArc(
                    color = c.grid,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                return@Canvas
            }
            var start = -90f
            slices.forEach { slice ->
                val sweep = (slice.value / total).toFloat() * 360f * progress.value
                drawArc(
                    color = slice.color,
                    startAngle = start,
                    sweepAngle = sweep.coerceAtLeast(0.4f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                centerValue,
                style = Numeric.copy(fontSize = MaterialTheme.typography.headlineMedium.fontSize),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (centerLabel.isNotBlank()) {
                Text(
                    centerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary,
                )
            }
        }
    }
}

data class HeatCell(val dayIndex: Int, val hour: Int, val score: Double)

@Composable
fun PostingHeatmap(
    cells: List<HeatCell>,
    modifier: Modifier = Modifier,
    dayLabels: List<String> = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
) {
    val c = pulseColors()
    val maxScore = cells.maxOfOrNull { it.score } ?: 1.0
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        dayLabels.forEachIndexed { day, label ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                    modifier = Modifier.width(26.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(12) { bucket ->
                        val hits = cells.filter { it.dayIndex == day && it.hour / 2 == bucket }
                        val score = hits.maxOfOrNull { it.score } ?: 0.0
                        val alpha = if (maxScore <= 0) 0.08f else (0.10f + (score / maxScore).toFloat() * 0.85f)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (score <= 0.0) c.grid.copy(alpha = 0.5f) else c.accent.copy(alpha = alpha))
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 32.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("12am", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
            Text("noon", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
            Text("11pm", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
        }
    }
}

@Composable
fun ScoreRing(
    score: Int,
    grade: String,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
) {
    val c = pulseColors()
    val progress = remember(score) { Animatable(0f) }
    LaunchedEffect(score) {
        progress.snapTo(0f)
        progress.animateTo((score / 100f).coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing))
    }
    val tint = when {
        score >= 80 -> c.positive
        score >= 60 -> c.accent
        score >= 40 -> Color(0xFFFFB020)
        else -> c.negative
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = c.grid,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(tint.copy(alpha = 0.55f), tint)),
                startAngle = 135f,
                sweepAngle = 270f * progress.value,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                score.toString(),
                style = Numeric.copy(fontSize = MaterialTheme.typography.displayMedium.fontSize),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
            )
            Text(
                grade.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
    }
}
