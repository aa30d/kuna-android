package org.noelo.kuna.engine

import org.noelo.kuna.engine.disasm.Disassembler
import org.noelo.kuna.engine.phases.CallPhase
import org.noelo.kuna.engine.phases.DataflowPhase
import org.noelo.kuna.engine.phases.EmitPhase
import org.noelo.kuna.engine.phases.LiftPhase
import org.noelo.kuna.engine.phases.PartitionPhase
import org.noelo.kuna.engine.phases.Phase
import org.noelo.kuna.engine.phases.PhaseId
import org.noelo.kuna.engine.phases.PhaseTiming
import org.noelo.kuna.engine.phases.ProgramState
import org.noelo.kuna.engine.phases.RegionPhase
import org.noelo.kuna.engine.phases.StructurePhase
import org.noelo.kuna.engine.phases.TypePhase
import org.noelo.kuna.engine.phases.VariablePhase

data class AnalysisResult(
    val image: BinaryImage,
    val state: ProgramState,
    val timings: List<PhaseTiming>,
    val totalMs: Long,
    val functionCount: Int,
)

/**
 * The phase schedule. Ordered phases on the first pass, with the P0 knowledge plane read
 * on every entry — the same model Kuna documents in docs/phases.md, minus the fixed-point
 * band's repeated rewinds (this port runs P3–P6 as a single pass and says so).
 */
class Pipeline(private val state: ProgramState) {

    private val phases: List<Phase> = listOf(
        PartitionPhase(),
        LiftPhase(),
        DataflowPhase(),
        CallPhase(),
        TypePhase(),
        VariablePhase(),
        RegionPhase(),
        StructurePhase(),
        EmitPhase(),
    )

    fun phases(): List<PhaseId> = phases.map { it.id }

    fun run(onPhase: (PhaseId, String, Long) -> Unit = { _, _, _ -> }): AnalysisResult {
        val started = System.currentTimeMillis()
        val timings = ArrayList<PhaseTiming>(phases.size)
        for (phase in phases) {
            val t0 = System.currentTimeMillis()
            val detail = phase.run(state)
            val dt = System.currentTimeMillis() - t0
            timings.add(PhaseTiming(phase.id, dt, state.functions.size, detail))
            onPhase(phase.id, detail, dt)
        }
        return AnalysisResult(
            image = state.image,
            state = state,
            timings = timings,
            totalMs = System.currentTimeMillis() - started,
            functionCount = state.functions.size,
        )
    }

    companion object {
        fun newState(
            image: BinaryImage,
            options: OptionSet = OptionSet.defaults(),
            fileName: String = "binary",
        ): ProgramState = ProgramState(
            image = image,
            disasm = Disassembler(image),
            symbols = SymbolTable(image),
            options = options,
            fileName = fileName,
        )
    }
}
