package app.stigler.core.solver

import app.stigler.core.model.NutrientId

/** Quantidade escolhida de um alimento. Só alimentos com porções > 0 aparecem na solução. */
data class FoodPortion(
    val foodId: String,
    val foodName: String,
    val portions: Double,
    val cost: Double,
)

/**
 * Total de um nutriente na dieta encontrada.
 *
 * @property knownAmount soma apenas dos valores CONHECIDOS.
 * @property foodsWithUnknownValue ids dos alimentos escolhidos cujo valor deste nutriente é
 *   desconhecido (`null`). Se não estiver vazio, [knownAmount] é apenas um piso do total real.
 */
data class NutrientTotal(
    val nutrient: NutrientId,
    val knownAmount: Double,
    val min: Double?,
    val max: Double?,
    val foodsWithUnknownValue: List<String>,
) {
    val isComplete: Boolean get() = foodsWithUnknownValue.isEmpty()
}

/** Resultado de [DietSolver.solve]. Sempre traz o tempo gasto. */
sealed interface DietSolution {
    val solveTimeMillis: Double

    /**
     * Dieta que respeita todas as restrições (conferidas de novo depois do solver).
     *
     * @property provenOptimal `true` = o custo está comprovadamente dentro da tolerância pedida
     *   ([DietProblem.optimalityTolerance]); com tolerância 0, é a dieta mais barata. `false` quando
     *   o tempo acabou antes dessa prova.
     * @property optimalityTolerance tolerância relativa para a qual a resposta é garantida:
     *   `totalCost <= (1 + optimalityTolerance) × menor custo possível`. A garantia só existe quando
     *   [provenOptimal] é `true`.
     */
    data class Solved(
        val portions: List<FoodPortion>,
        val totalCost: Double,
        val nutrients: List<NutrientTotal>,
        val provenOptimal: Boolean,
        val optimalityTolerance: Double,
        override val solveTimeMillis: Double,
    ) : DietSolution

    /** Não existe combinação de porções que cumpra todas as restrições. */
    data class Infeasible(
        override val solveTimeMillis: Double,
    ) : DietSolution

    /** O solver não conseguiu responder (entrada inválida, tempo esgotado, erro interno...). */
    data class Failed(
        val reason: FailureReason,
        val message: String,
        override val solveTimeMillis: Double,
    ) : DietSolution
}

enum class FailureReason {
    /** Problema mal formado (ex.: custo negativo, min > max, NaN). */
    INVALID_PROBLEM,

    /** Custo pode cair indefinidamente — indica dado errado. */
    UNBOUNDED,

    /** Tempo esgotado sem nenhuma solução viável encontrada (não prova inviabilidade). */
    TIME_LIMIT,

    /** O solver devolveu algo que não passa na conferência das restrições, ou lançou exceção. */
    SOLVER_ERROR,
}
