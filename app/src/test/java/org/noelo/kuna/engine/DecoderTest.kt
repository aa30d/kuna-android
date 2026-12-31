package org.noelo.kuna.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.noelo.kuna.engine.disasm.Arm64Decoder
import org.noelo.kuna.engine.disasm.Disassembler
import org.noelo.kuna.engine.disasm.X86Decoder

/** Decoder-level tests over synthetic segments, independent of any real binary. */
class DecoderTest {

    private fun image(bytes: ByteArray, arch: Arch): BinaryImage = BinaryImage(
        format = BinaryFormat.RAW,
        arch = arch,
        littleEndian = true,
        bits = arch.bits,
        entry = 0,
        imageBase = 0,
        segments = listOf(Segment("t", 0, bytes, executable = true, writable = false)),
        sections = emptyList(),
        symbols = emptyList(),
        warnings = emptyList(),
    )

    private fun x86(vararg bytes: Int): X86Decoder {
        val data = ByteArray(bytes.size) { bytes[it].toByte() }
        return X86Decoder(image(data, Arch.X86_64), Arch.X86_64)
    }

    @Test
    fun `mov reg reg and stack store`() {
        val decoder = x86(0x55)
        assertEquals("push rbp", decoder.decode(0).text)

        val mov = x86(0x48, 0x89, 0xE5).decode(0)
        assertEquals("mov rbp, rsp", mov.text)
        assertEquals(3, mov.length)

        val store = x86(0x48, 0x89, 0x7D, 0xE8).decode(0)
        assertEquals("mov [rbp-0x18], rdi", store.text)
    }

    @Test
    fun `rip relative memory is resolved to an absolute address`() {
        // 8b 05 74 1f 00 00 : mov eax, [rip+0x1f74] at 0x401086 -> 0x403000
        val data = byteArrayOf(0x8B.toByte(), 0x05, 0x74, 0x1F, 0x00, 0x00)
        val img = BinaryImage(
            format = BinaryFormat.RAW,
            arch = Arch.X86_64,
            littleEndian = true,
            bits = 64,
            entry = 0,
            imageBase = 0,
            segments = listOf(Segment("t", 0x401086, data, executable = true, writable = false)),
            sections = emptyList(),
            symbols = emptyList(),
            warnings = emptyList(),
        )
        val insn = X86Decoder(img, Arch.X86_64).decode(0x401086)
        assertEquals("mov eax, [0x403000]", insn.text)
    }

    @Test
    fun `jcc carries its target`() {
        // 75 d2 : jne -46 at 0x401084 -> 0x401058
        val data = byteArrayOf(0x75, 0xD2.toByte())
        val img = BinaryImage(
            format = BinaryFormat.RAW,
            arch = Arch.X86_64,
            littleEndian = true,
            bits = 64,
            entry = 0,
            imageBase = 0,
            segments = listOf(Segment("t", 0x401084, data, executable = true, writable = false)),
            sections = emptyList(),
            symbols = emptyList(),
            warnings = emptyList(),
        )
        val insn = X86Decoder(img, Arch.X86_64).decode(0x401084)
        assertEquals("jne", insn.mnemonic)
        assertEquals("ne", insn.condition)
        assertEquals(0x401058L, insn.target)
    }

    @Test
    fun `zeroing idiom and setcc`() {
        assertEquals("xor eax, eax", x86(0x31, 0xC0).decode(0).text)
        assertEquals("sete al", x86(0x0F, 0x94, 0xC0).decode(0).text)
        assertEquals("movzx eax, [rax]", x86(0x0F, 0xB6, 0x00).decode(0).text)
        assertEquals("movsx eax, al", x86(0x0F, 0xBE, 0xC0).decode(0).text)
    }

    @Test
    fun `unknown opcodes become single byte data`() {
        val insn = x86(0x0F, 0x0F, 0x0F).decode(0)
        assertEquals(".byte", insn.mnemonic)
        assertEquals(1, insn.length)
    }

    @Test
    fun `aarch64 prologue loop and branch`() {
        fun armWord(vararg bytes: Int): Arm64Decoder {
            val data = ByteArray(bytes.size) { bytes[it].toByte() }
            return Arm64Decoder(image(data, Arch.AARCH64))
        }
        // stp x29, x30, [sp, #-0x10]!  = fd 7b bf a9
        val stp = armWord(0xFD, 0x7B, 0xBF, 0xA9).decode(0)
        assertEquals("stp", stp.mnemonic)
        assertTrue(stp.text.contains("x29"))
        assertTrue(stp.text.contains("sp"))

        // ret = c0 03 5f d6
        assertEquals("ret", armWord(0xC0, 0x03, 0x5F, 0xD6).decode(0).mnemonic)

        // nop = 1f 20 03 d5
        assertEquals("nop", armWord(0x1F, 0x20, 0x03, 0xD5).decode(0).mnemonic)

        // b.eq +8: B.cond carries imm19 in bits 5..23 and cond in bits 0..3, so
        // 0x54000040 = imm19 2 (+8) with cond 0 (eq) = 40 00 00 54
        val beq = armWord(0x40, 0x00, 0x00, 0x54).decode(0)
        assertEquals("b.eq", beq.mnemonic)
        assertEquals(8L, beq.target)

        // ldr w0, [x1, #8] = 20 08 40 b9
        val ldr = armWord(0x20, 0x08, 0x40, 0xB9).decode(0)
        assertEquals("ldr", ldr.mnemonic)
        assertTrue(ldr.text.contains("[x1"))
    }

    @Test
    fun `disassembler refuses unmapped or non-executable addresses`() {
        val img = image(ByteArray(3) { 0x90.toByte() }, Arch.X86_64)
        val disasm = Disassembler(img)
        assertEquals(3, disasm.decodeRange(0, 10).size)
        assertTrue(disasm.decodeAt(0x9000) == null)
    }
}
