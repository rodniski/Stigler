package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import kotlin.math.ceil
import kotlin.math.floor

/** Porções de um alimento destinadas a uma refeição. */
data class MealPortion(val foodId: String, val meal: Meal, val portions: Double)

/** Divisão das porções do dia em refeições. Função pura e determinística. */
object MealSplit {

    /**
     * Quantos alimentos diferentes cabem numa refeição leve enquanto outra refeição do alimento
     * ainda tem lugar. Almoço e jantar não têm teto.
     */
    const val MAX_FOODS_SNACK = 3

    /** O mesmo teto para o café da manhã, que é uma refeição leve maior. */
    const val MAX_FOODS_BREAKFAST = 4

    /** Teto de alimentos diferentes de uma refeição; `null` = sem teto. */
    fun maxFoods(meal: Meal): Int? = when {
        meal.main -> null
        meal == Meal.CAFE -> MAX_FOODS_BREAKFAST
        else -> MAX_FOODS_SNACK
    }

    /**
     * Distribui as porções do dia entre as refeições que a pessoa faz ([meals]).
     *
     * 1. Cada alimento só vai para as refeições em que cabe ([MealFit.eligible]). Se nenhuma delas
     *    foi escolhida, ele não se perde: vai para a refeição escolhida mais parecida.
     * 2. Almoço e jantar levam a maior parte. Cada refeição tem um peso ([Meal.share]: almoço e
     *    jantar 3, café da manhã 2, lanches e ceia 1) e o dia é repartido na proporção desses
     *    pesos. O que se reparte é a carga de cada alimento: a parte dele na energia do dia mais a
     *    parte dele na proteína do dia. Assim nenhuma refeição fica só com as calorias nem só com
     *    a proteína. Alimento sem energia nem proteína conhecidas é só espalhado.
     * 3. Nada de migalha nem de prato de uma coisa só: o alimento vai inteiro para uma refeição
     *    ou em duas metades, uma em cada refeição, e só se divide quando cada metade tem pelo
     *    menos a porção mínima de prato do grupo dele ([MenuShape.rules]; sem regra, uma porção).
     *    Nenhum alimento aparece em mais de duas refeições.
     * 4. Lanche e ceia ficam com até [MAX_FOODS_SNACK] alimentos diferentes e o café da manhã com
     *    até [MAX_FOODS_BREAKFAST], enquanto o alimento tiver outra refeição com lugar. Se todas
     *    as refeições dele estão cheias, ele entra mesmo assim: nenhuma porção some. Para o teto
     *    render, todo alimento ganha um lugar antes de qualquer segunda metade ser colocada.
     *
     * 5. Almoço e jantar têm cada um o seu prato de proteína (carne, peixe, miúdos ou ovo; num dia
     *    sem nenhum, feijão): enquanto um deles tem menos de
     *    [MenuShape.PROTEIN_DISH_GRAMS_PER_MAIN_MEAL] gramas disso, é para ele que vai o próximo
     *    pedaço, mesmo que seja a segunda metade do mesmo alimento. Com 200 g de frango no dia,
     *    são 100 g em cada; com 150 g de frango e dois ovos, o frango num e os ovos no outro.
     *
     * A ordem de entrada não importa: alimentos com menos refeições possíveis vêm primeiro, depois
     * os que mais pesam no dia, com desempate por id.
     *
     * @return ordenado por refeição (na ordem do dia) e id.
     * @throws IllegalArgumentException se [meals] for vazio, ou se algum id não existir ou não
     * tiver refeição permitida.
     */
    fun split(portions: Map<String, Double>, foods: Map<String, Food>, meals: Set<Meal>): List<MealPortion> {
        require(meals.isNotEmpty()) { "Nenhuma refeição escolhida." }
        val wanted = portions.filterValues { it > 0.0 && it.isFinite() }
        for (id in wanted.keys) {
            val food = requireNotNull(foods[id]) { "Alimento desconhecido: $id" }
            require(food.meals.isNotEmpty()) { "Alimento sem refeição permitida: $id" }
        }
        // Quanto do dia cada porção carrega: a parte dela na energia mais a parte na proteína.
        // Valor desconhecido não entra na soma nem no total.
        val dayEnergy = wanted.entries.sumOf { (id, n) -> n * (foods.getValue(id).nutrients[Nutrients.ENERGY.id] ?: 0.0) }
        val dayProtein = wanted.entries.sumOf { (id, n) -> n * (foods.getValue(id).nutrients[Nutrients.PROTEIN.id] ?: 0.0) }
        fun weight(food: Food): Double =
            (if (dayEnergy > 0.0) (food.nutrients[Nutrients.ENERGY.id] ?: 0.0) / dayEnergy else 0.0) +
                (if (dayProtein > 0.0) (food.nutrients[Nutrients.PROTEIN.id] ?: 0.0) / dayProtein else 0.0)

        val chosen = wanted.keys.map { id -> foods.getValue(id).let { it to MealFit.eligible(it, meals) } }.sortedWith(
            compareBy<Pair<Food, List<Meal>>> { it.second.size }
                .thenByDescending { weight(it.first) * wanted.getValue(it.first.id) }
                .thenBy { it.first.id },
        )

        // O prato de proteína do dia: carne, peixe, miúdos e ovos; num dia sem nenhum, o feijão.
        val dish = MealShape.dishGroups(chosen.map { it.first })
        val dishGramsByMeal = DoubleArray(Meal.entries.size)

        val weightByMeal = DoubleArray(Meal.entries.size)
        val countByMeal = DoubleArray(Meal.entries.size)
        val foodsByMeal = IntArray(Meal.entries.size)
        val result = mutableMapOf<Pair<Meal, String>, Double>()

        fun place(food: Food, allowed: List<Meal>, step: Double) {
            val weight = weight(food)
            fun own(meal: Meal) = result[meal to food.id] ?: 0.0
            val open = allowed.filter { meal ->
                val max = maxFoods(meal)
                max == null || own(meal) > 0.0 || foodsByMeal[meal.ordinal] < max
            }
            // Arredondado, para um empate de verdade não ser decidido por ruído da conta.
            fun level(value: Double) = Math.round(value * 1e9)
            val count = compareBy<Meal> { level((countByMeal[it.ordinal] + step) / it.share) }
            val order = if (weight > 0.0) {
                compareBy<Meal> { level((weightByMeal[it.ordinal] + weight * step) / it.share) }.then(count)
            } else {
                compareBy<Meal> { level((own(it) + step) / it.share) }.then(count)
            }
            // Prato de proteína: enquanto algum almoço ou jantar não tem a porção dele, vai para
            // o que tem menos. Só depois vale a regra de todos.
            val hungry = if (MealShape.isDish(food, dish)) {
                allowed.filter { it.main && dishGramsByMeal[it.ordinal] < MenuShape.PROTEIN_DISH_GRAMS_PER_MAIN_MEAL - 1e-9 }
            } else {
                emptyList()
            }
            // A segunda metade procura outra refeição; sem outra com lugar, fica junto da primeira.
            val pool = open.filter { own(it) == 0.0 }.ifEmpty { open }.ifEmpty { allowed }
            // No empate, almoço e jantar primeiro; depois a ordem do dia.
            val tie = order.thenBy { !it.main }.thenBy { it.ordinal }
            val meal = if (hungry.isNotEmpty()) hungry.minWith(compareBy<Meal> { level(dishGramsByMeal[it.ordinal]) }.then(tie)) else pool.minWith(tie)
            if (MealShape.isDish(food, dish)) dishGramsByMeal[meal.ordinal] += step * food.portionGrams
            if (own(meal) == 0.0) foodsByMeal[meal.ordinal]++
            result.merge(meal to food.id, step, Double::plus)
            weightByMeal[meal.ordinal] += weight * step
            countByMeal[meal.ordinal] += step
        }

        // Primeiro cada alimento ganha um lugar; só depois vêm as segundas metades. Assim um
        // alimento não ocupa lugar em duas refeições leves antes de os outros entrarem.
        val plans = chosen.map { (food, allowed) -> Triple(food, allowed, pieces(portions.getValue(food.id), serving(food))) }
        for ((food, allowed, pieces) in plans) place(food, allowed, pieces.first())
        for ((food, allowed, pieces) in plans) pieces.drop(1).forEach { place(food, allowed, it) }

        return result.map { (key, value) -> MealPortion(key.second, key.first, value) }
            .sortedWith(compareBy<MealPortion> { it.meal.ordinal }.thenBy { it.foodId })
    }

    /** Porção mínima de prato do grupo do alimento, em porções inteiras; sem regra, uma porção. */
    private fun serving(food: Food): Double {
        val grams = MenuShape.rules.firstOrNull { food.group in it.groups }?.minGramsIfUsed ?: return 1.0
        return ceil(grams / food.portionGrams - 1e-9).coerceAtLeast(1.0)
    }

    /**
     * O alimento inteiro, ou duas metades (em porções inteiras, com a sobra na primeira) quando
     * cada uma tem pelo menos [serving] porções.
     */
    private fun pieces(total: Double, serving: Double): List<Double> {
        val second = floor(total / 2 + 1e-9)
        return if (second >= serving) listOf(total - second, second) else listOf(total)
    }
}
