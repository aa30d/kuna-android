package org.noelo.kuna.engine.ir

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.disasm.Disassembler
import org.noelo.kuna.engine.disasm.FlowKind

/**
 * P2's flow-recovery half: turn a linear instruction stream into basic blocks, wire the
 * successors, and compute register liveness (the input to SSA-ish materialisation in P3).
 */
object CfgBuilder {

    const val MAX_BLOCKS = 512
    const val MAX_BLOCK_INSTRUCTIONS = 400

    fun build(
        func: FuncIR,
        image: BinaryImage,
        disasm: Disassembler,
        limit: Long = Long.MAX_VALUE,
        maxInstructions: Int = 20000,
    ): Unit {
        val arch = image.arch
        val seen = LinkedHashMap<Long, BasicBlock>()
        val work = ArrayDeque<Long>()
        var decoded = 0

        fun blockFor(addr: Long): BasicBlock? {
            seen[addr]?.let { return it }
            if (!image.isExecutable(addr)) return null
            if (addr >= limit) return null
            if (seen.size >= MAX_BLOCKS) return null
            val block = func.addBlock(BasicBlock(seen.size, addr))
            seen[addr] = block
            work.addLast(addr)
            return block
        }

        blockFor(func.address) ?: return

        while (work.isNotEmpty() && decoded < maxInstructions) {
            val start = work.removeFirst()
            val block = seen[start] ?: continue
            var addr = start
            while (true) {
                if (addr >= limit) break
                if (addr != start && seen.containsKey(addr)) break
                val insn = disasm.decodeAt(addr) ?: break
                block.instructions.add(insn)
                addr = insn.end
                decoded++
                if (insn.flow != FlowKind.FALLTHROUGH) break
                if (block.instructions.size >= MAX_BLOCK_INSTRUCTIONS) break
                if (decoded >= maxInstructions) break
            }
            block.end = addr
            val last = block.instructions.lastOrNull() ?: continue

            val (reads, writes) = LinkedHashSet<String>() to LinkedHashSet<String>()
            for (insn in block.instructions) {
                val (r, w) = RegisterEffects.readsWrites(insn, arch)
                // Canonical names ("rax", not "eax"): the lifter keys its value map the same
                // way, so liveness and value materialisation have to agree or a live value is
                // never spilled and reads become uninitialised variables.
                for (name in r) {
                    val key = RegisterEffects.canonical(name, arch)
                    if (key !in writes) block.uses.add(key)
                    reads.add(key)
                }
                for (name in w) {
                    val key = RegisterEffects.canonical(name, arch)
                    block.defs.add(key)
                    writes.add(key)
                }
            }

            when (last.flow) {
                FlowKind.JUMP -> {
                    last.target?.let { t -> blockFor(t)?.let { block.addSuccessor(it.id) } }
                }
                FlowKind.COND_JUMP -> {
                    last.target?.let { t -> blockFor(t)?.let { block.addSuccessor(it.id) } }
                    blockFor(addr)?.let { block.addSuccessor(it.id) }
                }
                // A call returns, so execution continues at the next instruction. Leaving
                // this out truncated every function at its first call.
                FlowKind.FALLTHROUGH, FlowKind.CALL, FlowKind.INTERRUPT -> {
                    blockFor(addr)?.let { block.addSuccessor(it.id) }
                }
                else -> {}
            }
            func.instructionCount += block.instructions.size
        }

        for (b in func.blocks) {
            for (s in b.successors) {
                func.blocks[s].predecessors.add(b.id)
            }
        }
        liveness(func)
    }

    /** Classic backwards liveness fixpoint over register keys. */
    private fun liveness(func: FuncIR) {
        var changed = true
        var guard = 0
        while (changed && guard++ < 200) {
            changed = false
            for (block in func.blocks.asReversed()) {
                val liveOut = HashSet<String>()
                for (s in block.successors) liveOut.addAll(func.blocks[s].liveIn)
                // liveIn = uses ∪ (liveOut \ defs). A definition only kills liveness for
                // values that reach the end of the block; removing every def from `uses`
                // killed the live-in of a register that is read *before* being redefined
                // (the return register of a call, then a call in the same block).
                val liveIn = LinkedHashSet(block.uses)
                liveIn.addAll(liveOut.filter { it !in block.defs })
                if (liveOut != block.liveOut || liveIn != block.liveIn) {
                    block.liveOut = liveOut
                    block.liveIn = liveIn
                    changed = true
                }
            }
        }
    }
}
