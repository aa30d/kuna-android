package org.noelo.kuna.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.engine.disasm.FlowKind
import org.noelo.kuna.ui.AppScreen
import org.noelo.kuna.ui.KunaUiState
import org.noelo.kuna.ui.WorkbenchViewModel
import org.noelo.kuna.ui.WorkspaceTab
import org.noelo.kuna.ui.components.AsmPane
import org.noelo.kuna.ui.components.CopyableMessage
import org.noelo.kuna.ui.components.LabelledIconButton
import org.noelo.kuna.ui.components.Panel
import org.noelo.kuna.ui.components.AsmRow
import org.noelo.kuna.ui.components.CodePane
import org.noelo.kuna.ui.components.EmptyHint
import org.noelo.kuna.ui.components.IconPill
import org.noelo.kuna.ui.components.KunaChip
import org.noelo.kuna.ui.theme.LocalKunaColors

@Composable
fun WorkbenchScreen(
    state: KunaUiState,
    vm: WorkbenchViewModel,
    onBack: () -> Unit,
    onOpenPhases: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    val colors = LocalKunaColors.current
    val program = state.program
    val functionAddress = state.selectedFunction
    val function = functionAddress?.let { program?.function(it) }

    // The view model owns the C text: the rust core produces it function by function and the
    // kotlin engine renders it from the IR, so the screen does not care which one answered.
    val codeText = state.codeText
    val allAsm = remember(state.revision, functionAddress) {
        functionAddress?.let { addr ->
            program?.disassembly(addr)?.map { insn ->
                AsmRow(
                    addr = insn.addr,
                    bytes = insn.hexBytes(),
                    text = insn.text,
                    isCall = insn.flow == FlowKind.CALL,
                )
            } ?: emptyList()
        } ?: emptyList()
    }
    val inspectorAsm = remember(state.revision, functionAddress, state.selectedLine) {
        if (functionAddress == null) {
            emptyList()
        } else {
            program?.asmForLine(functionAddress, state.selectedLine)?.map { insn ->
                AsmRow(
                    addr = insn.addr,
                    bytes = insn.hexBytes(),
                    text = insn.text,
                    isCall = insn.flow == FlowKind.CALL,
                )
            } ?: emptyList()
        }
    }
    val lineAddress = remember(state.revision, functionAddress, state.selectedLine) {
        functionAddress?.let { program?.lineAddresses(it)?.getOrNull(state.selectedLine) } ?: 0L
    }
    var renameTarget by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(colors.ground)) {
        WorkbenchTopBar(
            state = state,
            functionName = function?.name ?: state.fileName,
            onBack = onBack,
            onOpenPhases = onOpenPhases,
            onOpenOptions = onOpenOptions,
            onToggleSplit = { vm.toggleSideBySide() },
            onOpenSymbols = { vm.setSymbolSheet(true) },
            onOpenFunctions = { vm.setFunctionsSheet(true) },
        )
        if (state.analyzing) {
            AnalysisStrip(state.progress, state.progressLabel)
        }
        state.error?.let { message ->
            Panel(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                border = colors.accentDim,
            ) {
                CopyableMessage(
                    text = message,
                    modifier = Modifier.fillMaxWidth(),
                    onCopied = { vm.setMessage("error copied") },
                )
            }
        }
        HorizontalDivider(color = colors.border)

        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth >= 820.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) {
                    FunctionRail(
                        state = state,
                        onSelect = { vm.selectFunction(it) },
                        onFilter = { vm.setFilter(it) },
                        modifier = Modifier.width(268.dp).fillMaxHeight(),
                    )
                    Box(Modifier.width(1.dp).fillMaxHeight().background(colors.border))
                }

                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TabStrip(
                        tab = state.tab,
                        available = if (program == null) listOf(WorkspaceTab.SOURCE) else WorkspaceTab.entries,
                        onSelect = { vm.setTab(it) },
                        sideBySide = state.sideBySide,
                        wide = wide,
                        onToggleSplit = { vm.toggleSideBySide() },
                    )
                    HorizontalDivider(color = colors.border)

                    Box(Modifier.weight(1f)) {
                        when (state.tab) {
                            WorkspaceTab.SOURCE -> {
                                if (wide && state.sideBySide && program != null) {
                                    Row(Modifier.fillMaxSize()) {
                                        CodePane(
                                            text = codeText,
                                            selectedLine = state.selectedLine,
                                            onLineSelected = { vm.selectLine(it) },
                                            onIdentifierTap = { token -> handleIdentifierTap(token, vm) },
                                            onIdentifierRename = { token -> renameTarget = token },
                                            modifier = Modifier.weight(1.35f),
                                        )
                                        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.border))
                                        Column(Modifier.weight(1f).fillMaxHeight()) {
                                            AsmHeader(lineAddress)
                                            AsmPane(
                                                rows = inspectorAsm,
                                                highlightAddress = lineAddress,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                } else {
                                    CodePane(
                                        text = codeText,
                                        selectedLine = state.selectedLine,
                                        onLineSelected = { vm.selectLine(it) },
                                        onIdentifierTap = { token -> handleIdentifierTap(token, vm) },
                                        onIdentifierRename = { token -> renameTarget = token },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }

                            WorkspaceTab.ASM -> AsmPane(
                                rows = allAsm,
                                highlightAddress = lineAddress,
                                modifier = Modifier.fillMaxSize(),
                                emptyText = "no instructions decoded for this function",
                            )

                            WorkspaceTab.CFG -> CfgPane(
                                state = state,
                                vm = vm,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    StatusStrip(
                        state = state,
                        lineAddress = lineAddress,
                        lineCount = codeText.count { it == '\n' } + 1,
                        functionStats = function?.let {
                            "${it.blocks.size} blocks · ${it.gotoCount} gotos · ${it.loopCount} loops"
                        } ?: "",
                    )
                }
            }
        }
    }

    if (state.symbolSheet) {
        SymbolsSheet(
            state = state,
            vm = vm,
            onDismiss = { vm.setSymbolSheet(false) },
        )
    }
    if (state.functionsSheet) {
        FunctionsSheet(
            state = state,
            onSelect = {
                vm.selectFunction(it)
                vm.setFunctionsSheet(false)
            },
            onDismiss = { vm.setFunctionsSheet(false) },
        )
    }
    if (state.dataAddress != null) {
        DataDialog(
            address = state.dataAddress,
            dump = vm.hexDump(state.dataAddress),
            onDismiss = { vm.showData(null) },
        )
    }
    renameTarget?.let { token ->
        RenameDialog(
            token = token,
            vm = vm,
            onDismiss = { renameTarget = null },
            onDone = { renameTarget = null },
        )
    }
}

/** Single tap: follow a function or inspect a global. Double tap: rename. */
private fun handleIdentifierTap(token: String, vm: WorkbenchViewModel) {
    val program = vm.state.value.program ?: return
    val address = vm.resolveName(token) ?: return
    when {
        program.state.functions.containsKey(address) -> vm.selectFunction(address)
        program.image.contains(address) -> vm.showData(address)
    }
}

@Composable
private fun AnalysisStrip(progress: Float, label: String) {
    val colors = LocalKunaColors.current
    Column(Modifier.fillMaxWidth().background(colors.panelAlt).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(
            text = if (label.isEmpty()) "analysing…" else label,
            color = colors.textDim,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
        )
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(colors.border),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(colors.accent),
            )
        }
    }
}

@Composable
private fun WorkbenchTopBar(
    state: KunaUiState,
    functionName: String,
    onBack: () -> Unit,
    onOpenPhases: () -> Unit,
    onOpenOptions: () -> Unit,
    onToggleSplit: () -> Unit,
    onOpenSymbols: () -> Unit,
    onOpenFunctions: () -> Unit,
) {
    val colors = LocalKunaColors.current
    Column(Modifier.fillMaxWidth().background(colors.panel)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LabelledIconButton(
                icon = Icons.Filled.ArrowBack,
                label = "back to home",
                onClick = onBack,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = functionName,
                    color = colors.text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val address = state.selectedFunction
                    if (address != null) {
                        Text(
                            text = "0x%x".format(address),
                            color = colors.textFaint,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    KunaChip(state.fileName)
                    state.stats?.let {
                        Spacer(Modifier.width(6.dp))
                        KunaChip(it.arch.label)
                    }
                }
            }
            LabelledIconButton(
                icon = Icons.Filled.List,
                label = "function list",
                onClick = onOpenFunctions,
            )
            LabelledIconButton(
                icon = Icons.Filled.Search,
                label = "search symbols",
                onClick = onOpenSymbols,
            )
            if (state.program != null) {
                LabelledIconButton(
                    icon = Icons.Filled.Code,
                    label = if (state.sideBySide) "single view" else "source and assembly",
                    onClick = onToggleSplit,
                    tint = if (state.sideBySide) colors.accent else colors.textDim,
                )
            }
            LabelledIconButton(
                icon = Icons.Filled.Memory,
                label = "engine phases",
                onClick = onOpenPhases,
            )
            LabelledIconButton(
                icon = Icons.Filled.Tune,
                label = "options",
                onClick = onOpenOptions,
            )
        }
    }
}

@Composable
private fun TabStrip(
    tab: WorkspaceTab,
    available: List<WorkspaceTab>,
    onSelect: (WorkspaceTab) -> Unit,
    sideBySide: Boolean,
    wide: Boolean,
    onToggleSplit: () -> Unit,
) {
    val colors = LocalKunaColors.current
    Row(
        Modifier.fillMaxWidth().background(colors.panel).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (value in available) {
            val selected = value == tab
            Box(
                Modifier
                    .background(
                        if (selected) colors.raised else colors.panel,
                        RoundedCornerShape(5.dp),
                    )
                    .clickable { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = value.label,
                    color = if (selected) colors.text else colors.textDim,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (wide && available.size > 1) {
            IconPill(
                icon = Icons.Filled.Code,
                label = if (sideBySide) "split" else "tabs",
                onClick = onToggleSplit,
                selected = sideBySide,
            )
        }
    }
}

@Composable
private fun FunctionRail(
    state: KunaUiState,
    onSelect: (Long) -> Unit,
    onFilter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalKunaColors.current
    val filtered = remember(state.summaries, state.filter) {
        val query = state.filter.trim()
        if (query.isEmpty()) {
            state.summaries
        } else {
            state.summaries.filter {
                it.name.contains(query, ignoreCase = true) || "0x%x".format(it.address).contains(query)
            }
        }
    }
    Column(modifier.background(colors.panel)) {
        OutlinedTextField(
            value = state.filter,
            onValueChange = onFilter,
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
            ),
            placeholder = { Text("filter functions", fontSize = 12.sp, color = colors.textFaint) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {}),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
            Text(
                "${filtered.size} functions",
                color = colors.textFaint,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
        }
        HorizontalDivider(color = colors.border)
        LazyColumn(Modifier.fillMaxSize()) {
            items(filtered, key = { it.address }) { summary ->
                val selected = summary.address == state.selectedFunction
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(if (selected) colors.selection else colors.panel)
                        .clickable { onSelect(summary.address) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = summary.name,
                        color = if (selected) colors.text else colors.textDim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "0x%x".format(summary.address),
                            color = colors.textFaint,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                        )
                        if (summary.isThunk) {
                            Spacer(Modifier.width(6.dp))
                            KunaChip("thunk", color = colors.warn)
                        }
                        if (summary.gotos > 0) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${summary.gotos} goto${if (summary.gotos == 1) "" else "s"}",
                                color = if (summary.gotos > 2) colors.accent else colors.textFaint,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                            )
                        }
                    }
                }
                HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun AsmHeader(address: Long) {
    val colors = LocalKunaColors.current
    Row(
        Modifier.fillMaxWidth().background(colors.panelAlt).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "asm for line",
            color = colors.textFaint,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (address == 0L) "—" else "0x%x".format(address),
            color = colors.function,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun StatusStrip(
    state: KunaUiState,
    lineAddress: Long,
    lineCount: Int,
    functionStats: String,
) {
    val colors = LocalKunaColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.panelAlt)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (state.coreLabel.isEmpty()) "" else state.coreLabel,
            color = colors.textFaint,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (lineAddress == 0L) "no address" else "0x%x".format(lineAddress),
            color = colors.textDim,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
        )
        Spacer(Modifier.weight(1f))
        if (functionStats.isNotEmpty()) {
            Text(
                text = functionStats,
                color = colors.textFaint,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun CfgPane(state: KunaUiState, vm: WorkbenchViewModel, modifier: Modifier = Modifier) {
    val colors = LocalKunaColors.current
    val address = state.selectedFunction
    val blocks = remember(state.revision, address) {
        address?.let { vm.cfgBlocks(it) } ?: emptyList()
    }
    if (blocks.isEmpty()) {
        Box(modifier) { EmptyHint("no blocks recovered for this function") }
        return
    }
    LazyColumn(modifier.background(colors.panel)) {
        items(blocks, key = { it.id }) { block ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KunaChip("block ${block.id}")
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "0x%x – 0x%x".format(block.start, block.end),
                        color = colors.textFaint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                    )
                    Spacer(Modifier.weight(1f))
                    if (block.successors.isNotEmpty()) {
                        Text(
                            "→ " + block.successors.joinToString(", ") { "b$it" },
                            color = colors.function,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                for (line in block.lines) {
                    Text(
                        text = line,
                        color = colors.textDim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
            HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
        }
    }
}
