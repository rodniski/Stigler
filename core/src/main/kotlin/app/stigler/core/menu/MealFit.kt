package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal

/**
 * Em que refeição cada alimento cabe. É a única regra do app sobre café da manhã, lanche da manhã
 * e ceia: a base embarcada, os alimentos já gravados no aparelho e os arquivos importados só
 * nomeiam almoço, lanche e jantar, e continuam valendo como estão.
 *
 * A regra parte do que o alimento já diz:
 *
 * - Se ele nomeia alguma refeição nova, vale exatamente o que está escrito.
 * - Se não serve no lanche (arroz, feijão, carne, peixe fresco, verdura cozida), fica só no
 *   almoço e no jantar.
 * - Se serve no lanche, serve também no lanche da manhã. No café da manhã entra tudo isso menos
 *   [NOT_BREAKFAST] (peixe em lata, por exemplo). Na ceia só entram [SUPPER] (fruta, leite,
 *   iogurte, queijo, castanhas, pão e aveia) e alimento sem grupo informado.
 *
 * [EXCEPTIONS] tira casos da base embarcada em que o grupo não basta.
 *
 * São escolhas de bom senso do projeto, não recomendação nutricional.
 */
object MealFit {
    /** Grupos que servem no lanche da tarde mas não no café da manhã. */
    val NOT_BREAKFAST: Set<FoodGroup> = setOf(
        FoodGroup.PEIXES,
        FoodGroup.AVES,
        FoodGroup.CARNE_BOVINA,
        FoodGroup.MIUDOS,
        FoodGroup.LEGUMINOSAS,
        FoodGroup.VERDURAS,
    )

    /** Grupos que, servindo no lanche, servem também na ceia. */
    val SUPPER: Set<FoodGroup> = setOf(
        FoodGroup.FRUTAS,
        FoodGroup.LATICINIOS,
        FoodGroup.OLEAGINOSAS,
        FoodGroup.CEREAIS,
    )

    /** Refeições novas que um item da base embarcada não ganha, pelo id. */
    val EXCEPTIONS: Map<String, Set<Meal>> = mapOf(
        // Pipoca é lanche, não café da manhã.
        "pipoca_sem_oleo" to setOf(Meal.CAFE),
        // Suco de limão é tempero: acompanha prato ou lanche, não abre nem fecha o dia.
        "suco_de_limao" to setOf(Meal.CAFE, Meal.CEIA),
    )

    /** Refeições em que o alimento pode ser servido, já com a regra acima. */
    fun mealsOf(food: Food): Set<Meal> {
        val declared = food.meals
        if (Meal.LANCHE !in declared || declared.any { it !in Meal.LEGACY }) return declared
        val extra = buildSet {
            add(Meal.LANCHE_MANHA)
            if (food.group !in NOT_BREAKFAST) add(Meal.CAFE)
            if (food.group == null || food.group in SUPPER) add(Meal.CEIA)
        }
        return declared + (extra - EXCEPTIONS[food.id].orEmpty())
    }

    /** Alimento leve: só cabe em café, lanches e ceia. */
    fun isLight(food: Food): Boolean = mealsOf(food).let { fit -> fit.isNotEmpty() && fit.none { it.main } }

    /**
     * As refeições, entre as que a pessoa faz ([selected]), em que o alimento pode ir. Nunca vem
     * vazio se [selected] não for vazio: quando nenhuma das refeições do alimento foi escolhida,
     * o alimento leve vai para as refeições leves escolhidas (ou, sem nenhuma, para as principais)
     * e os outros vão para as principais escolhidas (ou, sem nenhuma, para qualquer uma).
     *
     * @return na ordem do dia.
     */
    fun eligible(food: Food, selected: Collection<Meal>): List<Meal> {
        val day = Meal.entries.filter { it in selected }
        val fit = mealsOf(food)
        val direct = day.filter { it in fit }
        if (direct.isNotEmpty()) return direct
        val (mains, lights) = day.partition { it.main }
        return if (isLight(food)) lights.ifEmpty { mains } else mains.ifEmpty { lights }
    }
}
