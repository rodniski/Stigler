package app.stigler.core.solver

import org.ojalgo.optimisation.ExpressionsBasedModel
import org.ojalgo.optimisation.Optimisation
import org.ojalgo.optimisation.Variable
import org.ojalgo.optimisation.integer.IntegerStrategy
import org.ojalgo.type.context.NumberContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round

private const val GAP_PRECISION = 10
private const val GAP_SCALE = 9

/** Teto usado na ligação "entra ou não entra" quando o alimento não tem máximo de porções. */
private const val UNBOUNDED_PORTIONS = 1_000.0

/**
 * Traduz a tolerância de [DietProblem.optimalityTolerance] para a folga (gap) do ojAlgo 57.7.0.
 *
 * O ojAlgo (`IntegerSolver.isOptimalityProven` e `ModelStrategy.isGoodEnough`) para ou poda quando
 * `custo - limiteInferior <= custo × r`, ou seja, r é relativo à solução ENCONTRADA, o que garante
 * `custo <= ótimo / (1 - r)`. Para garantir `custo <= ótimo × (1 + t)` é preciso `r <= t / (1 + t)`.
 *
 * `r` só pode ser potência de dez (`10^(1 - precisão)`), então é usada a maior que não passa desse
 * limite: a busca pode ser mais rigorosa que o pedido, nunca mais frouxa. Ex.: t = 0.03 usa r = 1%,
 * e t = 0.10 também (10% já passaria de 9,09%). Para t = 0 fica r = 1e-9. A parte absoluta
 * (escala 9, 5e-10) é desprezível para custos em reais.
 */
internal fun gapTolerance(tolerance: Double): NumberContext {
    val maxRelative = tolerance / (1.0 + tolerance)
    var precision = 2
    while (precision < GAP_PRECISION && NumberContext.of(precision, GAP_SCALE).relativeError > maxRelative) {
        precision++
    }
    return NumberContext.of(precision, GAP_SCALE)
}

/**
 * [DietSolver] com programação linear inteira mista do ojAlgo.
 *
 * A resposta do ojAlgo nunca é aceita às cegas: porções, limites, nutrientes e custo são
 * recalculados e conferidos aqui. Sem estado mutável: pode ser chamado de qualquer thread.
 */
class OjAlgoDietSolver : DietSolver {

    override fun solve(problem: DietProblem): DietSolution {
        val start = System.nanoTime()
        fun elapsed(): Double = (System.nanoTime() - start) / 1_000_000.0
        fun failed(reason: FailureReason, message: String) = DietSolution.Failed(reason, message, elapsed())

        validate(problem)?.let { return failed(FailureReason.INVALID_PROBLEM, it) }

        return try {
            solveValid(problem, ::elapsed)
        } catch (e: Exception) {
            failed(FailureReason.SOLVER_ERROR, internalError(e))
        } catch (e: LinkageError) {
            // Ex.: classe do Java ausente no Android (NoClassDefFoundError).
            failed(FailureReason.SOLVER_ERROR, internalError(e))
        }
    }

    private fun internalError(e: Throwable): String =
        "Erro interno do solver (${e.javaClass.name}): ${e.message.orEmpty()}"

    private fun solveValid(problem: DietProblem, elapsed: () -> Double): DietSolution {
        fun failed(reason: FailureReason, message: String) = DietSolution.Failed(reason, message, elapsed())

        val foods = problem.foods
        val lower = DoubleArray(foods.size)
        val upper = arrayOfNulls<Double>(foods.size)
        for ((i, food) in foods.withIndex()) {
            // Em variável inteira, os limites são apertados para o inteiro mais próximo de dentro.
            lower[i] = if (food.integerPortions) ceil(food.minPortions - TOLERANCE) else food.minPortions
            upper[i] = food.maxPortions?.let { if (food.integerPortions) floor(it + TOLERANCE) else it }
            val up = upper[i]
            // Não existe inteiro entre o mínimo e o máximo.
            if (food.integerPortions && up != null && lower[i] > up) return DietSolution.Infeasible(elapsed())
        }

        val model = ExpressionsBasedModel()
        model.options.time_abort = problem.timeLimitMillis
        // A folga padrão do ojAlgo deixaria passar como "ótima" uma dieta um pouco mais cara.
        model.options.integer(IntegerStrategy.DEFAULT.withGapTolerance(gapTolerance(problem.optimalityTolerance)))

        val variables: List<Variable> = foods.mapIndexed { i, food ->
            val variable = model.addVariable("x$i")
                .lower(lower[i])
                .weight(food.costPerPortion)
            upper[i]?.let { variable.upper(it) }
            variable.integer(food.integerPortions)
        }

        for ((j, constraint) in problem.constraints.withIndex()) {
            if (constraint.min == null && constraint.max == null) continue
            val coefficients = foods.map { it.nutrientsPerPortion[constraint.nutrient] ?: 0.0 }
            if (coefficients.all { it == 0.0 }) {
                // Nenhum alimento contribui: o total é sempre zero.
                val min = constraint.min
                if (min != null && min > tolerance(min)) return DietSolution.Infeasible(elapsed())
                continue
            }
            val expression = model.addExpression("n$j")
            constraint.min?.let { expression.lower(it) }
            constraint.max?.let { expression.upper(it) }
            coefficients.forEachIndexed { i, value ->
                if (value != 0.0) expression.set(variables[i], value)
            }
        }

        // "Entra ou não entra": uma variável 0/1 por alimento que tem quantidade mínima quando
        // usado ou que participa de um limite de variedade. Elas são criadas depois de todas as
        // de porção, então o índice das porções no resultado não muda.
        val counted = problem.countLimits.flatMap { it.foodIds }.toSet()
        val used = HashMap<Int, Variable>()
        for ((i, food) in foods.withIndex()) {
            val minIfUsed = food.minPortionsIfUsed?.takeIf { it > lower[i] + TOLERANCE }
            if (minIfUsed == null && food.id !in counted) continue
            val cap = upper[i] ?: UNBOUNDED_PORTIONS
            if (minIfUsed != null && minIfUsed > cap + TOLERANCE) {
                // Só caberia menos que o mínimo: o alimento fica de fora (a não ser que seja obrigatório).
                if (lower[i] > 0.0) return DietSolution.Infeasible(elapsed())
                variables[i].upper(0.0)
                continue
            }
            val flag = model.addVariable("y$i").binary()
            used[i] = flag
            model.addExpression("u$i").upper(0.0).set(variables[i], 1.0).set(flag, -cap)
            if (minIfUsed != null) model.addExpression("m$i").lower(0.0).set(variables[i], 1.0).set(flag, -minIfUsed)
        }
        for ((k, limit) in problem.countLimits.withIndex()) {
            val flags = foods.indices.filter { foods[it].id in limit.foodIds }.mapNotNull { used[it] }
            if (flags.size <= limit.max) continue
            val expression = model.addExpression("c$k").upper(limit.max.toDouble())
            flags.forEach { expression.set(it, 1.0) }
        }

        val result = model.minimise()
        val state = result.state

        // Com o tempo estourado, a busca pode ter sido cortada: não vale como prova de nada.
        val timedOut = elapsed() >= problem.timeLimitMillis

        return when {
            state == Optimisation.State.INFEASIBLE && !timedOut -> DietSolution.Infeasible(elapsed())
            state == Optimisation.State.UNBOUNDED ->
                failed(FailureReason.UNBOUNDED, "O custo pode cair sem limite. Confira os dados dos alimentos.")
            state.isFeasible -> {
                val values = DoubleArray(foods.size) { result.doubleValue(it) }
                verify(problem, values, state.isOptimal && !timedOut, elapsed)
            }
            timedOut ->
                failed(FailureReason.TIME_LIMIT, "Tempo esgotado sem encontrar solução (não prova que não exista).")
            else -> failed(FailureReason.SOLVER_ERROR, "O solver não concluiu (estado $state).")
        }
    }

    /** Recalcula e confere tudo a partir dos valores devolvidos. Nada é afrouxado. */
    private fun verify(
        problem: DietProblem,
        raw: DoubleArray,
        optimal: Boolean,
        elapsed: () -> Double,
    ): DietSolution {
        fun reject(detail: String) = DietSolution.Failed(
            FailureReason.SOLVER_ERROR,
            "A solução do solver não passou na conferência: $detail.",
            elapsed(),
        )

        val foods = problem.foods
        val amounts = DoubleArray(foods.size)
        for ((i, food) in foods.withIndex()) {
            var x = raw[i]
            if (!x.isFinite()) return reject("quantidade inválida de \"${food.name}\"")
            if (food.integerPortions) {
                val rounded = round(x)
                if (abs(x - rounded) > TOLERANCE) return reject("porção não inteira de \"${food.name}\" ($x)")
                x = rounded
            }
            val max = food.maxPortions
            if (x < food.minPortions - tolerance(food.minPortions) || (max != null && x > max + tolerance(max))) {
                return reject("limite de porções de \"${food.name}\" violado ($x)")
            }
            // Limpa ruído numérico (e -0.0). Os nutrientes são somados já com o valor limpo.
            amounts[i] = if (x <= ZERO_PORTION) 0.0 else x
        }

        for ((i, food) in foods.withIndex()) {
            val minIfUsed = food.minPortionsIfUsed ?: continue
            if (amounts[i] > 0.0 && amounts[i] < minIfUsed - tolerance(minIfUsed) && amounts[i] > food.minPortions + TOLERANCE) {
                return reject("\"${food.name}\" entrou com menos que o mínimo de uso (${amounts[i]})")
            }
        }
        for (limit in problem.countLimits) {
            val count = foods.indices.count { amounts[it] > 0.0 && foods[it].id in limit.foodIds }
            if (count > limit.max) return reject("variedade acima do limite ($count de ${limit.max})")
        }

        val totals = problem.constraints.map { constraint ->
            var sum = 0.0
            val unknown = mutableListOf<String>()
            for ((i, food) in foods.withIndex()) {
                if (amounts[i] == 0.0) continue
                val value = food.nutrientsPerPortion[constraint.nutrient]
                if (value == null) unknown += food.id else sum += value * amounts[i]
            }
            val min = constraint.min
            val max = constraint.max
            if (min != null && sum < min - tolerance(min)) {
                return reject("mínimo de ${constraint.nutrient} não atingido ($sum < $min)")
            }
            if (max != null && sum > max + tolerance(max)) {
                return reject("máximo de ${constraint.nutrient} ultrapassado ($sum > $max)")
            }
            NutrientTotal(constraint.nutrient, sum, min, max, unknown)
        }

        val portions = foods.indices.filter { amounts[it] > 0.0 }.map { i ->
            val food = foods[i]
            FoodPortion(food.id, food.name, amounts[i], amounts[i] * food.costPerPortion)
        }
        val totalCost = portions.sumOf { it.cost }
        if (!totalCost.isFinite()) return reject("custo total inválido")

        return DietSolution.Solved(portions, totalCost, totals, optimal, problem.optimalityTolerance, elapsed())
    }

    /** Devolve a mensagem do primeiro erro, ou `null` se o problema for válido. */
    private fun validate(problem: DietProblem): String? {
        if (problem.timeLimitMillis <= 0) return "O tempo limite deve ser positivo."
        // Escrito assim para também recusar NaN.
        if (!(problem.optimalityTolerance >= 0.0 && problem.optimalityTolerance < 1.0)) {
            return "A tolerância de otimalidade deve ser pelo menos 0 e menor que 1 (ex.: 0.03 = 3%)."
        }
        if (problem.foods.isEmpty()) return "Nenhum alimento informado."

        val ids = HashSet<String>()
        for (food in problem.foods) {
            val name = food.name
            if (!ids.add(food.id)) return "Alimento com id repetido: ${food.id}."
            if (!food.costPerPortion.isFinite() || food.costPerPortion < 0) return "Custo inválido em \"$name\"."
            if (!food.minPortions.isFinite() || food.minPortions < 0) return "Mínimo de porções inválido em \"$name\"."
            val max = food.maxPortions
            if (max != null) {
                // "Sem limite" é representado por null, não por infinito.
                if (!max.isFinite()) return "Máximo de porções inválido em \"$name\"."
                if (food.minPortions > max) return "Mínimo maior que o máximo de porções em \"$name\"."
            }
            for ((nutrient, value) in food.nutrientsPerPortion) {
                if (value != null && (!value.isFinite() || value < 0)) return "Valor inválido de $nutrient em \"$name\"."
            }
            val minIfUsed = food.minPortionsIfUsed
            if (minIfUsed != null && (!minIfUsed.isFinite() || minIfUsed < 0)) return "Mínimo de uso inválido em \"$name\"."
        }
        for (limit in problem.countLimits) {
            if (limit.max < 0) return "Limite de variedade negativo."
        }

        val nutrients = HashSet<String>()
        for (constraint in problem.constraints) {
            val nutrient = constraint.nutrient
            if (!nutrients.add(nutrient.value)) return "Restrição repetida para $nutrient."
            val min = constraint.min
            val max = constraint.max
            if (min != null && (!min.isFinite() || min < 0)) return "Mínimo inválido para $nutrient."
            if (max != null && (!max.isFinite() || max < 0)) return "Máximo inválido para $nutrient."
            if (min != null && max != null && min > max) return "Mínimo maior que o máximo para $nutrient."
        }
        return null
    }

    private companion object {
        const val TOLERANCE = 1e-6
        const val ZERO_PORTION = 1e-7

        /** Folga de arredondamento: 1e-6 absoluto ou relativo, o que for maior. */
        fun tolerance(limit: Double): Double = TOLERANCE * max(1.0, abs(limit))
    }
}
