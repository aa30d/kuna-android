package org.noelo.kuna.engine.ir

/** Expression helpers shared by the phase implementations. */
object ExprUtil {

    fun rewrite(expr: Expr, transform: (Expr) -> Expr?): Expr {
        val rebuilt = when (expr) {
            is Expr.Const, is Expr.VarRef, is Expr.Temp, is Expr.Global, is Expr.GlobalAddr,
            is Expr.StringLit, is Expr.Load, -> expr
            is Expr.Bin -> expr.copy(
                left = rewrite(expr.left, transform),
                right = rewrite(expr.right, transform),
            )
            is Expr.Un -> expr.copy(operand = rewrite(expr.operand, transform))
            is Expr.Cast -> expr.copy(operand = rewrite(expr.operand, transform))
            is Expr.Select -> expr.copy(
                condition = rewrite(expr.condition, transform),
                whenTrue = rewrite(expr.whenTrue, transform),
                whenFalse = rewrite(expr.whenFalse, transform),
            )
            is Expr.Call -> expr.copy(args = expr.args.map { rewrite(it, transform) })
        }
        val withLoad = if (rebuilt is Expr.Load) rebuilt.copy(ptr = rewrite(rebuilt.ptr, transform)) else rebuilt
        return transform(withLoad) ?: withLoad
    }

    fun usesKey(expr: Expr?, key: String): Boolean {
        if (expr == null) return false
        var found = false
        rewrite(expr) { e ->
            if (!found && e is Expr.VarRef && e.key == key) found = true
            null
        }
        return found
    }

    fun keysUsed(expr: Expr?, into: MutableSet<String>) {
        if (expr == null) return
        rewrite(expr) { e ->
            if (e is Expr.VarRef) into.add(e.key)
            if (e is Expr.Call) e.args.forEach { keysUsed(it, into) }
            null
        }
    }

    fun fold(expr: Expr): Expr = rewrite(expr) { e -> foldOne(e) }

    private fun foldOne(e: Expr): Expr? {
        if (e is Expr.Cast) {
            val inner = e.operand
            if (inner is Expr.Cast && inner.size == e.size && inner.kind == e.kind) return inner
            return null
        }
        if (e !is Expr.Bin) return null
        val l = e.left
        val r = e.right
        if (l is Expr.Const && r is Expr.Const) {
            val a = l.value
            val b = r.value
            val size = e.size
            val mask = if (size >= 8) -1L else (1L shl (size * 8)) - 1
            val value: Long = when (e.op) {
                BinOp.ADD -> (a + b) and mask
                BinOp.SUB -> (a - b) and mask
                BinOp.MUL -> (a * b) and mask
                BinOp.DIV -> if (b != 0L) (a.toULong() / b.toULong()).toLong() and mask else return null
                BinOp.SDIV -> if (b != 0L) a / b else return null
                BinOp.REM -> if (b != 0L) (a.toULong() % b.toULong()).toLong() else return null
                BinOp.AND -> a and b
                BinOp.OR -> a or b
                BinOp.XOR -> a xor b
                BinOp.SHL -> (a shl (b.toInt() and 63)) and mask
                BinOp.SHR -> (a ushr (b.toInt() and 63)) and mask
                BinOp.SAR -> (a shr (b.toInt() and 63))
                BinOp.EQ -> if (a == b) 1 else 0
                BinOp.NE -> if (a != b) 1 else 0
                BinOp.LT -> if (a < b) 1 else 0
                BinOp.LE -> if (a <= b) 1 else 0
                BinOp.GT -> if (a > b) 1 else 0
                BinOp.GE -> if (a >= b) 1 else 0
                BinOp.LTU -> if (a.toULong() < b.toULong()) 1 else 0
                BinOp.LEU -> if (a.toULong() <= b.toULong()) 1 else 0
                BinOp.GTU -> if (a.toULong() > b.toULong()) 1 else 0
                BinOp.GEU -> if (a.toULong() >= b.toULong()) 1 else 0
                BinOp.BOOL_AND -> if (a != 0L && b != 0L) 1 else 0
                BinOp.BOOL_OR -> if (a != 0L || b != 0L) 1 else 0
            }
            if (e.op.isComparison || e.op.isLogical) return Expr.Const(value, 1)
            return Expr.Const(value, size)
        }
        // Algebraic identities.
        if (r is Expr.Const) {
            when (e.op) {
                BinOp.ADD, BinOp.OR, BinOp.XOR -> if (r.value == 0L && e.op != BinOp.XOR) return l
                BinOp.SUB -> if (r.value == 0L) return l
                BinOp.MUL -> when (r.value) {
                    0L -> return Expr.Const(0, e.size)
                    1L -> return l
                }
                BinOp.SHL, BinOp.SHR, BinOp.SAR -> if (r.value == 0L) return l
                BinOp.AND -> if (r.value == -1L || (r.value and maskOf(e.size)) == maskOf(e.size)) return l
                else -> {}
            }
        }
        if (l is Expr.Const) {
            when (e.op) {
                BinOp.ADD -> if (l.value == 0L) return r
                BinOp.MUL -> when (l.value) {
                    0L -> return Expr.Const(0, e.size)
                    1L -> return r
                }
                else -> {}
            }
        }
        if (e.op == BinOp.EQ || e.op == BinOp.NE) {
            if (l is Expr.Const && r !is Expr.Const && l.value == 0L) {
                return Expr.Bin(e.op, r, l, e.size)
            }
        }
        if (e.op == BinOp.SUB && l == r) return Expr.Const(0, e.size)
        if (e.op == BinOp.XOR && l == r) return Expr.Const(0, e.size)
        // `test al, al` lifts to `al & al`; the mask is the value.
        if ((e.op == BinOp.AND || e.op == BinOp.OR) && l == r) return l
        return null
    }

    fun maskOf(size: Int): Long = if (size >= 8) -1L else (1L shl (size * 8)) - 1

    fun negate(e: Expr): Expr = when (e) {
        is Expr.Bin -> when (e.op) {
            BinOp.EQ -> Expr.Bin(BinOp.NE, e.left, e.right, e.size)
            BinOp.NE -> Expr.Bin(BinOp.EQ, e.left, e.right, e.size)
            BinOp.LT -> Expr.Bin(BinOp.GE, e.left, e.right, e.size)
            BinOp.LE -> Expr.Bin(BinOp.GT, e.left, e.right, e.size)
            BinOp.GT -> Expr.Bin(BinOp.LE, e.left, e.right, e.size)
            BinOp.GE -> Expr.Bin(BinOp.LT, e.left, e.right, e.size)
            BinOp.LTU -> Expr.Bin(BinOp.GEU, e.left, e.right, e.size)
            BinOp.LEU -> Expr.Bin(BinOp.GTU, e.left, e.right, e.size)
            BinOp.GTU -> Expr.Bin(BinOp.LEU, e.left, e.right, e.size)
            BinOp.GEU -> Expr.Bin(BinOp.LTU, e.left, e.right, e.size)
            BinOp.BOOL_AND -> Expr.Bin(BinOp.BOOL_OR, negate(e.left), negate(e.right), e.size)
            BinOp.BOOL_OR -> Expr.Bin(BinOp.BOOL_AND, negate(e.left), negate(e.right), e.size)
            else -> Expr.Un(UnOp.LOGICAL_NOT, e, e.size)
        }
        is Expr.Un -> if (e.op == UnOp.LOGICAL_NOT) e.operand else Expr.Un(UnOp.LOGICAL_NOT, e, e.size)
        else -> Expr.Un(UnOp.LOGICAL_NOT, e, e.size)
    }
}
