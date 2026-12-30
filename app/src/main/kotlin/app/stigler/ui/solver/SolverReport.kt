package app.stigler.ui.solver

import app.stigler.core.model.Nutrients
import app.stigler.core.solver.DietSolution
import java.util.Locale

/**
 * Relatório em texto puro do que está na tela, para copiar e colar fora do app.
 * Números com ponto decimal (Locale.ROOT) para não haver ambiguidade.
 */
fun buildReport(state: SolverUiState, appVersion: String, device: String): String = buildString {
    fun num(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

    appendLine("Stigler $appVersion")
    appendLine(device)
    appendLine("Dados de exemplo (fictícios).")

    when (val solution = state.solution) {
        null -> appendLine("Resultado: nenhum")
        is DietSolution.Solved -> {
            appendLine(
                if (solution.provenOptimal) "Resultado: solução ótima"
                else "Resultado: solução viável (ótimo não comprovado)",
            )
            appendLine("Custo total: R$ ${num(solution.totalCost)}")
            solution.portions.forEach { appendLine("- ${it.foodName}: ${num(it.portions)} porções, R$ ${num(it.cost)}") }
            solution.nutrients.forEach { total ->
                val nutrient = Nutrients.find(total.nutrient)
                val partial = if (total.isComplete) "" else
                    " (parcial: ${total.foodsWithUnknownValue.size} alimento(s) sem dado)"
                appendLine(
                    "- ${nutrient?.name ?: total.nutrient.value}: ${num(total.knownAmount)} ${nutrient?.unit.orEmpty()}" +
                        " [mín ${total.min?.let(::num) ?: "-"}, máx ${total.max?.let(::num) ?: "-"}]$partial",
                )
            }
        }
        is DietSolution.Infeasible -> appendLine("Resultado: sem solução (inviável)")
        is DietSolution.Failed -> appendLine("Resultado: falha ${solution.reason}: ${solution.message}")
    }
    state.solution?.let { appendLine("Tempo do solver: ${num(it.solveTimeMillis)} ms") }
    state.wallClockMillis?.let { appendLine("Tempo de relógio: ${num(it)} ms") }
    state.benchmark?.let {
        appendLine(
            "Repetição ${it.times}x: mín ${num(it.minMillis)} ms, mediana ${num(it.medianMillis)} ms, " +
                "máx ${num(it.maxMillis)} ms; ${it.sameCostCount}/${it.times} com o mesmo custo",
        )
    }
    appendLine("Execuções salvas no histórico: ${state.totalRuns}")
    state.crashText?.let {
        appendLine("ERRO NO SOLVER:")
        appendLine(it)
    }
    state.databaseError?.let {
        appendLine("ERRO NO BANCO DE DADOS:")
        appendLine(it)
    }
}.trimEnd()
