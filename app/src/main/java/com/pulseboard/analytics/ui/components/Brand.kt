package com.pulseboard.analytics.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulseboard.analytics.ui.theme.Numeric
import com.pulseboard.analytics.ui.theme.pulseColors

@Composable
fun PulseLogo(modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val c = pulseColors()
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.30f))
            .background(Brush.linearGradient(listOf(c.accent, c.accent.copy(alpha = 0.62f)))),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.62f)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.05f, h * 0.55f)
                lineTo(w * 0.28f, h * 0.55f)
                lineTo(w * 0.40f, h * 0.20f)
                lineTo(w * 0.58f, h * 0.85f)
                lineTo(w * 0.72f, h * 0.45f)
                lineTo(w * 0.82f, h * 0.55f)
                lineTo(w * 0.95f, h * 0.55f)
            }
            drawPath(
                path = path,
                color = Color.White,
                style = Stroke(
                    width = w * 0.10f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.35f),
                radius = w * 0.05f,
                center = Offset(w * 0.95f, h * 0.55f),
            )
        }
    }
}

@Composable
fun Wordmark(modifier: Modifier = Modifier, logoSize: Dp = 32.dp) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        PulseLogo(size = logoSize)
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Pulseboard",
            style = Numeric.copy(
                fontSize = (logoSize.value * 0.56f).sp,
                fontWeight = FontWeight.Bold,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
