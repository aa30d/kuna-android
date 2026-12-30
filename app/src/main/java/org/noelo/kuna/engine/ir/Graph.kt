package org.noelo.kuna.engine.ir

/**
 * Graph utilities for P7: dominators, post-dominators and natural loops.
 * Block ids are dense (0..n-1) and match [FuncIR.blocks] indices.
 */
object Graph {

    fun dominators(func: FuncIR): IntArray {
        val n = func.blocks.size
        val dom = IntArray(n) { -1 }
        if (n == 0) return dom
        dom[0] = 0
        val entry = 0
        val order = reversePostOrder(func)
        var changed = true
        while (changed) {
            changed = false
            for (b in order) {
                if (b == entry) continue
                val preds = func.blocks[b].predecessors.filter { dom[it] != -1 }
                if (preds.isEmpty()) continue
                var newIdom = preds[0]
                for (p in preds.drop(1)) newIdom = intersect(dom, newIdom, p)
                if (dom[b] != newIdom) {
                    dom[b] = newIdom
                    changed = true
                }
            }
        }
        return dom
    }

    private fun intersect(dom: IntArray, a: Int, b: Int): Int {
        var x = a
        var y = b
        var guard = 0
        while (x != y && guard++ < 10_000) {
            while (x > y) x = dom[x].coerceAtLeast(0)
            while (y > x) y = dom[y].coerceAtLeast(0)
            if (dom[x] == -1 || dom[y] == -1) break
        }
        return x
    }

    fun postDominators(func: FuncIR): IntArray {
        val n = func.blocks.size
        val exit = n // virtual exit
        val pdom = IntArray(n) { -1 }
        if (n == 0) return pdom
        // Blocks with no successors post-dominate themselves.
        for (b in func.blocks) if (b.successors.isEmpty()) pdom[b.id] = exit
        var changed = true
        var guard = 0
        while (changed && guard++ < 100) {
            changed = false
            for (b in func.blocks.asReversed()) {
                if (b.successors.isEmpty()) continue
                val succs = b.successors.filter { pdom[it] != -1 }
                if (succs.isEmpty()) continue
                var newPdom = succs[0]
                for (s in succs.drop(1)) newPdom = intersectPdom(pdom, newPdom, s)
                if (pdom[b.id] != newPdom) {
                    pdom[b.id] = newPdom
                    changed = true
                }
            }
        }
        return pdom
    }

    private fun intersectPdom(pdom: IntArray, a: Int, b: Int): Int {
        var x = a
        var y = b
        var guard = 0
        while (x != y && guard++ < 10_000) {
            while (x < y) {
                if (x < 0) return y
                x = pdom[x]
            }
            while (y < x) {
                if (y < 0) return x
                y = pdom[y]
            }
        }
        return x
    }

    fun reversePostOrder(func: FuncIR): List<Int> {
        val visited = BooleanArray(func.blocks.size)
        val post = ArrayList<Int>(func.blocks.size)
        val stack = ArrayDeque<Pair<Int, Int>>()
        if (func.blocks.isEmpty()) return emptyList()
        stack.addLast(0 to 0)
        visited[0] = true
        while (stack.isNotEmpty()) {
            val (node, childIdx) = stack.removeLast()
            val succ = func.blocks[node].successors
            if (childIdx < succ.size) {
                stack.addLast(node to childIdx + 1)
                val next = succ[childIdx]
                if (!visited[next]) {
                    visited[next] = true
                    stack.addLast(next to 0)
                }
            } else {
                post.add(node)
            }
        }
        return post.asReversed()
    }

    /**
     * Loops as strongly connected components, keyed by header.
     *
     * gcc -O0 emits rotated loops (`jmp .cond` / `.body:` / `.cond:` / `jne .body`), whose
     * back edge does not satisfy the dominator test, so SCC membership is the reliable
     * signal. The header is the SCC member that dominates the rest.
     */
    fun naturalLoops(func: FuncIR): Map<Int, Set<Int>> {
        val dom = dominators(func)
        val rpo = reversePostOrder(func).withIndex().associate { (index, node) -> node to index }
        val loops = LinkedHashMap<Int, MutableSet<Int>>()
        for (scc in stronglyConnected(func)) {
            val selfLoop = scc.size == 1 && func.blocks[scc[0]].successors.contains(scc[0])
            if (scc.size == 1 && !selfLoop) continue
            val header = scc.firstOrNull { candidate -> scc.all { other -> dominates(dom, candidate, other) } }
                ?: scc.minByOrNull { rpo[it] ?: Int.MAX_VALUE }
                ?: continue
            loops[header] = scc.toMutableSet()
        }
        return loops
    }

    /** Kosaraju SCCs: iterative post-order, then a sweep of the reversed graph. */
    fun stronglyConnected(func: FuncIR): List<List<Int>> {
        val n = func.blocks.size
        if (n == 0) return emptyList()
        val visited = BooleanArray(n)
        val post = ArrayList<Int>(n)
        for (start in 0 until n) {
            if (visited[start]) continue
            val stack = ArrayDeque<IntArray>()
            stack.addLast(intArrayOf(start, 0))
            visited[start] = true
            while (stack.isNotEmpty()) {
                val frame = stack.last()
                val node = frame[0]
                val children = func.blocks[node].successors
                if (frame[1] < children.size) {
                    val next = children[frame[1]]
                    frame[1] = frame[1] + 1
                    if (!visited[next]) {
                        visited[next] = true
                        stack.addLast(intArrayOf(next, 0))
                    }
                } else {
                    stack.removeLast()
                    post.add(node)
                }
            }
        }

        val assigned = BooleanArray(n)
        val components = ArrayList<List<Int>>()
        for (i in post.indices.asReversed()) {
            val node = post[i]
            if (assigned[node]) continue
            val component = ArrayList<Int>()
            val stack = ArrayDeque<Int>()
            stack.addLast(node)
            assigned[node] = true
            while (stack.isNotEmpty()) {
                val x = stack.removeLast()
                component.add(x)
                for (pred in func.blocks[x].predecessors) {
                    if (!assigned[pred]) {
                        assigned[pred] = true
                        stack.addLast(pred)
                    }
                }
            }
            components.add(component)
        }
        return components
    }

    fun dominates(dom: IntArray, a: Int, b: Int): Boolean {
        if (a == b) return true
        var x = b
        var guard = 0
        while (x >= 0 && guard++ < 10_000) {
            if (x == a) return true
            x = dom[x]
        }
        return false
    }
}
