package app.stigler.ui

import app.stigler.core.model.Food
import app.stigler.core.recipe.RecipeBuilder
import app.stigler.core.recipe.RecipeItem

/**
 * A mesma refeição, com a sugestão de preparo montada a partir do que ela já tem: os alimentos e
 * as gramas. Alimento que não está na base (importado e depois removido, por exemplo) entra só
 * com o nome, e a receita se limita a dizer para servi-lo.
 */
internal fun MealUi.withRecipe(foods: Map<String, Food>): MealUi = copy(
    recipe = RecipeBuilder.build(
        meal,
        lines.map { line ->
            val food = foods[line.foodId]
            if (food != null) RecipeItem.of(food, line.grams.toDouble()) else RecipeItem(line.foodId, line.name, line.grams.toDouble())
        },
    ),
)
