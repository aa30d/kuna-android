package org.noelo.kuna.engine.disasm

/** Control-flow class of a decoded instruction; the P2 flow follower keys off this. */
enum class FlowKind { FALLTHROUGH, JUMP, COND_JUMP, CALL, RETURN, STOP, INTERRUPT }

sealed class Operand {
    data class Reg(val name: String, val size: Int) : Operand()

    data class Imm(val value: Long) : Operand()

    data class Mem(
        val base: String?,
        val index: String?,
        val scale: Int,
        val disp: Long,
        val size: Int,
        val absolute: Long? = null,
    ) : Operand()

    data class Rel(val target: Long) : Operand()
}

/** Effective address of a memory operand, when it is statically known. */
fun staticAddressOf(op: Operand): Long? = when (op) {
    is Operand.Mem -> op.absolute ?: if (op.base == null && op.index == null) op.disp else null
    is Operand.Rel -> op.target
    else -> null
}

data class Instruction(
    val addr: Long,
    val length: Int,
    val bytes: ByteArray,
    val mnemonic: String,
    val operands: List<Operand>,
    val flow: FlowKind,
    val target: Long? = null,
    val condition: String? = null,
    val text: String = "",
) {
    val end: Long get() = addr + length

    /** Bytes as `48 8b 05 ..`, the form the workbench shows in the asm gutter. */
    fun hexBytes(maxBytes: Int = 8): String =
        bytes.take(maxBytes).joinToString(" ") { "%02x".format(it.toInt() and 0xFF) }
            .let { if (bytes.size > maxBytes) "$it …" else it }

    override fun equals(other: Any?): Boolean = other is Instruction && other.addr == addr

    override fun hashCode(): Int = addr.hashCode()
}
