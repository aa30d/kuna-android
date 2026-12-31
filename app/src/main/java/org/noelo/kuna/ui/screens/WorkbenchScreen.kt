package org.noelo.kuna.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.noelo.kuna.engine.disasm.FlowKind
import org.noelo.kuna.ui.KunaUiState
import org.noelo.kuna.ui.WorkbenchViewModel
import org.noelo.kuna.ui.WorkspaceTab
import org.noelo.kuna.ui.components.AsmRow
import org.noelo.kuna.ui.components.CodePane
import org.noelo.kuna.ui.components.CopyableMessage
import org.noelo.kuna.ui.components.KunaChip
import org.noelo.kuna.ui.components.LabelledIconButton
import org.noelo.kuna.ui.components.Panel
import org.noelo.kuna.ui.components.TextPane
import org.noelo.kuna.ui.theme.LocalKunaColors

@Composable
fun WorkbenchScreen(
    state: KunaUiState,
    vm: WorkbenchViewModel,
    onBack: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    val colors = LocalKunaColors.current
    val program = state.program
    val functionAddress = state.selectedFunction
    val function = functionAddress?.let { program?.function(it) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var patchOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(colors.ground)) {
        WorkbenchTopBar(
            state = state,
            functionName = function?.name ?: state.fileName,
            onBack = onBack,
            onOpenOptions = onOpenOptions,
            onOpenSymbols = { vm.setSymbolSheet(true) },
            onOpenFunctions = { vm.setFunctionsSheet(true) },
            onEdit = { if (state.editMode) vm.cancelEdit() else vm.beginEdit() },
        )
        GoToRow(onGo = { vm.goto(it) })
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
                        modifier = Modifier.width(250.dp).fillMaxHeight(),
                    )
                    Box(Modifier.width(1.dp).fillMaxHeight().background(colors.border))
                }

                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TabStrip(tab = state.tab, onSelect = { vm.setTab(it) })
                    HorizontalDivider(color = colors.border)

                    Box(Modifier.weight(1f)) {
                        when (state.tab) {
                            WorkspaceTab.CODE -> CodeView(
                                state = state,
                                vm = vm,
                                onRename = { renameTarget = it },
                                modifier = Modifier.fillMaxSize(),
                            )

                            WorkspaceTab.ASM -> TextPane(
                                text = state.asmText,
                                modifier = Modifier.fillMaxSize(),
                                placeholder = "select a function to disassemble it",
                            )

                            WorkspaceTab.SPLIT -> Row(Modifier.fillMaxSize()) {
                                CodeView(
                                    state = state,
                                    vm = vm,
                                    onRename = { renameTarget = it },
                                    modifier = Modifier.weight(1.3f),
                                )
                                Box(Modifier.width(1.dp).fillMaxHeight().background(colors.border))
                                TextPane(
                                    text = state.asmText,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    placeholder = "no assembly for this function",
                                )
                            }

                            WorkspaceTab.BYTES -> BytesView(
                                state = state,
                                onPatch = { patchOpen = true },
                                modifier = Modifier.fillMaxSize(),
                            )

                            WorkspaceTab.STACK -> StackView(state = state, modifier = Modifier.fillMaxSize())

                            WorkspaceTab.DATA -> DataView(
                                state = state,
                                onOpen = { vm.showDataAt(it) },
                                modifier = Modifier.fillMaxSize(),
                            )

                            WorkspaceTab.VIEW -> ViewOptions(
                                state = state,
                                onToggleLineNumbers = { vm.setShowLineNumbers(it) },
                                onOpenOptions = onOpenOptions,
                            )
                        }
                    }
                    StatusStrip(
                        state = state,
                        lineCount = state.codeText.count { it == '\n' } + 1,
                        functionStats = function?.let {
                            "${it.blocks.size} blocks · ${it.gotoCount} gotos"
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
    renameTarget?.let { token ->
        RenameDialog(
            token = token,
            vm = vm,
            onDismiss = { renameTarget = null },
            onDone = { renameTarget = null },
        )
    }
    if (patchOpen) {
        PatchDialog(
            defaultOffset = state.dumpAddress,
            onDismiss = { patchOpen = false },
            onApply = { offset, hex ->
                vm.patchBytes(offset, hex)
                patchOpen = false
            },
        )
    }
}

@Composable
private fun CodeView(
    state: KunaUiState,
    vm: WorkbenchViewModel,
    onRename: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        state.editMode -> EditPane(
            text = state.editText,
            onTextChange = { vm.updateEdit(it) },
            onCancel = { vm.cancelEdit() },
            onSave = { vm.commitEdit() },
            modifier = modifier,
        )
        else -> CodePane(
            text = state.codeText,
            selectedLine = state.selectedLine,
            onLineSelected = { vm.selectLine(it) },
            onIdentifierTap = { token -> handleIdentifierTap(token, vm) },
            onIdentifierRename = onRename,
            modifier = modifier,
            showLineNumbers = state.showLineNumbers,
        )
    }
}

/** Editable C, kept locally against the function address. */
@Composable
private fun EditPane(
    text: String,
    onTextChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalKunaColors.current
    Column(modifier.background(colors.panel)) {
        Row(
            Modifier.fillMaxWidth().background(colors.panelAlt).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("editing", color = colors.warn, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("cancel", color = colors.textDim, fontSize = 12.sp) }
            TextButton(onClick = onSave) { Text("keep", color = colors.function, fontSize = 12.sp) }
        }
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier.fillMaxSize().padding(10.dp),
            textStyle = androidx.compose.ui.text.TextStyle(
                color = colors.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
        )
    }
}

@Composable
private fun GoToRow(onGo: (String) -> Unit) {
    val colors = LocalKunaColors.current
    var value by remember { mutableStateOf("") }
    Row(
        Modifier.fillMaxWidth().background(colors.panelAlt).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = colors.text,
                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
            ),
            placeholder = { Text("offset or address, e.g. 0x4010a4", fontSize = 11.sp, color = colors.textFaint) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { onGo(value) }),
        )
        TextButton(onClick = { onGo(value) }) {
            Text("go", color = colors.function, fontSize = 12.sp)
        }
    }
}

@Composable
private fun BytesView(
    state: KunaUiState,
    onPatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalKunaColors.current
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().background(colors.panelAlt).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "0x%x".format(state.dumpAddress),
                color = colors.function,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
            )
            Spacer(Modifier.weight(1f))
            if (state.patchCount > 0) {
                KunaChip("${state.patchCount} bytes patched", color = colors.warn)
                Spacer(Modifier.width(6.dp))
            }
            TextButton(onClick = onPatch) {
                Text("patch", color = colors.accent, fontSize = 12.sp)
            }
        }
        HorizontalDivider(color = colors.border)
        TextPane(
            text = state.dumpText,
            modifier = Modifier.fillMaxSize(),
            placeholder = "no bytes read yet",
        )
    }
}

@Composable
private fun StackView(state: KunaUiState, modifier: Modifier = Modifier) {
    val colors = LocalKunaColors.current
    if (state.stackRows.isEmpty()) {
        Box(modifier) {
            Text(
                "no locals recovered for this function",
                color = colors.textFaint,
                fontSize = 12.sp,
                modifier = Modifier.padding(24.dp),
            )
        }
        return
    }
    LazyColumn(modifier.background(colors.panel)) {
        items(state.stackRows) { row ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = row.name,
                        color = colors.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = row.type,
                        color = colors.type,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                    )
                }
                Text(
                    text = row.location,
                    color = colors.textFaint,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                )
                Spacer(Modifier.width(8.dp))
                KunaChip(row.kind)
            }
            HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
        }
    }
}

@Composable
private fun DataView(
    state: KunaUiState,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalKunaColors.current
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .background(colors.panelAlt).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "0x%x".format(state.dumpAddress),
                color = colors.function,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
            )
            for (address in state.dataCandidates.take(8)) {
                Box(Modifier.clickable { onOpen(address) }) {
                    KunaChip("0x%x".format(address))
                }
            }
        }
        HorizontalDivider(color = colors.border)
        TextPane(
            text = state.dumpText,
            modifier = Modifier.fillMaxSize(),
            placeholder = "pick a data address from the chips above",
        )
    }
}

@Composable
private fun ViewOptions(
    state: KunaUiState,
    onToggleLineNumbers: (Boolean) -> Unit,
    onOpenOptions: () -> Unit,
) {
    val colors = LocalKunaColors.current
    Column(Modifier.fillMaxSize().background(colors.panel).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("line numbers", color = colors.text, fontSize = 13.sp)
                Text(
                    "off gives the C pane the whole width",
                    color = colors.textFaint,
                    fontSize = 10.5.sp,
                )
            }
            Switch(checked = state.showLineNumbers, onCheckedChange = onToggleLineNumbers)
        }
        HorizontalDivider(color = colors.border, modifier = Modifier.padding(vertical = 10.dp))
        Text("engine", color = colors.textFaint, fontSize = 10.sp)
        Text(
            state.coreLabel.ifEmpty { "unknown" },
            color = colors.text,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
        )
        state.coreProblem?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = colors.warn, fontSize = 10.5.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "${state.fileName} · %.1f MiB".format(state.inputBytes / 1048576.0),
            color = colors.textDim,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
        )
        if (state.editedFunctions > 0) {
            Spacer(Modifier.height(4.dp))
            Text(
                "${state.editedFunctions} edited function(s)",
                color = colors.warn,
                fontSize = 10.5.sp,
            )
        }
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onOpenOptions) {
            Text("option catalog →", color = colors.function, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PatchDialog(
    defaultOffset: Long,
    onDismiss: () -> Unit,
    onApply: (Long, String) -> Unit,
) {
    val colors = LocalKunaColors.current
    var offset by remember { mutableStateOf(if (defaultOffset == 0L) "" else "0x%x".format(defaultOffset)) }
    var hex by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panelAlt,
        title = { Text("patch bytes", color = colors.text, fontSize = 14.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = offset,
                    onValueChange = { offset = it },
                    singleLine = true,
                    label = { Text("file offset", fontSize = 11.sp) },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = hex,
                    onValueChange = { hex = it },
                    singleLine = false,
                    label = { Text("bytes (hex)", fontSize = 11.sp) },
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "written into the working copy, then the engine runs again",
                    color = colors.textFaint,
                    fontSize = 10.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val value = offset.trim().removePrefix("0x").removePrefix("0X").toLongOrNull(16)
                if (value != null) onApply(value, hex)
            }) { Text("apply", color = colors.accent, fontWeight = FontWeight.Medium) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("cancel", color = colors.textDim) }
        },
    )
}

/** Single tap: follow a function or inspect a global. Double tap: rename. */
private fun handleIdentifierTap(token: String, vm: WorkbenchViewModel) {
    val program = vm.state.value.program ?: return
    val address = vm.resolveName(token) ?: return
    when {
        program.state.functions.containsKey(address) -> vm.selectFunction(address)
        program.image.contains(address) -> vm.showDataAt(address)
    }
}

@Composable
private fun AnalysisStrip(progress: Float, label: String) {
    val colors = LocalKunaColors.current
    Column(Modifier.fillMaxWidth().background(colors.panelAlt).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(
            text = if (label.isEmpty()) "working…" else label,
            color = colors.textDim,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
        )
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(colors.border)) {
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
    onOpenOptions: () -> Unit,
    onOpenSymbols: () -> Unit,
    onOpenFunctions: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = LocalKunaColors.current
    Row(
        Modifier.fillMaxWidth().background(colors.panel).padding(horizontal = 4.dp, vertical = 4.dp),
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
                if (state.coreLabel.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    KunaChip(state.coreLabel, color = colors.ok)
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
        LabelledIconButton(
            icon = Icons.Filled.Edit,
            label = if (state.editMode) "stop editing" else "edit this function",
            onClick = onEdit,
            tint = if (state.editMode) colors.accent else colors.textDim,
        )
        LabelledIconButton(
            icon = Icons.Filled.Tune,
            label = "view options",
            onClick = { onOpenOptions() },
        )
    }
}

@Composable
private fun TabStrip(tab: WorkspaceTab, onSelect: (WorkspaceTab) -> Unit) {
    val colors = LocalKunaColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.panel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (value in WorkspaceTab.entries) {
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
                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
            ),
            placeholder = { Text("filter", fontSize = 12.sp, color = colors.textFaint) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {}),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
            Text(
                "${filtered.size}",
                color = colors.textFaint,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
        }
        HorizontalDivider(color = colors.border)
        LazyColumn(Modifier.fillMaxSize()) {
            items(filtered, key = { it.address }) { summary ->
                val selected = summary.address == state.selectedFunction
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (selected) colors.selection else colors.panel)
                        .clickable { onSelect(summary.address) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = summary.name,
                        color = if (selected) colors.text else colors.textDim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "0x%x".format(summary.address),
                        color = colors.textFaint,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                    )
                }
                HorizontalDivider(color = colors.border.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun StatusStrip(state: KunaUiState, lineCount: Int, functionStats: String) {
    val colors = LocalKunaColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.panelAlt)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$lineCount lines",
            color = colors.textFaint,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
        )
        if (state.editedFunctions > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                "edited",
                color = colors.warn,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
        }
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
