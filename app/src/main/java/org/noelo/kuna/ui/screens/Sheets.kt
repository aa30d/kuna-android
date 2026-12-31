package org.noelo.kuna.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.style.TextDirection
import org.noelo.kuna.ui.components.LtrContent
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.engine.FunctionSummary
import org.noelo.kuna.engine.KunaSymbol
import org.noelo.kuna.engine.SymbolKind
import org.noelo.kuna.ui.KunaUiState
import org.noelo.kuna.ui.WorkbenchViewModel
import org.noelo.kuna.ui.components.KunaChip
import org.noelo.kuna.ui.components.SectionLabel
import org.noelo.kuna.ui.theme.LocalKunaColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SymbolsSheet(state: KunaUiState, vm: WorkbenchViewModel, onDismiss: () -> Unit) {
    val colors = LocalKunaColors.current
    var query by remember { mutableStateOf("") }
    val program = state.program
    val symbols = remember(state.revision, query) {
        val all = program?.symbolList() ?: emptyList()
        val filtered = if (query.isBlank()) all else all.filter {
            it.name.contains(query, ignoreCase = true) || "0x%x".format(it.address).contains(query)
        }
        filtered.take(600)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.panel) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("symbols")
                Spacer(Modifier.weight(1f))
                KunaChip("${symbols.size} shown")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                placeholder = { Text("search name or address", fontSize = 12.sp, color = colors.textFaint) },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
            )
            HorizontalDivider(color = colors.border)
            LazyColumn(Modifier.fillMaxWidth()) {
                items(symbols, key = { it.name + it.address }) { symbol ->
                    SymbolRow(symbol) {
                        when {
                            symbol.address == 0L -> Unit
                            program?.state?.functions?.containsKey(symbol.address) == true -> {
                                vm.selectFunction(symbol.address)
                                onDismiss()
                            }
                            else -> vm.showData(symbol.address)
                        }
                    }
                    HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun SymbolRow(symbol: KunaSymbol, onClick: () -> Unit) {
    val colors = LocalKunaColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = symbol.name,
                color = colors.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (symbol.address == 0L) "import" else "0x%x".format(symbol.address),
                color = colors.textFaint,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
            )
        }
        KunaChip(
            text = when (symbol.kind) {
                SymbolKind.FUNCTION -> "func"
                SymbolKind.OBJECT -> "obj"
                SymbolKind.SECTION -> "sect"
                SymbolKind.NOTYPE -> "sym"
            },
            color = if (symbol.kind == SymbolKind.FUNCTION) colors.function else colors.textDim,
        )
        Spacer(Modifier.width(6.dp))
        KunaChip(symbol.source.name.lowercase().replace('_', '-'))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FunctionsSheet(state: KunaUiState, onSelect: (Long) -> Unit, onDismiss: () -> Unit) {
    val colors = LocalKunaColors.current
    var query by remember { mutableStateOf("") }
    val functions: List<FunctionSummary> = remember(state.summaries, query) {
        val all = state.summaries
        (if (query.isBlank()) all else all.filter {
            it.name.contains(query, ignoreCase = true) || "0x%x".format(it.address).contains(query)
        }).take(800)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.panel) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("functions")
                Spacer(Modifier.weight(1f))
                KunaChip("${functions.size}")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                singleLine = true,
                placeholder = { Text("filter", fontSize = 12.sp, color = colors.textFaint) },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
            )
            HorizontalDivider(color = colors.border)
            LazyColumn(Modifier.fillMaxWidth()) {
                items(functions, key = { it.address }) { summary ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(summary.address) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            summary.name,
                            color = colors.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "0x%x".format(summary.address),
                                color = colors.textFaint,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                            )
                            Text(
                                "${summary.blocks} blocks · ${summary.instructions} insns · ${summary.gotos} gotos",
                                color = colors.textFaint,
                                fontSize = 9.5.sp,
                            )
                        }
                    }
                    HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
fun DataDialog(address: Long, dump: String, onDismiss: () -> Unit) {
    val colors = LocalKunaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelAlt,
        title = {
            Text(
                text = "data 0x%x".format(address),
                color = colors.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
            )
        },
        text = {
            // Hex is address-first: left-to-right even when the phone is not.
            LtrContent {
                SelectionContainer {
                    Box(
                        Modifier
                            .heightIn(max = 420.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = dump,
                            style = androidx.compose.ui.text.TextStyle(
                                color = colors.textDim,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 15.sp,
                                textDirection = TextDirection.Ltr,
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("close", color = colors.function) }
        },
    )
}

@Composable
fun RenameDialog(
    token: String,
    vm: WorkbenchViewModel,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = LocalKunaColors.current
    var value by remember(token) { mutableStateOf(token) }
    val program = vm.state.value.program
    val variable = remember(token, program) { vm.variableKeyFor(token) }
    val address = remember(token, program) { vm.resolveName(token) }
    val kindLabel = when {
        variable != null -> "variable"
        address != null && program?.state?.functions?.containsKey(address) == true -> "function"
        address != null -> "global"
        else -> "name"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelAlt,
        title = {
            Column {
                Text("rename $kindLabel", color = colors.text, fontSize = 14.sp)
                if (address != null) {
                    Text(
                        "0x%x".format(address),
                        color = colors.textFaint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                    )
                }
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "P0 assertion: the new name is stored in the knowledge plane and survives " +
                        "re-analysis of this function.",
                    color = colors.textFaint,
                    fontSize = 10.5.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val newName = value.trim()
                if (newName.isNotEmpty() && newName != token) {
                    when {
                        variable != null -> vm.renameVariable(variable.second, newName)
                        address != null && program?.state?.functions?.containsKey(address) == true ->
                            vm.renameFunction(address, newName)
                        address != null -> vm.renameGlobal(address, newName)
                    }
                }
                onDone()
            }) {
                Text("rename", color = colors.function, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("cancel", color = colors.textDim) }
        },
    )
}
