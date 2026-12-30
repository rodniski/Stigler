package app.stigler.ui.solver

import app.stigler.core.model.Nutrients
import app.stigler.core.solver.DietSolution
import java.text.NumberFormat
import java.util.Locale

/** 0.03 -> "3%", em pt-BR e sem zeros sobrando. */
internal fun percent(value: Double): String =
    NumberFormat.getPercentInstance(Locale.forLanguageTag("pt-BR"))
        .apply { maximumFractionDigits = 6 }
        .format(value)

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
                when {
                    !solution.provenOptimal -> "Resultado: solução viável (ótimo não comprovado)"
                    solution.optimalityTolerance > 0 ->
                        "Resultado: solução ótima (tolerância de ${percent(solution.optimalityTolerance)})"
                    else -> "Resultado: solução ótima"
                },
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
