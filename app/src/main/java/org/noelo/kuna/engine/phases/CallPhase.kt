package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.ParamInfo
import org.noelo.kuna.engine.ir.RegisterEffects
import org.noelo.kuna.engine.ir.Stmt

/**
 * P4: the call and prototype model. Parameters come from the argument registers (or the
 * incoming stack slots) that are read before they are written in the entry block.
 */
class CallPhase : Phase {

    override val id = PhaseId.P4

    override fun run(state: ProgramState): String {
        val image = state.image
        val argRegs = when {
            image.arch == Arch.AARCH64 -> RegisterEffects.armArgRegs
            image.arch == Arch.X86_32 -> emptyList()
            image.format == org.noelo.kuna.engine.BinaryFormat.PE -> RegisterEffects.x86ArgRegsWin64
            else -> RegisterEffects.x86ArgRegsSysV
        }
        var params = 0
        var thunks = 0

        for (func in state.functions.values) {
            func.params.clear()
            val entry = func.entry ?: continue
            var ordered = 0
            for (reg in argRegs) {
                val used = entry.uses.contains(reg)
                if (!used) break
                func.params.add(ParamInfo(reg, "a$ordered"))
                ordered++
            }
            // Incoming stack arguments (x86-32 cdecl and AArch64 limits).
            val stackArgs = entry.uses.filter { it.startsWith("stk:") }
                .mapNotNull { key -> key.removePrefix("stk:").toLongOrNull()?.let { it to key } }
                .filter { it.first > 0 }
                .sortedBy { it.first }
            for ((_, key) in stackArgs) {
                func.params.add(ParamInfo(key, "a$ordered"))
                ordered++
            }
            func.returnType = if (hasValueReturn(func)) org.noelo.kuna.engine.ir.DType.U32 else org.noelo.kuna.engine.ir.DType.VOID
            func.callerCount = state.callers[func.address]?.size ?: 0
            params += func.params.size

            if (isThunk(func)) {
                thunks++
                func.structNote = "thunk"
            }
        }
        return "$params recovered parameters across ${state.functions.size} functions, $thunks thunks"
    }

    private fun hasValueReturn(func: org.noelo.kuna.engine.ir.FuncIR): Boolean =
        func.blocks.any { b -> b.stmts.any { it is Stmt.Return && it.value != null } }

    private fun isThunk(func: org.noelo.kuna.engine.ir.FuncIR): Boolean {
        val blocks = func.blocks
        if (blocks.size != 1) return false
        val stmts = blocks[0].stmts
        return stmts.size == 1 && stmts[0] is Stmt.Branch && !(stmts[0] as Stmt.Branch).conditional
    }

    private fun unusedExpr(e: Expr) = e
}
