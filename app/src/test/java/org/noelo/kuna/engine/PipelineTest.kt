package org.noelo.kuna.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.noelo.kuna.engine.ir.Expr
import org.noelo.kuna.engine.ir.ExprUtil
import org.noelo.kuna.engine.ir.BinOp
import org.noelo.kuna.engine.loader.Loader

class PipelineTest {

    private fun sample(): ByteArray =
        checkNotNull(javaClass.classLoader?.getResourceAsStream("sample.elf")).use { it.readBytes() }

    private fun analyse(): KunaProgram {
        val image = Loader.load(sample(), "sample.elf")
        val program = KunaProgram(image, "sample.elf")
        program.analyze()
        return program
    }

    @Test
    fun `discovers functions through symbols and call targets`() {
        val program = analyse()
        val names = program.summaries().map { it.name }.toSet()
        assertTrue(names.contains("check_pin"))
        assertTrue(names.contains("fib"))
        assertTrue(names.contains("classify"))
        assertTrue("expected at least 6 functions, saw $names", program.functionCount() >= 6)
    }

    @Test
    fun `recovers the loop in check_pin`() {
        val program = analyse()
        val summary = program.summaries().first { it.name == "check_pin" }
        val function = program.function(summary.address)
        assertNotNull("check_pin should have an IR body", function)
        val fn = function!!
        assertTrue("expected a loop, got ${fn.loopCount}", fn.loopCount >= 1)
        assertTrue("loop header not structured: ${fn.text}", fn.text.contains("while ("))
        assertTrue("signature line missing: ${fn.text}", fn.text.contains("check_pin("))
        assertTrue("no line map produced", fn.lineMap.size > 5)
    }

    @Test
    fun `recovers call edges`() {
        val program = analyse()
        val fib = program.summaries().first { it.name == "fib" }
        assertTrue("recursive function should have callers", fib.callers >= 1)
    }

    @Test
    fun `rename flows into call sites without re-analysis`() {
        val program = analyse()
        val fib = program.summaries().first { it.name == "fib" }
        program.renameFunction(fib.address, "fibonacci")
        val text = program.text(fib.address)
        assertTrue(text.contains("fibonacci("))
        assertTrue(program.summaries().any { it.name == "fibonacci" })
    }

    @Test
    fun `stats are populated`() {
        val program = analyse()
        val stats = program.stats()
        assertEquals(BinaryFormat.ELF, stats.format)
        assertTrue(stats.functions > 0)
        assertTrue(stats.instructions > 40)
        assertTrue(stats.strings > 0)
    }

    @Test
    fun `constant folding`() {
        val sum = Expr.Bin(BinOp.ADD, Expr.Const(2, 4), Expr.Const(3, 4), 4)
        assertEquals(Expr.Const(5, 4), ExprUtil.fold(sum))

        val varRef = Expr.VarRef("stk:-4", 4)
        assertEquals(varRef, ExprUtil.fold(Expr.Bin(BinOp.ADD, varRef, Expr.Const(0, 4), 4)))
        assertEquals(
            Expr.Const(0, 4),
            ExprUtil.fold(Expr.Bin(BinOp.MUL, varRef, Expr.Const(0, 4), 4)),
        )
    }
}
