package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import kotlin.math.min

/** Porções de um alimento destinadas a uma refeição. */
data class MealPortion(val foodId: String, val meal: Meal, val portions: Double)

/** Divisão das porções do dia em refeições. Função pura e determinística. */
object MealSplit {

    /**
     * Distribui as porções (uma de cada vez) entre as refeições permitidas de cada alimento,
     * tentando equilibrar a proteína. Alimentos sem proteína conhecida são apenas espalhados.
     * A ordem de entrada não importa: alimentos com menos refeições permitidas vêm primeiro,
     * depois os de mais proteína por porção, com desempate por id.
     *
     * @return ordenado por refeição e id.
     * @throws IllegalArgumentException se algum id não existir ou não tiver refeição permitida.
     */
    fun split(portions: Map<String, Double>, foods: Map<String, Food>): List<MealPortion> {
        val chosen = portions.filterValues { it > 0.0 && it.isFinite() }.keys.map { id ->
            val food = requireNotNull(foods[id]) { "Alimento desconhecido: $id" }
            require(food.meals.isNotEmpty()) { "Alimento sem refeição permitida: $id" }
            food
        }.sortedWith(
            compareBy<Food> { it.meals.size }
                .thenByDescending { it.protein() }
                .thenBy { it.id },
        )

        val proteinByMeal = DoubleArray(Meal.entries.size)
        val countByMeal = DoubleArray(Meal.entries.size)
        val result = mutableMapOf<Pair<Meal, String>, Double>()

        for (food in chosen) {
            val protein = food.protein()
            val allowed = food.meals.sortedBy { it.ordinal }
            var remaining = portions.getValue(food.id)
            while (remaining > 1e-9) {
                val step = min(1.0, remaining)
                val order = if (protein > 0.0) {
                    compareBy<Meal> { proteinByMeal[it.ordinal] }.thenBy { countByMeal[it.ordinal] }
                } else {
                    compareBy<Meal> { result[it to food.id] ?: 0.0 }.thenBy { countByMeal[it.ordinal] }
                }
                val meal = allowed.minWith(order.thenBy { it.ordinal })
                result.merge(meal to food.id, step, Double::plus)
                proteinByMeal[meal.ordinal] += protein * step
                countByMeal[meal.ordinal] += step
                remaining -= step
            }
        }

        return result.map { (key, value) -> MealPortion(key.second, key.first, value) }
            .sortedWith(compareBy<MealPortion> { it.meal.ordinal }.thenBy { it.foodId })
    }

    /** Proteína conhecida por porção; 0 aqui só significa "não ajuda a equilibrar". */
    private fun Food.protein(): Double = nutrients[Nutrients.PROTEIN.id] ?: 0.0
}
