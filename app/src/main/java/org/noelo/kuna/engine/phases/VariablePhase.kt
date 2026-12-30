package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.ExprUtil
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.ir.Stmt
import org.noelo.kuna.engine.ir.VarInfo
import org.noelo.kuna.engine.ir.VarKind

/**
 * P6: variable and storage model. Every register and stack slot becomes an entry in the
 * variable table; names follow Kuna's web output (`a0`, `a1`, … for parameters, `v1`,
 * `v2`, … for locals), assigned in first-use order.
 */
class VariablePhase : Phase {

    override val id = PhaseId.P6

    override fun run(state: ProgramState): String {
        var named = 0
        for (func in state.functions.values) {
            named += nameFunction(func)
        }
        return "$named variables named"
    }

    private fun nameFunction(func: FuncIR): Int {
        val params = func.params.associate { it.key to it.name }
        for ((key, name) in params) {
            regex(func.variables[key], key, name)
        }
        foldParameterSpills(func, params)
        // Local variables in first-use order.
        var next = 1
        val order = firstUseOrder(func)
        for (key in order) {
            if (params.containsKey(key)) continue
            val info = func.variables[key] ?: continue
            if (info.name != info.key && info.name.isNotEmpty()) continue
            if (info.kind == VarKind.GLOBAL) continue
            info.name = "v${next}"
            next++
        }
        // Anything still unnamed gets a stable fallback.
        for (info in func.variables.values) {
            if (info.name == info.key) info.name = sanitizeKey(info)
        }
        func.asmLineCount = func.instructionCount
        return func.variables.size
    }

    /**
     * A parameter that the prologue homes into the frame (`mov [rbp-0x18], rdi`) is the same
     * variable twice: alias the slot to the parameter name and drop the copy, so the output
     * reads `a0` instead of `v1 = a0;` at every use.
     */
    private fun foldParameterSpills(func: FuncIR, params: Map<String, String>) {
        if (params.isEmpty()) return
        val entry = func.blocks.firstOrNull() ?: return
        val dropped = ArrayList<Stmt>()
        for (stmt in entry.stmts) {
            val assign = stmt as? Stmt.Assign ?: continue
            val dst = assign.dst as? Expr.VarRef ?: continue
            if (dst.kind != VarKind.STACK) continue
            val src = assign.src as? Expr.VarRef ?: continue
            val paramName = params[src.key] ?: continue
            val info = func.variables[dst.key] ?: continue
            info.name = paramName
            info.kind = VarKind.PARAM
            func.variables[src.key]?.let { info.type = it.type }
            dropped.add(assign)
        }
        if (dropped.isEmpty()) return
        val remaining = ArrayList<Stmt>(entry.stmts.size)
        for (stmt in entry.stmts) if (!dropped.contains(stmt)) remaining.add(stmt)
        entry.stmts.clear()
        entry.stmts.addAll(remaining)
    }

    private fun firstUseOrder(func: FuncIR): List<String> {
        val seen = LinkedHashSet<String>()
        for (block in func.blocks) {
            for (stmt in block.stmts) {
                when (stmt) {
                    is Stmt.Assign -> {
                        collect(stmt.src, seen)
                        if (stmt.dst is Expr.VarRef) seen.add((stmt.dst as Expr.VarRef).key)
                    }
                    is Stmt.Store -> {
                        collect(stmt.ptr, seen)
                        collect(stmt.value, seen)
                    }
                    is Stmt.CallStmt -> stmt.call.args.forEach { collect(it, seen) }
                    is Stmt.Branch -> collect(stmt.condition, seen)
                    is Stmt.Return -> collect(stmt.value, seen)
                    is Stmt.Unsupported -> Unit
                }
            }
        }
        return seen.toList()
    }

    private fun collect(expr: Expr?, into: MutableSet<String>) {
        ExprUtil.keysUsed(expr, into)
    }

    private fun regex(info: VarInfo?, key: String, name: String) {
        if (info == null) return
        info.name = name
        if (info.kind == VarKind.REGISTER) info.type = info.type
    }

    private fun sanitizeKey(info: VarInfo): String = when {
        info.key.startsWith("stk:") -> "local_%x".format(kotlin.math.abs(info.offset))
        info.key.startsWith("x") || info.key.startsWith("r") -> info.key
        else -> "v_${info.key}"
    }
}
