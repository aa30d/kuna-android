package org.noelo.kuna.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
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

/**
 * Text that must read left-to-right whatever the device language is: code, assembly and hex.
 * On an RTL phone the ambient layout direction flips the token order inside a row, which turns
 * `mov rax, [rbp-8]` into `[rbp-8] ,rax mov` and reverses addresses.
 */
val LtrCodeStyle = androidx.compose.ui.text.TextStyle(
    fontFamily = FontFamily.Monospace,
    textDirection = TextDirection.Ltr,
)

@Composable
fun LtrContent(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}

/**
 * An icon button whose label is available to a screen reader and, on a long press, on screen.
 * Every icon in the app goes through this so nothing is an unlabelled glyph.
 *
 * `TooltipBox` turns a long press on its anchor into the tooltip, which is exactly the
 * behaviour a phone user expects when an icon is not self-explanatory.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelledIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalKunaColors.current.textDim,
) {
    val tooltip = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = tooltip,
        modifier = modifier,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.semantics { contentDescription = label },
        ) {
            Icon(icon, contentDescription = null, tint = tint)
        }
    }
}

/**
 * An error that can be copied: selectable text plus a copy button, so a failure can be pasted
 * into a bug report instead of read across from the phone.
 */
@Composable
fun CopyableMessage(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalKunaColors.current.accent,
    onCopied: () -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    val colors = LocalKunaColors.current
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f)) {
                LtrContent {
                    Text(
                        text = text,
                        color = color,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
            IconButton(onClick = {
                clipboard.setText(AnnotatedString(text))
                onCopied()
            }) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "copy message",
                    tint = colors.textDim,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * A read-only, selectable, left-to-right monospace text view with both scroll axes. Used for
 * everything the Rust core hands back as text (assembly, hexdumps), so a new view costs no
 * parser and loses nothing the engine printed.
 */
@Composable
fun TextPane(
    text: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    fontSize: androidx.compose.ui.unit.TextUnit = 11.5.sp,
) {
    val colors = LocalKunaColors.current
    val vertical = androidx.compose.foundation.rememberScrollState()
    val horizontal = androidx.compose.foundation.rememberScrollState()
    Box(modifier.fillMaxWidth().background(colors.panel)) {
        if (text.isEmpty()) {
            EmptyHint(placeholder.ifEmpty { "nothing to show" })
        } else {
            LtrContent {
                SelectionContainer {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(vertical)
                            .horizontalScroll(horizontal)
                            .padding(10.dp),
                    ) {
                        Text(
                            text = text,
                            style = androidx.compose.ui.text.TextStyle(
                                color = colors.textDim,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.55f,
                                textDirection = TextDirection.Ltr,
                            ),
                        )
                    }
                }
            }
        }
    }
}
