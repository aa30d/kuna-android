package org.noelo.kuna.engine.ir

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.disasm.FlowKind
import org.noelo.kuna.engine.disasm.Instruction
import org.noelo.kuna.engine.disasm.Operand

/** Register naming/aliasing and read-write effects, shared by the CFG builder and lifter. */
object RegisterEffects {

    private val x86Widths = arrayOf(
        // 64, 32, 16, 8
        listOf("rax", "eax", "ax", "al"),
        listOf("rcx", "ecx", "cx", "cl"),
        listOf("rdx", "edx", "dx", "dl"),
        listOf("rbx", "ebx", "bx", "bl"),
        listOf("rsp", "esp", "sp", "spl"),
        listOf("rbp", "ebp", "bp", "bpl"),
        listOf("rsi", "esi", "si", "sil"),
        listOf("rdi", "edi", "di", "dil"),
    )

    private val x86High = listOf("ah", "ch", "dh", "bh")

    private val gpr64 = (8..15).map { "r$it" }

    val x86ArgRegsSysV = listOf("rdi", "rsi", "rdx", "rcx", "r8", "r9")
    val x86ArgRegsWin64 = listOf("rcx", "rdx", "r8", "r9")
    val x86CallerSaved = listOf("rax", "rcx", "rdx", "rsi", "rdi", "r8", "r9", "r10", "r11")
    val armArgRegs = (0..7).map { "x$it" }
    val armCallerSaved = (0..18).map { "x$it" }

    fun canonical(name: String, arch: Arch): String {
        if (arch == Arch.AARCH64 || arch == Arch.ARM32) {
            val n = name.lowercase()
            if (n == "wsp") return "sp"
            if (n == "sp" || n == "xzr" || n == "wzr") return n
            if (n.length >= 2 && (n[0] == 'x' || n[0] == 'w') && n.drop(1).all { it.isDigit() }) {
                return "x" + n.drop(1)
            }
            return n
        }
        val n = name.lowercase()
        for (group in x86Widths) {
            if (group.contains(n)) return group[0]
        }
        val highIdx = x86High.indexOf(n)
        if (highIdx >= 0) return x86Widths[highIdx][0]
        if (n.length >= 2 && n[0] == 'r' && n.drop(1).takeWhile { it.isDigit() }.isNotEmpty()) {
            val digits = n.drop(1).takeWhile { it.isDigit() }
            return "r$digits"
        }
        return n
    }

    fun isFramePointer(name: String, arch: Arch): Boolean {
        val c = canonical(name, arch)
        return when (arch) {
            Arch.X86_64, Arch.X86_32 -> c == "rbp" || c == "rsp"
            Arch.AARCH64, Arch.ARM32 -> c == "x29" || c == "sp"
            else -> false
        }
    }

    fun isStackRegister(name: String, arch: Arch): Boolean {
        val c = canonical(name, arch)
        return when (arch) {
            Arch.X86_64, Arch.X86_32 -> c == "rsp"
            Arch.AARCH64, Arch.ARM32 -> c == "sp"
            else -> false
        }
    }

    private val noDestMnemonics = setOf(
        "cmp", "test", "cmpb", "cmpw", "cmpl", "cmpq", "tst", "cmn", "bt",
        "push", "pop", "jmp", "call", "ret", "retf", "nop", "leave", "cdqe", "cqo",
        "cwde", "cdq", "clc", "stc", "cld", "std", "cli", "sti", "hlt", "int3",
        "syscall", "sysenter", "ud2", "nopw", "endbr64", "endbr32", "paciasp", "autiasp",
        "pacibsp", "autibsp", "brk", "svc",
    )

    fun readsWrites(insn: Instruction, arch: Arch): Pair<Set<String>, Set<String>> {
        val reads = LinkedHashSet<String>()
        val writes = LinkedHashSet<String>()
        val mnemonic = insn.mnemonic

        fun addRead(name: String) {
            if (name.isEmpty() || name == "rip" || name == "x zr") return
            reads.add(canonical(name, arch))
        }

        for (op in insn.operands) {
            when (op) {
                is Operand.Reg -> addRead(op.name)
                is Operand.Mem -> {
                    op.base?.let { addRead(it) }
                    op.index?.let { addRead(it) }
                }
                else -> {}
            }
        }

        when (insn.flow) {
            FlowKind.CALL -> {
                // The callee clobbers caller-saved registers and defines the return register.
                val saved = if (arch == Arch.AARCH64) armCallerSaved else x86CallerSaved
                writes.addAll(saved)
                writes.add(if (arch == Arch.AARCH64) "x0" else "rax")
            }
            FlowKind.RETURN -> {
                reads.add(if (arch == Arch.AARCH64) "x0" else "rax")
            }
            else -> {}
        }

        val isStoreLike = mnemonic.startsWith("str") || mnemonic.startsWith("stp")
        val isLoadLike = mnemonic.startsWith("ldr") || mnemonic == "ldp"

        if (mnemonic !in noDestMnemonics && insn.flow != FlowKind.COND_JUMP &&
            insn.flow != FlowKind.JUMP && insn.flow != FlowKind.CALL && insn.flow != FlowKind.RETURN
        ) {
            val dst = insn.operands.firstOrNull()
            if (dst is Operand.Reg && !isStoreLike) {
                if (mnemonic !in setOf("cmp", "test", "tst", "bt", "cmn")) {
                    writes.add(canonical(dst.name, arch))
                }
            }
            if (isLoadLike && dst is Operand.Reg) writes.add(canonical(dst.name, arch))
            if (isStoreLike) {
                // The data register is only read.
                reads.addAll(writes)
                writes.clear()
            }
        }
        // A pure destination is a def, not a use; read-modify-write instructions keep both.
        val readModifyWrite = setOf(
            "add", "adds", "sub", "subs", "and", "ands", "or", "orr", "orn", "xor", "eor", "eon",
            "bic", "bics", "adc", "sbb", "shl", "shr", "sar", "sal", "rol", "ror", "inc", "dec",
            "neg", "not", "imul", "mul", "div", "idiv", "xchg", "cmpxchg", "xadd",
        )
        if (mnemonic !in readModifyWrite && !isStoreLike) {
            reads.removeAll(writes)
        }
        return reads to writes
    }
}
