package org.noelo.kuna.engine.structure

import org.noelo.kuna.engine.OptionSet
import org.noelo.kuna.engine.ast.Node
import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.ExprUtil
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.ir.Graph
import org.noelo.kuna.engine.ir.Stmt

/**
 * P8: recover a structured statement tree from the CFG.
 *
 * Loops come from the natural-loop set (P7) and are rendered as `while`; `break` and
 * `continue` are used for loop exits and back edges. Everything that cannot be structured
 * degrades to a label + goto, and the count survives as the function's goto-quality metric.
 */
class Structurer(
    private val func: FuncIR,
    private val options: OptionSet,
) {

    private val blocks = func.blocks
    private val postdom = Graph.postDominators(func)
    private val loops = func.loops
    private val emitted = HashSet<Int>()
    private val neededLabels = HashSet<Int>()
    private val labelNames = HashMap<Int, String>()
    private var labelSeq = 0

    private class LoopCtx(val header: Int, val exits: Set<Int>)

    fun structure(): Node.Seq {
        if (blocks.isEmpty()) return Node.Seq(emptyList())
        val items = range(0, emptySet(), null)
        return Node.Seq(items)
    }

    private fun labelOf(id: Int): String = labelNames.getOrPut(id) {
        val addr = blocks[id].start
        "LAB_%x".format(addr) ?: "LAB_${labelSeq++}"
    }

    private fun gotoNode(id: Int, addr: Long): Node {
        neededLabels.add(id)
        return Node.Goto(labelOf(id), addr)
    }

    private fun addrOf(id: Int): Long = blocks.getOrNull(id)?.start ?: 0L

    private fun bodyStmts(id: Int): List<Node> {
        val block = blocks[id]
        val out = ArrayList<Node>()
        if (id in neededLabels) out.add(Node.Label(labelOf(id), block.start))
        for (stmt in block.stmts) {
            when (stmt) {
                is Stmt.Return -> out.add(Node.Return(stmt.value, stmt.addr))
                is Stmt.Branch -> {} // handled by the structurer
                else -> out.add(Node.Do(stmt))
            }
        }
        return out
    }

    private fun range(start: Int, stops: Set<Int>, ctx: LoopCtx?): List<Node> {
        val out = ArrayList<Node>()
        var cur: Int? = start
        var guard = 0

        while (cur != null && guard++ < 10_000) {
            val id = cur
            if (id in stops) break
            if (id in emitted) {
                out.add(gotoNode(id, addrOf(id)))
                break
            }
            if (!blocks[id].instructions.any { true } && blocks[id].stmts.isEmpty()) {
                // Empty block (e.g. a jump table trampoline): fall through.
            }

            // A natural-loop header is structured before its own terminator runs; its body
            // statements belong inside the loop, not before it.
            if (id in func.loopHeaders && loops[id] != null) {
                emitted.add(id)
                cur = buildLoop(id, stops, ctx, out)
                continue
            }

            emitted.add(id)
            out.addAll(bodyStmts(id))

            val term = blocks[id].stmts.lastOrNull()
            val block = blocks[id]
            when {
                term is Stmt.Return -> {
                    // bodyStmts already emitted the return node.
                    cur = null
                }

                term is Stmt.Branch && !term.conditional -> {
                    val target = blockIdOf(term.target)
                    cur = when {
                        target == null -> {
                            out.add(gotoNode(id, term.addr))
                            null
                        }
                        target in stops -> null
                        ctx != null && target == ctx.header -> {
                            out.add(Node.Continue(term.addr))
                            null
                        }
                        else -> target
                    }
                }

                term is Stmt.Branch && term.conditional -> {
                    val target = blockIdOf(term.target)
                    val fallthrough = block.successors.firstOrNull { it != target }
                    val cond = term.condition

                    when {
                        cond == null || target == null -> {
                            out.add(Node.Comment("unstructured branch at 0x" + term.addr.toString(16), term.addr))
                            if (target != null) out.add(gotoNode(target, term.addr))
                            cur = fallthrough
                        }

                        ctx != null && target == ctx.header -> {
                            out.add(Node.If(cond, Node.Seq(listOf(Node.Continue(term.addr))), null, term.addr))
                            cur = fallthrough
                        }

                        ctx != null && target in ctx.exits && fallthrough != null -> {
                            // `if (cond) break;` then continue on the fallthrough path.
                            out.add(Node.If(cond, Node.Seq(listOf(Node.Break(term.addr))), null, term.addr))
                            cur = fallthrough
                        }

                        ctx != null && fallthrough == ctx.header -> {
                            out.add(
                                Node.If(
                                    ExprUtil.negate(cond),
                                    Node.Seq(listOf(Node.Continue(term.addr))),
                                    null,
                                    term.addr,
                                ),
                            )
                            cur = target
                        }

                        else -> {
                            val join = joinOf(id, target, fallthrough)
                            val thenStops = if (join != null) stops + join else stops
                            val thenNodes = range(target, thenStops, ctx)
                            var elseNodes: List<Node> = emptyList()
                            var next: Int? = join
                            if (fallthrough != null && fallthrough != join) {
                                elseNodes = range(fallthrough, thenStops, ctx)
                            }
                            out.add(
                                Node.If(
                                    cond,
                                    Node.Seq(thenNodes),
                                    if (elseNodes.isEmpty()) null else Node.Seq(elseNodes),
                                    term.addr,
                                ),
                            )
                            cur = next
                        }
                    }
                }

                else -> {
                    cur = block.successors.firstOrNull { it !in stops }
                    if (cur == null) break
                }
            }
        }
        return out
    }

    private fun buildLoop(header: Int, stops: Set<Int>, ctx: LoopCtx?, out: MutableList<Node>): Int? {
        val body = loops[header] ?: return null
        val exits = LinkedHashSet<Int>()
        for (id in body) for (s in blocks[id].successors) if (s !in body) exits.add(s)
        val inner = LoopCtx(header, exits)

        val headerBlock = blocks[header]
        val term = headerBlock.stmts.lastOrNull() as? Stmt.Branch
        val innerNodes = ArrayList<Node>(bodyStmts(header))

        var condition: Expr? = null
        var bodyStart: Int? = null

        if (term != null && term.conditional && term.condition != null) {
            val target = blockIdOf(term.target)
            val fallthrough = headerBlock.successors.firstOrNull { it != target }
            val exitSide = when {
                target != null && target in exits -> target
                fallthrough != null && fallthrough in exits -> fallthrough
                else -> null
            }
            if (exitSide != null) {
                // Loop entry is outside the SCC, so the branch that stays inside is the
                // condition under which the loop repeats.
                condition = if (exitSide == target) ExprUtil.negate(term.condition) else term.condition
                bodyStart = if (exitSide == target) fallthrough else target
                if (bodyStart == header) bodyStart = null
            } else {
                condition = null
                bodyStart = if (target != null && target in body && target != header) target else fallthrough
                innerNodes.add(
                    Node.If(
                        term.condition,
                        Node.Seq(listOf(Node.Break(term.addr))),
                        null,
                        term.addr,
                    ),
                )
            }
        } else if (term != null && !term.conditional) {
            val target = blockIdOf(term.target)
            bodyStart = if (target != null && target in body && target != header) target else null
        } else {
            bodyStart = headerBlock.successors.firstOrNull { it in body && it != header }
        }

        // `loopexitcond off` keeps the literal `while (true) { if (!c) break; }` shape.
        if (!options.isOn("loopexitcond") && condition != null) {
            innerNodes.add(
                Node.If(
                    ExprUtil.negate(condition),
                    Node.Seq(listOf(Node.Break(addrOf(header)))),
                    null,
                    addrOf(header),
                ),
            )
            condition = null
        }

        if (bodyStart != null) {
            // `range` marks the block emitted and prepends its statements, so it must not be
            // emitted here or the walk would degrade to a goto.
            innerNodes.addAll(range(bodyStart, stops + exits + header, inner))
        }

        out.add(Node.While(condition, Node.Seq(innerNodes), headerBlock.start))

        val after = exits.firstOrNull { it !in stops }
        return after
    }

    private fun joinOf(from: Int, target: Int, fallthrough: Int?): Int? {
        val n = blocks.size
        val targetP = postdom.getOrNull(target) ?: return null
        if (fallthrough == null) return null
        if (fallthrough == target) return target
        val fallP = postdom.getOrNull(fallthrough) ?: return null
        // The virtual exit is n.
        if (targetP == n && fallP == n) return null
        if (targetP == fallP && targetP != -1 && targetP < n) return targetP
        return null
    }

    private fun blockIdOf(addr: Long?): Int? {
        if (addr == null) return null
        return func.blockIdAt(addr)
    }
}
