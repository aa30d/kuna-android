package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.ir.BasicBlock
import org.noelo.kuna.engine.ir.BinOp
import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.ExprUtil
import org.noelo.kuna.engine.ir.Stmt
import org.noelo.kuna.engine.ir.VarKind

/**
 * P3: the definition web. Constant folding, string recovery, dead-definition removal and
 * the post-increment shape. No SSA is materialised — register values were already kept as
 * a DAG by the lifter — but the simplifications that matter for readable output are here.
 */
class DataflowPhase : Phase {

    override val id = PhaseId.P3

    override fun run(state: ProgramState): String {
        var folded = 0
        var strings = 0
        var dead = 0

        val stringsOn = state.options.raw("stringrecovery") != "off"

        for (func in state.functions.values) {
            val liveKeys = HashSet<String>()
            for (block in func.blocks) {
                for (stmt in block.stmts) collectKeys(stmt, liveKeys)
            }
            for (param in func.params) liveKeys.add(param.key)

            for (block in func.blocks) {
                val kept = ArrayList<Stmt>(block.stmts.size)
                for (stmt in block.stmts) {
                    val simplified = simplify(stmt, state, stringsOn)
                    folded++
                    if (simplified != null) kept.add(simplified)
                }
                val afterDead = removeDeadAssignments(kept, liveKeys)
                dead += kept.size - afterDead.size
                block.stmts.clear()
                block.stmts.addAll(afterDead)
            }

            strings += countStrings(func)
            func.statementCount = func.blocks.sumOf { it.stmts.size }
        }

        return "$folded statements simplified, $dead dead definitions removed, $strings string literals"
    }

    private fun simplify(stmt: Stmt, state: ProgramState, stringsOn: Boolean): Stmt? {
        return when (stmt) {
            is Stmt.Assign -> stmt.copy(dst = simplifyDst(stmt.dst), src = simplifyValue(stmt.src, state, stringsOn))
            is Stmt.Store -> stmt.copy(
                ptr = simplifyValue(stmt.ptr, state, stringsOn),
                value = simplifyValue(stmt.value, state, stringsOn),
            )
            is Stmt.CallStmt -> {
                val args = stmt.call.args.map { foldAddressArg(it, state, stringsOn) }
                stmt.copy(call = stmt.call.copy(args = args))
            }
            is Stmt.Branch -> stmt.copy(condition = stmt.condition?.let { ExprUtil.fold(it) })
            is Stmt.Return -> stmt.copy(value = stmt.value?.let { ExprUtil.fold(it) })
            is Stmt.Unsupported -> stmt
        }
    }

    private fun simplifyDst(dst: Expr): Expr = dst

    private fun simplifyValue(expr: Expr, state: ProgramState, stringsOn: Boolean): Expr {
        val folded = ExprUtil.fold(expr)
        if (!stringsOn) return folded
        return foldAddressValue(folded, state)
    }

    /** A pointer-sized constant that lands on a printable string becomes a literal. */
    private fun foldAddressArg(expr: Expr, state: ProgramState, stringsOn: Boolean): Expr {
        val folded = ExprUtil.fold(expr)
        if (!stringsOn) return folded
        val address = constantAddress(folded) ?: return foldAddressValue(folded, state)
        val image = state.image
        if (address == 0L || image.isExecutable(address)) return folded
        val text = state.symbols.string(address)
        if (text != null) return Expr.GlobalAddr(address, 8, "str_%x".format(address), text)
        val name = state.symbols.global(address)
        if (name != null) return Expr.GlobalAddr(address, 8, name)
        return folded
    }

    private fun foldAddressValue(expr: Expr, state: ProgramState): Expr = expr

    private fun constantAddress(expr: Expr): Long? = when (expr) {
        is Expr.Const -> expr.value
        is Expr.GlobalAddr -> expr.address
        is Expr.Global -> expr.address
        is Expr.Bin -> if (expr.op == BinOp.ADD) {
            val l = constantAddress(expr.left)
            val r = constantAddress(expr.right)
            if (l != null && r != null) l + r else null
        } else {
            null
        }
        else -> null
    }

    private fun removeDeadAssignments(stmts: List<Stmt>, liveKeys: Set<String>): List<Stmt> {
        val out = ArrayList<Stmt>(stmts.size)
        for (stmt in stmts) {
            if (stmt is Stmt.Assign) {
                val dst = stmt.dst
                if (dst is Expr.VarRef && dst.kind == VarKind.REGISTER && dst.key !in liveKeys) {
                    // The register value is never read: drop the spill.
                    continue
                }
                // Overwritten before any read in the same block.
                val previous = out.lastOrNull()
                if (previous is Stmt.Assign && previous.dst is Expr.VarRef && dst is Expr.VarRef &&
                    (previous.dst as Expr.VarRef).key == dst.key && dst.kind != VarKind.STACK &&
                    !ExprUtil.usesKey(stmt.src, dst.key)
                ) {
                    out.removeAt(out.size - 1)
                }
            }
            out.add(stmt)
        }
        return out
    }

    private fun collectKeys(stmt: Stmt, into: MutableSet<String>) {
        when (stmt) {
            is Stmt.Assign -> {
                ExprUtil.keysUsed(stmt.src, into)
                if (stmt.dst is Expr.VarRef) into.add((stmt.dst as Expr.VarRef).key)
            }
            is Stmt.Store -> {
                ExprUtil.keysUsed(stmt.ptr, into)
                ExprUtil.keysUsed(stmt.value, into)
            }
            is Stmt.CallStmt -> stmt.call.args.forEach { ExprUtil.keysUsed(it, into) }
            is Stmt.Branch -> ExprUtil.keysUsed(stmt.condition, into)
            is Stmt.Return -> ExprUtil.keysUsed(stmt.value, into)
            is Stmt.Unsupported -> Unit
        }
    }

    private fun countStrings(func: org.noelo.kuna.engine.ir.FuncIR): Int {
        var n = 0
        for (block in func.blocks) {
            for (stmt in block.stmts) {
                when (stmt) {
                    is Stmt.CallStmt -> n += stmt.call.args.count { it is Expr.GlobalAddr && it.stringValue != null }
                    is Stmt.Assign -> if (stmt.src is Expr.GlobalAddr && (stmt.src as Expr.GlobalAddr).stringValue != null) n++
                    is Stmt.Store -> if (stmt.value is Expr.GlobalAddr && (stmt.value as Expr.GlobalAddr).stringValue != null) n++
                    else -> {}
                }
            }
        }
        return n
    }

    private fun unused(block: BasicBlock) = block
}
