package org.noelo.kuna.engine.disasm

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryImage

/**
 * Architecture dispatch. Instances carry decoder state, so create one per analysis run
 * (the pipeline does exactly that).
 */
class Disassembler(val image: BinaryImage) {

    val supported: Boolean = image.arch.isDecodable

    private val x86: X86Decoder? =
        if (image.arch == Arch.X86_64 || image.arch == Arch.X86_32) X86Decoder(image, image.arch) else null
    private val arm: Arm64Decoder? = if (image.arch == Arch.AARCH64) Arm64Decoder(image) else null

    fun decodeAt(addr: Long): Instruction? {
        if (!image.isExecutable(addr)) return null
        return when {
            x86 != null -> x86.decode(addr)
            arm != null -> arm.decode(addr)
            else -> null
        }
    }

    /** Decode up to [count] instructions linearly; used by the raw "hex + asm" view. */
    fun decodeRange(start: Long, count: Int): List<Instruction> {
        val out = ArrayList<Instruction>(minOf(count, 4096))
        var addr = start
        var guard = 0
        while (out.size < count && guard++ < count * 2) {
            val insn = decodeAt(addr) ?: break
            out.add(insn)
            addr = insn.end
        }
        return out
    }
}
