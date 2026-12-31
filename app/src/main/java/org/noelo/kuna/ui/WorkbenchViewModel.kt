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
import org.noelo.kuna.engine.FunctionSummary
import org.noelo.kuna.engine.KunaProgram
import org.noelo.kuna.engine.OptionSet
import org.noelo.kuna.engine.ProgramStats
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.loader.Loader
import org.noelo.kuna.engine.native.NativeCore
import org.noelo.kuna.engine.native.NativeSession
import org.noelo.kuna.engine.native.stageInput
import org.noelo.kuna.engine.phases.PhaseId
import org.noelo.kuna.engine.phases.PhaseTiming
import java.io.File

enum class AppScreen { HOME, WORKBENCH, OPTIONS }

/** The workbench views, the same set decompile.run offers. */
enum class WorkspaceTab(val label: String) {
    CODE("Code"),
    ASM("Assembly"),
    SPLIT("Side by side"),
    BYTES("Bytes"),
    STACK("Stack"),
    DATA("Data"),
    VIEW("View options"),
}

/** One row of the stack view: a recovered local or parameter. */
data class StackRow(
    val name: String,
    val type: String,
    val location: String,
    val kind: String,
)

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
    val tab: WorkspaceTab = WorkspaceTab.CODE,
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
    /** The C text of the selected function, from whichever engine produced it. */
    val codeText: String = "",
    /** "rust v1.1025" when the native core is driving, "kotlin fallback" otherwise. */
    val coreLabel: String = "",
    /** Why the native core cannot run here, when it cannot. */
    val coreProblem: String? = null,
    val inputBytes: Long = 0L,
    /** Raw text of the assembly view (native core) or the rendered listing (kotlin engine). */
    val asmText: String = "",
    /** Hexdump text of the byte / data view. */
    val dumpText: String = "",
    /** What the dump is anchored at, so the header can say it. */
    val dumpAddress: Long = 0L,
    val stackRows: List<StackRow> = emptyList(),
    /** Addresses that appear as literals in the current C, offered as data shortcuts. */
    val dataCandidates: List<Long> = emptyList(),
    val editMode: Boolean = false,
    val editText: String = "",
    /** Functions whose C the user changed locally, keyed by address. */
    val editedFunctions: Int = 0,
    val showLineNumbers: Boolean = true,
    val patchCount: Int = 0,
)

/**
 * Owns the analysed program.
 *
 * Two engines sit behind the workbench. The Rust core (Noelo-Lab/kuna's own build, shipped in
 * the APK) is preferred: it analyses from disk and streams one function at a time, so a 60 MB
 * input never enters the JVM heap. The Kotlin engine stays as the fallback on ABIs the core is
 * not packaged for.
 */
class WorkbenchViewModel : ViewModel() {

    private val _state = MutableStateFlow(KunaUiState(options = OptionSet.defaults().snapshot()))
    val state: StateFlow<KunaUiState> = _state.asStateFlow()

    private var staged: File? = null
    private var fileName: String = ""
    private var kotlinBytes: ByteArray? = null
    private var nativeSession: NativeSession? = null
    private var currentOptions = OptionSet.defaults()
    private var appContext: Context? = null
    private val edits = HashMap<Long, String>()

    // The P0 knowledge plane is rebuilt with every analysis, so the UI keeps its own log of
    // user renames and replays them: renaming a function survives re-running the pipeline.
    private val functionRenames = HashMap<Long, String>()
    private val globalRenames = HashMap<Long, String>()
    private val variableRenames = HashMap<Long, HashMap<String, String>>()

    private class Staged(val file: File, val name: String, val bytes: Long)

    fun openUri(context: Context, uri: Uri) {
        appContext = context.applicationContext
        _state.update {
            it.copy(
                analyzing = true,
                progress = 0f,
                progressLabel = "reading file",
                error = null,
                screen = AppScreen.WORKBENCH,
                message = null,
                codeText = "",
            )
        }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val name = displayName(context, uri)
                    val target = File(File(context.cacheDir, "input"), safeName(name))
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error("the document could not be opened")
                    // Streamed in 128 KiB chunks: the file never becomes a ByteArray here.
                    Staged(target, name, stageInput(stream, target))
                }
            }
            outcome.onSuccess { openStaged(context, it) }
                .onFailure { failure ->
                    _state.update {
                        it.copy(
                            analyzing = false,
                            progressLabel = "",
                            error = failure.message ?: "could not read the selected file",
                        )
                    }
                }
        }
    }

    fun openSample(context: Context) {
        appContext = context.applicationContext
        _state.update {
            it.copy(
                analyzing = true,
                progress = 0f,
                progressLabel = "reading sample",
                error = null,
                screen = AppScreen.WORKBENCH,
                message = null,
                codeText = "",
            )
        }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val target = File(File(context.cacheDir, "input"), "sample.elf")
                    val stream = context.assets.open("sample/sample.elf")
                    Staged(target, "sample.elf", stageInput(stream, target))
                }
            }
            outcome.onSuccess { openStaged(context, it) }
                .onFailure { failure ->
                    _state.update {
                        it.copy(
                            analyzing = false,
                            progressLabel = "",
                            error = failure.message ?: "the bundled sample is missing (assets/sample/sample.elf)",
                        )
                    }
                }
        }
    }

    private fun openStaged(context: Context, input: Staged) {
        nativeSession?.close()
        nativeSession = null
        kotlinBytes = null
        staged = input.file
        fileName = input.name
        _state.update {
            it.copy(
                fileName = input.name,
                inputBytes = input.bytes,
                summaries = emptyList(),
                program = null,
                stats = null,
                timings = emptyList(),
                warnings = emptyList(),
                selectedFunction = null,
                codeText = "",
            )
        }
        viewModelScope.launch {
            // Probing the core starts a process (`kuna --version`), so it never runs on the
            // main thread; the result is cached for the life of the process.
            val core = withContext(Dispatchers.IO) { NativeCore.status(context) }
            _state.update { it.copy(coreLabel = core.label, coreProblem = core.problem) }
            when {
                core.available -> analyseNative(context, core, input)
                input.bytes > KOTLIN_HEAP_LIMIT -> _state.update {
                    it.copy(
                        analyzing = false,
                        progressLabel = "",
                        error = tooBigForKotlin(input.bytes, core.problem),
                    )
                }
                else -> analyseKotlin(context, input)
            }
        }
    }

    private fun tooBigForKotlin(bytes: Long, problem: String?): String =
        "this file is %.1f MiB. The kotlin engine holds the whole program in memory and runs "
            .format(bytes / 1048576.0) +
            "out of heap at that size, so it needs the rust core: ${problem ?: "the rust core is unavailable"}."

    // --- Rust core ---------------------------------------------------------------------

    private fun analyseNative(context: Context, core: NativeCore.Status, input: Staged) {
        val binary = core.binary ?: return
        _state.update {
            it.copy(
                analyzing = true,
                progress = 0.15f,
                progressLabel = "rust core · analysing ${input.name}",
            )
        }
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val workspace = File(context.cacheDir, "rust")
                    val session = NativeSession(binary, workspace, input.file, core.version)
                    session to session.listing()
                }
            }
            outcome.onSuccess { pair ->
                val (session, entries) = pair
                nativeSession = session
                val summaries = entries.map { entry ->
                    FunctionSummary(
                        address = entry.address,
                        name = entry.name,
                        blocks = 0,
                        instructions = 0,
                        gotos = 0,
                        loops = 0,
                        callers = 0,
                        isThunk = false,
                    )
                }
                val first = summaries.firstOrNull()?.address
                _state.update {
                    it.copy(
                        analyzing = false,
                        progress = 1f,
                        progressLabel = "",
                        summaries = summaries,
                        program = null,
                        stats = null,
                        timings = emptyList(),
                        warnings = emptyList(),
                        selectedFunction = first,
                        selectedLine = 0,
                        tab = WorkspaceTab.CODE,
                        revision = it.revision + 1,
                        codeText = if (first == null) "/* no functions recovered */" else "",
                        message = "${summaries.size} functions · rust core · " +
                            "${System.currentTimeMillis() - started} ms",
                    )
                }
                first?.let { loadNativeCode(it) }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        analyzing = false,
                        progressLabel = "",
                        error = failure.message ?: failure::class.java.simpleName ?: "the rust core failed",
                    )
                }
            }
        }
    }

    private fun loadNativeCode(address: Long) {
        val session = nativeSession ?: return
        // The core re-analyses the file per call, so a big binary takes a while: say so instead
        // of leaving an empty pane.
        _state.update {
            it.copy(
                analyzing = true,
                progressLabel = "rust core · decompiling 0x%x".format(address),
            )
        }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { runCatching { session.decompile(address) } }
            outcome.onSuccess { text ->
                _state.update {
                    if (it.selectedFunction != address) it
                    else it.copy(
                        codeText = text,
                        dataCandidates = candidatesOf(text),
                        analyzing = false,
                        progressLabel = "",
                        revision = it.revision + 1,
                    )
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        codeText = "/* ${failure.message ?: "the rust core failed"} */",
                        analyzing = false,
                        progressLabel = "",
                        error = failure.message,
                    )
                }
            }
        }
    }

    // --- Kotlin engine -----------------------------------------------------------------

    private fun analyseKotlin(context: Context, input: Staged) {
        _state.update {
            it.copy(
                analyzing = true,
                progress = 0f,
                progressLabel = "kotlin engine · partitioning image",
            )
        }
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { input.file.readBytes() }.getOrNull()
            }
            if (bytes == null) {
                _state.update {
                    it.copy(analyzing = false, progressLabel = "", error = "could not read the staged file")
                }
                return@launch
            }
            kotlinBytes = bytes
            val outcome = withContext(Dispatchers.Default) {
                runCatching {
                    val image = Loader.load(bytes, input.name)
                    val program = KunaProgram(image, input.name, currentOptions)
                    val phases = PhaseId.entries
                    program.analyze { phase, _, _ ->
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
                val first = summaries.firstOrNull()?.address
                _state.update {
                    it.copy(
                        analyzing = false,
                        progress = 1f,
                        program = program,
                        summaries = summaries,
                        stats = program.stats(),
                        timings = program.timings(),
                        warnings = program.warnings(),
                        selectedFunction = first,
                        selectedLine = 0,
                        tab = WorkspaceTab.CODE,
                        revision = it.revision + 1,
                        progressLabel = "",
                        codeText = first?.let { address -> program.text(address) } ?: "",
                        dataCandidates = candidatesOf(first?.let { address -> program.text(address) } ?: ""),
                        message = "kotlin engine · ${summaries.size} functions",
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

    /**
     * Re-run whichever engine produced the current view. The options screen calls this after a
     * toggle, so the context is the one captured when the file was opened.
     */
    fun reanalyse() {
        val context = appContext ?: return
        val input = staged ?: return
        viewModelScope.launch {
            val core = withContext(Dispatchers.IO) { NativeCore.status(context) }
            if (core.available) {
                analyseNative(context, core, Staged(input, fileName, _state.value.inputBytes))
            } else if (kotlinBytes != null) {
                analyseKotlin(context, Staged(input, fileName, _state.value.inputBytes))
            }
        }
    }

    /** Resolve which engine drives this device, so the home screen can say so up front. */
    fun probeCore(context: Context) {
        appContext = context.applicationContext
        if (_state.value.coreLabel.isNotEmpty()) return
        viewModelScope.launch {
            val core = withContext(Dispatchers.IO) { NativeCore.status(context) }
            _state.update { it.copy(coreLabel = core.label, coreProblem = core.problem) }
        }
    }

    fun selectFunction(address: Long) {
        val program = _state.value.program
        val edited = edits[address]
        _state.update {
            it.copy(
                selectedFunction = address,
                selectedLine = 0,
                revision = it.revision + 1,
                asmText = "",
                dumpText = "",
                dumpAddress = 0L,
                stackRows = emptyList(),
                editMode = false,
                editText = "",
                codeText = edited ?: program?.text(address) ?: "",
                dataCandidates = candidatesOf(edited ?: program?.text(address) ?: ""),
            )
        }
        if (edited == null && program == null) loadNativeCode(address)
        loadTab(_state.value.tab)
    }

    fun selectLine(line: Int) {
        _state.update { it.copy(selectedLine = line) }
    }

    fun setTab(tab: WorkspaceTab) {
        _state.update { it.copy(tab = tab) }
        loadTab(tab)
    }

    fun setShowLineNumbers(on: Boolean) {
        _state.update { it.copy(showLineNumbers = on) }
    }

    /** Fetch whatever the freshly selected view needs, once. */
    private fun loadTab(tab: WorkspaceTab) {
        val address = _state.value.selectedFunction ?: return
        when (tab) {
            WorkspaceTab.ASM, WorkspaceTab.SPLIT -> loadAsm(address)
            WorkspaceTab.BYTES -> loadDump(address, isCode = true)
            WorkspaceTab.STACK -> loadStack(address)
            WorkspaceTab.DATA -> loadDump(_state.value.dumpAddress.takeIf { it != 0L } ?: defaultDataAddress(), isCode = false)
            WorkspaceTab.CODE, WorkspaceTab.VIEW -> Unit
        }
    }

    // --- side views ---------------------------------------------------------------------

    private fun loadAsm(address: Long) {
        val session = nativeSession
        if (session == null) {
            _state.update {
                it.copy(
                    asmText = kotlinAsm(address),
                    dumpAddress = address,
                )
            }
            return
        }
        _state.update { it.copy(analyzing = true, progressLabel = "rust core · disassembling 0x%x".format(address)) }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { runCatching { session.disassemble(address) } }
            outcome.onSuccess { text ->
                _state.update {
                    it.copy(
                        asmText = text,
                        dumpAddress = address,
                        analyzing = false,
                        progressLabel = "",
                    )
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        asmText = "/* ${failure.message ?: "the rust core failed"} */",
                        analyzing = false,
                        progressLabel = "",
                        error = failure.message,
                    )
                }
            }
        }
    }

    private fun loadDump(address: Long, isCode: Boolean) {
        val session = nativeSession
        if (session == null) {
            _state.update { it.copy(dumpText = hexDump(address, 512), dumpAddress = address) }
            return
        }
        _state.update { it.copy(analyzing = true, progressLabel = "rust core · reading 0x%x".format(address)) }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { session.read(address, if (isCode) 512 else 768) }
            }
            outcome.onSuccess { text ->
                _state.update {
                    it.copy(
                        dumpText = text,
                        dumpAddress = address,
                        analyzing = false,
                        progressLabel = "",
                    )
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        dumpText = failure.message ?: "the rust core failed",
                        analyzing = false,
                        progressLabel = "",
                        error = failure.message,
                    )
                }
            }
        }
    }

    private fun loadStack(address: Long) {
        val session = nativeSession
        if (session == null) {
            _state.update { it.copy(stackRows = kotlinStack(address)) }
            return
        }
        _state.update { it.copy(analyzing = true, progressLabel = "rust core · recovering variables") }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    session.variables(address).map { entry ->
                        StackRow(entry.name, entry.type, entry.location, entry.kind)
                    }
                }
            }
            outcome.onSuccess { rows ->
                _state.update {
                    it.copy(stackRows = rows, analyzing = false, progressLabel = "")
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(
                        stackRows = emptyList(),
                        analyzing = false,
                        progressLabel = "",
                        error = failure.message,
                    )
                }
            }
        }
    }

    /** Addresses that appear as literals in the C, offered as shortcuts in the data view. */
    private fun candidatesOf(text: String): List<Long> =
        Regex("0x[0-9a-fA-F]{3,}").findAll(text)
            .mapNotNull { it.value.removePrefix("0x").toLongOrNull(16) }
            .filter { it > 0x100 && it < 0x7fffffffffff }
            .distinct()
            .take(12)
            .toList()

    private fun kotlinAsm(address: Long): String {
        val program = _state.value.program ?: return ""
        val lines = program.disassembly(address)
        if (lines.isEmpty()) return ""
        val builder = StringBuilder()
        for (insn in lines) {
            builder.append("%08x  ".format(insn.addr))
            builder.append(insn.hexBytes().padEnd(26))
            builder.append(insn.text)
            builder.append('\n')
        }
        return builder.toString()
    }

    private fun kotlinStack(address: Long): List<StackRow> {
        val function = _state.value.program?.function(address) ?: return emptyList()
        return function.variables.values.map { variable ->
            StackRow(
                name = variable.name,
                type = variable.type.cName,
                location = when (variable.kind) {
                    org.noelo.kuna.engine.ir.VarKind.STACK -> "rsp+0x%x".format(variable.offset)
                    org.noelo.kuna.engine.ir.VarKind.REGISTER -> variable.key
                    else -> variable.kind.name.lowercase()
                },
                kind = variable.kind.name.lowercase(),
            )
        }
    }

    /** Where the data view opens when no address has been picked yet. */
    private fun defaultDataAddress(): Long {
        val program = _state.value.program
        if (program != null) {
            val first = program.image.segments.firstOrNull { !it.executable && it.bytes.isNotEmpty() }
                ?: program.image.segments.firstOrNull()
            if (first != null) return first.vaddr
        }
        return _state.value.selectedFunction ?: 0L
    }

    fun showDataAt(address: Long) {
        _state.update { it.copy(dumpAddress = address, tab = WorkspaceTab.DATA) }
        loadDump(address, isCode = false)
    }

    // --- editing ------------------------------------------------------------------------

    fun beginEdit() {
        _state.update { it.copy(editMode = true, editText = it.codeText) }
    }

    fun cancelEdit() {
        _state.update { it.copy(editMode = false, editText = "") }
    }

    fun updateEdit(text: String) {
        _state.update { it.copy(editText = text) }
    }

    /**
     * Keep the user's version of a function. The engine is not re-run from edited C — the core
     * has no such input surface — so the edit is held here, survives re-analysis, and is what
     * the code pane shows from now on.
     */
    fun commitEdit() {
        val address = _state.value.selectedFunction ?: return
        val text = _state.value.editText
        if (text.isBlank()) {
            cancelEdit()
            return
        }
        edits[address] = text
        _state.update {
            it.copy(
                codeText = text,
                editMode = false,
                editText = "",
                editedFunctions = edits.size,
                message = "edit kept locally · 0x%x".format(address),
                revision = it.revision + 1,
            )
        }
    }

    fun revertEdit() {
        val address = _state.value.selectedFunction ?: return
        edits.remove(address)
        _state.update {
            it.copy(
                editMode = false,
                editText = "",
                editedFunctions = edits.size,
                codeText = "",
                revision = it.revision + 1,
                message = "edit reverted",
            )
        }
        if (_state.value.program != null) {
            val program = _state.value.program!!
            _state.update { it.copy(codeText = program.text(address)) }
        } else {
            loadNativeCode(address)
        }
    }

    /**
     * Patch bytes at a *file offset* in the staged copy and re-analyse it. This is how an
     * offset the user already knows becomes something the engine sees.
     */
    fun patchBytes(offset: Long, hex: String) {
        val file = staged ?: return
        val bytes = parseHex(hex)
        if (bytes == null || bytes.isEmpty()) {
            _state.update { it.copy(error = "that is not a hex byte string") }
            return
        }
        val context = appContext ?: return
        viewModelScope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    java.io.RandomAccessFile(file, "rw").use { handle ->
                        if (offset < 0 || offset >= handle.length()) {
                            error("offset 0x%x is outside the file (0x%x bytes)".format(offset, handle.length()))
                        }
                        handle.seek(offset)
                        handle.write(bytes)
                    }
                }
            }
            written.onSuccess {
                _state.update { state ->
                    state.copy(
                        patchCount = state.patchCount + bytes.size,
                        message = "patched ${bytes.size} bytes at file offset 0x%x".format(offset),
                    )
                }
                // The engine has to see the new bytes.
                if (nativeSession != null || kotlinBytes != null) reanalyse()
            }.onFailure { failure ->
                _state.update { it.copy(error = failure.message ?: "the patch could not be written") }
            }
        }
    }

    private fun parseHex(text: String): ByteArray? {
        val cleaned = text.filter { !it.isWhitespace() && it != ',' && it != ':' && it != 'x' }
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        val out = ByteArray(cleaned.length / 2)
        for (i in out.indices) {
            val value = cleaned.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            out[i] = value.toByte()
        }
        return out
    }

    /** Jump to an address typed as hex or decimal; picks the function that contains it. */
    fun goto(text: String) {
        val trimmed = text.trim().removePrefix("0x").removePrefix("0X")
        val value = trimmed.toLongOrNull(16) ?: return
        val match = _state.value.summaries.lastOrNull { it.address <= value }
            ?: _state.value.summaries.firstOrNull()
        if (match != null) {
            selectFunction(match.address)
        } else {
            showDataAt(value)
        }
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

    fun setMessage(text: String) {
        _state.update { it.copy(message = text) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    fun setOption(name: String, value: String) {
        currentOptions = currentOptions.set(name, value)
        _state.update { it.copy(options = currentOptions.snapshot()) }
        // Options only steer the Kotlin engine; the rust core reads its own CLI defaults.
        if (kotlinBytes != null) reanalyse() else _state.update {
            it.copy(message = if (nativeSession != null) "the rust core ignores kotlin options" else null)
        }
    }

    fun resetOptions() {
        currentOptions = OptionSet.defaults()
        _state.update { it.copy(options = currentOptions.snapshot()) }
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
                codeText = it.selectedFunction?.let { address -> program.text(address) } ?: it.codeText,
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
        val program = _state.value.program ?: return "readable only with the kotlin engine loaded"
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

    /** Keep a returned token: the tap targets in the source pane ask this for a name. */
    fun nameAt(address: Long): String? =
        _state.value.program?.state?.symbols?.function(address)

    override fun onCleared() {
        nativeSession?.close()
        nativeSession = null
        super.onCleared()
    }

    private companion object {
        /** Beyond this the Kotlin engine would exhaust the heap, so only the core can open it. */
        const val KOTLIN_HEAP_LIMIT = 24L * 1024 * 1024
    }
}

private fun safeName(name: String): String {
    val cleaned = name.map { if (it.isLetterOrDigit() || it in "._-") it else '_' }.joinToString("")
    val trimmed = cleaned.trimStart('.', '_')
    return if (trimmed.isEmpty()) "input.bin" else trimmed.take(96)
}
