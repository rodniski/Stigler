package app.stigler.core.menu

import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.PtBrNumbers
import app.stigler.core.solver.DietSolver
import app.stigler.core.solver.FailureReason
import app.stigler.core.solver.NutrientConstraint

/** Lado do limite que travou. [FOODS] = não é um limite só: os alimentos disponíveis não fecham. */
enum class Side { MIN, MAX, FOODS }

/**
 * Um limite que impede o cardápio.
 *
 * @property nutrient `null` quando [side] é [Side.FOODS].
 * @property text frase pronta para a tela.
 */
data class BlockingLimit(val nutrient: NutrientId?, val side: Side, val text: String)

/**
 * Por que não há cardápio.
 *
 * @property blocking os limites que travam. Vazio quando o pedido tem solução ou não pôde ser
 * analisado; o [summary] diz qual dos dois.
 * @property summary uma frase para a tela, que vale sozinha.
 */
data class Diagnosis(val blocking: List<BlockingLimit>, val summary: String)

/**
 * Descobre qual limite travou quando [MenuGenerator] devolve [MenuResult.Infeasible].
 *
 * Nada é afrouxado no cardápio de verdade: o diagnóstico só resolve cópias do pedido para apontar
 * o limite, e quem decide mudar a meta é a pessoa.
 *
 * Como procura:
 * 1. Para cada limite (mínimo ou máximo de cada meta), resolve o pedido sem aquele lado. Os que
 *    tornam o pedido viável são os que travam: mudar qualquer um deles já destrava.
 * 2. Se nenhum sozinho resolve, há mais de um conflito. Começa com todos os limites soltos e
 *    devolve um por vez; o limite que, devolvido, torna o pedido inviável continua solto. O que
 *    sobra solto no fim é um conjunto mínimo de limites que precisam mudar juntos. Se forem dois,
 *    são eles os apontados.
 * 3. Se forem mais de dois, ou a análise não fechar, a resposta é [Side.FOODS]: a combinação dos
 *    alimentos disponíveis não fecha as metas, com a contagem de alimentos com preço que sobraram.
 *
 * Custo: no máximo [MAX_SOLVES] resoluções, cada uma com no máximo [SOLVE_TIME_LIMIT_MILLIS]. É
 * bloqueante, como o solver: chame fora da thread principal. Uma resolução que estoura o tempo
 * conta como "não destravou"; a análise nunca diz que um limite trava sem ter visto o pedido
 * fechar sem ele.
 */
object InfeasibilityDiagnosis {

    /** Teto de resoluções por diagnóstico. */
    const val MAX_SOLVES = 40

    /** Tempo máximo de cada resolução. */
    const val SOLVE_TIME_LIMIT_MILLIS = 1_000L

    // Só interessa saber se existe cardápio, não o mais barato: com folga larga o solver para cedo.
    private const val FEASIBILITY_TOLERANCE = 0.5

    private const val FEASIBLE_SUMMARY = "Há cardápio com os limites atuais: nenhum limite travou."

    /** [meal] = nome da exigência de refeição ([MealShape.label]), se o limite for uma delas. */
    private data class Limit(val nutrient: NutrientId, val side: Side, val value: Double, val meal: String? = null)

    private enum class Outcome { FEASIBLE, INFEASIBLE, INVALID, UNKNOWN }

    fun diagnose(request: MenuRequest, solver: DietSolver): Diagnosis {
        val probe = Probe(request, solver)
        when (probe.outcome(emptySet())) {
            Outcome.FEASIBLE -> return Diagnosis(emptyList(), FEASIBLE_SUMMARY)
            Outcome.INVALID ->
                return Diagnosis(emptyList(), "O pedido tem um erro e não pôde ser analisado: ${probe.invalidMessage}")
            Outcome.INFEASIBLE, Outcome.UNKNOWN -> Unit
        }

        val available = availableFoods(request)
        if (available == 0) {
            val text = "Não sobrou nenhum alimento com preço para montar o cardápio."
            return Diagnosis(listOf(BlockingLimit(null, Side.FOODS, text)), text)
        }

        // Mínimo zero nunca trava: nenhum alimento tem nutriente negativo.
        // A comida das refeições ([MenuRequest.mealTargets]) entra na análise como as metas.
        val limits = (request.targets + request.mealTargets).flatMap { target ->
            val meal = MealShape.label(target.nutrient, request.meals)
            listOfNotNull(
                target.min?.takeIf { it > 0.0 }?.let { Limit(target.nutrient, Side.MIN, it, meal) },
                target.max?.let { Limit(target.nutrient, Side.MAX, it, meal) },
            )
        }

        // 1. Um limite por vez.
        val single = limits.filter { probe.hasBudget() && probe.outcome(setOf(it)) == Outcome.FEASIBLE }
        if (single.size == 1) return single(single[0])
        if (single.size > 1) {
            val summary = "Estes limites não fecham juntos com os alimentos disponíveis: " +
                "${PtBrNumbers.list(single.map(::describe))}. Mudar qualquer um deles já destrava."
            return Diagnosis(single.map(::blocking), summary)
        }

        // 2. Mais de um conflito: o menor conjunto de limites que, soltos juntos, destravam.
        val minimal = minimalRelaxation(limits, probe)
        // Só acontece se alguma resolução anterior ficou sem resposta por causa do tempo.
        if (minimal != null && minimal.isEmpty()) return Diagnosis(emptyList(), FEASIBLE_SUMMARY)
        if (minimal != null && minimal.size == 1) return single(minimal[0])
        if (minimal != null && minimal.size == 2) {
            val summary = "Dois limites travam ao mesmo tempo: ${PtBrNumbers.list(minimal.map(::describe))}. " +
                "É preciso mudar os dois."
            return Diagnosis(minimal.map(::blocking), summary)
        }

        // 3. Não é um limite nem um par.
        val foods = if (available == 1) {
            "do único alimento com preço"
        } else {
            "dos ${PtBrNumbers.number(available)} alimentos com preço"
        }
        val detail = when {
            minimal != null ->
                " Seria preciso mudar ${minimal.size} limites ao mesmo tempo: ${PtBrNumbers.list(minimal.map(::describe))}."
            probe.unknown > 0 -> " A análise não terminou a tempo de apontar os limites."
            else -> ""
        }
        val text = "A combinação $foods não fecha as metas.$detail Inclua mais alimentos ou reveja as metas."
        return Diagnosis(listOf(BlockingLimit(null, Side.FOODS, text)) + minimal.orEmpty().map(::blocking), text)
    }

    /**
     * Um conjunto mínimo de limites que, soltos juntos, tornam o pedido viável: devolver qualquer
     * um deles ao pedido o torna inviável de novo. `null` se nem com todos soltos há cardápio
     * comprovado, ou se as resoluções acabaram antes de testar todos.
     */
    private fun minimalRelaxation(limits: List<Limit>, probe: Probe): List<Limit>? {
        if (!probe.hasBudget() || probe.outcome(limits.toSet()) != Outcome.FEASIBLE) return null
        val relaxed = limits.toMutableList()
        for (limit in limits) {
            if (!probe.hasBudget()) return null
            // Devolve este limite ao pedido: se ainda fecha, ele não precisa mudar.
            if (probe.outcome(relaxed.toSet() - limit) == Outcome.FEASIBLE) relaxed -= limit
        }
        return relaxed
    }

    /** Resolve cópias do pedido, contando as resoluções. */
    private class Probe(private val request: MenuRequest, solver: DietSolver) {
        private val generator = MenuGenerator(solver)
        private var solves = 0

        /** Resoluções que não deram resposta (tempo esgotado ou erro do solver). */
        var unknown = 0
            private set

        var invalidMessage: String = ""
            private set

        fun hasBudget(): Boolean = solves < MAX_SOLVES

        /** O pedido sem os limites de [relaxed]. */
        fun outcome(relaxed: Set<Limit>): Outcome {
            solves++
            fun without(targets: List<NutrientConstraint>) = targets.map { target ->
                NutrientConstraint(
                    nutrient = target.nutrient,
                    min = target.min.takeUnless { relaxed.any { it.nutrient == target.nutrient && it.side == Side.MIN } },
                    max = target.max.takeUnless { relaxed.any { it.nutrient == target.nutrient && it.side == Side.MAX } },
                )
            }
            val copy = request.copy(
                targets = without(request.targets),
                mealTargets = without(request.mealTargets),
                optimalityTolerance = FEASIBILITY_TOLERANCE,
                timeLimitMillis = minOf(request.timeLimitMillis, SOLVE_TIME_LIMIT_MILLIS),
            )
            return when (val result = generator.generate(copy)) {
                is MenuResult.Ok -> Outcome.FEASIBLE
                is MenuResult.Infeasible -> Outcome.INFEASIBLE
                is MenuResult.Failed -> if (result.reason == FailureReason.INVALID_PROBLEM) {
                    invalidMessage = result.message
                    Outcome.INVALID
                } else {
                    unknown++
                    Outcome.UNKNOWN
                }
            }
        }
    }

    /** Alimentos que entram na conta, pelo mesmo critério do [MenuGenerator]. */
    private fun availableFoods(request: MenuRequest): Int = request.foods.count { food ->
        food.pricePerPortion != null &&
            food.id !in request.banned &&
            (food.id !in request.avoid || food.id in request.locked) &&
            food.meals.isNotEmpty()
    }

    private fun single(limit: Limit): Diagnosis = blocking(limit).let { Diagnosis(listOf(it), it.text) }

    private fun blocking(limit: Limit): BlockingLimit = BlockingLimit(
        limit.nutrient,
        limit.side,
        if (limit.meal != null) {
            "Não dá para fechar ${describe(limit)} com as outras metas e os alimentos disponíveis."
        } else {
            "O ${describe(limit)} não fecha com os alimentos disponíveis."
        },
    )

    /** "mínimo de cálcio (1.000 mg)", ou "café da manhã com comida de café (pelo menos 300 kcal)". */
    private fun describe(limit: Limit): String {
        if (limit.meal != null) return "${limit.meal} (pelo menos ${PtBrNumbers.number(limit.value, 0)} ${MealShape.unit(limit.nutrient)})"
        val nutrient = Nutrients.find(limit.nutrient)
        // "Vitamina C" vira "vitamina C": só a primeira letra baixa.
        val name = nutrient?.name?.replaceFirstChar { it.lowercase() } ?: limit.nutrient.value
        val amount = PtBrNumbers.number(limit.value, 1) + nutrient?.let { " ${it.unit}" }.orEmpty()
        return "${if (limit.side == Side.MIN) "mínimo" else "máximo"} de $name ($amount)"
    }
}
