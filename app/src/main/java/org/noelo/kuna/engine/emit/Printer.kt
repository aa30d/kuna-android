package org.noelo.kuna.engine.emit

import org.noelo.kuna.engine.NameResolver
import org.noelo.kuna.engine.OptionSet
import org.noelo.kuna.engine.ast.Node
import org.noelo.kuna.engine.ir.BinOp
import org.noelo.kuna.engine.ir.CastKind
import org.noelo.kuna.engine.ir.DType
import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.ir.Stmt
import org.noelo.kuna.engine.ir.UnOp
import org.noelo.kuna.engine.ir.VarKind

/**
 * P9: surface rendering. Produces the C-like text plus a per-line instruction address so
 * the workbench can show "the assembly this line becomes".
 */
class Printer(
    private val func: FuncIR,
    private val resolver: NameResolver,
    private val options: OptionSet,
) {

    private val lines = ArrayList<String>()
    private val lineAddrs = ArrayList<Long>()
    private var indent = 1

    fun print(): Pair<String, List<Long>> {
        lines.clear()
        lineAddrs.clear()
        emit(signatureLine(), 0)
        emit("{", 0)
        indent = 1
        when (val ast = func.ast) {
            null -> printSeq(Node.Seq(emptyList()))
            is Node.Seq -> printSeq(ast)
            else -> printSeq(Node.Seq(listOf(ast)))
        }
        indent = 0
        emit("}", 0)
        return lines.joinToString("\n") to lineAddrs.toList()
    }

    fun signatureLine(): String {
        val ret = when (func.returnType) {
            DType.PTR -> "void *"
            DType.VOID -> "void"
            DType.U64, DType.I64 -> "long"
            else -> "int"
        }
        val params = if (func.params.isEmpty()) {
            "void"
        } else {
            func.params.joinToString(", ") { p ->
                val info = func.variables[p.key]
                val type = when (info?.type) {
                    DType.PTR -> "char *"
                    DType.U64, DType.I64 -> "long"
                    else -> "int"
                }
                "$type ${p.name}"
            }
        }
        return "$ret ${func.name}($params)"
    }

    private fun emit(text: String, addr: Long) {
        lines.add(text)
        lineAddrs.add(addr)
    }

    private fun line(text: String, addr: Long) {
        emit("    ".repeat(indent) + text, addr)
    }

    private fun printSeq(seq: Node.Seq) {
        var i = 0
        val items = seq.items
        while (i < items.size) {
            val node = items[i]
            // `postinc`: v = *p; p = p + 1  ->  v = *p++;
            if (options.isOn("postinc") && i + 1 < items.size) {
                val a = node as? Node.Do
                val b = items[i + 1] as? Node.Do
                if (a != null && b != null) {
                    val merged = tryMergePostInc(a.stmt, b.stmt)
                    if (merged != null) {
                        line(merged, a.addr)
                        i += 2
                        continue
                    }
                }
            }
            printNode(node)
            i++
        }
    }

    private fun tryMergePostInc(first: Stmt, second: Stmt): String? {
        if (first !is Stmt.Assign || second !is Stmt.Assign) return null
        val load = first.src as? Expr.Load ?: return null
        val step = second.src as? Expr.Bin ?: return null
        if (step.op != BinOp.ADD) return null
        val ptr = second.dst as? Expr.VarRef ?: return null
        if (load.ptr !is Expr.VarRef || load.ptr.key != ptr.key) return null
        val one = step.right as? Expr.Const ?: return null
        if (one.value != 1L) return null
        if (step.left !is Expr.VarRef || (step.left as Expr.VarRef).key != ptr.key) return null
        return "${expr(first.dst)} = *${name(ptr)}++;"
    }

    private fun printNode(node: Node) {
        when (node) {
            is Node.Seq -> printSeq(node)
            is Node.Do -> printStatement(node.stmt, node.addr)
            is Node.If -> {
                line("if (${condition(node.condition)})", node.addr)
                printBlock(node.thenBranch)
                val elseBranch = node.elseBranch
                if (elseBranch != null) {
                    if (elseBranch.items.size == 1 && elseBranch.items[0] is Node.If) {
                        // else-if chain
                        val inner = elseBranch.items[0] as Node.If
                        line("else if (${condition(inner.condition)})", inner.addr)
                        printBlock(inner.thenBranch)
                        var cur = inner.elseBranch
                        while (cur != null) {
                            if (cur.items.size == 1 && cur.items[0] is Node.If) {
                                val nested = cur.items[0] as Node.If
                                line("else if (${condition(nested.condition)})", nested.addr)
                                printBlock(nested.thenBranch)
                                cur = nested.elseBranch
                            } else {
                                line("else", cur.addr)
                                printBlock(cur)
                                cur = null
                            }
                        }
                    } else {
                        line("else", elseBranch.addr)
                        printBlock(elseBranch)
                    }
                }
            }
            is Node.While -> {
                val cond = node.condition
                line(if (cond == null) "while (true)" else "while (${condition(cond)})", node.addr)
                printBlock(node.body)
            }
            is Node.DoWhile -> {
                line("do", node.addr)
                printBlock(node.body)
                line("while (${condition(node.condition)});", node.addr)
            }
            is Node.Switch -> {
                line("switch (${expr(node.value)})", node.addr)
                indent++
                line("{", node.addr)
                indent++
                for ((value, body) in node.cases) {
                    line("case ${constText(value)}:", node.addr)
                    indent++
                    printSeq(body)
                    line("break;", node.addr)
                    indent--
                }
                val def = node.defaultBranch
                if (def != null) {
                    line("default:", node.addr)
                    indent++
                    printSeq(def)
                    line("break;", node.addr)
                    indent--
                }
                indent--
                line("}", node.addr)
                indent--
            }
            is Node.Break -> line("break;", node.addr)
            is Node.Continue -> line("continue;", node.addr)
            is Node.Label -> line("${node.name}:", node.addr)
            is Node.Goto -> line("goto ${node.label};", node.addr)
            is Node.Return -> line(
                if (node.value == null) "return;" else "return ${expr(node.value)};",
                node.addr,
            )
            is Node.Comment -> line("/* ${node.text} */", node.addr)
        }
    }

    private fun printBlock(seq: Node.Seq) {
        indent++
        if (seq.isEmpty()) {
            line(";", seq.addr)
        } else {
            printSeq(seq)
        }
        indent--
    }

    private fun printStatement(stmt: Stmt, addr: Long) {
        when (stmt) {
            is Stmt.Assign -> line("${expr(stmt.dst)} = ${expr(stmt.src)};", addr)
            is Stmt.Store -> {
                val cast = when (stmt.size) {
                    1 -> "(char *)"
                    2 -> "(short *)"
                    8 -> "(long *)"
                    else -> "(int *)"
                }
                line("*$cast(${expr(stmt.ptr)}) = ${expr(stmt.value)};", addr)
            }
            is Stmt.CallStmt -> line("${expr(stmt.call)};", addr)
            is Stmt.Branch -> {
                if (stmt.conditional) {
                    val cond = stmt.condition
                    if (cond != null) line("if (${condition(cond)}) goto LAB_%x;".format(stmt.target), addr)
                    else line("goto LAB_%x;".format(stmt.target), addr)
                } else {
                    line("goto LAB_%x;".format(stmt.target), addr)
                }
            }
            is Stmt.Return -> line(
                if (stmt.value == null) "return;" else "return ${expr(stmt.value)};",
                addr,
            )
            is Stmt.Unsupported -> line("/* unmodelled: ${stmt.text} */", addr)
        }
    }

    private fun condition(e: Expr): String = expr(e)

    // --- expression rendering --------------------------------------------------------------

    private fun name(v: Expr.VarRef): String = func.variables[v.key]?.name ?: v.key

    private fun expr(e: Expr): String = render(e, 0)

    private fun prec(op: BinOp): Int = when (op) {
        BinOp.BOOL_OR -> 2
        BinOp.BOOL_AND -> 3
        BinOp.OR -> 4
        BinOp.XOR -> 5
        BinOp.AND -> 6
        BinOp.EQ, BinOp.NE -> 7
        BinOp.LT, BinOp.LE, BinOp.GT, BinOp.GE, BinOp.LTU, BinOp.LEU, BinOp.GTU, BinOp.GEU -> 8
        BinOp.SHL, BinOp.SHR, BinOp.SAR -> 9
        BinOp.ADD, BinOp.SUB -> 10
        BinOp.MUL, BinOp.DIV, BinOp.SDIV, BinOp.REM -> 11
    }

    private fun isCommutative(op: BinOp): Boolean =
        op == BinOp.ADD || op == BinOp.MUL || op == BinOp.AND || op == BinOp.OR || op == BinOp.XOR ||
            op == BinOp.EQ || op == BinOp.NE || op == BinOp.BOOL_AND || op == BinOp.BOOL_OR

    private fun render(e: Expr, parentPrec: Int): String = when (e) {
        is Expr.Const -> constText(e.value)
        is Expr.VarRef -> name(e)
        is Expr.Temp -> "t${e.id}"
        is Expr.Global -> resolver.global(e.address) ?: resolver.override(e.address) ?: "dat_%x".format(e.address)
        is Expr.GlobalAddr -> {
            val s = e.stringValue ?: resolver.string(e.address)
            if (s != null && options.raw("stringrecovery") != "off") {
                "\"" + escape(s) + "\""
            } else {
                val n = resolver.global(e.address) ?: e.name
                "&$n"
            }
        }
        is Expr.StringLit -> "\"" + escape(e.value) + "\""
        is Expr.Load -> {
            val ptr = e.ptr
            val cast = when (e.size) {
                1 -> if (e.signed) "(char *)" else "(uchar *)"
                2 -> if (e.signed) "(short *)" else "(ushort *)"
                8 -> "(long *)"
                else -> ""
            }
            val inner = if (cast.isEmpty()) render(ptr, 13) else cast + render(ptr, 13)
            "*$inner"
        }
        is Expr.Bin -> {
            val p = prec(e.op)
            val flatChain = options.raw("chainassoc") == "flat"
            val left = render(e.left, if (isCommutative(e.op)) p else p)
            val right = render(e.right, if (isCommutative(e.op)) p else p + 1)
            val text = "$left ${e.op.c} $right"
            if (p < parentPrec) "($text)" else {
                if (!flatChain && e.op.isLogical && parentPrec == p) "($text)" else text
            }
        }
        is Expr.Un -> when (e.op) {
            UnOp.DEREF -> "*" + render(e.operand, 13)
            UnOp.ADDR_OF -> "&" + render(e.operand, 13)
            UnOp.LOGICAL_NOT -> "!" + render(e.operand, 12)
            UnOp.NEG -> "-" + render(e.operand, 12)
            UnOp.NOT -> "~" + render(e.operand, 12)
        }
        is Expr.Cast -> {
            val typeName = when {
                e.kind == CastKind.ZERO_EXTEND && e.size <= 1 -> "uchar"
                e.kind == CastKind.SIGN_EXTEND && e.size <= 1 -> "char"
                e.size == 8 -> "long"
                else -> "uint"
            }
            "($typeName)${render(e.operand, 12)}"
        }
        is Expr.Select -> "(${condition(e.condition)} ? ${expr(e.whenTrue)} : ${expr(e.whenFalse)})"
        is Expr.Call -> callText(e)
    }

    private fun callText(call: Expr.Call): String {
        val targetName = call.target?.let { resolver.function(it) ?: resolver.override(it) }
            ?: call.name
            ?: "(*0x%x)".format(call.target ?: 0)
        val args = call.args.joinToString(", ") { expr(it) }
        return "$targetName($args)"
    }

    private fun constText(value: Long): String = when {
        value == 0L -> "0"
        value in 1..9 -> value.toString()
        value < 0 -> "-0x%x".format(-value)
        else -> "0x%x".format(value)
    }

    private fun escape(s: String): String {
        val sb = StringBuilder(s.length + 2)
        for (c in s) {
            when (c) {
                '\n' -> sb.append("\\n")
                '\t' -> sb.append("\\t")
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun unusedKind(): VarKind = VarKind.REGISTER
}
