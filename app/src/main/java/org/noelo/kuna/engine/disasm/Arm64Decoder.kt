package org.noelo.kuna.engine.disasm

import org.noelo.kuna.engine.BinaryImage

/**
 * AArch64 decoder. Covers the integer, load/store, branch and prologue instruction groups
 * that a decompiler front-end must see; anything else decodes as `.word`.
 */
class Arm64Decoder(private val image: BinaryImage) {

    private val condNames = arrayOf(
        "eq", "ne", "cs", "cc", "mi", "pl", "vs", "vc",
        "hi", "ls", "ge", "lt", "gt", "le", "al", "nv",
    )

    fun decode(addr: Long): Instruction {
        val raw = image.readUpTo(addr, 4)
        if (raw == null || raw.size < 4) return unknownWord(addr)
        val w = (raw[0].toLong() and 0xFF) or ((raw[1].toLong() and 0xFF) shl 8) or
            ((raw[2].toLong() and 0xFF) shl 16) or ((raw[3].toLong() and 0xFF) shl 24)
        val word = w.toInt()
        val sf = (word ushr 31) and 1
        fun x(i: Int): String = when {
            i == 31 -> if (sf == 1) "xzr" else "wzr"
            sf == 1 -> "x$i"
            else -> "w$i"
        }
        fun x64(i: Int): String = if (i == 31) "xzr" else "x$i"
        fun w64(i: Int): String = if (i == 31) "wzr" else "w$i"
        fun sp(i: Int): String = if (i == 31) if (sf == 1) "sp" else "wsp" else x(i)
        fun imm19Offset(): Long = ((word ushr 5) and 0x7FFFF).let { v ->
            val signExtended = if (v and 0x40000 != 0) v - 0x80000 else v
            signExtended.toLong() shl 2
        }
        fun imm26Offset(): Long {
            val v = word and 0x03FFFFFF
            val signExtended = if (v and 0x02000000 != 0) v - 0x04000000 else v
            return signExtended.toLong() shl 2
        }
        fun imm12(): Long = ((word ushr 10) and 0xFFF).toLong()
        fun imm9(): Long {
            val v = (word ushr 12) and 0x1FF
            return if (v and 0x100 != 0) (v - 0x200).toLong() else v.toLong()
        }
        fun hex(v: Long): String = if (v < 0) "-0x%x".format(-v) else "0x%x".format(v)

        fun emit(m: String, ops: List<Operand>, flow: FlowKind = FlowKind.FALLTHROUGH, target: Long? = null): Instruction =
            Instruction(
                addr = addr,
                length = 4,
                bytes = raw,
                mnemonic = m,
                operands = ops,
                flow = flow,
                target = target,
                text = m + (if (ops.isEmpty()) "" else " " + ops.joinToString(", ") { fmt(it) }),
            )

        fun reg(name: String, size: Int = 0) = Operand.Reg(
            name,
            if (size != 0) size else if (name.startsWith("w")) 4 else 8,
        )
        fun imm(v: Long) = Operand.Imm(v)
        fun memOf(base: String, disp: Long, size: Int) = Operand.Mem(base, null, 1, disp, size, null)

        // --- hints & system ---------------------------------------------------------------
        when (word) {
            0xD503201F.toInt() -> return emit("nop", emptyList())
            0xD503233F.toInt() -> return emit("paciasp", emptyList())
            0xD50323BF.toInt() -> return emit("autiasp", emptyList())
            0xD503237F.toInt() -> return emit("pacibsp", emptyList())
            0xD50323FF.toInt() -> return emit("autibsp", emptyList())
            0xD65F03C0.toInt() -> return emit("ret", emptyList(), FlowKind.RETURN)
        }

        // --- branches ---------------------------------------------------------------------
        if (word and 0xFC000000.toInt() == 0x14000000) {
            val t = addr + imm26Offset()
            return emit("b", listOf(Operand.Rel(t)), FlowKind.JUMP, t)
        }
        if (word and 0xFC000000.toInt() == 0x94000000.toInt()) {
            val t = addr + imm26Offset()
            return emit("bl", listOf(Operand.Rel(t)), FlowKind.CALL, t)
        }
        if (word and 0xFF000010.toInt() == 0x54000000) {
            val cond = condNames[(word and 0xF)]
            val t = addr + imm19Offset()
            return emit("b.$cond", listOf(Operand.Rel(t)), FlowKind.COND_JUMP, t)
        }
        if (word and 0x7E000000 == 0x34000000) {
            val isNz = (word and 0x01000000) != 0
            val t = addr + imm19Offset()
            val rt = x((word and 31))
            return emit(if (isNz) "cbnz" else "cbz", listOf(reg(rt), Operand.Rel(t)), FlowKind.COND_JUMP, t)
        }
        if (word and 0x7E000000 == 0x36000000) {
            val isNz = (word and 0x01000000) != 0
            val bit = ((word ushr 31) shl 5) or ((word ushr 19) and 0x1F)
            val t = addr + (((word ushr 5) and 0x3FFF).let { v ->
                val s = if (v and 0x2000 != 0) v - 0x4000 else v
                s.toLong() shl 2
            })
            return emit(
                if (isNz) "tbnz" else "tbz",
                listOf(reg(x((word and 31))), imm(bit.toLong()), Operand.Rel(t)),
                FlowKind.COND_JUMP,
                t,
            )
        }
        if (word and 0xFFFFFC1F.toInt() == 0xD65F0000.toInt()) {
            val rn = (word ushr 5) and 31
            return emit("ret", if (rn == 30) emptyList() else listOf(reg(x64(rn))), FlowKind.RETURN)
        }
        if (word and 0xFFFFFC1F.toInt() == 0xD61F0000.toInt()) {
            return emit("br", listOf(reg(x64((word ushr 5) and 31))), FlowKind.JUMP)
        }
        if (word and 0xFFFFFC1F.toInt() == 0xD63F0000.toInt()) {
            return emit("blr", listOf(reg(x64((word ushr 5) and 31))), FlowKind.CALL)
        }
        if (word and 0xFFE0001F.toInt() == 0xD4000001.toInt()) {
            return emit("svc", listOf(imm(((word ushr 5) and 0xFFFF).toLong())), FlowKind.INTERRUPT)
        }
        if (word and 0xFFE0001F.toInt() == 0xD4200000.toInt()) {
            return emit("brk", listOf(imm(((word ushr 5) and 0xFFFF).toLong())), FlowKind.STOP)
        }

        // --- move wide --------------------------------------------------------------------
        val top = word and 0x7F800000
        if (top == 0x52800000 || top == 0x12800000 || top == 0x72800000) {
            val opc = (word ushr 29) and 3
            val hw = (word ushr 21) and 3
            val imm16 = (word ushr 5) and 0xFFFF
            val shifted = imm16.toLong() shl (16 * hw)
            val rd = x((word and 31))
            val name = when (opc) {
                0 -> "movn"
                2 -> "movz"
                else -> "movk"
            }
            if (name == "movk") return emit("movk", listOf(reg(rd), imm(imm16.toLong()), imm(hw.toLong())))
            val value = if (opc == 0) (shifted.inv() and 0xFFFFFFFFL) else shifted
            return emit(name, listOf(reg(rd), imm(if (name == "movz") value else imm16.toLong())))
        }

        // --- adr / adrp -------------------------------------------------------------------
        if (word and 0x9F000000.toInt() == 0x10000000 || word and 0x9F000000.toInt() == 0x90000000.toInt()) {
            val isPage = (word and 0x80000000.toInt()) != 0
            val immlo = (word ushr 29) and 3
            val immhi = (word ushr 5) and 0x7FFFF
            val imm = (immhi.toLong() shl 2) or immlo.toLong()
            val signed = if (imm and 0x100000 != 0L) imm - 0x200000 else imm
            // page-align with a negative mask: 0xFFFFFFFFFFFFF000 does not fit in a Long literal
            val target = if (isPage) (addr and -0x1000L) + (signed shl 12) else addr + signed
            return emit(if (isPage) "adrp" else "adr", listOf(reg(x64((word and 31))), imm(target)))
        }

        // --- add/sub immediate ------------------------------------------------------------
        if (word and 0x1F000000 == 0x11000000) {
            val isSub = (word and 0x40000000) != 0
            val setFlags = (word and 0x20000000) != 0
            val shift = if ((word and 0x00400000) != 0) 12 else 0
            val value = imm12() shl shift
            val rd = (word and 31)
            val rn = (word ushr 5) and 31
            if (setFlags && rd == 31) {
                return emit(if (isSub) "cmp" else "cmn", listOf(reg(sp(rn)), imm(value)))
            }
            return emit(
                when {
                    isSub && setFlags -> "subs"
                    isSub -> "sub"
                    setFlags -> "adds"
                    else -> "add"
                },
                listOf(reg(sp(rd)), reg(sp(rn)), imm(value)),
            )
        }

        // --- add/sub shifted register -----------------------------------------------------
        if (word and 0x1F200000 == 0x0B000000) {
            val isSub = (word and 0x40000000) != 0
            val setFlags = (word and 0x20000000) != 0
            val shiftType = (word ushr 22) and 3
            val amount = (word ushr 10) and 0x3F
            val rd = (word and 31)
            val rn = (word ushr 5) and 31
            val rm = (word ushr 16) and 31
            val shifted = Operand.Reg(
                (if (sf == 1) x64(rm) else w64(rm)) + (if (amount != 0) ", ${shiftName(shiftType)} #$amount" else ""),
                0,
            )
            if (setFlags && rd == 31) return emit(if (isSub) "cmp" else "cmn", listOf(reg(sp(rn)), shifted))
            return emit(
                when {
                    isSub && setFlags -> "subs"
                    isSub -> "sub"
                    setFlags -> "adds"
                    else -> "add"
                },
                listOf(reg(x(rd)), reg(x(rn)), shifted),
            )
        }

        // --- logical shifted register -----------------------------------------------------
        if (word and 0x1F000000 == 0x0A000000) {
            val opc = (word ushr 29) and 3
            val negate = (word and 0x00200000) != 0
            val amount = (word ushr 10) and 0x1F
            val shiftType = (word ushr 22) and 3
            val rd = (word and 31)
            val rn = (word ushr 5) and 31
            val rm = (word ushr 16) and 31
            if (!negate && amount == 0 && rn == 31 && opc == 1) {
                return emit("mov", listOf(reg(x(rd)), reg(x(rm))))
            }
            val name = when (opc) {
                0 -> if (negate) "bic" else "and"
                1 -> if (negate) "orn" else "orr"
                2 -> if (negate) "eon" else "eor"
                else -> if (negate) "bics" else "ands"
            }
            val rmText = (if (sf == 1) x64(rm) else w64(rm)) +
                (if (amount != 0) ", ${shiftName(shiftType)} #$amount" else "")
            if (opc == 3 && rd == 31 && !negate) {
                return emit("tst", listOf(reg(x(rn)), Operand.Reg(rmText, 0)))
            }
            return emit(name, listOf(reg(x(rd)), reg(x(rn)), Operand.Reg(rmText, 0)))
        }

        // --- logical immediate ------------------------------------------------------------
        if (word and 0x1F800000 == 0x12000000) {
            val opc = (word ushr 29) and 3
            val rd = (word and 31)
            val rn = (word ushr 5) and 31
            val immBits = ((word ushr 10) and 0x1FFF).toLong()
            val name = when (opc) {
                0 -> "and"
                1 -> "orr"
                2 -> "eor"
                else -> "ands"
            }
            if (opc == 3 && rd == 31) return emit("tst", listOf(reg(x(rn)), imm(immBits)))
            return emit(name, listOf(reg(x(rd)), reg(x(rn)), imm(immBits)))
        }

        // --- bitfield (lsl/lsr/asr/sxt/uxt aliases) ---------------------------------------
        val bfTop = word and 0x7F800000
        if (bfTop == 0x13000000 || bfTop == 0x53000000 || bfTop == 0x12000000) {
            val immr = (word ushr 16) and 0x3F
            val imms = (word ushr 10) and 0x3F
            val rd = x((word and 31))
            val rn = (word ushr 5) and 31
            val name = when (bfTop) {
                0x13000000 -> if (imms == (if (sf == 1) 63 else 31)) "sxtb" else "sbfm"
                0x53000000 -> if (imms == (if (sf == 1) 63 else 31)) "uxtb" else "ubfm"
                else -> "bfm"
            }
            if (name == "sbfm" || name == "ubfm") {
                return emit(name, listOf(reg(rd), reg(x(rn)), imm(immr.toLong()), imm(imms.toLong())))
            }
            return emit(name, listOf(reg(rd), reg(x(rn))))
        }

        // --- multiply / divide ------------------------------------------------------------
        if (word and 0x1F000000 == 0x1B000000) {
            val isSub = (word and 0x00008000) != 0
            val rd = (word and 31)
            val rn = (word ushr 5) and 31
            val ra = (word ushr 10) and 31
            val rm = (word ushr 16) and 31
            if (ra == 31) {
                return emit("mul", listOf(reg(x(rd)), reg(x(rn)), reg(x(rm))))
            }
            return emit(
                if (isSub) "msub" else "madd",
                listOf(reg(x(rd)), reg(x(rn)), reg(x(rm)), reg(x(ra))),
            )
        }
        if (word and 0x1FE00000 == 0x1AC00800) {
            return emit(
                "udiv",
                listOf(reg(x((word and 31))), reg(x((word ushr 5) and 31)), reg(x((word ushr 16) and 31))),
            )
        }
        if (word and 0x1FE00000 == 0x1AC00C00) {
            return emit(
                "sdiv",
                listOf(reg(x((word and 31))), reg(x((word ushr 5) and 31)), reg(x((word ushr 16) and 31))),
            )
        }
        if (word and 0x1FE00000 == 0x1AC00000) {
            val opcode2 = (word ushr 10) and 0x3F
            val name = when (opcode2) {
                0x02 -> "udiv"
                0x06 -> "sdiv"
                0x08 -> "lslv"
                0x09 -> "lsrv"
                0x0A -> "asrv"
                0x0B -> "rorv"
                else -> "clz"
            }
            return emit(
                name,
                listOf(reg(x((word and 31))), reg(x((word ushr 5) and 31)), reg(x((word ushr 16) and 31))),
            )
        }

        // --- conditional select -----------------------------------------------------------
        if (word and 0x1FE00000 == 0x1A800000) {
            val opc = (word ushr 29) and 3
            val name = when (opc) {
                0 -> "csel"
                1 -> "csinc"
                2 -> "csinv"
                else -> "csneg"
            }
            return emit(
                name,
                listOf(
                    reg(x((word and 31))),
                    reg(x((word ushr 5) and 31)),
                    reg(x((word ushr 16) and 31)),
                    Operand.Reg(condNames[word and 0xF], 0),
                ),
            )
        }

        // --- load / store ------------------------------------------------------------------
        if (word and 0x3B000000 == 0x39000000) {
            val size = (word ushr 30) and 3
            val opc = (word ushr 22) and 3
            val bytes = 1 shl size
            val scale = bytes
            val offset = imm12() * scale
            val rn = (word ushr 5) and 31
            val rt = (word and 31)
            val base = if (rn == 31) "sp" else x64(rn)
            return emit(
                loadStoreName(opc, bytes, sf),
                listOf(reg(if (bytes >= 8) x64(rt) else w64(rt)), Operand.Mem(base, null, 1, offset, bytes, null)),
            )
        }
        if (word and 0x3B200000 == 0x38200800) {
            val size = (word ushr 30) and 3
            val opc = (word ushr 22) and 3
            val bytes = 1 shl size
            val rn = (word ushr 5) and 31
            val rt = (word and 31)
            val rm = (word ushr 16) and 31
            val base = if (rn == 31) "sp" else x64(rn)
            return emit(
                loadStoreName(opc, bytes, sf),
                listOf(
                    reg(if (bytes >= 8) x64(rt) else w64(rt)),
                    Operand.Mem(base, if (rm == 31) null else x64(rm), 1, 0, bytes, null),
                ),
            )
        }
        if (word and 0x3B200000 == 0x38000000) {
            val size = (word ushr 30) and 3
            val opc = (word ushr 22) and 3
            val bytes = 1 shl size
            val pre = (word and 0x400) != 0
            val post = !pre
            val offset = imm9()
            val rn = (word ushr 5) and 31
            val rt = (word and 31)
            val base = if (rn == 31) "sp" else x64(rn)
            val mem = Operand.Mem(base, null, 1, offset, bytes, null)
            return emit(
                loadStoreName(opc, bytes, sf) + (if (post) "" else ""),
                listOf(
                    reg(if (bytes >= 8) x64(rt) else w64(rt)),
                    mem,
                ),
            ).let { ins ->
                val suffix = if (pre) "!" else ""
                Instruction(
                    ins.addr, ins.length, ins.bytes, ins.mnemonic, ins.operands, ins.flow, ins.target, ins.condition,
                    ins.text + suffix,
                )
            }
        }
        if (word and 0x3A000000 == 0x28000000) {
            val opc = (word ushr 30) and 3
            val isLoad = (word and 0x00400000) != 0
            val mode = (word ushr 23) and 3
            val bytes = if (opc == 0) 4 else 8
            val offset = ((word ushr 15) and 0x7F).let { v ->
                val s = if (v and 0x40 != 0) v - 0x80 else v
                s.toLong() * bytes
            }
            val rn = (word ushr 5) and 31
            val rt = (word and 31)
            val rt2 = (word ushr 10) and 31
            val base = if (rn == 31) "sp" else x64(rn)
            val mem = Operand.Mem(base, null, 1, offset, bytes, null)
            val name = when {
                isLoad && bytes == 8 -> "ldp"
                isLoad -> "ldp"
                bytes == 8 -> "stp"
                else -> "stp"
            }
            val suffix = when (mode) {
                1 -> ""
                3 -> "!"
                else -> ""
            }
            val ins = emit(
                name,
                listOf(reg(if (bytes == 8) x64(rt) else w64(rt)), reg(if (bytes == 8) x64(rt2) else w64(rt2)), mem),
            )
            val postIndex = if (mode == 1) "  ; post-index #$offset" else ""
            return if (suffix.isEmpty() && postIndex.isEmpty()) {
                ins
            } else {
                Instruction(ins.addr, ins.length, ins.bytes, ins.mnemonic, ins.operands, ins.flow, ins.target, ins.condition, ins.text + suffix)
            }
        }
        if (word and 0x3B000000 == 0x18000000) {
            val opc = (word ushr 30) and 3
            val rt = (word and 31)
            val t = addr + imm19Offset()
            val bytes = if (opc == 1) 8 else 4
            return emit(
                if (opc == 1) "ldr" else "ldr",
                listOf(reg(if (bytes == 8) x64(rt) else w64(rt)), Operand.Mem(null, null, 1, t, bytes, t)),
            )
        }

        return unknownWord(addr)
    }

    private fun shiftName(type: Int): String = when (type) {
        0 -> "lsl"
        1 -> "lsr"
        2 -> "asr"
        else -> "ror"
    }

    private fun loadStoreName(opc: Int, bytes: Int, sf: Int): String {
        val isLoad = opc != 0
        val signed = opc >= 2
        val base = when {
            bytes == 1 -> "b"
            bytes == 2 -> "h"
            bytes == 4 -> ""
            else -> ""
        }
        if (!isLoad) return "str$base"
        if (signed && bytes < 8) return "ldrs$base"
        return "ldr$base"
    }

    private fun fmt(op: Operand): String = when (op) {
        is Operand.Reg -> op.name
        is Operand.Imm -> if (op.value < 0) "-0x%x".format(-op.value) else "0x%x".format(op.value)
        is Operand.Rel -> "0x%x".format(op.target)
        is Operand.Mem -> {
            val abs = op.absolute
            if (abs != null && op.base == null) {
                "0x%x".format(abs)
            } else {
                val parts = mutableListOf<String>()
                op.base?.let { parts.add(it) }
                op.index?.let { parts.add(it) }
                if (op.disp != 0L) parts.add("0x%x".format(op.disp).replace("0x-", "-0x"))
                if (parts.isEmpty()) parts.add("0")
                "[${parts.joinToString(", ")}]"
            }
        }
    }

    private fun unknownWord(addr: Long): Instruction {
        val b = image.read(addr, 4) ?: (image.read(addr, 1) ?: ByteArray(1))
        val v = if (b.size >= 4) {
            (b[0].toLong() and 0xFF) or ((b[1].toLong() and 0xFF) shl 8) or
                ((b[2].toLong() and 0xFF) shl 16) or ((b[3].toLong() and 0xFF) shl 24)
        } else {
            0L
        }
        return Instruction(
            addr = addr,
            length = maxOf(4, minOf(b.size, 4)),
            bytes = b,
            mnemonic = ".word",
            operands = emptyList(),
            flow = FlowKind.FALLTHROUGH,
            text = ".word 0x%08x".format(v),
        )
    }
}
