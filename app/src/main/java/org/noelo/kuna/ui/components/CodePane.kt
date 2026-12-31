package org.noelo.kuna.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.ui.theme.LocalKunaColors

/**
 * The source pane: one Compose row per decompiled line, so a tap can select a line (and
 * show the assembly it becomes) and a double tap can rename or follow the identifier under
 * the finger. Hovering a line previews its assembly, matching decompile.run's behaviour.
 */
@Composable
fun CodePane(
    text: String,
    onLineSelected: (Int) -> Unit,
    onIdentifierTap: (String) -> Unit,
    onIdentifierRename: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectedLine: Int = -1,
    showLineNumbers: Boolean = true,
    maxLines: Int = 1600,
) {
    val colors = LocalKunaColors.current
    val lines = remember(text) { text.split('\n').let { if (it.size > maxLines) it.take(maxLines) else it } }
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    // Force left-to-right: on an RTL phone the ambient direction would reverse the token
    // order of every line and move the line numbers to the wrong edge.
    val codeStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.5.sp,
        lineHeight = 19.sp,
        textDirection = TextDirection.Ltr,
    )

    LtrContent {
    Box(modifier.fillMaxSize().background(colors.panel)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(vertical)
                .horizontalScroll(horizontal)
                .padding(vertical = 6.dp),
        ) {
            SelectionContainer {
                Column {
                    lines.forEachIndexed { index, line ->
                        CodeLine(
                            index = index,
                            text = line,
                            style = codeStyle,
                            selected = index == selectedLine,
                            showLineNumbers = showLineNumbers,
                            onSelected = { onLineSelected(index) },
                            onIdentifierTap = onIdentifierTap,
                            onIdentifierRename = onIdentifierRename,
                        )
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CodeLine(
    index: Int,
    text: String,
    style: TextStyle,
    selected: Boolean,
    showLineNumbers: Boolean,
    onSelected: () -> Unit,
    onIdentifierTap: (String) -> Unit,
    onIdentifierRename: (String) -> Unit,
) {
    val colors = LocalKunaColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tokens = remember(text) { Highlight.line(text) }
    val background = when {
        selected -> colors.lineHighlight
        hovered -> colors.panelAlt.copy(alpha = 0.6f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .hoverable(interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onDoubleClick = { onSelected() },
                onClick = { onSelected() },
            )
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showLineNumbers) {
            Text(
                text = (index + 1).toString(),
                modifier = Modifier.width(46.dp).padding(end = 8.dp),
                color = colors.textFaint,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
        if (tokens.isEmpty()) {
            Text(text = " ", style = style)
        }
        for (token in tokens) {
            if (token.isIdentifier && token.text.length in 2..48) {
                Text(
                    text = token.text,
                    style = style.copy(color = Highlight.colorOf(token.kind, colors)),
                    modifier = Modifier.combinedClickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = { onSelected(); onIdentifierTap(token.text) },
                        onDoubleClick = { onIdentifierRename(token.text) },
                    ),
                )
            } else {
                Text(
                    text = token.text,
                    style = style.copy(color = Highlight.colorOf(token.kind, colors)),
                )
            }
        }
    }
}

/** A dim, non-interactive asm listing (the right-hand pane / bottom inspector). */
@Composable
fun AsmPane(
    rows: List<AsmRow>,
    modifier: Modifier = Modifier,
    highlightAddress: Long? = null,
    emptyText: String = "select a line to see the assembly it becomes",
) {
    val colors = LocalKunaColors.current
    val style = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        textDirection = TextDirection.Ltr,
    )
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()

    LtrContent {
    Box(modifier.fillMaxSize().background(colors.panel)) {
        if (rows.isEmpty()) {
            EmptyHint(emptyText)
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(vertical)
                    .horizontalScroll(horizontal)
                    .padding(vertical = 6.dp),
            ) {
                for (row in rows) {
                    val isHighlight = highlightAddress != null && row.addr == highlightAddress
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isHighlight) colors.selection else Color.Transparent)
                            .padding(vertical = 1.dp, horizontal = 8.dp),
                    ) {
                        Text(
                            text = "%08x".format(row.addr),
                            style = style.copy(color = colors.textFaint),
                        )
                        Text(
                            text = "  " + row.bytes.padEnd(26),
                            style = style.copy(color = colors.textFaint.copy(alpha = 0.75f)),
                        )
                        Text(
                            text = row.text,
                            style = style.copy(color = if (row.isCall) colors.function else colors.text),
                        )
                    }
                }
            }
        }
    }
    }
}

data class AsmRow(
    val addr: Long,
    val bytes: String,
    val text: String,
    val isCall: Boolean = false,
)
