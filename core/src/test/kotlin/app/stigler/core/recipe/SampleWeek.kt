package app.stigler.core.recipe

import app.stigler.core.foods.FoodBase
import app.stigler.core.menu.MealShape
import app.stigler.core.menu.MenuGenerator
import app.stigler.core.menu.MenuItem
import app.stigler.core.menu.MenuRequest
import app.stigler.core.menu.MenuResult
import app.stigler.core.menu.MenuShape
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.profile.Profile
import app.stigler.core.profile.ProfileFilter
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.solver.OjAlgoDietSolver
import java.time.LocalDate

/**
 * Semana de exemplo para os testes de receita: o mesmo caminho que o app usa para gerar o
 * cardápio (metas do perfil, filtro, comida de cada refeição, estrutura de prato e o rodízio de um dia para o outro), com
 * a base embarcada. Os perfis usados nos testes são fictícios.
 */
internal object SampleWeek {
    private val staples = setOf(FoodGroup.CEREAIS, FoodGroup.TUBERCULOS, FoodGroup.LEGUMINOSAS)

    /** Os dias que fecharam, em ordem. Dia sem solução fica de fora. */
    fun generate(profile: Profile, days: Int = 7, today: LocalDate = LocalDate.of(2026, 1, 5)): List<List<MenuItem>> {
        val plan = TargetCalculator.calculate(profile, today)
        val allowed = ProfileFilter.allowed(FoodBase.load(), profile)
        val (grouped, targets) = MenuShape.apply(allowed, ReferenceIntakes.solverTargets(plan.targets), profile.menuStyle)
        val shaped = MealShape.apply(grouped, targets, profile.meals)
        val foods = shaped.foods
        val structure = MenuShape.structure(foods)
        val groups = foods.associate { it.id to it.group }
        val generator = MenuGenerator(OjAlgoDietSolver())
        val out = ArrayList<List<MenuItem>>()
        var avoid = emptySet<String>()
        repeat(days) {
            val request = MenuRequest(
                foods = foods,
                targets = targets,
                timeLimitMillis = 20_000,
                minPortionsIfUsed = structure.minPortionsIfUsed,
                countLimits = structure.countLimits,
                meals = profile.meals,
                mealTargets = shaped.targets,
            )
            val result = generator.generateVaried(request, avoid).result
            if (result is MenuResult.Ok) {
                out += result.items
                val byFood = result.items.groupBy { it.foodId }
                val priciest = byFood.mapValues { (_, v) -> v.sumOf { it.cost } }.entries.sortedByDescending { it.value }.take(2).map { it.key }
                val base = byFood.filterKeys { groups[it] in staples }.mapValues { (_, v) -> v.sumOf { it.grams } }
                    .entries.sortedByDescending { it.value }.take(2).map { it.key }
                avoid = (priciest + base).toSet()
            } else {
                avoid = emptySet()
            }
        }
        return out
    }

    val foods: Map<String, Food> by lazy { FoodBase.load().associateBy { it.id } }
}
