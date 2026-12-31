package org.noelo.kuna.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.ui.KunaUiState
import org.noelo.kuna.ui.components.CopyableMessage
import org.noelo.kuna.ui.components.KunaChip
import org.noelo.kuna.ui.components.KunaLogo
import org.noelo.kuna.ui.components.Panel
import org.noelo.kuna.ui.components.SectionLabel
import org.noelo.kuna.ui.components.StatTile
import org.noelo.kuna.ui.theme.LocalKunaColors

/** The landing screen: open a binary, see what the last analysis produced. */
@Composable
fun HomeScreen(
    state: KunaUiState,
    onOpenFile: () -> Unit,
    onLoadSample: () -> Unit,
    onOpenPhases: () -> Unit,
    onOpenOptions: () -> Unit,
    onOpenRecent: (Long) -> Unit,
) {
    val colors = LocalKunaColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.ground)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panel)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KunaLogo(size = 22.dp)
            Spacer(Modifier.weight(1f))
            if (state.coreLabel.isNotEmpty()) {
                KunaChip(
                    state.coreLabel,
                    color = if (state.coreProblem == null) colors.ok else colors.warn,
                )
            }
        }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
            Text(
                text = "Decompile a binary",
                color = colors.text,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(18.dp))

            DashedPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 150.dp),
                borderColor = colors.borderStrong,
                background = colors.panel,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        tint = colors.textFaint,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "ELF · PE · Mach-O · raw bytes",
                        color = colors.textFaint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onOpenFile,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color(0xFF180507),
                        ),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Icon(
                            Icons.Filled.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Open a binary", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onLoadSample) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("sample", color = colors.function, fontSize = 12.5.sp)
                    }
                }
            }

            val error = state.error
            if (error != null) {
                Spacer(Modifier.height(14.dp))
                Panel(border = colors.accentDim) {
                    CopyableMessage(text = error, modifier = Modifier.fillMaxWidth())
                }
            }

            val coreProblem = state.coreProblem
            if (coreProblem != null) {
                Spacer(Modifier.height(12.dp))
                CopyableMessage(
                    text = "kotlin engine only · $coreProblem",
                    color = colors.warn,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val stats = state.stats
            if (stats != null) {
                Spacer(Modifier.height(20.dp))
                SectionLabel("last analysis")
                Spacer(Modifier.height(8.dp))
                Panel {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = state.fileName,
                                color = colors.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                            )
                            Spacer(Modifier.width(8.dp))
                            KunaChip("${stats.format.name.lowercase()} · ${stats.arch.label}")
                            Spacer(Modifier.weight(1f))
                            KunaChip("${stats.totalMs} ms", color = colors.ok, border = colors.border)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("functions", stats.functions.toString(), Modifier.weight(1f))
                            StatTile("instructions", stats.instructions.toString(), Modifier.weight(1f))
                            StatTile("loops", stats.loops.toString(), Modifier.weight(1f))
                            StatTile("gotos", stats.gotos.toString(), Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier
                                .clickable { state.selectedFunction?.let(onOpenRecent) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("reopen", color = colors.function, fontSize = 12.5.sp)
                            Spacer(Modifier.width(4.dp))
                            Text("→", color = colors.function, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DashedPanel(
    modifier: Modifier = Modifier,
    borderColor: Color,
    background: Color,
    dash: Float = 10f,
    gap: Float = 6f,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                color = background,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f, 12f),
            )
            drawRoundRect(
                color = borderColor,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f, 12f),
                style = Stroke(
                    width = 1.2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f),
                ),
                topLeft = Offset(0.6f, 0.6f),
                size = androidx.compose.ui.geometry.Size(size.width - 1.2f, size.height - 1.2f),
            )
        }
        content()
    }
}
