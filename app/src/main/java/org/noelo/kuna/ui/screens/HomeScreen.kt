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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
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
import org.noelo.kuna.ui.components.KunaChip
import org.noelo.kuna.ui.components.KunaLogo
import org.noelo.kuna.ui.components.Panel
import org.noelo.kuna.ui.components.SectionLabel
import org.noelo.kuna.ui.components.StatTile
import org.noelo.kuna.ui.theme.LocalKunaColors

/** The landing screen: the wasm build's drop zone, adapted to Android's document picker. */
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
        // --- top bar ---------------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panel)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KunaLogo(size = 22.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                text = "decompile a binary program",
                color = colors.textFaint,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
            )
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f))
            KunaChip("native · kotlin")
            Spacer(Modifier.width(6.dp))
            KunaChip("on-device")
        }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 28.dp)) {
            Text(
                text = "Decompile a binary\non your phone",
                color = colors.text,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Open a program to generate source-like code for it, running entirely " +
                    "in the app. Nothing is uploaded. Hover or tap a line to see the assembly it " +
                    "becomes, double-tap a name to rename it, and tap a function to follow it.",
                color = colors.textDim,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(22.dp))

            // --- drop zone ----------------------------------------------------------------
            DashedPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp),
                borderColor = colors.borderStrong,
                background = colors.panel,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        tint = colors.textFaint,
                        modifier = Modifier.size(26.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Drop a program here", color = colors.text, fontSize = 14.sp)
                    Text(
                        "ELF · PE · Mach-O · raw bytes",
                        color = colors.textFaint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onOpenFile,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color(0xFF180507),
                        ),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open a binary", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onLoadSample) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Use the bundled sample", color = colors.function, fontSize = 12.5.sp)
                    }
                }
            }

            if (state.error != null) {
                Spacer(Modifier.height(14.dp))
                Panel(border = colors.accentDim) {
                    Text(state.error, color = colors.accent, fontSize = 12.sp)
                }
            }

            // --- last analysis -----------------------------------------------------------
            val stats = state.stats
            if (stats != null) {
                Spacer(Modifier.height(24.dp))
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
                            Text(
                                "reopen the workbench",
                                color = colors.function,
                                fontSize = 12.5.sp,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("→", color = colors.function, fontSize = 12.5.sp)
                        }
                    }
                }
            }

            // --- engine map --------------------------------------------------------------
            Spacer(Modifier.height(26.dp))
            SectionLabel("how the port is organised")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeCard(
                    icon = Icons.Filled.Memory,
                    title = "Phase model",
                    body = "P0–P9 ordered phases with a live registry, exactly the model in " +
                        "Noelo-Lab/kuna's docs/phases.md.",
                    action = "open phases",
                    onClick = onOpenPhases,
                    modifier = Modifier.weight(1f),
                )
                HomeCard(
                    icon = Icons.Filled.Tune,
                    title = "Option catalog",
                    body = "Toggleable transforms, analysis passes and rendering defaults, " +
                        "with the unimplemented rows marked.",
                    action = "open options",
                    onClick = onOpenOptions,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Panel(modifier = Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Info,
                                contentDescription = null,
                                tint = colors.textFaint,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("what actually runs", color = colors.text, fontSize = 12.5.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "A Kotlin re-implementation of Kuna's phase architecture: ELF/PE/Mach-O " +
                                "loading, x86-64 and AArch64 decoding, dataflow, typing, structuring " +
                                "and C rendering — all on device.",
                            color = colors.textDim,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
                Panel(modifier = Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Memory,
                                contentDescription = null,
                                tint = colors.textFaint,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("limits", color = colors.text, fontSize = 12.5.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Instruction coverage is a subset (SSE/AVX decode as data), P3–P6 run " +
                                "as one pass rather than the fixed-point band, and the Rust core is " +
                                "not linked here.",
                            color = colors.textDim,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "port of Noelo-Lab/kuna · ui after decompile.run",
                color = colors.textFaint,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun HomeCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    action: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalKunaColors.current
    Panel(modifier = modifier) {
        Column(Modifier.clickable { onClick() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(title, color = colors.text, fontSize = 12.5.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(body, color = colors.textDim, fontSize = 11.5.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(8.dp))
            Text("$action →", color = colors.function, fontSize = 11.5.sp)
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
