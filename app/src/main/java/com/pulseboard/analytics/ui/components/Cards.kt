package com.pulseboard.analytics.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.theme.Numeric
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatPercentDelta

@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    accent: Color? = null,
    content: @Composable () -> Unit,
) {
    val c = pulseColors()
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (highlight || accent != null) {
                    Brush.linearGradient(
                        listOf(
                            (accent ?: c.accent).copy(alpha = if (c.isDark) 0.16f else 0.10f),
                            c.card,
                        )
                    )
                } else Brush.linearGradient(listOf(c.card, c.card)),
            )
            .border(1.dp, if (highlight) (accent ?: c.accent).copy(alpha = 0.35f) else c.border, shape),
    ) {
        Box(modifier = Modifier.padding(18.dp)) { content() }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = pulseColors().textSecondary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = pulseColors().accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onAction() }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun DeltaChip(
    pct: Double?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    invert: Boolean = false,
) {
    val c = pulseColors()
    val positive = (pct ?: 0.0) >= 0
    val good = if (invert) !positive else positive
    val tint = when {
        pct == null -> c.textTertiary
        pct == 0.0 -> c.textSecondary
        good -> c.positive
        else -> c.negative
    }
    val icon: ImageVector = when {
        pct == null || pct == 0.0 -> Icons.Filled.Remove
        positive -> Icons.Filled.ArrowUpward
        else -> Icons.Filled.ArrowDownward
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = if (c.isDark) 0.14f else 0.10f))
            .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (compact) 10.dp else 12.dp))
        Text(
            text = if (pct == null) "n/a" else formatPercentDelta(pct).removePrefix("+").let {
                if (it.startsWith("-")) it else "+$it"
            },
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    delta: Double? = null,
    icon: ImageVector? = null,
    accent: Color? = null,
    caption: String? = null,
    deltaAvailable: Boolean = true,
) {
    val c = pulseColors()
    SurfaceCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background((accent ?: c.accent).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = accent ?: c.accent,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Text(
                text = value,
                style = Numeric.copy(fontSize = MaterialTheme.typography.headlineLarge.fontSize),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (deltaAvailable) DeltaChip(delta) else DeltaUnavailable()
                if (caption != null) {
                    Text(
                        text = caption,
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

@Composable
fun DeltaUnavailable() {
    Text(
        text = "no comparison",
        style = MaterialTheme.typography.labelSmall,
        color = pulseColors().textTertiary,
    )
}

/** Rounded brand tile that stands in for a platform logo without shipping trademarked artwork. */
@Composable
fun PlatformMark(
    platform: Platform,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    dimmed: Boolean = false,
) {
    val shape = RoundedCornerShape(size * 0.32f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        platform.color.copy(alpha = if (dimmed) 0.30f else 0.95f),
                        platform.accent.copy(alpha = if (dimmed) 0.20f else 0.80f),
                    )
                )
            )
            .border(1.dp, Color.White.copy(alpha = if (dimmed) 0.06f else 0.18f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = platform.glyph,
            color = Color(0xFF0A0C10),
            style = Numeric.copy(
                fontSize = (size.value * 0.36f).sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}

@Composable
fun AvatarCircle(
    name: String,
    imageUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val initials = name.trim().split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "P" }
    val c = pulseColors()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(c.accent.copy(alpha = 0.9f), c.accentSecondary.copy(alpha = 0.75f))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (!imageUrl.isNullOrBlank() && imageUrl.startsWith("http")) {
            coil.compose.AsyncImage(
                model = imageUrl,
                contentDescription = name,
                modifier = Modifier.size(size),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Text(
                text = initials,
                style = Numeric.copy(
                    fontSize = (size.value * 0.36f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color.White,
            )
        }
    }
}

@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
    leading: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = pulseColors()
    val tint = color ?: c.textSecondary
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = if (c.isDark) 0.12f else 0.10f))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (leading != null) {
            Icon(leading, contentDescription = null, tint = tint, modifier = Modifier.size(11.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
fun StatusDot(color: Color, size: Dp = 7.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun InfoBanner(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.Check,
    tint: Color? = null,
) {
    val c = pulseColors()
    val accent = tint ?: c.accent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = if (c.isDark) 0.10f else 0.07f))
            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
            )
        }
    }
}

@Composable
fun KeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
) {
    val c = pulseColors()
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            color = valueColor ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun ProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color? = null,
    height: Dp = 6.dp,
) {
    val c = pulseColors()
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(700),
        label = "progress",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(c.border.copy(alpha = 0.7f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated)
                .height(height)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.horizontalGradient(listOf(color ?: c.accent, (color ?: c.accent).copy(alpha = 0.55f)))
                )
        )
    }
}

@Composable
fun ShimmerBlock(modifier: Modifier = Modifier, height: Dp = 14.dp, radius: Dp = 8.dp) {
    val c = pulseColors()
    val animated by animateColorAsState(
        targetValue = if (c.isDark) c.cardElevated else Color(0xFFE9ECF3),
        animationSpec = tween(900),
        label = "shimmer",
    )
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(radius))
            .background(animated)
    )
}
