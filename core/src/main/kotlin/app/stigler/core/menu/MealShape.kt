package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.PtBrNumbers
import app.stigler.core.solver.NutrientConstraint

/**
 * Comida para as refeições leves que a pessoa escolheu.
 *
 * O cardápio mais barato não sabe de refeição: sozinho, ele pode fechar o dia só com comida de
 * almoço e jantar e deixar o café da manhã com 20 g de sementes. Aqui uma parte da energia do
 * dia passa a ter de vir de alimentos que cabem nas refeições leves escolhidas ([MealFit]), para
 * o [MealSplit] ter o que servir nelas.
 *
 * Como em [MenuShape], cada exigência entra no problema como um "nutriente" a mais: as calorias
 * do alimento contam se ele cabe na refeição. São regras de bom senso do projeto, não
 * recomendação nutricional.
 *
 * - [BREAKFAST]: com café da manhã escolhido, [BREAKFAST_ENERGY_SHARE] do mínimo de energia do
 *   dia vem de comida que cabe no café.
 * - [LIGHT]: com lanche ou ceia escolhidos, a soma das partes das refeições leves escolhidas
 *   ([BREAKFAST_ENERGY_SHARE] do café mais [SNACK_ENERGY_SHARE] por lanche ou ceia) vem de
 *   comida que cabe em alguma delas.
 *
 * O que não conta: manteiga e margarina (grupo óleos), que acompanham e não fazem a refeição, e
 * alimento sem energia conhecida. Desconhecido não é zero: ele só não ajuda a fechar o mínimo.
 *
 * Variedade: não há como pedir "pelo menos dois alimentos" numa conta linear. O que segura um
 * café de um alimento só é o teto diário de cada alimento ([Food.maxPortionsPerDay]) e o teto do
 * grupo em [MenuShape]; juntar os alimentos em cada refeição fica com o [MealSplit].
 *
 * É preferência, não meta: se o dia não fecha com isto, [MenuGenerator.generateShaped] gera sem
 * e diz qual exigência saiu. As metas de verdade nunca são afrouxadas.
 */
object MealShape {
    /** Parte do mínimo de energia do dia que vem de comida de café da manhã. */
    const val BREAKFAST_ENERGY_SHARE = 0.15

    /** Parte do mínimo de energia do dia para cada lanche ou ceia escolhidos. */
    const val SNACK_ENERGY_SHARE = 0.08

    val BREAKFAST: NutrientId = NutrientId("refeicao_cafe_kcal")
    val LIGHT: NutrientId = NutrientId("refeicoes_leves_kcal")

    /** Acompanham qualquer refeição leve e não contam como a comida dela: manteiga e margarina. */
    private val sides = setOf(FoodGroup.OLEOS)

    /** No café da manhã, sementes e castanhas também só acompanham. */
    private val breakfastSides = sides + FoodGroup.OLEAGINOSAS

    /** Parte da energia do dia que uma refeição leve pede; almoço e jantar não pedem nada aqui. */
    fun share(meal: Meal): Double = when {
        meal.main -> 0.0
        meal == Meal.CAFE -> BREAKFAST_ENERGY_SHARE
        else -> SNACK_ENERGY_SHARE
    }

    /** Se o alimento conta como comida de café da manhã. */
    fun countsForBreakfast(food: Food): Boolean = food.group !in breakfastSides && Meal.CAFE in MealFit.mealsOf(food)

    /** Se o alimento conta como comida de alguma das refeições leves em [meals]. */
    fun counts(food: Food, meals: Set<Meal>): Boolean =
        food.group !in sides && MealFit.mealsOf(food).any { !it.main && it in meals }

    /** [foods] com as calorias contadas nas refeições leves e as exigências em [targets]. */
    data class Applied(val foods: List<Food>, val targets: List<NutrientConstraint>)

    /**
     * Prepara o pedido para as refeições [meals]. A base da conta é o mínimo de energia de
     * [targets] (ou o máximo, se não houver mínimo); sem meta de energia não há exigência.
     * As exigências voltam separadas, para irem em [MenuRequest.mealTargets].
     */
    fun apply(foods: List<Food>, targets: List<NutrientConstraint>, meals: Set<Meal>): Applied {
        val energy = targets.firstOrNull { it.nutrient == Nutrients.ENERGY.id }?.let { it.min ?: it.max }
        val light = Meal.entries.filter { !it.main && it in meals }
        if (energy == null || energy <= 0.0 || light.isEmpty()) return Applied(foods, emptyList())

        val breakfast = Meal.CAFE in light
        // Só com o café entre as leves, as duas exigências seriam a mesma.
        val others = light.size > 1 || !breakfast
        val shaped = foods.map { food ->
            val kcal = food.nutrients[Nutrients.ENERGY.id]
            val extra = HashMap<NutrientId, Double?>()
            if (kcal != null && breakfast && countsForBreakfast(food)) extra[BREAKFAST] = kcal
            if (kcal != null && others && counts(food, meals)) extra[LIGHT] = kcal
            if (extra.isEmpty()) food else food.copy(nutrients = food.nutrients + extra)
        }
        val wanted = buildList {
            if (breakfast) add(NutrientConstraint(BREAKFAST, min = Math.round(energy * BREAKFAST_ENERGY_SHARE).toDouble()))
            if (others) add(NutrientConstraint(LIGHT, min = Math.round(energy * light.sumOf(::share)).toDouble()))
        }
        return Applied(shaped, wanted)
    }

    /**
     * Nome da exigência para o usuário: "café da manhã com comida de café" ou, por exemplo,
     * "café da manhã, lanche da tarde e ceia com comida de lanche". `null` se [id] não é daqui.
     * É o nome que o diagnóstico de "sem solução" ([InfeasibilityDiagnosis]) usa.
     */
    fun label(id: NutrientId, meals: Set<Meal>): String? = when (id) {
        BREAKFAST -> "café da manhã com comida de café"
        LIGHT -> {
            val names = Meal.entries.filter { !it.main && it in meals }.map { it.label.lowercase() }
            "${PtBrNumbers.list(names).ifEmpty { "lanches" }} com comida de lanche"
        }
        else -> null
    }

    /** Aviso de que [days] dia(s) saíram sem a exigência [id], ou `null` se [id] não é daqui. */
    fun droppedNote(id: NutrientId, meals: Set<Meal>, days: Int): String? = label(id, meals)?.let {
        val where = if (days == 1) "Em 1 dia" else "Em $days dias"
        "$where não deu para fechar $it sem furar as metas: o cardápio saiu sem essa regra."
    }
}
