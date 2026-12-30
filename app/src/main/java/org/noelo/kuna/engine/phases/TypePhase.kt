package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.ir.BinOp
import org.noelo.kuna.engine.ir.DType
import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.ExprUtil
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.ir.Stmt
import org.noelo.kuna.engine.ir.VarKind

/** P5: the type lattice, driven purely by use sites. */
class TypePhase : Phase {

    override val id = PhaseId.P5

    override fun run(state: ProgramState): String {
        var pointers = 0
        var typed = 0

        for (func in state.functions.values) {
            for (variables in func.variables.values) {
                variables.type = DType.UNKNOWN
                variables.usedAsPointer = false
                variables.usedAsBool = false
            }
            for (block in func.blocks) {
                for (stmt in block.stmts) inspect(stmt, func)
            }
            for (variables in func.variables.values) {
                if (variables.type == DType.UNKNOWN) {
                    variables.type = if (variables.usedAsPointer) DType.PTR else if (variables.usedAsBool) DType.I32 else DType.U32
                }
                if (variables.type == DType.PTR) pointers++
                typed++
            }
            func.returnType = refineReturnType(func)
        }
        return "$typed variables typed, $pointers pointers"
    }

    private fun inspect(stmt: Stmt, func: FuncIR) {
        when (stmt) {
            is Stmt.Assign -> {
                val src = stmt.src
                val dst = stmt.dst
                if (dst is Expr.VarRef) {
                    val info = func.variables[dst.key] ?: return
                    if (info.type == DType.UNKNOWN) info.type = typeOf(src, func)
                    markUse(dst.key, src, func)
                }
                // p = &x / p = arr → pointer.
                if (dst is Expr.VarRef && (src is Expr.GlobalAddr || src is Expr.StringLit || src is Expr.Un)) {
                    func.variables[dst.key]?.usedAsPointer = true
                }
            }
            is Stmt.Store -> {
                val ptr = stmt.ptr
                if (ptr is Expr.VarRef) {
                    func.variables[ptr.key]?.let {
                        it.usedAsPointer = true
                        if (it.type == DType.UNKNOWN) it.type = DType.PTR
                    }
                }
                val value = stmt.value
                if (value is Expr.VarRef) markUse(value.key, stmt.ptr, func)
            }
            is Stmt.Branch -> {
                val cond = stmt.condition ?: return
                ExprUtil.rewrite(cond) { e ->
                    if (e is Expr.VarRef) func.variables[e.key]?.usedAsBool = true
                    null
                }
            }
            is Stmt.CallStmt -> {
                for (arg in stmt.call.args) {
                    if (arg is Expr.VarRef) markUse(arg.key, arg, func)
                }
            }
            is Stmt.Return -> {
                val value = stmt.value
                if (value is Expr.VarRef) {
                    func.variables[value.key]?.let { if (it.usedAsPointer) func.returnType = DType.PTR }
                }
            }
            is Stmt.Unsupported -> Unit
        }
    }

    private fun markUse(key: String, expr: Expr, func: FuncIR) {
        val info = func.variables[key] ?: return
        if (expr is Expr.Load) info.usedAsPointer = true
        if (expr is Expr.Bin && (expr.op == BinOp.ADD || expr.op == BinOp.SUB) && expr.size >= 8) {
            // Address arithmetic keeps the pointer flavour.
            if (info.usedAsPointer) info.type = DType.PTR
        }
    }

    private fun typeOf(expr: Expr, func: FuncIR): DType = when (expr) {
        is Expr.Load -> if (expr.size == 8) DType.U64 else DType.U32
        is Expr.Global -> DType.U32
        is Expr.GlobalAddr, is Expr.StringLit -> DType.PTR
        is Expr.Call -> if (expr.size == 8) DType.U64 else DType.U32
        is Expr.Bin -> if (expr.op.isComparison) DType.I32 else if (expr.size == 8) DType.U64 else DType.U32
        is Expr.VarRef -> func.variables[expr.key]?.type ?: DType.UNKNOWN
        is Expr.Cast -> if (expr.size == 8) DType.U64 else DType.U32
        is Expr.Un -> if (expr.size == 8) DType.U64 else DType.U32
        is Expr.Select -> if (expr.size == 8) DType.U64 else DType.U32
        is Expr.Const -> if (expr.size == 8) DType.U64 else DType.U32
        is Expr.Temp -> DType.U32
    }

    private fun refineReturnType(func: FuncIR): DType {
        var result: DType = DType.VOID
        for (block in func.blocks) {
            for (stmt in block.stmts) {
                if (stmt is Stmt.Return && stmt.value != null) result = typeOf(stmt.value, func)
            }
        }
        return result
    }
}
