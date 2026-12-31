package org.noelo.kuna.engine

import org.junit.Assert.assertTrue
import org.junit.Test
import org.noelo.kuna.engine.loader.Loader

/**
 * Not an assertion suite: it analyses the bundled sample and writes `build/diag.txt`, which
 * CI prints when a build fails. Keeping the dump in the repository means a red pipeline can
 * be diagnosed from the pull request instead of a workflow log.
 */
class DiagnosticsTest {

    private fun sample(): ByteArray =
        checkNotNull(javaClass.classLoader?.getResourceAsStream("sample.elf"))
            .use { it.readBytes() }

    @Test
    fun `dump the analysis of the sample`() {
        val image = Loader.load(sample(), "sample.elf")
        val program = KunaProgram(image, "sample.elf")
        val result = program.analyze()

        val report = StringBuilder()
        report.appendLine("image: ${image.summary()}")
        report.appendLine("entry: 0x${image.entry.toString(16)}")
        report.appendLine(
            "symbols: " + image.symbols.joinToString(", ") { "${it.name}@0x${it.address.toString(16)}" }
                .take(600),
        )
        report.appendLine("phases:")
        for (timing in result.timings) {
            report.appendLine("  ${timing.phase.code} ${timing.phase.title}: ${timing.detail}")
        }
        report.appendLine("functions:")

        for (summary in program.summaries()) {
            val func = program.function(summary.address) ?: continue
            report.appendLine(
                "== ${summary.name} @0x${summary.address.toString(16)} " +
                    "blocks=${func.blocks.size} insns=${func.instructionCount} " +
                    "stmts=${func.statementCount} loops=${summary.loops} " +
                    "gotos=${summary.gotos} callers=${summary.callers} " +
                    "params=${func.params.joinToString(",") { it.name }}",
            )
            for (block in func.blocks) {
                if (summary.name == "_start") {
                    report.appendLine(
                        "   liveness b${block.id} uses=${block.uses} defs=${block.defs} " +
                            "liveOut=${block.liveOut}",
                    )
                }
                report.appendLine(
                    "   b${block.id} 0x${block.start.toString(16)}..0x${block.end.toString(16)} " +
                        "succ=${block.successors} pred=${block.predecessors} " +
                        "stmts=${block.stmts.size} " +
                        block.stmts.joinToString("; ") { it::class.simpleName ?: "?" },
                )
            }
            report.appendLine(
                "   ir: " + func.blocks.flatMap { it.stmts }.take(18).joinToString(" | "),
            )
            report.appendLine(
                "   text: " +
                    func.text.lines().take(16).joinToString(" | ") { it.trim() },
            )
        }

        val out = java.io.File("build/diag.txt")
        out.parentFile?.mkdirs()
        out.writeText(report.toString())

        assertTrue("analysis produced no functions", program.functionCount() > 0)
    }
}
