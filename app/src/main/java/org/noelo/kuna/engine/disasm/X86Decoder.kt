package org.noelo.kuna.engine.disasm

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryImage

/**
 * x86 / x86-64 decoder (Intel syntax).
 *
 * Scope is the integer + control-flow core that shows up in every prologue, loop and call
 * site. Encodings outside that scope decode as `.byte`, which keeps the address stream
 * honest instead of desynchronising the sweep.
 *
 * A decoder instance holds per-instruction state and is not thread-safe; create one per
 * analysis thread.
 */
class X86Decoder(private val image: BinaryImage, private val arch: Arch) {

    private val is64 = arch == Arch.X86_64

    private val reg8 = arrayOf("al", "cl", "dl", "bl", "spl", "bpl", "sil", "dil")
    private val reg8NoRex = arrayOf("al", "cl", "dl", "bl", "ah", "ch", "dh", "bh")
    private val reg16 = arrayOf("ax", "cx", "dx", "bx", "sp", "bp", "si", "di")
    private val reg32 = arrayOf("eax", "ecx", "edx", "ebx", "esp", "ebp", "esi", "edi")
    private val reg64 = arrayOf("rax", "rcx", "rdx", "rbx", "rsp", "rbp", "rsi", "rdi")

    private val aluNames = arrayOf("add", "or", "adc", "sbb", "and", "sub", "xor", "cmp")
    private val ccNames = arrayOf("o", "no", "b", "ae", "e", "ne", "be", "a", "s", "ns", "p", "np", "l", "ge", "le", "g")
    private val shiftNames = arrayOf("rol", "ror", "rcl", "rcr", "shl", "shr", "sal", "sar")

    // --- per-instruction state -------------------------------------------------------------
    private lateinit var d: Cursor
    private var hasRex = false
    private var rexW = false
    private var rexR = false
    private var rexX = false
    private var rexB = false
    private var opsize = false
    private var ripMem: Operand.Mem? = null

    private class Cursor(val bytes: ByteArray) {
        var i = 0
        var bad = false

        fun peek(): Int = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1

        fun u8(): Int {
            if (i >= bytes.size) {
                bad = true
                return 0
            }
            return bytes[i++].toInt() and 0xFF
        }

        fun s8(): Int = u8().let { if (it >= 0x80) it - 0x100 else it }

        fun u16(): Int = u8() or (u8() shl 8)

        fun u32(): Long {
            var v = 0L
            for (k in 0 until 4) v = v or (u8().toLong() shl (8 * k))
            return v
        }

        fun u64(): Long {
            var v = 0L
            for (k in 0 until 8) v = v or (u8().toLong() shl (8 * k))
            return v
        }

        fun s32(): Int = u32().toInt()
    }

    private fun regName(index: Int, size: Int): String = when (size) {
        1 -> if (index >= 8) "r${index}b" else if (hasRex) reg8[index] else reg8NoRex[index]
        2 -> if (index >= 8) "r${index}w" else reg16[index]
        4 -> if (index >= 8) "r${index}d" else reg32[index]
        else -> if (index >= 8) "r$index" else reg64[index]
    }

    private class Rm(
        val regField: Int,
        val isReg: Boolean,
        val regName: String?,
        val mem: Operand.Mem?,
        val size: Int,
    ) {
        fun operand(): Operand = if (isReg) Operand.Reg(regName ?: "?", size) else mem!!
    }

    private fun readModrm(size: Int): Rm {
        val b = d.u8()
        val mod = b shr 6
        val regField = ((b shr 3) and 7) or (if (rexR) 8 else 0)
        val rm = b and 7
        if (mod == 3) {
            return Rm(regField, true, regName(rm or (if (rexB) 8 else 0), size), null, size)
        }
        var baseReg: String? = null
        var indexReg: String? = null
        var scale = 1
        var disp = 0L
        var absolute: Long? = null
        if (rm == 4) {
            val sib = d.u8()
            scale = 1 shl (sib shr 6)
            val idx = (sib shr 3) and 7
            val bs = sib and 7
            if (idx != 4) indexReg = regName(idx or (if (rexX) 8 else 0), if (is64) 8 else 4)
            if (bs == 5 && mod == 0) {
                disp = d.s32().toLong()
                absolute = disp and 0xFFFFFFFFL
            } else {
                baseReg = regName(bs or (if (rexB) 8 else 0), if (is64) 8 else 4)
            }
        } else if (rm == 5 && mod == 0) {
            val disp32 = d.s32().toLong()
            disp = disp32
            if (is64) baseReg = "rip" else absolute = disp32 and 0xFFFFFFFFL
        } else {
            baseReg = regName(rm or (if (rexB) 8 else 0), if (is64) 8 else 4)
        }
        if (mod == 1) disp += d.s8()
        if (mod == 2) disp += d.s32()
        val mem = Operand.Mem(baseReg, indexReg, scale, disp, size, absolute)
        if (baseReg == "rip") ripMem = mem
        return Rm(regField, false, null, mem, size)
    }

    /**
     * imm32 in the instruction forms that only ever carry four bytes, whatever the operand
     * size: `mov r/m64, imm32`, `add r/m64, imm32`, `test r/m64, imm32`, `imul r, r/m, imm32`.
     * Reading eight bytes there swallowed the next instruction.
     */
    private fun immFor32(size: Int): Operand.Imm {
        val v = when (size) {
            1 -> d.s8().toLong()
            2 -> d.u16().toLong()
            else -> d.s32().toLong()
        }
        return Operand.Imm(v)
    }

    private fun immFor(size: Int): Operand.Imm {
        val v = when (size) {
            1 -> d.s8().toLong()
            2 -> d.u16().toLong()
            8 -> d.u64()
            else -> d.s32().toLong()
        }
        return Operand.Imm(v)
    }

    fun decode(addr: Long): Instruction {
        val buf = image.readUpTo(addr, 15) ?: return bad(addr)
        d = Cursor(buf)
        hasRex = false
        rexW = false
        rexR = false
        rexX = false
        rexB = false
        opsize = false
        ripMem = null

        loop@ while (true) {
            when (val b = d.peek()) {
                0x66 -> { opsize = true; d.i++ }
                0x67 -> d.i++
                0xF0, 0xF2, 0xF3 -> d.i++
                0x2E, 0x36, 0x3E, 0x26, 0x64, 0x65 -> d.i++
                in 0x40..0x4F -> if (is64) {
                    hasRex = true
                    rexW = b and 0x08 != 0
                    rexR = b and 0x04 != 0
                    rexX = b and 0x02 != 0
                    rexB = b and 0x01 != 0
                    d.i++
                } else {
                    break@loop
                }
                else -> break@loop
            }
        }

        val op = d.u8()
        if (d.bad) return bad(addr)

        val valSize = if (rexW) 8 else if (opsize) 2 else 4
        var mnemonic = ".byte"
        var operands: List<Operand> = emptyList()
        var flow = FlowKind.FALLTHROUGH
        var target: Long? = null
        var condition: String? = null

        fun emit(m: String, ops: List<Operand>, f: FlowKind = FlowKind.FALLTHROUGH) {
            mnemonic = m
            operands = ops
            flow = f
        }

        // Legacy ALU block 0x00..0x3D: add/or/adc/sbb/and/sub/xor/cmp.
        if (op in 0x00..0x3F && (op and 7) <= 5) {
            val alu = aluNames[op shr 3]
            when (op and 7) {
                0 -> {
                    val r = readModrm(1)
                    emit(alu, listOf(r.operand(), Operand.Reg(regName(r.regField, 1), 1)))
                }
                1 -> {
                    val r = readModrm(valSize)
                    emit(alu, listOf(r.operand(), Operand.Reg(regName(r.regField, valSize), valSize)))
                }
                2 -> {
                    val r = readModrm(1)
                    emit(alu, listOf(Operand.Reg(regName(r.regField, 1), 1), r.operand()))
                }
                3 -> {
                    val r = readModrm(valSize)
                    emit(alu, listOf(Operand.Reg(regName(r.regField, valSize), valSize), r.operand()))
                }
                4 -> emit(alu, listOf(Operand.Reg("al", 1), Operand.Imm(d.s8().toLong())))
                else -> emit(alu, listOf(Operand.Reg(regName(0, valSize), valSize), immFor32(valSize)))
            }
            return finish(addr, mnemonic, operands, flow, target, condition)
        }

        when (op) {
            in 0x40..0x47 -> emit("inc", listOf(Operand.Reg(regName(op - 0x40, valSize), valSize)))
            in 0x48..0x4F -> emit("dec", listOf(Operand.Reg(regName(op - 0x48, valSize), valSize)))
            in 0x50..0x57 -> emit("push", listOf(Operand.Reg(regName((op - 0x50) or (if (rexB) 8 else 0), 8), 8)))
            in 0x58..0x5F -> emit("pop", listOf(Operand.Reg(regName((op - 0x58) or (if (rexB) 8 else 0), 8), 8)))
            0x63 -> {
                val r = readModrm(4)
                emit("movsxd", listOf(Operand.Reg(regName(r.regField, 8), 8), r.operand()))
            }
            0x68 -> emit("push", listOf(Operand.Imm(d.s32().toLong())))
            0x6A -> emit("push", listOf(Operand.Imm(d.s8().toLong())))
            0x69 -> {
                val r = readModrm(valSize)
                emit("imul", listOf(Operand.Reg(regName(r.regField, valSize), valSize), r.operand(), immFor32(valSize)))
            }
            0x6B -> {
                val r = readModrm(valSize)
                emit(
                    "imul",
                    listOf(
                        Operand.Reg(regName(r.regField, valSize), valSize),
                        r.operand(),
                        Operand.Imm(d.s8().toLong()),
                    ),
                )
            }
            in 0x70..0x7F -> {
                condition = ccNames[op - 0x70]
                val disp = d.s8().toLong()
                val t = addr + d.i + disp
                target = t
                emit("j$condition", listOf(Operand.Rel(t)), FlowKind.COND_JUMP)
            }
            0x80, 0x81, 0x83 -> {
                val size = if (op == 0x80) 1 else valSize
                val r = readModrm(size)
                val imm = if (op == 0x81) immFor32(valSize) else Operand.Imm(d.s8().toLong())
                emit(aluNames[r.regField and 7], listOf(r.operand(), imm))
            }
            0x84, 0x85 -> {
                val size = if (op == 0x84) 1 else valSize
                val r = readModrm(size)
                emit("test", listOf(r.operand(), Operand.Reg(regName(r.regField, size), size)))
            }
            0x86, 0x87 -> {
                val size = if (op == 0x86) 1 else valSize
                val r = readModrm(size)
                emit("xchg", listOf(r.operand(), Operand.Reg(regName(r.regField, size), size)))
            }
            0x88, 0x89 -> {
                val size = if (op == 0x88) 1 else valSize
                val r = readModrm(size)
                emit("mov", listOf(r.operand(), Operand.Reg(regName(r.regField, size), size)))
            }
            0x8A, 0x8B -> {
                val size = if (op == 0x8A) 1 else valSize
                val r = readModrm(size)
                emit("mov", listOf(Operand.Reg(regName(r.regField, size), size), r.operand()))
            }
            0x8D -> {
                val r = readModrm(valSize)
                emit("lea", listOf(Operand.Reg(regName(r.regField, valSize), valSize), r.operand()))
            }
            0x8F -> emit("pop", listOf(readModrm(if (is64) 8 else 4).operand()))
            0x90 -> emit("nop", emptyList())
            0x98 -> emit(if (is64) "cdqe" else "cwde", emptyList())
            0x99 -> emit(if (is64) "cqo" else "cdq", emptyList())
            0x9C -> emit(if (is64) "pushfq" else "pushfd", emptyList())
            0x9D -> emit(if (is64) "popfq" else "popfd", emptyList())
            0x9E -> emit("sahf", emptyList())
            0x9F -> emit("lahf", emptyList())
            0xA8 -> emit("test", listOf(Operand.Reg("al", 1), Operand.Imm(d.s8().toLong())))
            0xA9 -> emit("test", listOf(Operand.Reg(regName(0, valSize), valSize), immFor32(valSize)))
            0xA4 -> emit("movsb", emptyList())
            0xA5 -> emit(if (is64) "movsq" else "movsd", emptyList())
            0xAA -> emit("stosb", emptyList())
            0xAB -> emit(if (is64) "stosq" else "stosd", emptyList())
            0xAC -> emit("lodsb", emptyList())
            0xAD -> emit(if (is64) "lodsq" else "lodsd", emptyList())
            0xAE -> emit("scasb", emptyList())
            0xAF -> emit(if (is64) "scasq" else "scasd", emptyList())
            in 0xB0..0xB7 -> emit(
                "mov",
                listOf(
                    Operand.Reg(regName((op - 0xB0) or (if (rexB) 8 else 0), 1), 1),
                    Operand.Imm(d.u8().toLong()),
                ),
            )
            in 0xB8..0xBF -> {
                val r = (op - 0xB8) or (if (rexB) 8 else 0)
                val imm = if (valSize == 8) Operand.Imm(d.u64()) else immFor(valSize)
                emit("mov", listOf(Operand.Reg(regName(r, valSize), valSize), imm))
            }
            0xC0, 0xC1 -> {
                val size = if (op == 0xC0) 1 else valSize
                val r = readModrm(size)
                emit(shiftNames[r.regField and 7], listOf(r.operand(), Operand.Imm(d.u8().toLong())))
            }
            0xC6, 0xC7 -> {
                val size = if (op == 0xC6) 1 else valSize
                val r = readModrm(size)
                val imm = if (size == 1) Operand.Imm(d.s8().toLong()) else immFor32(valSize)
                emit("mov", listOf(r.operand(), imm))
            }
            0xC2 -> emit("ret", listOf(Operand.Imm(d.u16().toLong())), FlowKind.RETURN)
            0xC3 -> emit("ret", emptyList(), FlowKind.RETURN)
            0xC9 -> emit("leave", emptyList())
            0xCB -> emit("retf", emptyList(), FlowKind.RETURN)
            0xCC -> emit("int3", emptyList(), FlowKind.INTERRUPT)
            0xCD -> emit("int", listOf(Operand.Imm(d.u8().toLong())), FlowKind.INTERRUPT)
            0xCE -> emit("into", emptyList(), FlowKind.INTERRUPT)
            0xCF -> emit("iret", emptyList(), FlowKind.STOP)
            0xD0, 0xD1, 0xD2, 0xD3 -> {
                val size = if (op == 0xD0 || op == 0xD2) 1 else valSize
                val r = readModrm(size)
                val count = if (op >= 0xD2) Operand.Reg("cl", 1) else Operand.Imm(1)
                emit(shiftNames[r.regField and 7], listOf(r.operand(), count))
            }
            in 0xE0..0xE3 -> {
                val disp = d.s8().toLong()
                val t = addr + d.i + disp
                val name = when (op) {
                    0xE0 -> "loopne"
                    0xE1 -> "loope"
                    0xE2 -> "loop"
                    else -> "jrcxz"
                }
                target = t
                emit(name, listOf(Operand.Rel(t)), FlowKind.COND_JUMP)
            }
            0xE8 -> {
                val disp = d.s32().toLong()
                val t = addr + d.i + disp
                target = t
                emit("call", listOf(Operand.Rel(t)), FlowKind.CALL)
            }
            0xE9 -> {
                val disp = d.s32().toLong()
                val t = addr + d.i + disp
                target = t
                emit("jmp", listOf(Operand.Rel(t)), FlowKind.JUMP)
            }
            0xEB -> {
                val disp = d.s8().toLong()
                val t = addr + d.i + disp
                target = t
                emit("jmp", listOf(Operand.Rel(t)), FlowKind.JUMP)
            }
            0xF4 -> emit("hlt", emptyList(), FlowKind.STOP)
            0xF5 -> emit("cmc", emptyList())
            0xF8 -> emit("clc", emptyList())
            0xF9 -> emit("stc", emptyList())
            0xFA -> emit("cli", emptyList())
            0xFB -> emit("sti", emptyList())
            0xFC -> emit("cld", emptyList())
            0xFD -> emit("std", emptyList())
            0xF6, 0xF7 -> {
                val size = if (op == 0xF6) 1 else valSize
                val r = readModrm(size)
                when (r.regField and 7) {
                    0, 1 -> emit("test", listOf(r.operand(), if (size == 1) Operand.Imm(d.s8().toLong()) else immFor32(valSize)))
                    2 -> emit("not", listOf(r.operand()))
                    3 -> emit("neg", listOf(r.operand()))
                    4 -> emit("mul", listOf(r.operand()))
                    5 -> emit("imul", listOf(r.operand()))
                    6 -> emit("div", listOf(r.operand()))
                    else -> emit("idiv", listOf(r.operand()))
                }
            }
            0xFE -> {
                val r = readModrm(1)
                emit(if ((r.regField and 7) == 0) "inc" else "dec", listOf(r.operand()))
            }
            0xFF -> {
                val r = readModrm(valSize)
                when (r.regField and 7) {
                    0 -> emit("inc", listOf(r.operand()))
                    1 -> emit("dec", listOf(r.operand()))
                    2 -> {
                        val chained = r.operand()
                        target = staticAddressOf(chained)
                        emit("call", listOf(chained), FlowKind.CALL)
                    }
                    3 -> emit("callf", listOf(r.operand()), FlowKind.CALL)
                    4 -> {
                        val chained = r.operand()
                        target = staticAddressOf(chained)
                        emit("jmp", listOf(chained), FlowKind.JUMP)
                    }
                    6 -> emit("push", listOf(r.operand()))
                    else -> mnemonic = ".byte"
                }
            }
            0x0F -> return decodeTwoByte(addr)
            else -> mnemonic = ".byte"
        }

        return finish(addr, mnemonic, operands, flow, target, condition)
    }

    private fun decodeTwoByte(addr: Long): Instruction {
        val op2 = d.u8()
        val valSize = if (rexW) 8 else if (opsize) 2 else 4
        var mnemonic = ".byte"
        var operands: List<Operand> = emptyList()
        var flow = FlowKind.FALLTHROUGH
        var target: Long? = null
        var condition: String? = null

        fun emit(m: String, ops: List<Operand>, f: FlowKind = FlowKind.FALLTHROUGH) {
            mnemonic = m
            operands = ops
            flow = f
        }

        when (op2) {
            0x05 -> { mnemonic = "syscall"; flow = FlowKind.INTERRUPT }
            0x0B -> { mnemonic = "ud2"; flow = FlowKind.STOP }
            0x06 -> mnemonic = "clts"
            0x08 -> mnemonic = "invd"
            0x09 -> mnemonic = "wbinvd"
            0x0D -> { mnemonic = "prefetch"; readModrm(1) }
            0x18 -> { mnemonic = "prefetchnta"; readModrm(1) }
            0x1F -> { mnemonic = "nop"; readModrm(1) }
            0x31 -> mnemonic = "rdtsc"
            0x30 -> mnemonic = "wrmsr"
            0x32 -> mnemonic = "rdmsr"
            0x33 -> mnemonic = "rdpmc"
            0x34 -> { mnemonic = "sysenter"; flow = FlowKind.INTERRUPT }
            0x35 -> { mnemonic = "sysexit"; flow = FlowKind.INTERRUPT }
            0x77 -> mnemonic = "emms"
            0xA2 -> mnemonic = "cpuid"
            0xA0 -> mnemonic = "push fs"
            0xA1 -> mnemonic = "pop fs"
            0xA8 -> mnemonic = "push gs"
            0xA9 -> mnemonic = "pop gs"
            0xAA -> mnemonic = "rsm"
            0xAE -> { mnemonic = "fence"; readModrm(1) }
            0xAF -> {
                val r = readModrm(valSize)
                emit("imul", listOf(Operand.Reg(regName(r.regField, valSize), valSize), r.operand()))
            }
            in 0x40..0x4F -> {
                val r = readModrm(valSize)
                emit(
                    "cmov" + ccNames[op2 - 0x40],
                    listOf(Operand.Reg(regName(r.regField, valSize), valSize), r.operand()),
                )
            }
            in 0x80..0x8F -> {
                condition = ccNames[op2 - 0x80]
                val disp = d.s32().toLong()
                val t = addr + d.i + disp
                target = t
                emit("j$condition", listOf(Operand.Rel(t)), FlowKind.COND_JUMP)
            }
            0x84, 0x85 -> {
                condition = if (op2 == 0x84) "e" else "ne"
                val disp = d.s32().toLong()
                val t = addr + d.i + disp
                target = t
                emit("j$condition", listOf(Operand.Rel(t)), FlowKind.COND_JUMP)
            }
            in 0x90..0x9F -> {
                val r = readModrm(1)
                emit("set" + ccNames[op2 - 0x90], listOf(r.operand()))
            }
            0xA3 -> {
                val r = readModrm(valSize)
                emit("bt", listOf(r.operand(), Operand.Reg(regName(r.regField, valSize), valSize)))
            }
            0xAB -> {
                val r = readModrm(valSize)
                emit("bts", listOf(r.operand(), Operand.Reg(regName(r.regField, valSize), valSize)))
            }
            0xB3 -> {
                val r = readModrm(valSize)
                emit("btr", listOf(r.operand(), Operand.Reg(regName(r.regField, valSize), valSize)))
            }
            0xBB -> {
                val r = readModrm(valSize)
                emit("btc", listOf(r.operand(), Operand.Reg(regName(r.regField, valSize), valSize)))
            }
            0xB0, 0xB1 -> {
                val size = if (op2 == 0xB0) 1 else valSize
                val r = readModrm(size)
                emit("cmpxchg", listOf(r.operand(), Operand.Reg(regName(r.regField, size), size)))
            }
            0xB6, 0xB7 -> {
                val srcSize = if (op2 == 0xB6) 1 else 2
                val r = readModrm(srcSize)
                emit(
                    "movzx",
                    listOf(Operand.Reg(regName(r.regField, valSize), valSize), r.operand()),
                )
            }
            0xBE, 0xBF -> {
                val srcSize = if (op2 == 0xBE) 1 else 2
                val r = readModrm(srcSize)
                emit(
                    "movsx",
                    listOf(Operand.Reg(regName(r.regField, valSize), valSize), r.operand()),
                )
            }
            0xC0, 0xC1 -> {
                val size = if (op2 == 0xC0) 1 else valSize
                val r = readModrm(size)
                emit("xadd", listOf(r.operand(), Operand.Reg(regName(r.regField, size), size)))
            }
            in 0xC8..0xCF -> {
                val r = (op2 - 0xC8) or (if (rexB) 8 else 0)
                emit("bswap", listOf(Operand.Reg(regName(r, valSize), valSize)))
            }
            else -> mnemonic = ".byte"
        }
        return finish(addr, mnemonic, operands, flow, target, condition)
    }

    private fun bad(addr: Long): Instruction {
        val b = image.read(addr, 1) ?: ByteArray(1)
        return Instruction(
            addr = addr,
            length = 1,
            bytes = b,
            mnemonic = ".byte",
            operands = emptyList(),
            flow = FlowKind.FALLTHROUGH,
            text = ".byte 0x%02x".format(b[0].toInt() and 0xFF),
        )
    }

    private fun finish(
        addr: Long,
        mnemonic: String,
        operands: List<Operand>,
        flow: FlowKind,
        target: Long?,
        condition: String?,
    ): Instruction {
        val length = if (d.i == 0) 1 else d.i
        if (mnemonic == ".byte") {
            val b = image.read(addr, 1)?.get(0)?.toInt()?.and(0xFF) ?: 0
            return Instruction(
                addr = addr,
                length = 1,
                bytes = image.read(addr, 1) ?: ByteArray(1),
                mnemonic = ".byte",
                operands = emptyList(),
                flow = FlowKind.FALLTHROUGH,
                text = ".byte 0x%02x".format(b),
            )
        }
        val end = addr + length
        // A rip-relative operand is rewritten into a plain absolute one, so both the text and
        // the lifter see the same address the instruction actually touches.
        val fixed = operands.map { op ->
            if (op is Operand.Mem && op.base == "rip") {
                val absolute = op.absolute ?: (end + op.disp)
                Operand.Mem(null, null, 1, absolute, op.size, absolute)
            } else {
                op
            }
        }
        val text = mnemonic + (if (fixed.isEmpty()) "" else " " + fixed.joinToString(", ") { formatOperand(it) })
        val bytes = image.read(addr, length) ?: ByteArray(0)
        return Instruction(addr, length, bytes, mnemonic, fixed, flow, target, condition, text)
    }

    private fun formatOperand(op: Operand): String = when (op) {
        is Operand.Reg -> op.name
        is Operand.Imm -> formatImm(op.value)
        is Operand.Rel -> "0x%x".format(op.target)
        is Operand.Mem -> {
            val abs = op.absolute
            if (abs != null && op.base == null && op.index == null) {
                "[" + formatImm(abs) + "]"
            } else {
                val parts = ArrayList<String>()
                op.base?.let { parts.add(it) }
                op.index?.let { parts.add("$it*${op.scale}") }
                if (op.disp != 0L || parts.isEmpty()) parts.add(formatImm(op.disp))
                val joined = parts.joinToString("+").replace("+-", "-")
                "[$joined]"
            }
        }
    }

    companion object {
        fun formatImm(v: Long): String = when {
            v in 0..9 -> v.toString()
            v >= 0 -> "0x%x".format(v)
            else -> "-0x%x".format(-v)
        }
    }
}
