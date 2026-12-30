package app.stigler.core.solver

import app.stigler.core.model.NutrientId

/**
 * Um alimento candidato a entrar na dieta, medido em porções.
 *
 * @property nutrientsPerPortion quantidade de cada nutriente em UMA porção. Valor `null` (ou chave
 *   ausente) significa DESCONHECIDO — nunca é tratado como zero "de verdade": o solver não conta
 *   com ele para cumprir mínimos e o resultado marca o total daquele nutriente como incompleto.
 * @property minPortions mínimo de porções (0 = opcional). Usado na Fase 2 para "travar" alimento.
 * @property maxPortions máximo de porções; `null` = sem limite. 0 = alimento banido.
 * @property integerPortions se `true`, a quantidade de porções é inteira (0, 1, 2, ...).
 */
data class FoodOption(
    val id: String,
    val name: String,
    val costPerPortion: Double,
    val nutrientsPerPortion: Map<NutrientId, Double?>,
    val minPortions: Double = 0.0,
    val maxPortions: Double? = null,
    val integerPortions: Boolean = true,
)

/** Limite diário para um nutriente. `null` em [min]/[max] = sem limite daquele lado. */
data class NutrientConstraint(
    val nutrient: NutrientId,
    val min: Double? = null,
    val max: Double? = null,
)

/**
 * Problema da dieta: escolher porções de [foods] que minimizem o custo total respeitando
 * TODAS as [constraints] e os limites por alimento.
 *
 * @property timeLimitMillis tempo máximo de busca. Estourou sem solução comprovada → o solver
 *   informa isso no resultado; ele nunca afrouxa restrição para "dar um jeito".
 */
data class DietProblem(
    val foods: List<FoodOption>,
    val constraints: List<NutrientConstraint>,
    val timeLimitMillis: Long = 10_000,
)
