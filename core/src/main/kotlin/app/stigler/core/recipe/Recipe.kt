package app.stigler.core.recipe

import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal

/**
 * Sugestão de preparo de uma refeição: um nome de prato e os passos para fazer, usando todos os
 * alimentos da refeição com as gramas do cardápio.
 *
 * É só uma sugestão de cozinha. Os tempos são aproximados e não vêm da tabela de alimentos; a
 * receita nunca afirma valor nutricional.
 *
 * @property title nome do prato, em português, com a primeira letra maiúscula.
 * @property steps passos na ordem de fazer, uma frase cada.
 * @property minutes tempo total aproximado, em minutos.
 * @property shortTitle o mesmo prato num nome mais enxuto (até umas 36 letras), para lugares
 * estreitos como o widget; igual a [title] quando ele já é curto.
 */
data class Recipe(val title: String, val steps: List<String>, val minutes: Int, val shortTitle: String = title) {
    /** "cerca de 35 min". */
    val time: String get() = "cerca de $minutes min"

    companion object {
        /** Rótulo do bloco na tela: a receita é sugestão, não parte do cardápio calculado. */
        const val LABEL = "Sugestão de preparo"

        /** Aviso que acompanha os passos. */
        const val NOTE =
            "Os tempos são aproximados. Sal, tempero ou gordura que você puser a mais não entram na conta do dia."
    }
}

/**
 * Um alimento da refeição, como a receita precisa dele.
 *
 * @property grams gramas no peso pronto para comer, como no cardápio.
 * @property yieldFactor gramas prontas por grama comprada; `null` = desconhecido, e aí a receita
 * não fala em peso cru.
 * @property portionGrams gramas de uma porção; só serve para contar ovos.
 */
data class RecipeItem(
    val id: String,
    val name: String,
    val grams: Double,
    val group: FoodGroup? = null,
    val yieldFactor: Double? = null,
    val portionGrams: Double? = null,
) {
    companion object {
        fun of(food: Food, grams: Double): RecipeItem =
            RecipeItem(food.id, food.name, grams, food.group, food.yieldFactor, food.portionGrams)
    }
}

/**
 * Monta a [Recipe] de uma refeição. Função pura e determinística: sem rede e sem sorteio, a mesma
 * refeição dá sempre o mesmo texto.
 *
 * Cada alimento é preparado no seu passo e tudo vai lado a lado no prato. Mistura estranha (duas
 * ou mais proteínas, ou proteína sem arroz, massa, raiz ou feijão) vira uma tábua. Só nas
 * refeições leves há mistura de verdade: mingau, iogurte com fruta, vitamina, pão recheado.
 */
object RecipeBuilder {
    /**
     * @param items alimentos da refeição, na ordem do cardápio. Item sem gramas é ignorado.
     * @return `null` se a refeição não tem alimento.
     */
    fun build(meal: Meal, items: List<RecipeItem>): Recipe? = build(meal.main, items)

    /** @param main `true` = almoço ou jantar; `false` = refeição leve. */
    fun build(main: Boolean, items: List<RecipeItem>): Recipe? {
        val parts = items.filter { it.grams > 0.0 && it.grams.isFinite() }.map { Part(it, PrepTable.find(it)) }
        if (parts.isEmpty()) return null
        return if (main) MainMeal.compose(parts) else LightMeal.compose(parts)
    }
}
