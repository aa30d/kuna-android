package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.SymbolKind
import org.noelo.kuna.engine.SymbolSource

/**
 * P1 (partition half): decide which addresses are functions, from the symbol map and the
 * entry point. Call targets are added later by P2 as the flow is recovered.
 */
class PartitionPhase : Phase {

    override val id = PhaseId.P1

    override fun run(state: ProgramState): String {
        val image = state.image
        val seeds = LinkedHashSet<Long>()

        if (image.entry != 0L && image.isExecutable(image.entry)) seeds.add(image.entry)

        var symbolFunctions = 0
        for (sym in image.symbols) {
            if (sym.kind != SymbolKind.FUNCTION) continue
            if (sym.source == SymbolSource.IMPORT) continue
            if (!image.isExecutable(sym.address)) continue
            if (state.options.raw("pltmarkup") == "off" && sym.source == SymbolSource.DYNSYM) {
                // PLT markup off still keeps real dynamic symbols; only stubs are skipped.
            }
            seeds.add(sym.address)
            symbolFunctions++
        }

        var index = 0
        for (addr in seeds) {
            val name = state.symbols.function(addr)
                ?: if (addr == image.entry) "entry" else "sub_%x".format(addr)
            state.addFunction(addr, name)
            index++
        }

        val executableBytes = image.executableSegments.sumOf { it.bytes.size.toLong() }
        val detail = "seeded ${state.functions.size} functions " +
            "($symbolFunctions from symbols) over $executableBytes executable bytes"
        if (state.functions.isEmpty()) {
            state.note(id, "no executable functions found; image may be data-only")
        }
        return detail
    }
}
