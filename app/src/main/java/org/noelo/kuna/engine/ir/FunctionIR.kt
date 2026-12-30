package org.noelo.kuna.engine.ir

import org.noelo.kuna.engine.disasm.Instruction

/** One basic block: instructions, successors/predecessors, and the lifted statements. */
class BasicBlock(val id: Int, val start: Long) {
    val instructions = ArrayList<Instruction>()
    var end: Long = start

    val stmts = ArrayList<Stmt>()

    val successors = ArrayList<Int>()
    val predecessors = ArrayList<Int>()

    var liveIn: Set<String> = emptySet()
    var liveOut: Set<String> = emptySet()
    val uses = LinkedHashSet<String>()
    val defs = LinkedHashSet<String>()

    /** Structured-AST bookkeeping filled in by P7/P8. */
    var attributes: Int = 0

    val terminator: Instruction? get() = instructions.lastOrNull()

    fun addSuccessor(id: Int) {
        if (!successors.contains(id)) successors.add(id)
    }

    override fun toString(): String = "block$id@0x%x".format(start)
}

data class ParamInfo(val key: String, var name: String, var type: DType = DType.UNKNOWN)

data class VarInfo(
    val key: String,
    var name: String,
    var type: DType = DType.UNKNOWN,
    var kind: VarKind = VarKind.REGISTER,
    val offset: Long = 0,
    var usedAsPointer: Boolean = false,
    var usedAsBool: Boolean = false,
)

/** A diagnostic produced by a phase — surfaced in the workbench's phase panel. */
data class PhaseNote(val phase: String, val addr: Long, val message: String)

/**
 * The per-function artifact every phase mutates: blocks + statements + the variable table
 * that P6 fills in and P9 prints.
 */
class FuncIR(val address: Long, var name: String) {

    val blocks = ArrayList<BasicBlock>()
    private val byAddress = HashMap<Long, Int>()

    val variables = LinkedHashMap<String, VarInfo>()
    val params = ArrayList<ParamInfo>()
    val notes = ArrayList<PhaseNote>()

    var returnType: DType = DType.VOID
    var storage: String? = null
    var instructionCount: Int = 0
    var unsupportedCount: Int = 0
    var gotoCount: Int = 0
    var loopCount: Int = 0
    var callerCount: Int = 0
    var structNote: String? = null

    // P7 artifacts
    var dominators: IntArray = IntArray(0)
    var loops: Map<Int, Set<Int>> = emptyMap()
    var loopHeaders: Set<Int> = emptySet()

    // P8/P9 artifacts
    var ast: org.noelo.kuna.engine.ast.Node? = null
    var text: String = ""
    var signature: String = ""
    var signatureAddress: Long = 0
    var lineMap: List<Long> = emptyList()
    var statementCount: Int = 0
    var asmLineCount: Int = 0
    var phaseTimes: Map<String, Long> = emptyMap()

    fun addBlock(block: BasicBlock): BasicBlock {
        blocks.add(block)
        byAddress[block.start] = block.id
        return block
    }

    fun blockAt(addr: Long): BasicBlock? = byAddress[addr]?.let { blocks.getOrNull(it) }

    fun blockIdAt(addr: Long): Int? = byAddress[addr]

    val entry: BasicBlock? get() = blocks.firstOrNull()

    fun variable(key: String, size: Int, kind: VarKind, offset: Long = 0): VarInfo =
        variables.getOrPut(key) { VarInfo(key = key, name = key, type = if (size == 8) DType.U64 else DType.U32, kind = kind, offset = offset) }

    /** All statement addresses in order, for the line↔assembly map. */
    fun statementAddresses(): List<Long> {
        val out = ArrayList<Long>()
        for (b in blocks) for (s in b.stmts) out.add(s.addr)
        return out
    }
}
