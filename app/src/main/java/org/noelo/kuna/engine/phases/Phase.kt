package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.KunaSymbol
import org.noelo.kuna.engine.NameResolver
import org.noelo.kuna.engine.SymbolTable
import org.noelo.kuna.engine.OptionSet
import org.noelo.kuna.engine.disasm.Disassembler
import org.noelo.kuna.engine.ir.FuncIR

/**
 * Kuna's phase model, ported: ordered phases plus explicit typed access to the artifact
 * each one owns. P0 is the orthogonal knowledge/configuration plane.
 */
enum class PhaseId(
    val code: String,
    val title: String,
    val artifact: String,
    val description: String,
) {
    P0(
        "P0", "Knowledge & Configuration", "assertions + options",
        "Orthogonal plane read by every phase: symbol overrides, renames and the option set.",
    ),
    P1(
        "P1", "Image & Code Partition", "bytes, segments, symbol map",
        "Loads the container, maps segments, and decides which bytes are code.",
    ),
    P2(
        "P2", "Flow & Op-Graph Recovery", "lifted ops + CFG",
        "Decodes instructions, builds basic blocks and lifts them into the statement IR.",
    ),
    P3(
        "P3", "Definition Web", "SSA property + simplification",
        "Copy propagation, constant folding, string recovery and dead-definition removal.",
    ),
    P4(
        "P4", "Call & Prototype Model", "prototypes + calling convention",
        "Recovers argument counts, parameter registers and the return type per function.",
    ),
    P5(
        "P5", "Value & Type Facts", "type lattice",
        "Propagates value ranges and assigns scalar/pointer types from use sites.",
    ),
    P6(
        "P6", "Variable & Storage Model", "named variables",
        "Names registers, stack slots and globals; establishes the frame layout.",
    ),
    P7(
        "P7", "Region Hierarchy", "dominators + loops",
        "Computes dominators, natural loops and the region tree the structurer consumes.",
    ),
    P8(
        "P8", "Structured AST & Goto Quality", "statement tree",
        "Builds if/while/do-while structure; counts the gotos that survived.",
    ),
    P9(
        "P9", "Surface Rendering & Refinement", "text + position map",
        "Renders C-like text with a line-to-instruction map for the hover view.",
    ),
}

/** Everything a phase may read or write. One instance per analysis run. */
class ProgramState(
    val image: BinaryImage,
    val disasm: Disassembler,
    val symbols: SymbolTable,
    val options: OptionSet,
    val fileName: String,
) : NameResolver by symbols {
    val functions = LinkedHashMap<Long, FuncIR>()
    val callers = HashMap<Long, MutableSet<Long>>()
    val notes = ArrayList<String>()
    val phaseNotes = ArrayList<Pair<PhaseId, String>>()

    fun functionAt(addr: Long): FuncIR? = functions[addr]

    fun addFunction(addr: Long, name: String): FuncIR {
        val existing = functions[addr]
        if (existing != null) return existing
        val f = FuncIR(addr, name)
        functions[addr] = f
        return f
    }

    fun addCaller(callee: Long, caller: Long) {
        callers.getOrPut(callee) { LinkedHashSet() }.add(caller)
    }

    fun note(phase: PhaseId, message: String) {
        phaseNotes.add(phase to message)
    }
}

data class PhaseTiming(
    val phase: PhaseId,
    val durationMs: Long,
    val count: Int,
    val detail: String,
)

interface Phase {
    val id: PhaseId
    fun run(state: ProgramState): String
}
