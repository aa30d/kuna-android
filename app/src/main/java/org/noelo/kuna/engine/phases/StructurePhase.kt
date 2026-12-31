package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.ast.Node
import org.noelo.kuna.engine.ast.forEachNode
import org.noelo.kuna.engine.structure.Structurer

/** P8: structure every function, and record the goto count as the quality signal. */
class StructurePhase : Phase {

    override val id = PhaseId.P8

    override fun run(state: ProgramState): String {
        var gotos = 0
        var loops = 0
        for (func in state.functions.values) {
            val ast = Structurer(func, state.options).structure()
            func.ast = ast
            var g = 0
            ast.forEachNode { node -> if (node is Node.Goto) g++ }
            func.gotoCount = g
            gotos += g
            loops += func.loopCount
        }
        return "$gotos gotos across ${state.functions.size} functions, $loops structured loops"
    }
}
