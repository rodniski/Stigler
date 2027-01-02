package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.PtBrNumbers
import app.stigler.core.solver.NutrientConstraint

/**
 * Comida certa para as refeições que a pessoa escolheu.
 *
 * O cardápio mais barato não sabe de refeição: sozinho, ele pode fechar o dia com leite em pó,
 * aveia e sementes, deixar o almoço como macarrão com chuchu e o café da manhã com 20 g de
 * gergelim. Aqui o dia passa a ter de trazer a comida de cada refeição, para o [MealSplit] ter o
 * que servir nelas.
 *
 * Como em [MenuShape], cada exigência entra no problema como um "nutriente" a mais. São regras
 * de bom senso do projeto, não recomendação nutricional.
 *
 * - [PROTEIN_DISH]: [MenuShape.PROTEIN_DISH_GRAMS_PER_MAIN_MEAL] gramas prontas de carne, ave,
 *   peixe, miúdos ou ovo por almoço ou jantar escolhido. Só conta alimento que cabe no almoço ou
 *   no jantar. Se a pessoa não come nenhum desses grupos, a exigência vira [LEGUME_DISH], com as
 *   mesmas gramas de feijão, lentilha e outras leguminosas.
 * - [BREAKFAST]: com café da manhã escolhido, [BREAKFAST_ENERGY_SHARE] do mínimo de energia do
 *   dia vem de comida que cabe no café.
 * - [LIGHT]: com lanche ou ceia escolhidos, a soma das partes das refeições leves escolhidas
 *   ([BREAKFAST_ENERGY_SHARE] do café mais [SNACK_ENERGY_SHARE] por lanche ou ceia) vem de
 *   comida que cabe em alguma delas.
 *
 * O que não conta no café e nos lanches: manteiga e margarina (grupo óleos), que acompanham e
 * não fazem a refeição, e alimento sem energia conhecida. No café, sementes e castanhas também
 * só acompanham. Desconhecido não é zero: ele só não ajuda a fechar o mínimo.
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

    val PROTEIN_DISH: NutrientId = NutrientId("refeicao_prato_proteina_g")
    val LEGUME_DISH: NutrientId = NutrientId("refeicao_prato_leguminosa_g")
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

    /**
     * Os grupos que fazem o prato de proteína entre [foods]: carne, ave, peixe, miúdos e ovos se
     * houver algum que caiba no almoço ou no jantar; senão as leguminosas; senão nenhum.
     */
    fun dishGroups(foods: Collection<Food>): Set<FoodGroup> = listOf(MenuShape.proteinDish, MenuShape.proteinDishWithoutMeat)
        .firstOrNull { groups -> foods.any { isDish(it, groups) } }
        .orEmpty()

    /** Se o alimento é prato de proteína de almoço ou jantar, entre os grupos [groups]. */
    fun isDish(food: Food, groups: Set<FoodGroup>): Boolean = food.group in groups && MealFit.mealsOf(food).any { it.main }

    /** [foods] com o que conta em cada exigência, e as exigências em [targets]. */
    data class Applied(val foods: List<Food>, val targets: List<NutrientConstraint>)

    /**
     * Prepara o pedido para as refeições [meals]. As exigências voltam separadas, para irem em
     * [MenuRequest.mealTargets], da que vale mais para a que vale menos: prato de proteína, café
     * da manhã, refeições leves.
     *
     * A base da conta do café e dos lanches é o mínimo de energia de [targets] (ou o máximo, se
     * não houver mínimo); sem meta de energia eles não têm exigência. O prato de proteína só
     * olha alimento com preço: grupo que o perfil tirou do cardápio não trava o dia.
     */
    fun apply(foods: List<Food>, targets: List<NutrientConstraint>, meals: Set<Meal>): Applied {
        val mains = meals.count { it.main }
        val dish = if (mains > 0) dishGroups(foods.filter { it.pricePerPortion != null && it.meals.isNotEmpty() }) else emptySet()
        val dishId = if (dish == MenuShape.proteinDish) PROTEIN_DISH else LEGUME_DISH

        val energy = targets.firstOrNull { it.nutrient == Nutrients.ENERGY.id }?.let { it.min ?: it.max }?.takeIf { it > 0.0 }
        val light = if (energy == null) emptyList() else Meal.entries.filter { !it.main && it in meals }
        val breakfast = Meal.CAFE in light
        // Só com o café entre as leves, as duas exigências seriam a mesma.
        val others = light.size > 1 || (light.isNotEmpty() && !breakfast)
        if (dish.isEmpty() && light.isEmpty()) return Applied(foods, emptyList())

        val shaped = foods.map { food ->
            val kcal = food.nutrients[Nutrients.ENERGY.id]
            val extra = HashMap<NutrientId, Double?>()
            if (isDish(food, dish)) extra[dishId] = food.portionGrams
            if (kcal != null && breakfast && countsForBreakfast(food)) extra[BREAKFAST] = kcal
            if (kcal != null && others && counts(food, meals)) extra[LIGHT] = kcal
            if (extra.isEmpty()) food else food.copy(nutrients = food.nutrients + extra)
        }
        val wanted = buildList {
            if (dish.isNotEmpty()) add(NutrientConstraint(dishId, min = MenuShape.PROTEIN_DISH_GRAMS_PER_MAIN_MEAL * mains))
            if (breakfast) add(NutrientConstraint(BREAKFAST, min = Math.round(energy!! * BREAKFAST_ENERGY_SHARE).toDouble()))
            if (others) add(NutrientConstraint(LIGHT, min = Math.round(energy!! * light.sumOf(::share)).toDouble()))
        }
        return Applied(shaped, wanted)
    }

    /**
     * Nome da exigência para o usuário: "almoço e jantar com carne, peixe, miúdos ou ovo", "café
     * da manhã com comida de café" ou, por exemplo, "café da manhã, lanche da tarde e ceia com
     * comida de lanche". `null` se [id] não é daqui. É o nome que o diagnóstico de "sem solução"
     * ([InfeasibilityDiagnosis]) usa.
     */
    fun label(id: NutrientId, meals: Set<Meal>): String? {
        fun names(main: Boolean) = PtBrNumbers.list(Meal.entries.filter { it.main == main && it in meals }.map { it.label.lowercase() })
        return when (id) {
            PROTEIN_DISH -> "${names(true).ifEmpty { "almoço e jantar" }} com carne, peixe, miúdos ou ovo"
            LEGUME_DISH -> "${names(true).ifEmpty { "almoço e jantar" }} com feijão, lentilha ou outra leguminosa"
            BREAKFAST -> "café da manhã com comida de café"
            LIGHT -> "${names(false).ifEmpty { "lanches" }} com comida de lanche"
            else -> null
        }
    }

    /** Unidade do mínimo da exigência [id]: gramas no prato de proteína, kcal nas refeições leves. */
    fun unit(id: NutrientId): String = if (id == PROTEIN_DISH || id == LEGUME_DISH) "g" else "kcal"

    /** Aviso de que [days] dia(s) saíram sem a exigência [id], ou `null` se [id] não é daqui. */
    fun droppedNote(id: NutrientId, meals: Set<Meal>, days: Int): String? = label(id, meals)?.let {
        val where = if (days == 1) "Em 1 dia" else "Em $days dias"
        "$where não deu para fechar $it sem furar as metas: o cardápio saiu sem essa regra."
    }
}
