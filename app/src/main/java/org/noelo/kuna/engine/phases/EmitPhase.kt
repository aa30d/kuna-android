package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.emit.Printer

/** P9: render every function and record the line-to-instruction map. */
class EmitPhase : Phase {

    override val id = PhaseId.P9

    override fun run(state: ProgramState): String {
        var lines = 0
        for (func in state.functions.values) {
            val (text, map) = Printer(func, state.symbols, state.options).print()
            func.text = text
            func.lineMap = map
            func.signature = Printer(func, state.symbols, state.options).signatureLine()
            lines += text.count { it == '\n' } + 1
        }
        return "$lines lines rendered with position maps"
    }
}
