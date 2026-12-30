package org.noelo.kuna.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.ui.KunaUiState
import org.noelo.kuna.ui.components.KunaChip
import org.noelo.kuna.ui.components.Panel
import org.noelo.kuna.ui.components.SectionLabel
import org.noelo.kuna.ui.components.StatTile
import org.noelo.kuna.ui.theme.LocalKunaColors
import org.noelo.kuna.engine.phases.PhaseId

/** The phase registry, live: timings and artifacts when a program is loaded. */
@Composable
fun PhasesScreen(state: KunaUiState, onBack: () -> Unit) {
    val colors = LocalKunaColors.current
    val timings = state.timings.associateBy { it.phase }
    var expanded by remember { mutableStateOf<PhaseId?>(null) }

    Column(Modifier.fillMaxSize().background(colors.ground)) {
        Row(
            Modifier.fillMaxWidth().background(colors.panel).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "back", tint = colors.textDim)
            }
            Column {
                Text("phase model", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    "P0–P9 · ordered phases, P0 is orthogonal",
                    color = colors.textFaint,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                )
            }
        }
        HorizontalDivider(color = colors.border)

        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            item {
                Spacer(Modifier.height(12.dp))
                val stats = state.stats
                if (stats != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("total", "${stats.totalMs} ms", Modifier.weight(1f))
                        StatTile("functions", stats.functions.toString(), Modifier.weight(1f))
                        StatTile("instructions", stats.instructions.toString(), Modifier.weight(1f))
                        StatTile("gotos", stats.gotos.toString(), Modifier.weight(1f))
                    }
                } else {
                    Panel {
                        Text(
                            "No program loaded yet. Open a binary from the home screen to see each " +
                                "phase's timing, artifact and diagnostics here.",
                            color = colors.textDim,
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                SectionLabel("phases")
                Spacer(Modifier.height(6.dp))
            }

            items(PhaseId.entries.toList()) { phase ->
                val timing = timings[phase]
                val isOpen = expanded == phase
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { expanded = if (isOpen) null else phase }
                        .padding(vertical = 9.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KunaChip(
                            text = phase.code,
                            color = if (timing != null) colors.accent else colors.textFaint,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = phase.title,
                                color = colors.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = phase.artifact,
                                color = colors.textFaint,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                            )
                        }
                        if (timing != null) {
                            Text(
                                "${timing.durationMs} ms",
                                color = colors.ok,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                            )
                        }
                        Icon(
                            Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = colors.textFaint,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (isOpen) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = phase.description,
                            color = colors.textDim,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                        )
                        if (timing != null) {
                            Spacer(Modifier.height(6.dp))
                            Panel(background = colors.panelAlt) {
                                Column {
                                    Text(
                                        text = timing.detail,
                                        color = colors.text,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                    )
                                    val notes = state.program?.state?.phaseNotes?.filter { it.first == phase }
                                        ?: emptyList()
                                    for ((_, note) in notes.take(6)) {
                                        Text(
                                            "· $note",
                                            color = colors.warn,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
            }

            item {
                Spacer(Modifier.height(18.dp))
                SectionLabel("feedback edges")
                Spacer(Modifier.height(6.dp))
                Panel {
                    Text(
                        "Kuna wires explicit feedback edges between phases: types learned in P5 " +
                            "retype P3 definitions, call prototypes from P4 rewrite P2 arguments, and " +
                            "P8 structuring can request a region re-derivation in P7. This port runs " +
                            "P3–P6 as a single pass and documents that difference instead of " +
                            "pretending to the fixed-point band.",
                        color = colors.textDim,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.height(16.dp))
                SectionLabel("warnings")
                Spacer(Modifier.height(6.dp))
                Panel {
                    Column {
                        val warnings = state.warnings
                        if (warnings.isEmpty()) {
                            Text("none", color = colors.textFaint, fontSize = 11.5.sp)
                        } else {
                            for (warning in warnings) {
                                Text(
                                    "· $warning",
                                    color = colors.warn,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    lineHeight = 15.sp,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
