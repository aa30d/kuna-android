package org.noelo.kuna.engine

import org.noelo.kuna.engine.disasm.Disassembler
import org.noelo.kuna.engine.disasm.Instruction
import org.noelo.kuna.engine.emit.Printer
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.phases.PhaseId
import org.noelo.kuna.engine.phases.PhaseTiming
import org.noelo.kuna.engine.phases.ProgramState

data class FunctionSummary(
    val address: Long,
    val name: String,
    val blocks: Int,
    val instructions: Int,
    val gotos: Int,
    val loops: Int,
    val callers: Int,
    val isThunk: Boolean,
) {
    val quality: Int get() = gotos
}

data class ProgramStats(
    val format: BinaryFormat,
    val arch: Arch,
    val entry: Long,
    val functions: Int,
    val instructions: Int,
    val gotos: Int,
    val loops: Int,
    val segments: Int,
    val symbols: Int,
    val strings: Int,
    val totalMs: Long,
    val timings: List<PhaseTiming>,
)

/**
 * Public engine facade used by the app: analyse once, then query, rename and re-render.
 * All heavy work is synchronous; the ViewModel calls it off the main thread.
 */
class KunaProgram(
    val image: BinaryImage,
    val fileName: String,
    val options: OptionSet = OptionSet.defaults(),
) {

    val state: ProgramState = Pipeline.newState(image, options, fileName)
    private var analysisResult: AnalysisResult? = null
    private val stringCount: Int by lazy { countStrings() }

    fun analyze(onPhase: (PhaseId, String, Long) -> Unit = { _, _, _ -> }): AnalysisResult {
        val result = Pipeline(state).run(onPhase)
        analysisResult = result
        return result
    }

    fun timings(): List<PhaseTiming> = analysisResult?.timings ?: emptyList()

    fun functionCount(): Int = state.functions.size

    fun summaries(): List<FunctionSummary> = state.functions.values.map { f ->
        FunctionSummary(
            address = f.address,
            name = f.name,
            blocks = f.blocks.size,
            instructions = f.instructionCount,
            gotos = f.gotoCount,
            loops = f.loopCount,
            callers = f.callerCount,
            isThunk = f.structNote == "thunk",
        )
    }.sortedBy { it.address }

    fun function(address: Long): FuncIR? = state.functionAt(address)

    fun text(address: Long): String = state.functionAt(address)?.text ?: ""

    fun signature(address: Long): String = state.functionAt(address)?.signature ?: ""

    fun lineAddresses(address: Long): List<Long> = state.functionAt(address)?.lineMap ?: emptyList()

    /** All decoded instructions of a function, in address order. */
    fun disassembly(address: Long): List<Instruction> {
        val func = state.functionAt(address) ?: return emptyList()
        val out = ArrayList<Instruction>(func.instructionCount)
        for (block in func.blocks) out.addAll(block.instructions)
        out.sortBy { it.addr }
        return out
    }

    /** The instructions a given source line becomes: the mapped instruction plus its block. */
    fun asmForLine(address: Long, lineIndex: Int): List<Instruction> {
        val func = state.functionAt(address) ?: return emptyList()
        val mapped = func.lineMap.getOrNull(lineIndex) ?: return disassembly(address).take(8)
        if (mapped == 0L) return disassembly(address).take(8)
        val block = func.blocks.firstOrNull { mapped >= it.start && mapped < it.end + 16 } ?: return emptyList()
        return block.instructions.filter { it.addr >= mapped - 24 && it.addr <= mapped + 24 }.ifEmpty {
            block.instructions
        }
    }

    fun instructionsAt(address: Long, count: Int = 32): List<Instruction> =
        Disassembler(image).decodeRange(address, count)

    // --- P0: knowledge plane (renames) ------------------------------------------------------

    fun renameFunction(address: Long, newName: String) {
        val clean = SymbolTable.sanitize(newName)
        if (clean.isBlank()) return
        state.symbols.rename(address, clean)
        state.functionAt(address)?.let { it.name = clean }
        val callers = state.callers[address] ?: emptySet()
        for (caller in callers) state.functionAt(caller)?.let { reRender(it) }
        state.functionAt(address)?.let { reRender(it) }
    }

    fun renameVariable(functionAddress: Long, key: String, newName: String) {
        val func = state.functionAt(functionAddress) ?: return
        val clean = SymbolTable.sanitize(newName)
        if (clean.isBlank()) return
        func.variables[key]?.name = clean
        reRender(func)
    }

    fun renameGlobal(address: Long, newName: String) {
        val clean = SymbolTable.sanitize(newName)
        if (clean.isBlank()) return
        state.symbols.rename(address, clean)
        for (func in state.functions.values) reRender(func)
    }

    fun undoRename(address: Long) {
        state.symbols.undoRename(address)
        for (func in state.functions.values) reRender(func)
        state.functionAt(address)?.let { func ->
            func.name = state.symbols.function(address) ?: "sub_%x".format(address)
            reRender(func)
        }
    }

    private fun reRender(func: FuncIR) {
        val (text, map) = Printer(func, state.symbols, state.options).print()
        func.text = text
        func.lineMap = map
        func.signature = Printer(func, state.symbols, state.options).signatureLine()
    }

    // --- queries -----------------------------------------------------------------------------

    fun symbolList(kind: SymbolKind? = null): List<KunaSymbol> =
        image.symbols.filter { kind == null || it.kind == kind }.sortedBy { it.address }

    /** Everything that can be navigated to from the workbench. */
    fun navigationTargets(): Map<Long, String> {
        val out = LinkedHashMap<Long, String>()
        for (s in image.symbols) {
            if (s.address == 0L) continue
            if (out.containsKey(s.address)) continue
            out[s.address] = state.symbols.function(s.address) ?: state.symbols.global(s.address) ?: s.name
        }
        for (f in state.functions.values) out[f.address] = f.name
        return out
    }

    fun stats(): ProgramStats = ProgramStats(
        format = image.format,
        arch = image.arch,
        entry = image.entry,
        functions = state.functions.size,
        instructions = state.functions.values.sumOf { it.instructionCount },
        gotos = state.functions.values.sumOf { it.gotoCount },
        loops = state.functions.values.sumOf { it.loopCount },
        segments = image.segments.size,
        symbols = image.symbols.size,
        strings = stringCount,
        totalMs = analysisResult?.totalMs ?: 0,
        timings = timings(),
    )

    fun warnings(): List<String> = image.warnings + state.notes

    private fun countStrings(): Int {
        var n = 0
        for (segment in image.segments) {
            if (segment.executable) continue
            var i = 0
            val bytes = segment.bytes
            while (i < bytes.size - 3) {
                if (bytes[i] == 0.toByte() && (bytes[i + 1].toInt() and 0xFF) in 0x20..0x7E) {
                    var j = i + 1
                    while (j < bytes.size && (bytes[j].toInt() and 0xFF) in 0x20..0x7E) j++
                    if (j < bytes.size && bytes[j] == 0.toByte() && j - i >= 5) {
                        n++
                        i = j
                        continue
                    }
                }
                i++
            }
        }
        return n
    }
}
