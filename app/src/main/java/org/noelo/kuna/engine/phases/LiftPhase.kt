package org.noelo.kuna.engine.phases

import org.noelo.kuna.engine.SymbolKind
import org.noelo.kuna.engine.SymbolSource
import org.noelo.kuna.engine.ir.CfgBuilder
import org.noelo.kuna.engine.ir.FuncIR
import org.noelo.kuna.engine.ir.Stmt
import org.noelo.kuna.engine.lift.Lifter

/**
 * P2: CFG + lift for every discovered function, plus call-target growth. A call to an
 * address with no symbol becomes a new function, which is how stripped binaries get a
 * usable function list.
 */
class LiftPhase(private val maxFunctions: Int = 3000) : Phase {

    override val id = PhaseId.P2

    override fun run(state: ProgramState): String {
        val image = state.image
        val queue = ArrayDeque(state.functions.keys)
        val discover = state.options.raw("calltargets") != "off"

        var lifted = 0
        var instructions = 0
        var indirect = 0

        while (queue.isNotEmpty() && state.functions.size < maxFunctions) {
            val addr = queue.removeFirst()
            val func: FuncIR = state.functionAt(addr) ?: state.addFunction(
                addr,
                state.symbols.function(addr) ?: "sub_%x".format(addr),
            )
            if (func.blocks.isNotEmpty()) continue

            val symbol = image.symbols.firstOrNull { it.address == addr }
            val isImportStub = symbol != null && symbol.source == SymbolSource.IMPORT &&
                symbol.kind == SymbolKind.FUNCTION
            if (isImportStub) {
                // PLT stubs contain a single indirect jump; the name is the useful artifact.
                continue
            }

            val limit = symbol?.size?.takeIf { it in 16..(1L shl 20) }?.let { addr + it } ?: Long.MAX_VALUE
            CfgBuilder.build(func, image, state.disasm, limit = limit)
            Lifter(image, state.symbols).lift(func)
            lifted++
            instructions += func.instructionCount

            for (block in func.blocks) {
                for (stmt in block.stmts) {
                    if (stmt !is Stmt.CallStmt) continue
                    val target = stmt.call.target
                    if (target == null) {
                        indirect++
                        continue
                    }
                    state.addCaller(target, addr)
                    if (!discover) continue
                    if (state.functions.containsKey(target)) continue
                    if (!image.isExecutable(target)) continue
                    val targetSymbol = image.symbols.firstOrNull { it.address == target }
                    if (targetSymbol != null && targetSymbol.source == SymbolSource.IMPORT) continue
                    val name = state.symbols.function(target) ?: "sub_%x".format(target)
                    state.addFunction(target, name)
                    queue.addLast(target)
                }
            }
        }

        if (state.functions.size >= maxFunctions) {
            state.note(id, "function discovery stopped at the $maxFunctions cap")
        }
        return "lifted $lifted functions ($instructions instructions, $indirect indirect calls)"
    }
}
