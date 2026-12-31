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
        var propagated = 0

        val stringsOn = state.options.raw("stringrecovery") != "off"

        for (func in state.functions.values) {
            val liveKeys = HashSet<String>()
            for (block in func.blocks) {
                for (stmt in block.stmts) collectReadKeys(stmt, liveKeys)
            }
            for (param in func.params) liveKeys.add(param.key)

            for (block in func.blocks) {
                val kept = ArrayList<Stmt>(block.stmts.size)
                for (stmt in block.stmts) {
                    val simplified = simplify(stmt, state, stringsOn)
                    folded++
                    if (simplified != null) kept.add(simplified)
                }
                dead += foldUsedCalls(kept)
                propagated += propagateTemporaries(kept)
                val afterDead = removeDeadAssignments(kept, liveKeys)
                dead += kept.size - afterDead.size
                block.stmts.clear()
                block.stmts.addAll(afterDead)
            }

            strings += countStrings(func)
            func.statementCount = func.blocks.sumOf { it.stmts.size }
        }

        return "$folded statements simplified, $propagated register copies inlined, " +
            "$dead dead definitions removed, $strings string literals"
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
        return addressLiteral(folded, state)
    }

    private fun foldAddressValue(expr: Expr, state: ProgramState): Expr =
        if (expr.size >= 8) addressLiteral(expr, state) else expr

    private fun addressLiteral(expr: Expr, state: ProgramState): Expr {
        val address = constantAddress(expr) ?: return expr
        if (address == 0L || state.image.isExecutable(address)) return expr
        val text = state.symbols.string(address)
        if (text != null) return Expr.GlobalAddr(address, 8, "str_%x".format(address), text)
        val name = state.symbols.global(address)
        if (name != null) return Expr.GlobalAddr(address, 8, name)
        return expr
    }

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

    /**
     * Single-use register copies inside a block: `eax = g + 1; g = eax` becomes
     * `g = g + 1`. A copy is only inlined when the register is read exactly once afterwards,
     * is not redefined in between, and no call intervenes (calls clobber caller-saved
     * registers, so the copy would no longer describe the value).
     */
    private fun propagateTemporaries(stmts: MutableList<Stmt>): Int {
        var changed = 0
        var i = 0
        while (i < stmts.size) {
            val assign = stmts[i] as? Stmt.Assign
            val dst = assign?.dst as? Expr.VarRef
            if (assign == null || dst == null || dst.kind != VarKind.REGISTER) {
                i++
                continue
            }
            val key = dst.key
            val srcKeys = HashSet<String>()
            ExprUtil.keysUsed(assign.src, srcKeys)
            var reads = 0
            var lastUse = -1
            var blocked = false
            for (j in i + 1 until stmts.size) {
                val next = stmts[j]
                // A call, a memory write or a redefinition of anything the copy reads would
                // change what the register means at the use site.
                if (next is Stmt.CallStmt || next is Stmt.Store || definesKey(next, key) ||
                    srcKeys.any { definesKey(next, it) }
                ) {
                    blocked = true
                    break
                }
                if (!readsKey(next, key)) continue
                reads++
                lastUse = j
                if (reads > 1) break
            }
            if (blocked || reads != 1 || lastUse < 0) {
                i++
                continue
            }
            val replaced = substitute(stmts[lastUse], key, assign.src)
            if (replaced == null) {
                i++
                continue
            }
            stmts[lastUse] = replaced
            stmts.removeAt(i)
            changed++
        }
        return changed
    }

    private fun readsKey(stmt: Stmt, key: String): Boolean = when (stmt) {
        is Stmt.Assign -> ExprUtil.usesKey(stmt.src, key) ||
            ((stmt.dst as? Expr.Load)?.let { ExprUtil.usesKey(it.ptr, key) } ?: false)
        is Stmt.Store -> ExprUtil.usesKey(stmt.ptr, key) || ExprUtil.usesKey(stmt.value, key)
        is Stmt.CallStmt -> stmt.call.args.any { ExprUtil.usesKey(it, key) }
        is Stmt.Branch -> ExprUtil.usesKey(stmt.condition, key)
        is Stmt.Return -> ExprUtil.usesKey(stmt.value, key)
        is Stmt.Unsupported -> false
    }

    private fun definesKey(stmt: Stmt, key: String): Boolean =
        stmt is Stmt.Assign && (stmt.dst as? Expr.VarRef)?.key == key

    private fun substitute(stmt: Stmt, key: String, value: Expr): Stmt? = when (stmt) {
        is Stmt.Assign -> {
            val dst = stmt.dst
            when {
                (dst as? Expr.VarRef)?.key == key -> null
                dst is Expr.Load && ExprUtil.usesKey(dst.ptr, key) -> null
                else -> Stmt.Assign(dst, substExpr(stmt.src, key, value), stmt.addr)
            }
        }
        is Stmt.Store -> Stmt.Store(
            ptr = substExpr(stmt.ptr, key, value),
            value = substExpr(stmt.value, key, value),
            size = stmt.size,
            addr = stmt.addr,
        )
        is Stmt.CallStmt -> {
            if (stmt.result != null && ExprUtil.usesKey(stmt.result, key)) {
                null
            } else {
                Stmt.CallStmt(
                    call = stmt.call.copy(args = stmt.call.args.map { substExpr(it, key, value) }),
                    addr = stmt.addr,
                    result = stmt.result,
                )
            }
        }
        is Stmt.Branch -> stmt.copy(condition = stmt.condition?.let { substExpr(it, key, value) })
        is Stmt.Return -> stmt.copy(value = stmt.value?.let { substExpr(it, key, value) })
        is Stmt.Unsupported -> null
    }

    private fun substExpr(expr: Expr, key: String, value: Expr): Expr =
        ExprUtil.rewrite(expr) { e -> if (e is Expr.VarRef && e.key == key) value else null }

    /**
     * `call f; v = rax` lifts to a bare CallStmt followed by `v = f(...)`. When the call's
     * value is consumed by an assignment the standalone statement is redundant.
     */
    private fun foldUsedCalls(stmts: MutableList<Stmt>): Int {
        val consumed = HashSet<Expr.Call>()
        for (stmt in stmts) {
            if (stmt is Stmt.Assign && stmt.src is Expr.Call) consumed.add(stmt.src as Expr.Call)
        }
        if (consumed.isEmpty()) return 0
        val before = stmts.size
        stmts.removeAll { it is Stmt.CallStmt && it.call.returnsValue && it.call in consumed }
        return before - stmts.size
    }

    private fun removeDeadAssignments(stmts: List<Stmt>, liveKeys: Set<String>): List<Stmt> {
        val out = ArrayList<Stmt>(stmts.size)
        for (stmt in stmts) {
            if (stmt is Stmt.Assign) {
                val dst = stmt.dst
                if (dst is Expr.VarRef &&
                    (dst.kind == VarKind.REGISTER || dst.kind == VarKind.STACK) &&
                    dst.key !in liveKeys
                ) {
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

    /**
     * Keys the statement *reads*. Definitions are deliberately excluded: a register that is
     * only ever written never needs its spill, which is what removes the `v4 = v3;` noise the
     * lifter emits when it materialises a value at the end of a block.
     */
    private fun collectReadKeys(stmt: Stmt, into: MutableSet<String>) {
        when (stmt) {
            is Stmt.Assign -> ExprUtil.keysUsed(stmt.src, into)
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
