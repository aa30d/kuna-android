package org.noelo.kuna.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.noelo.kuna.engine.loader.Loader

class ElfLoaderTest {

    private fun sample(): ByteArray =
        checkNotNull(javaClass.classLoader?.getResourceAsStream("sample.elf")) {
            "sample.elf missing from test resources"
        }.use { it.readBytes() }

    @Test
    fun `parses the bundled ELF header`() {
        val image = Loader.load(sample(), "sample.elf")
        assertEquals(BinaryFormat.ELF, image.format)
        assertEquals(Arch.X86_64, image.arch)
        assertEquals(64, image.bits)
        assertEquals(0x401146L, image.entry)
    }

    @Test
    fun `recovers named functions from symtab`() {
        val image = Loader.load(sample(), "sample.elf")
        val names = image.symbols.filter { it.kind == SymbolKind.FUNCTION }.map { it.name }.toSet()
        for (expected in listOf("check_pin", "fib", "classify", "my_strlen", "sys_write", "_start")) {
            assertTrue("missing symbol $expected in $names", names.contains(expected))
        }
        val checkPin = image.symbols.first { it.name == "check_pin" }
        assertEquals(0x401040L, checkPin.address)
    }

    @Test
    fun `recovers globals and strings`() {
        val image = Loader.load(sample(), "sample.elf")
        val attempts = image.symbols.firstOrNull { it.name == "g_attempts" }
        assertNotNull(attempts)
        assertEquals(SymbolKind.OBJECT, attempts!!.kind)

        val banner = image.readCString(0x402000)
            ?: image.segments.flatMap { seg ->
                (0 until seg.bytes.size step 8).mapNotNull { offset ->
                    image.readCString(seg.vaddr + offset)
                }
            }.firstOrNull { it.contains("kuna android sample") }
        assertTrue("banner string not recovered", banner != null)
    }

    @Test
    fun `decodes instructions at known addresses`() {
        val image = Loader.load(sample(), "sample.elf")
        val disasm = org.noelo.kuna.engine.disasm.Disassembler(image)

        assertEquals("push rbp", disasm.decodeAt(0x401040)!!.text)
        assertEquals("mov rbp, rsp", disasm.decodeAt(0x401041)!!.text)
        assertEquals("movzx eax, [rax]", disasm.decodeAt(0x401065)!!.text)
        assertEquals("test al, al", disasm.decodeAt(0x401082)!!.text)

        val branch = disasm.decodeAt(0x401084)!!
        assertEquals("jne", branch.mnemonic)
        assertEquals(0x401058L, branch.target)

        val load = disasm.decodeAt(0x401086)!!
        assertEquals("mov", load.mnemonic)
        val mem = load.operands[1] as org.noelo.kuna.engine.disasm.Operand.Mem
        assertEquals(0x403000L, mem.absolute)

        assertEquals("sete al", disasm.decodeAt(0x40109c)!!.text)
        assertEquals("ret", disasm.decodeAt(0x4010a3)!!.text)
    }

    @Test
    fun `raw fallback keeps unmapped bytes analysable`() {
        val image = Loader.load(byteArrayOf(0x55, 0x48, 0x89.toByte(), 0xE5.toByte()), "blob")
        assertEquals(BinaryFormat.RAW, image.format)
        assertTrue(image.segments.isNotEmpty())
        assertTrue(image.warnings.any { it.contains("unrecognised") })
    }
}
