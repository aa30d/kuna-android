package org.noelo.kuna.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.ui.theme.LocalKunaColors

@Composable
fun KunaChip(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalKunaColors.current.textDim,
    background: Color = LocalKunaColors.current.panelAlt,
    border: Color = LocalKunaColors.current.border,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            letterSpacing = 0.4.sp,
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        color = LocalKunaColors.current.textFaint,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        letterSpacing = 1.1.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
fun KunaLogo(size: Dp = 20.dp) {
    val colors = LocalKunaColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(size * 0.45f)
                .clip(RoundedCornerShape(50))
                .background(colors.accent),
        )
        Spacer(Modifier.width(size * 0.28f))
        Text(
            text = "KUNA",
            color = colors.text,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.62f).sp,
            letterSpacing = 2.sp,
        )
    }
}

@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    val colors = LocalKunaColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panelAlt)
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = value,
            color = colors.text,
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = label,
            color = colors.textFaint,
            fontSize = 10.5.sp,
        )
        if (hint != null) {
            Text(text = hint, color = colors.textFaint, fontSize = 9.5.sp)
        }
    }
}

@Composable
fun IconPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val colors = LocalKunaColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) colors.selection else colors.panelAlt)
            .border(
                1.dp,
                if (selected) colors.borderStrong else colors.border,
                RoundedCornerShape(6.dp),
            )
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.text else colors.textDim,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            color = if (selected) colors.text else colors.textDim,
            fontSize = 11.5.sp,
        )
    }
}

@Composable
fun SegmentRow(
    values: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    enabled: Boolean = true,
) {
    val colors = LocalKunaColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.panel)
            .border(1.dp, colors.border, RoundedCornerShape(6.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (value in values) {
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isSelected) colors.raised else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(value) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = value,
                    color = when {
                        !enabled -> colors.textFaint
                        isSelected -> colors.text
                        else -> colors.textDim
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
fun KeyValueRow(key: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalKunaColors.current
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(key, color = colors.textFaint, fontSize = 11.5.sp)
        Text(
            value,
            color = colors.text,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
        )
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    border: Color = LocalKunaColors.current.border,
    background: Color = LocalKunaColors.current.panel,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        color = background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Box(Modifier.padding(12.dp)) { content() }
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = LocalKunaColors.current.textFaint,
            fontSize = 12.sp,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun VSpace(dp: Int) = Spacer(Modifier.height(dp.dp))
