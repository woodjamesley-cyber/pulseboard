package com.pulseboard.analytics.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

data class StatSpec(
    val label: String,
    val value: String,
    val delta: Double? = null,
    val icon: ImageVector? = null,
    val accent: Color? = null,
    val caption: String? = null,
    val deltaAvailable: Boolean = true,
)

@Composable
fun StatGrid(
    specs: List<StatSpec>,
    columns: Int,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        specs.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { spec ->
                    StatTile(
                        label = spec.label,
                        value = spec.value,
                        delta = spec.delta,
                        icon = spec.icon,
                        accent = spec.accent,
                        caption = spec.caption,
                        deltaAvailable = spec.deltaAvailable,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
