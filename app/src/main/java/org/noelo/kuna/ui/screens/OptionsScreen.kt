package org.noelo.kuna.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.engine.OptionRow
import org.noelo.kuna.engine.OptionSet
import org.noelo.kuna.engine.OptionTier
import org.noelo.kuna.ui.KunaUiState
import org.noelo.kuna.ui.components.KunaChip
import org.noelo.kuna.ui.components.LabelledIconButton
import org.noelo.kuna.ui.components.Panel
import org.noelo.kuna.ui.components.SectionLabel
import org.noelo.kuna.ui.components.SegmentRow
import org.noelo.kuna.ui.theme.LocalKunaColors

/** Kuna's tiered option catalog, with the rows this port does not implement marked. */
@Composable
fun OptionsScreen(
    state: KunaUiState,
    onBack: () -> Unit,
    onSetOption: (String, String) -> Unit,
    onReset: () -> Unit,
) {
    val colors = LocalKunaColors.current
    Column(Modifier.fillMaxSize().background(colors.ground)) {
        Row(
            Modifier.fillMaxWidth().background(colors.panel).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LabelledIconButton(
                icon = Icons.Filled.ArrowBack,
                label = "back",
                onClick = onBack,
            )
            Column(Modifier.weight(1f)) {
                Text("option catalog", color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    "transforms · analysis passes · rendering defaults",
                    color = colors.textFaint,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                )
            }
            TextButton(onClick = onReset) {
                Text("reset", color = colors.function, fontSize = 12.sp)
            }
        }
        HorizontalDivider(color = colors.border)

        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            item {
                Spacer(Modifier.height(12.dp))
                Panel {
                    Text(
                        "Changing an option re-runs the pipeline for the loaded binary, exactly " +
                            "like `kuna decompile --option <name> <value>`. Rows marked " +
                            "\"declared\" exist in Kuna's catalog but are not implemented by this " +
                            "native port; they are shown so the control surface is honest.",
                        color = colors.textDim,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
            for (tier in OptionTier.entries) {
                val rows = OptionSet.rows.filter { it.tier == tier }
                item {
                    SectionLabel(tier.label)
                    Spacer(Modifier.height(4.dp))
                }
                items(rows) { row ->
                    OptionRowView(
                        row = row,
                        value = state.options[row.name] ?: row.default,
                        onSelect = { onSetOption(row.name, it) },
                    )
                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun OptionRowView(row: OptionRow, value: String, onSelect: (String) -> Unit) {
    val colors = LocalKunaColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(row.title, color = colors.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    row.name,
                    color = colors.function,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                )
            }
            if (!row.implemented) {
                KunaChip("declared", color = colors.warn)
                Spacer(Modifier.width(6.dp))
            }
            SegmentRow(
                values = row.values,
                selected = value,
                onSelect = onSelect,
                enabled = row.implemented,
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = row.description,
            color = colors.textDim,
            fontSize = 11.5.sp,
            lineHeight = 16.5.sp,
        )
    }
}
