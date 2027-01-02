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
 * @property minPortionsIfUsed se o alimento entrar, entra com pelo menos isto (ou fica em zero).
 *   Evita "25 g de três carnes diferentes". `null` = qualquer quantidade serve.
 */
data class FoodOption(
    val id: String,
    val name: String,
    val costPerPortion: Double,
    val nutrientsPerPortion: Map<NutrientId, Double?>,
    val minPortions: Double = 0.0,
    val maxPortions: Double? = null,
    val integerPortions: Boolean = true,
    val minPortionsIfUsed: Double? = null,
)

/** No máximo [max] alimentos diferentes, entre os de [foodIds], podem entrar na dieta. */
data class CountLimit(val foodIds: Set<String>, val max: Int)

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
 * @property optimalityTolerance folga RELATIVA de custo aceita (0.03 = 3%): o solver pode parar
 *   assim que tiver uma dieta com custo COMPROVADAMENTE no máximo `(1 + tolerância) ×` o menor
 *   custo possível. Vale só para o custo: nenhuma restrição de nutriente ou de porção é afrouxada.
 *   0 (padrão) = ótimo exato. Deve estar em `[0, 1)`.
 */
data class DietProblem(
    val foods: List<FoodOption>,
    val constraints: List<NutrientConstraint>,
    val timeLimitMillis: Long = 10_000,
    val optimalityTolerance: Double = 0.0,
    val countLimits: List<CountLimit> = emptyList(),
)
