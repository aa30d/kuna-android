package org.noelo.kuna.engine.lift

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryFormat
import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.NameResolver
import org.noelo.kuna.engine.disasm.FlowKind
import org.noelo.kuna.engine.disasm.Instruction
import org.noelo.kuna.engine.disasm.Operand
import org.noelo.kuna.engine.ir.BasicBlock
import org.noelo.kuna.engine.ir.BinOp
import org.noelo.kuna.engine.ir.CastKind
import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.ir.RegisterEffects
import org.noelo.kuna.engine.ir.Stmt
import org.noelo.kuna.engine.ir.UnOp
import org.noelo.kuna.engine.ir.VarKind

/**
 * P2 lift: decoded instructions -> statement IR with symbolic register values.
 *
 * Register values stay symbolic inside a block (so `eax = x + 1; store [rbp-8], eax`
 * becomes `local_8 = x + 1`), and are materialised only where a block boundary or a call
 * forces a spill. That keeps the C output close to source shape without a full SSA build.
 */
class Lifter(
    private val image: BinaryImage,
    private val resolver: NameResolver,
) {

    private val arch: Arch = image.arch
    private val ptrSize: Int = arch.pointerSize

    private val argRegs: List<String> = when {
        arch == Arch.AARCH64 -> RegisterEffects.armArgRegs
        arch == Arch.X86_32 -> emptyList() // cdecl passes arguments on the stack
        image.format == BinaryFormat.PE -> RegisterEffects.x86ArgRegsWin64
        else -> RegisterEffects.x86ArgRegsSysV
    }

    private val callerSaved: List<String> = when (arch) {
        Arch.AARCH64 -> RegisterEffects.armCallerSaved
        else -> RegisterEffects.x86CallerSaved
    }

    private val returnReg: String = if (arch == Arch.AARCH64) "x0" else "rax"

    // per-function state
    private lateinit var func: FuncIR
    private var rspDelta = 0L
    private val pushStack = ArrayDeque<Expr>()
    private var wroteReturnReg = false
    private var sawFrameSetup = false

    // per-block state
    private val regs = HashMap<String, Expr>()
    private val pending = LinkedHashMap<String, Expr>()
    private lateinit var block: BasicBlock
    private var cmpLeft: Expr? = null
    private var cmpRight: Expr? = null
    private var cmpIsTest = false

    fun lift(target: FuncIR) {
        func = target
        for (b in target.blocks) liftBlock(b)
        // A function whose last block falls through into nowhere ends with a bare return.
        val last = target.blocks.lastOrNull()
        if (last != null && last.instructions.lastOrNull()?.flow == FlowKind.FALLTHROUGH) {
            if (last.stmts.none { it is Stmt.Return }) {
                last.stmts.add(Stmt.Return(if (wroteReturnReg) varRef(returnReg, ptrSize) else null, last.end))
            }
        }
    }

    private fun liftBlock(b: BasicBlock) {
        block = b
        regs.clear()
        pending.clear()
        cmpLeft = null
        cmpRight = null
        cmpIsTest = false

        for (insn in b.instructions) {
            try {
                liftInstruction(insn)
            } catch (e: Exception) {
                func.unsupportedCount++
                b.stmts.add(Stmt.Unsupported(insn.text, insn.addr))
                func.notes.add(
                    org.noelo.kuna.engine.ir.PhaseNote("P2", insn.addr, "lift failed: ${e.message ?: e::class.simpleName}"),
                )
            }
        }
        flushLiveOut()
    }

    // --- helpers ---------------------------------------------------------------------------

    private fun varRef(key: String, size: Int, kind: VarKind = VarKind.REGISTER, offset: Long = 0): Expr {
        func.variable(key, size, kind, offset)
        return Expr.VarRef(key, size, kind, offset)
    }

    private fun stackKey(offset: Long) = "stk:$offset"

    private fun stackVar(offset: Long, size: Int): Expr =
        varRef(stackKey(offset), size, VarKind.STACK, offset)

    private fun readReg(name: String, size: Int = 0): Expr {
        val canonical = RegisterEffects.canonical(name, arch)
        regs[canonical]?.let { return it }
        val width = if (size != 0) size else ptrSize
        return varRef(canonical, width)
    }

    /** Stack slot offset for a frame-relative operand, or null when it is not frame-relative. */
    private fun stackOffsetOf(mem: Operand.Mem): Long? {
        if (mem.index != null) return null
        val base = mem.base ?: return null
        if (!RegisterEffects.isFramePointer(base, arch)) return null
        if (mem.absolute != null) return null
        return if (RegisterEffects.isStackRegister(base, arch)) mem.disp + rspDelta else mem.disp
    }

    private fun addressExpr(mem: Operand.Mem, sizeHint: Int = ptrSize): Expr {
        var expr: Expr? = null
        val base = mem.base
        if (base != null && !RegisterEffects.isFramePointer(base, arch)) {
            expr = readReg(base, ptrSize)
        } else if (base != null && mem.absolute == null && stackOffsetOf(mem) == null) {
            expr = readReg(base, ptrSize)
        }
        if (expr == null && mem.absolute != null) {
            return globalAddress(mem.absolute)
        }
        if (mem.index != null) {
            var indexExpr: Expr = readReg(mem.index, ptrSize)
            if (mem.scale != 1) indexExpr = Expr.Bin(BinOp.MUL, indexExpr, Expr.Const(mem.scale.toLong(), 8), ptrSize)
            expr = if (expr == null) indexExpr else Expr.Bin(BinOp.ADD, expr, indexExpr, ptrSize)
        }
        if (mem.disp != 0L) {
            expr = if (expr == null) Expr.Const(mem.disp, 8) else Expr.Bin(BinOp.ADD, expr, Expr.Const(mem.disp, 8), ptrSize)
        }
        return expr ?: Expr.Const(0, 8)
    }

    private fun globalAddress(addr: Long): Expr {
        val name = resolver.global(addr)
        val str = resolver.string(addr)
        return Expr.GlobalAddr(addr, ptrSize, name ?: "dat_%x".format(addr), str)
    }

    private fun readMem(mem: Operand.Mem): Expr {
        val stack = stackOffsetOf(mem)
        if (stack != null) return stackVar(stack, mem.size)
        val abs = mem.absolute
        if (abs != null && mem.index == null) {
            val name = resolver.global(abs) ?: "dat_%x".format(abs)
            return Expr.Global(abs, mem.size, name)
        }
        return Expr.Load(addressExpr(mem), mem.size)
    }

    private fun readOperand(op: Operand): Expr = when (op) {
        is Operand.Reg -> readReg(op.name, op.size)
        is Operand.Imm -> Expr.Const(op.value, 8)
        is Operand.Rel -> Expr.Const(op.target, 8)
        is Operand.Mem -> readMem(op)
    }

    private fun writeOperand(op: Operand, value: Expr, addr: Long) {
        when (op) {
            is Operand.Reg -> {
                val canonical = RegisterEffects.canonical(op.name, arch)
                if (canonical == returnReg) wroteReturnReg = true
                regs[canonical] = value
                pending[canonical] = value
            }
            is Operand.Mem -> {
                val stack = stackOffsetOf(op)
                if (stack != null) {
                    block.stmts.add(Stmt.Assign(stackVar(stack, op.size), value, addr))
                } else {
                    val abs = op.absolute
                    if (abs != null && op.index == null) {
                        val name = resolver.global(abs) ?: "dat_%x".format(abs)
                        block.stmts.add(Stmt.Assign(Expr.Global(abs, op.size, name), value, addr))
                    } else {
                        block.stmts.add(Stmt.Store(addressExpr(op), value, op.size, addr))
                    }
                }
            }
            else -> {}
        }
    }

    private fun emitAssign(dst: Expr, src: Expr, addr: Long) {
        block.stmts.add(Stmt.Assign(dst, src, addr))
    }

    private fun flushLiveOut() {
        for ((key, value) in pending) {
            if (key in block.liveOut) {
                block.stmts.add(Stmt.Assign(varRef(key, value.size), value, block.instructions.lastOrNull()?.addr ?: block.start))
            }
        }
        pending.clear()
    }

    private fun setFlags(left: Expr, right: Expr, isTest: Boolean) {
        cmpLeft = left
        cmpRight = right
        cmpIsTest = isTest
    }

    private fun condFor(cc: String): Expr? {
        var left = cmpLeft
        var right = cmpRight
        if (left == null || right == null) return null
        if (cmpIsTest) {
            left = Expr.Bin(BinOp.AND, left, right, left.size)
            right = Expr.Const(0, left.size)
        }
        return when (cc) {
            "e", "z", "eq" -> Expr.Bin(BinOp.EQ, left, right, ptrSize)
            "ne", "nz" -> Expr.Bin(BinOp.NE, left, right, ptrSize)
            "l", "nge", "lt", "mi" -> Expr.Bin(BinOp.LT, left, right, ptrSize)
            "le", "ng" -> Expr.Bin(BinOp.LE, left, right, ptrSize)
            "g", "nle", "gt" -> Expr.Bin(BinOp.GT, left, right, ptrSize)
            "ge", "nl" -> Expr.Bin(BinOp.GE, left, right, ptrSize)
            "b", "nae", "c", "lo", "cc" -> Expr.Bin(BinOp.LTU, left, right, ptrSize)
            "be", "na", "ls" -> Expr.Bin(BinOp.LEU, left, right, ptrSize)
            "a", "nbe", "hi" -> Expr.Bin(BinOp.GTU, left, right, ptrSize)
            "ae", "nb", "nc", "hs", "cs" -> Expr.Bin(BinOp.GEU, left, right, ptrSize)
            "s", "ns", "o", "no", "p", "np" -> null
            else -> null
        }
    }

    private fun collectArgs(): List<Expr> {
        if (arch == Arch.X86_32) {
            val out = pushStack.toList().asReversed()
            pushStack.clear()
            return out
        }
        val out = ArrayList<Expr>()
        for (reg in argRegs) {
            val value = regs[reg] ?: break
            out.add(value)
        }
        // A trailing all-zero argument is usually a missing source value, not a real 0.
        return out
    }

    private fun clobberRegisters() {
        for (reg in callerSaved) {
            if (reg != returnReg) regs.remove(reg)
        }
    }

    // --- instruction translation ------------------------------------------------------------

    private fun liftInstruction(insn: Instruction) {
        val m = insn.mnemonic
        val ops = insn.operands

        when (insn.flow) {
            FlowKind.CALL -> {
                liftCall(insn)
                return
            }
            FlowKind.RETURN -> {
                val value = if (wroteReturnReg) regs[returnReg] ?: varRef(returnReg, ptrSize) else null
                block.stmts.add(Stmt.Return(value, insn.addr))
                return
            }
            FlowKind.JUMP -> {
                flushLiveOut()
                block.stmts.add(Stmt.Branch(insn.target ?: 0, false, null, insn.addr))
                return
            }
            FlowKind.COND_JUMP -> {
                flushLiveOut()
                val cc = insn.condition ?: conditionFromMnemonic(m, ops)
                val cond = if (m == "cbz" || m == "cbnz" || m == "tbz" || m == "tbnz") {
                    directCondition(m, ops)
                } else {
                    condFor(cc ?: "")
                }
                if (cond != null && insn.target != null) {
                    block.stmts.add(Stmt.Branch(insn.target, true, cond, insn.addr))
                } else {
                    func.notes.add(
                        org.noelo.kuna.engine.ir.PhaseNote("P2", insn.addr, "unmodelled condition '${insn.text}'"),
                    )
                    block.stmts.add(Stmt.Branch(insn.target ?: 0, true, null, insn.addr))
                }
                return
            }
            FlowKind.STOP, FlowKind.INTERRUPT -> {
                if (m == "int3" || m == "ud2" || m == "hlt") return
                // syscall/svc/int fall through to the mnemonic switch, which models them as a
                // call into the kernel rather than reporting them as unmodelled.
                if (m != "syscall" && m != "svc" && m != "sysenter" && m != "int") {
                    block.stmts.add(Stmt.Unsupported(insn.text, insn.addr))
                    return
                }
            }
            else -> {}
        }

        when (m) {
            "nop", "endbr64", "endbr32", "cld", "std", "clc", "stc", "cmc", "sahf", "lahf",
            "mfence", "lfence", "sfence", "fence", "pause", "paciasp", "autiasp", "pacibsp",
            "autibsp", "cbtw", "prefetch", "prefetchnta", "emms", "rsm", "rdtsc",
            -> Unit

            "mov", "movabs" -> if (ops.size >= 2) {
                val src = readOperand(ops[1])
                writeOperand(ops[0], src, insn.addr)
            }

            "movzx" -> if (ops.size >= 2) {
                val dstSize = sizeOf(ops[0], 4)
                writeOperand(
                    ops[0],
                    Expr.Cast(readOperand(ops[1]), dstSize, CastKind.ZERO_EXTEND),
                    insn.addr,
                )
            }

            "movsx", "movsxd" -> if (ops.size >= 2) {
                val dstSize = sizeOf(ops[0], 8)
                writeOperand(
                    ops[0],
                    Expr.Cast(readOperand(ops[1]), dstSize, CastKind.SIGN_EXTEND),
                    insn.addr,
                )
            }

            "lea" -> if (ops.size >= 2) {
                val mem = ops[1] as? Operand.Mem
                if (mem != null) {
                    val addr = mem.absolute
                    val value = if (addr != null && mem.index == null) globalAddress(addr) else addressExpr(mem)
                    writeOperand(ops[0], value, insn.addr)
                }
            }

            "add", "sub", "and", "or", "xor", "adc", "sbb", "shl", "shr", "sar", "sal", "rol", "ror",
            "lsl", "lsr", "asr", "lslv", "lsrv", "asrv", "rorv",
            "adds", "subs", "orr", "eor", "bic", "orn", "eon", "bics", "cmp", "cmn", "tst", "test",
            -> liftAlu(m, ops, insn)

            "inc", "dec", "neg", "not" -> if (ops.isNotEmpty()) {
                val current = readOperand(ops[0])
                val result = when (m) {
                    "inc" -> Expr.Bin(BinOp.ADD, current, Expr.Const(1, current.size), current.size)
                    "dec" -> Expr.Bin(BinOp.SUB, current, Expr.Const(1, current.size), current.size)
                    "neg" -> Expr.Un(UnOp.NEG, current, current.size)
                    else -> Expr.Un(UnOp.NOT, current, current.size)
                }
                setFlags(result, Expr.Const(0, result.size), false)
                writeOperand(ops[0], result, insn.addr)
            }

            "imul", "mul", "div", "idiv" -> liftMultiply(m, ops, insn)

            "movz", "movn", "movk" -> {
                val dst = ops.getOrNull(0)
                val imm = ops.getOrNull(1) as? Operand.Imm
                if (dst != null && imm != null) {
                    val value = if (m == "movn") (imm.value.inv() and maskFor(sizeOf(dst, 8))) else imm.value
                    writeOperand(dst, Expr.Const(value, sizeOf(dst, 8)), insn.addr)
                }
            }

            "adr", "adrp" -> {
                val dst = ops.getOrNull(0)
                val imm = ops.getOrNull(1) as? Operand.Imm
                if (dst != null && imm != null) writeOperand(dst, globalAddress(imm.value), insn.addr)
            }

            "sete", "setne", "setl", "setle", "setg", "setge", "setb", "setbe", "seta", "setae",
            "sets", "setns", "seto", "setno", "setp", "setnp", "setc", "setz", "setnz",
            -> if (ops.isNotEmpty()) {
                val cc = m.removePrefix("set")
                val cond = condFor(cc)
                if (cond != null) {
                    writeOperand(
                        ops[0],
                        Expr.Select(cond, Expr.Const(1, 1), Expr.Const(0, 1), 1),
                        insn.addr,
                    )
                }
            }

            "cmove", "cmovne", "cmovl", "cmovle", "cmovg", "cmovge", "cmovb", "cmovbe", "cmova", "cmovae",
            "cmovs", "cmovns", "cmovz", "cmovnz",
            -> if (ops.size >= 2) {
                val cc = m.removePrefix("cmov")
                val cond = condFor(cc)
                if (cond != null) {
                    val size = sizeOf(ops[0], 4)
                    writeOperand(
                        ops[0],
                        Expr.Select(cond, readOperand(ops[1]), readOperand(ops[0]), size),
                        insn.addr,
                    )
                }
            }

            "csel", "csinc", "csinv", "csneg" -> if (ops.size >= 4) {
                val cc = (ops[3] as? Operand.Reg)?.name?.lowercase() ?: ""
                val cond = condFor(cc)
                val size = sizeOf(ops[0], 8)
                if (cond != null) {
                    val a = readOperand(ops[1])
                    val b = readOperand(ops[2])
                    writeOperand(ops[0], Expr.Select(cond, a, b, size), insn.addr)
                }
            }

            "sxtb", "sxth", "sxtw", "uxtb", "uxth", "uxtw", "ubfm", "sbfm", "bfm",
            -> if (ops.size >= 2) {
                val size = sizeOf(ops[0], 8)
                val kind = if (m.startsWith("s")) CastKind.SIGN_EXTEND else CastKind.ZERO_EXTEND
                writeOperand(ops[0], Expr.Cast(readOperand(ops[1]), size, kind), insn.addr)
            }

            "cdqe", "cqo", "cdq", "cwde" -> {
                val value = readReg("rax", 8)
                writeReg(returnReg, Expr.Cast(value, 8, if (m == "cdqe") CastKind.SIGN_EXTEND else CastKind.TRUNCATE), insn.addr)
            }

            "push" -> {
                if (arch == Arch.X86_32 || arch == Arch.X86_64) {
                    rspDelta -= 8
                    if (ops.isNotEmpty() && block.instructions.firstOrNull() !== insn) {
                        pushStack.addLast(readOperand(ops[0]))
                    }
                } else if (ops.isNotEmpty()) {
                    pushStack.addLast(readOperand(ops[0]))
                }
            }

            "pop" -> {
                rspDelta += 8
                if (pushStack.isNotEmpty()) pushStack.removeLast()
            }

            "leave" -> rspDelta = 0

            "ldr", "ldrb", "ldrh", "ldrsb", "ldrsh", "ldrsw", "ldur", "ldp" -> liftLoad(m, ops, insn)

            "str", "strb", "strh", "stur", "stp" -> liftStore(m, ops, insn)

            "b", "bl", "br", "blr", "cbz", "cbnz", "tbz", "tbnz" -> Unit

            "syscall", "sysenter", "int", "svc" -> {
                // The Linux ABI: number in rax (x86-64) or x8 (AArch64), then up to six
                // argument registers, result in rax/x0.
                val numeric = if (arch == Arch.AARCH64) "x8" else "rax"
                val argRegs = if (arch == Arch.AARCH64) {
                    listOf("x0", "x1", "x2", "x3", "x4", "x5")
                } else {
                    listOf("rdi", "rsi", "rdx", "r10", "r8", "r9")
                }
                val args = ArrayList<Expr>(7)
                args.add(readReg(numeric, ptrSize))
                for (r in argRegs) {
                    // Only registers that were actually set are arguments; stopping at the
                    // first gap keeps `syscall(1, a0, a1, a2)` free of unused slots.
                    if (!regs.containsKey(r)) break
                    args.add(readReg(r, ptrSize))
                }
                val call = Expr.Call(null, "syscall", args, ptrSize, returnsValue = true)
                block.stmts.add(Stmt.CallStmt(call, insn.addr))
                writeOperand(Operand.Reg(returnReg, ptrSize), call, insn.addr)
            }

            "bswap" -> if (ops.isNotEmpty()) {
                block.stmts.add(Stmt.Unsupported(insn.text, insn.addr))
                func.unsupportedCount++
            }

            else -> {
                func.unsupportedCount++
                block.stmts.add(Stmt.Unsupported(insn.text, insn.addr))
            }
        }
    }

    private fun liftCall(insn: Instruction) {
        flushLiveOut()
        val target = insn.target
        val name = target?.let { resolver.function(it) }
        val args = collectArgs()
        val call = Expr.Call(target, name, args, ptrSize, returnsValue = true)
        block.stmts.add(Stmt.CallStmt(call, insn.addr))
        clobberRegisters()
        regs[returnReg] = call
        pending[returnReg] = call
        wroteReturnReg = true
        // An indirect call through a global slot still names the slot for readability.
        if (target == null) {
            func.notes.add(
                org.noelo.kuna.engine.ir.PhaseNote("P4", insn.addr, "indirect call: ${insn.text}"),
            )
        }
    }

    private fun liftAlu(m: String, ops: List<Operand>, insn: Instruction) {
        val isArm = ops.size >= 3 && arch == Arch.AARCH64
        val setFlags = m.endsWith("s") || m == "cmp" || m == "cmn" || m == "tst"
        val base = when (m) {
            "add", "adds" -> BinOp.ADD
            "sub", "subs", "cmp", "cmn" -> BinOp.SUB
            "and", "ands", "tst", "bic", "bics" -> BinOp.AND
            "or", "orr", "orn" -> BinOp.OR
            "xor", "eor", "eon" -> BinOp.XOR
            "adc", "sbb" -> BinOp.ADD
            "shl", "lsl", "lslv", "sal" -> BinOp.SHL
            "shr", "lsr", "lsrv" -> BinOp.SHR
            "sar", "asr", "asrv" -> BinOp.SAR
            "rol", "ror", "rorv" -> BinOp.SHR
            else -> BinOp.ADD
        }

        if (m == "cmp" || m == "cmn" || m == "tst" || m == "test") {
            val left = readOperand(ops[0])
            val right = readOperand(ops.getOrElse(1) { ops[0] })
            setFlags(left, right, m == "tst" || m == "test")
            return
        }

        var dstOp: Operand? = null
        var leftOp: Operand?
        var rightOp: Operand?
        if (isArm) {
            dstOp = ops[0]
            leftOp = ops[1]
            rightOp = ops.getOrNull(2)
        } else {
            if (ops.isEmpty()) return
            dstOp = ops[0]
            leftOp = ops[0]
            rightOp = ops.getOrNull(1)
        }
        val size = sizeOf(dstOp, if (arch == Arch.AARCH64) 8 else 4)
        var left = leftOp?.let { readOperand(it) } ?: return
        var right = rightOp?.let { readOperand(it) } ?: return
        if ((m == "bic" || m == "bics" || m == "orn" || m == "eon") && right is Expr.Const) {
            right = Expr.Const(right.value.inv() and maskFor(right.size), right.size)
        }
        val result = Expr.Bin(base, left, right, size)
        setFlags(result, Expr.Const(0, size), false)
        if (dstOp != null) writeOperand(dstOp, result, insn.addr)
    }

    private fun liftMultiply(m: String, ops: List<Operand>, insn: Instruction) {
        when (m) {
            "imul", "mul", "madd", "msub" -> {
                val dst = ops[0]
                val size = sizeOf(dst, if (arch == Arch.AARCH64) 8 else 4)
                val a: Expr
                val b: Expr
                if (ops.size >= 3) {
                    a = readOperand(ops[1])
                    b = readOperand(ops[2])
                } else {
                    a = readOperand(dst)
                    b = readOperand(ops.getOrNull(1) ?: dst)
                }
                var result: Expr = Expr.Bin(BinOp.MUL, a, b, size)
                if (m == "msub" && ops.size >= 4) {
                    result = Expr.Bin(BinOp.SUB, readOperand(ops[3]), result, size)
                } else if (m == "madd" && ops.size >= 4) {
                    result = Expr.Bin(BinOp.ADD, readOperand(ops[3]), result, size)
                }
                writeOperand(dst, result, insn.addr)
            }
            "div", "idiv", "udiv", "sdiv" -> {
                val size = if (arch == Arch.AARCH64) 8 else 4
                val divisor = ops.firstOrNull()?.let { readOperand(it) } ?: return
                val dividend = readReg(returnReg, size)
                val op = if (m == "udiv" || m == "div") BinOp.DIV else BinOp.SDIV
                writeReg(returnReg, Expr.Bin(op, dividend, divisor, size), insn.addr)
            }
        }
    }

    private fun liftLoad(m: String, ops: List<Operand>, insn: Instruction) {
        val dst = ops.getOrNull(0) as? Operand.Reg ?: return
        val mem = ops.getOrNull(1) as? Operand.Mem
        if (mem == null) {
            func.unsupportedCount++
            block.stmts.add(Stmt.Unsupported(insn.text, insn.addr))
            return
        }
        if (m == "ldp") {
            val second = ops.getOrNull(1) as? Operand.Reg ?: return
            val memOp = ops.getOrNull(2) as? Operand.Mem ?: return
            writeReg(RegisterEffects.canonical(dst.name, arch), readMem(memOp), insn.addr)
            val shifted = Operand.Mem(memOp.base, memOp.index, memOp.scale, memOp.disp + memOp.size, memOp.size, memOp.absolute)
            writeReg(RegisterEffects.canonical(second.name, arch), readMem(shifted), insn.addr)
            return
        }
        val value = readMem(mem)
        val signed = m.startsWith("ldrs")
        writeOperand(dst, if (signed) Expr.Cast(value, sizeOf(dst, 8), CastKind.SIGN_EXTEND) else value, insn.addr)
    }

    private fun liftStore(m: String, ops: List<Operand>, insn: Instruction) {
        if (m == "stp") {
            val a = ops.getOrNull(0) as? Operand.Reg ?: return
            val b = ops.getOrNull(1) as? Operand.Reg ?: return
            val mem = ops.getOrNull(2) as? Operand.Mem ?: return
            val canonA = RegisterEffects.canonical(a.name, arch)
            val canonB = RegisterEffects.canonical(b.name, arch)
            if (canonA == "x29" && canonB == "x30") {
                sawFrameSetup = true
                rspDelta += mem.disp
                return
            }
            writeMem(mem, readReg(canonA, a.size), insn.addr)
            val shifted = Operand.Mem(mem.base, mem.index, mem.scale, mem.disp + mem.size, mem.size, mem.absolute)
            writeMem(shifted, readReg(canonB, b.size), insn.addr)
            return
        }
        val src = ops.getOrNull(0) as? Operand.Reg ?: return
        val mem = ops.getOrNull(1) as? Operand.Mem ?: return
        writeMem(mem, readReg(RegisterEffects.canonical(src.name, arch), src.size), insn.addr)
    }

    private fun writeMem(mem: Operand.Mem, value: Expr, addr: Long) {
        val stack = stackOffsetOf(mem)
        if (stack != null) {
            block.stmts.add(Stmt.Assign(stackVar(stack, mem.size), value, addr))
            return
        }
        val abs = mem.absolute
        if (abs != null && mem.index == null) {
            val name = resolver.global(abs) ?: "dat_%x".format(abs)
            block.stmts.add(Stmt.Assign(Expr.Global(abs, mem.size, name), value, addr))
            return
        }
        block.stmts.add(Stmt.Store(addressExpr(mem), value, mem.size, addr))
    }

    private fun writeReg(name: String, value: Expr, addr: Long) {
        val canonical = RegisterEffects.canonical(name, arch)
        if (canonical == returnReg) wroteReturnReg = true
        regs[canonical] = value
        pending[canonical] = value
    }

    private fun directCondition(m: String, ops: List<Operand>): Expr? {
        val value = ops.firstOrNull()?.let { readOperand(it) } ?: return null
        return when (m) {
            "cbz" -> Expr.Bin(BinOp.EQ, value, Expr.Const(0, value.size), value.size)
            "cbnz" -> Expr.Bin(BinOp.NE, value, Expr.Const(0, value.size), value.size)
            "tbz", "tbnz" -> {
                val bit = (ops.getOrNull(1) as? Operand.Imm)?.value ?: return null
                val masked = Expr.Bin(BinOp.AND, value, Expr.Const(1L shl bit.toInt(), value.size), value.size)
                if (m == "tbz") {
                    Expr.Bin(BinOp.EQ, masked, Expr.Const(0, value.size), value.size)
                } else {
                    Expr.Bin(BinOp.NE, masked, Expr.Const(0, value.size), value.size)
                }
            }
            else -> null
        }
    }

    private fun conditionFromMnemonic(m: String, ops: List<Operand>): String? = when {
        m.startsWith("j") -> m.removePrefix("j")
        m.startsWith("b.") -> m.removePrefix("b.")
        else -> null
    }

    private fun sizeOf(op: Operand?, fallback: Int): Int = when (op) {
        is Operand.Reg -> if (op.size != 0) op.size else fallback
        is Operand.Mem -> if (op.size != 0) op.size else fallback
        else -> fallback
    }

    private fun maskFor(size: Int): Long = if (size >= 8) -1L else (1L shl (size * 8)) - 1

}
