package org.noelo.kuna.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.noelo.kuna.engine.KunaProgram
import org.noelo.kuna.engine.OptionSet
import org.noelo.kuna.engine.ProgramStats
import org.noelo.kuna.engine.FunctionSummary
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.loader.Loader
import org.noelo.kuna.engine.phases.PhaseId
import org.noelo.kuna.engine.phases.PhaseTiming

enum class AppScreen { HOME, WORKBENCH, PHASES, OPTIONS }

enum class WorkspaceTab(val label: String) {
    SOURCE("C"),
    ASM("ASM"),
    CFG("CFG"),
}

data class CfgBlockView(
    val id: Int,
    val start: Long,
    val end: Long,
    val successors: List<Int>,
    val lines: List<String>,
)

data class KunaUiState(
    val screen: AppScreen = AppScreen.HOME,
    val fileName: String = "",
    val analyzing: Boolean = false,
    val progress: Float = 0f,
    val progressLabel: String = "",
    val summaries: List<FunctionSummary> = emptyList(),
    val selectedFunction: Long? = null,
    val selectedLine: Int = 0,
    val tab: WorkspaceTab = WorkspaceTab.SOURCE,
    val sideBySide: Boolean = true,
    val error: String? = null,
    val stats: ProgramStats? = null,
    val timings: List<PhaseTiming> = emptyList(),
    val warnings: List<String> = emptyList(),
    val options: Map<String, String> = emptyMap(),
    val filter: String = "",
    val revision: Int = 0,
    val message: String? = null,
    val symbolSheet: Boolean = false,
    val functionsSheet: Boolean = false,
    val dataAddress: Long? = null,
    val program: KunaProgram? = null,
)

/**
 * Owns the analysed program. The engine is synchronous and CPU-bound, so analysis runs on
 * [Dispatchers.Default] and every phase reports progress back to the UI.
 */
class WorkbenchViewModel : ViewModel() {

    private val _state = MutableStateFlow(KunaUiState(options = OptionSet.defaults().snapshot()))
    val state: StateFlow<KunaUiState> = _state.asStateFlow()

    private var fileBytes: ByteArray? = null
    private var currentOptions = OptionSet.defaults()

    // The P0 knowledge plane is rebuilt with every analysis, so the UI keeps its own log of
    // user renames and replays them: renaming a function survives re-running the pipeline.
    private val functionRenames = HashMap<Long, String>()
    private val globalRenames = HashMap<Long, String>()
    private val variableRenames = HashMap<Long, HashMap<String, String>>()

    fun openBinary(fileName: String, bytes: ByteArray) {
        if (bytes.isEmpty()) {
            _state.update { it.copy(error = "the selected file is empty") }
            return
        }
        fileBytes = bytes
        analyse(fileName, bytes, currentOptions)
    }

    fun openUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val payload = withContext(Dispatchers.IO) {
                runCatching {
                    displayName(context, uri) to openBytes(context, uri)
                }.getOrNull()
            }
            val bytes = payload?.second
            if (bytes == null) {
                _state.update { it.copy(error = "could not read the selected file") }
            } else {
                openBinary(payload.first, bytes)
            }
        }
    }

    fun openSample(context: Context) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.assets.open("sample/sample.elf").use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null) {
                _state.update { it.copy(error = "bundled sample is missing (assets/sample/sample.elf)") }
            } else {
                fileBytes = bytes
                analyse("sample.elf", bytes, currentOptions)
            }
        }
    }

    fun reanalyse() {
        val bytes = fileBytes ?: return
        val name = _state.value.fileName.ifEmpty { "binary" }
        analyse(name, bytes, currentOptions)
    }

    private fun analyse(fileName: String, bytes: ByteArray, options: OptionSet) {
        _state.update {
            it.copy(
                analyzing = true,
                progress = 0f,
                progressLabel = "P1 · partitioning image",
                error = null,
                fileName = fileName,
                screen = AppScreen.WORKBENCH,
                options = options.snapshot(),
                message = null,
            )
        }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.Default) {
                runCatching {
                    val image = Loader.load(bytes, fileName)
                    val program = KunaProgram(image, fileName, options)
                    val phases = PhaseId.entries
                    program.analyze { phase, detail, _ ->
                        val index = phases.indexOf(phase)
                        _state.update {
                            it.copy(
                                progress = ((index + 1).toFloat() / phases.size).coerceIn(0f, 1f),
                                progressLabel = "${phase.code} · ${phase.title.lowercase()}",
                            )
                        }
                    }
                    program
                }
            }
            outcome.onSuccess { program ->
                applyRenames(program)
                val summaries = program.summaries()
                _state.update {
                    it.copy(
                        analyzing = false,
                        progress = 1f,
                        program = program,
                        summaries = summaries,
                        stats = program.stats(),
                        timings = program.timings(),
                        warnings = program.warnings(),
                        selectedFunction = summaries.firstOrNull()?.address,
                        selectedLine = 0,
                        tab = WorkspaceTab.SOURCE,
                        revision = it.revision + 1,
                        progressLabel = "",
                        message = "analysed ${summaries.size} functions",
                    )
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        analyzing = false,
                        error = failure.message ?: failure::class.simpleName ?: "analysis failed",
                        progressLabel = "",
                    )
                }
            }
        }
    }

    fun selectFunction(address: Long) {
        _state.update {
            it.copy(
                selectedFunction = address,
                selectedLine = 0,
                tab = if (it.tab == WorkspaceTab.SOURCE) WorkspaceTab.SOURCE else it.tab,
                revision = it.revision + 1,
            )
        }
    }

    fun selectLine(line: Int) {
        _state.update { it.copy(selectedLine = line) }
    }

    fun setTab(tab: WorkspaceTab) {
        _state.update { it.copy(tab = tab) }
    }

    fun toggleSideBySide() {
        _state.update { it.copy(sideBySide = !it.sideBySide) }
    }

    fun setScreen(screen: AppScreen) {
        _state.update { it.copy(screen = screen) }
    }

    fun setFilter(filter: String) {
        _state.update { it.copy(filter = filter) }
    }

    fun setSymbolSheet(open: Boolean) {
        _state.update { it.copy(symbolSheet = open) }
    }

    fun setFunctionsSheet(open: Boolean) {
        _state.update { it.copy(functionsSheet = open) }
    }

    fun showData(address: Long?) {
        _state.update { it.copy(dataAddress = address) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun setOption(name: String, value: String) {
        currentOptions = currentOptions.set(name, value)
        _state.update { it.copy(options = currentOptions.snapshot()) }
        reanalyse()
    }

    fun resetOptions() {
        currentOptions = OptionSet.defaults()
        _state.update { it.copy(options = currentOptions.snapshot()) }
        reanalyse()
    }

    // --- P0 knowledge plane edits --------------------------------------------------------

    fun renameFunction(address: Long, newName: String) {
        val program = _state.value.program ?: return
        program.renameFunction(address, newName)
        program.function(address)?.let { functionRenames[address] = it.name }
        refreshAfterRename("renamed to " + (program.function(address)?.name ?: newName))
    }

    fun renameVariable(key: String, newName: String) {
        val program = _state.value.program ?: return
        val address = _state.value.selectedFunction ?: return
        program.renameVariable(address, key, newName)
        program.function(address)?.variables?.get(key)?.name?.let { shown ->
            variableRenames.getOrPut(address) { HashMap() }[key] = shown
        }
        refreshAfterRename("renamed variable to $newName")
    }

    fun renameGlobal(address: Long, newName: String) {
        val program = _state.value.program ?: return
        program.renameGlobal(address, newName)
        globalRenames[address] = newName
        refreshAfterRename("renamed global to $newName")
    }

    /** Replay user renames onto a freshly analysed program so options never lose them. */
    private fun applyRenames(program: KunaProgram) {
        for ((address, name) in functionRenames) program.renameFunction(address, name)
        for ((address, name) in globalRenames) program.renameGlobal(address, name)
        for ((functionAddress, names) in variableRenames) {
            val function = program.function(functionAddress) ?: continue
            for ((key, shown) in names) {
                if (function.variables.containsKey(key)) {
                    program.renameVariable(functionAddress, key, shown)
                }
            }
        }
    }

    private fun refreshAfterRename(message: String) {
        val program = _state.value.program ?: return
        _state.update {
            it.copy(
                summaries = program.summaries(),
                revision = it.revision + 1,
                message = message,
            )
        }
    }

    /** Resolve a token in the source pane to the address it names, if any. */
    fun resolveName(name: String): Long? {
        val program = _state.value.program ?: return null
        val function = _state.value.selectedFunction?.let { program.function(it) }
        // 1. call targets by displayed name
        if (function != null) {
            for (block in function.blocks) {
                for (stmt in block.stmts) {
                    if (stmt is org.noelo.kuna.engine.ir.Stmt.CallStmt) {
                        val call = stmt.call
                        val shown = call.target?.let { program.state.symbols.function(it) } ?: call.name
                        if (shown == name && call.target != null) return call.target
                    }
                }
            }
        }
        // 2. globals by symbol name
        for (symbol in program.image.symbols) {
            val resolved = program.state.symbols.function(symbol.address)
                ?: program.state.symbols.global(symbol.address)
            if (resolved == name) return symbol.address
        }
        // 3. dat_/str_/sub_ literals
        val hex = when {
            name.startsWith("dat_") || name.startsWith("sub_") || name.startsWith("LAB_") ->
                name.substringAfter('_')
            else -> null
        }
        if (hex != null) hex.toLongOrNull(16)?.let { return it }
        return null
    }

    /** Which variable key a displayed name refers to in the current function. */
    fun variableKeyFor(name: String): Pair<Long, String>? {
        val program = _state.value.program ?: return null
        val address = _state.value.selectedFunction ?: return null
        val function = program.function(address) ?: return null
        val entry = function.variables.entries.firstOrNull { it.value.name == name } ?: return null
        return address to entry.key
    }

    fun functionAt(address: Long): FuncIR? = _state.value.program?.function(address)

    fun hexDump(address: Long, length: Int = 256): String {
        val program = _state.value.program ?: return ""
        val bytes = program.image.read(address, length) ?: return "unmapped address"
        val sb = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val rowAddress = address + i
            sb.append("%08x  ".format(rowAddress))
            val chunk = bytes.copyOfRange(i, minOf(i + 16, bytes.size))
            for (b in chunk) sb.append("%02x ".format(b.toInt() and 0xFF))
            for (k in chunk.size until 16) sb.append("   ")
            sb.append(" |")
            for (b in chunk) {
                val c = b.toInt() and 0xFF
                sb.append(if (c in 0x20..0x7E) c.toChar() else '.')
            }
            sb.append('|')
            if (i + 16 < bytes.size) sb.append('\n')
            i += 16
        }
        return sb.toString()
    }

    fun cfgBlocks(address: Long): List<CfgBlockView> {
        val program = _state.value.program ?: return emptyList()
        val function = program.function(address) ?: return emptyList()
        return function.blocks.map { block ->
            CfgBlockView(
                id = block.id,
                start = block.start,
                end = block.end,
                successors = block.successors,
                lines = block.instructions.map { "%08x  %s".format(it.addr, it.text) },
            )
        }
    }
}
