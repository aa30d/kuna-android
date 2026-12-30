package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.ir.Graph

/** P7: dominators, natural loops and the region hints the structurer consumes. */
class RegionPhase : Phase {

    override val id = PhaseId.P7

    override fun run(state: ProgramState): String {
        var loops = 0
        var blocks = 0
        for (func in state.functions.values) {
            func.dominators = Graph.dominators(func)
            func.loops = Graph.naturalLoops(func)
            func.loopHeaders = func.loops.keys
            func.loopCount = func.loops.size
            loops += func.loops.size
            blocks += func.blocks.size
        }
        return "$loops natural loops over $blocks blocks"
    }
}
