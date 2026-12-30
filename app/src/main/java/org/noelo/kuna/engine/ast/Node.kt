package org.noelo.kuna.engine.ast

import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.Stmt

/**
 * P8's structured statement tree. Anything that cannot be structured becomes a label +
 * goto pair, which is exactly the quality signal Kuna's P8 tracks.
 */
sealed class Node {
    abstract val addr: Long

    open val children: List<Node> get() = emptyList()

    data class Seq(val items: List<Node>, override val addr: Long = 0) : Node() {
        override val children: List<Node> get() = items

        fun isEmpty(): Boolean = items.isEmpty()
    }

    data class If(
        val condition: Expr,
        val thenBranch: Seq,
        val elseBranch: Seq?,
        override val addr: Long,
    ) : Node() {
        override val children: List<Node>
            get() = listOfNotNull(thenBranch, elseBranch)
    }

    data class While(
        val condition: Expr?,
        val body: Seq,
        override val addr: Long,
        val label: String? = null,
    ) : Node() {
        override val children: List<Node> get() = listOf(body)
    }

    data class DoWhile(val body: Seq, val condition: Expr, override val addr: Long) : Node() {
        override val children: List<Node> get() = listOf(body)
    }

    data class Switch(
        val value: Expr,
        val cases: List<Pair<Long, Seq>>,
        val defaultBranch: Seq?,
        override val addr: Long,
    ) : Node() {
        override val children: List<Node>
            get() = cases.map { it.second } + listOfNotNull(defaultBranch)
    }

    data class Break(override val addr: Long) : Node()

    data class Continue(override val addr: Long) : Node()

    data class Label(val name: String, override val addr: Long) : Node()

    data class Goto(val label: String, override val addr: Long) : Node()

    data class Return(val value: Expr?, override val addr: Long) : Node()

    data class Do(val stmt: Stmt) : Node() {
        override val addr: Long get() = stmt.addr
    }

    data class Comment(val text: String, override val addr: Long) : Node()
}

/** Walks the tree in source order. */
fun Node.forEachNode(action: (Node) -> Unit) {
    action(this)
    for (child in children) child.forEachNode(action)
}
