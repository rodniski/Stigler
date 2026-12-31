package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.sample.SampleData
import app.stigler.core.solver.DietProblem
import app.stigler.core.solver.DietSolution
import app.stigler.core.solver.DietSolver
import app.stigler.core.solver.FailureReason
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Test

private val PROTEIN = Nutrients.PROTEIN.id

private fun food(
    id: String,
    price: Double?,
    protein: Double?,
    meals: Set<Meal> = Meal.entries.toSet(),
    max: Double? = null,
) = Food(id, id, portionGrams = 100.0, pricePerPortion = price, nutrients = mapOf(PROTEIN to protein), meals = meals, maxPortionsPerDay = max)

class MenuGeneratorTest {

    private val generator = MenuGenerator(OjAlgoDietSolver())
    private val protein60 = listOf(NutrientConstraint(PROTEIN, min = 60.0))
    private val foods = listOf(food("barato", 1.0, 20.0), food("caro", 3.0, 20.0))

    private fun ok(request: MenuRequest): MenuResult.Ok =
        generator.generate(request).let { assertIs<MenuResult.Ok>(it, it.toString()) }

    private fun MenuResult.Ok.byFood() =
        items.groupBy { it.foodId }.mapValues { (_, list) -> list.sumOf { it.portions } }

    private fun failed(request: MenuRequest): MenuResult.Failed =
        generator.generate(request).let { assertIs<MenuResult.Failed>(it, it.toString()) }

    @Test
    fun escolheOMaisBarato() {
        val result = ok(MenuRequest(foods, protein60))
        assertEquals(mapOf("barato" to 3.0), result.byFood())
        assertEquals(3.0, result.totalCost, 1e-9)
        assertEquals(300.0, result.items.sumOf { it.grams }, 1e-9)
        assertEquals(3.0, result.items.sumOf { it.cost }, 1e-9)
    }

    @Test
    fun travado() {
        val result = ok(MenuRequest(foods, protein60, locked = mapOf("caro" to 2.0)))
        assertEquals(mapOf("barato" to 1.0, "caro" to 2.0), result.byFood())
        assertTrue(result.items.all { it.locked == (it.foodId == "caro") })
    }

    @Test
    fun banidoEEvitado() {
        assertEquals(mapOf("caro" to 3.0), ok(MenuRequest(foods, protein60, banned = setOf("barato"))).byFood())
        assertEquals(mapOf("caro" to 3.0), ok(MenuRequest(foods, protein60, avoid = setOf("barato"))).byFood())
    }

    @Test
    fun travadoVenceEvitado() {
        val result = ok(MenuRequest(foods, protein60, locked = mapOf("caro" to 3.0), avoid = setOf("caro")))
        assertEquals(mapOf("caro" to 3.0), result.byFood())
    }

    @Test
    fun pedidosInvalidos() {
        val both = failed(MenuRequest(foods, protein60, locked = mapOf("caro" to 1.0), banned = setOf("caro")))
        assertEquals(FailureReason.INVALID_PROBLEM, both.reason)

        val noPrice = failed(MenuRequest(foods + food("x", null, 1.0), protein60, locked = mapOf("x" to 1.0)))
        assertEquals(FailureReason.INVALID_PROBLEM, noPrice.reason)
        assertTrue("preço" in noPrice.message)

        failed(MenuRequest(foods, protein60, locked = mapOf("nao_existe" to 1.0)))
        failed(MenuRequest(listOf(food("a", 1.0, 10.0, max = 1.0)), protein60, locked = mapOf("a" to 2.0)))
        failed(MenuRequest(foods + foods, protein60))
    }

    @Test
    fun semPrecoFicaForaEEhListado() {
        val result = ok(MenuRequest(foods + food("de_graca", null, 100.0), protein60))
        assertEquals(listOf("de_graca"), result.skippedNoPrice)
        assertEquals(mapOf("barato" to 3.0), result.byFood())
    }

    @Test
    fun inviavelNaoAfrouxa() {
        val result = generator.generate(
            MenuRequest(listOf(food("a", 1.0, 10.0, max = 2.0), food("x", null, 99.0)), protein60),
        )
        assertEquals(listOf("x"), assertIs<MenuResult.Infeasible>(result).skippedNoPrice)
        assertIs<MenuResult.Infeasible>(generator.generate(MenuRequest(foods, protein60, banned = setOf("barato", "caro"))))
        assertIs<MenuResult.Infeasible>(generator.generate(MenuRequest(emptyList(), protein60)))
    }

    @Test
    fun toleranciaETempoSaoRepassadosAoSolver() {
        var seen: DietProblem? = null
        val spy = object : DietSolver {
            override fun solve(problem: DietProblem): DietSolution {
                seen = problem
                return DietSolution.Failed(FailureReason.TIME_LIMIT, "tempo", 1.0)
            }
        }
        val result = MenuGenerator(spy).generate(
            MenuRequest(foods, protein60, optimalityTolerance = 0.07, timeLimitMillis = 1234),
        )
        assertEquals(FailureReason.TIME_LIMIT, assertIs<MenuResult.Failed>(result).reason)
        assertEquals(0.07, seen!!.optimalityTolerance)
        assertEquals(1234L, seen.timeLimitMillis)
        MenuGenerator(spy).generate(MenuRequest(foods, protein60))
        assertEquals(0.03, seen.optimalityTolerance)
    }

    @Test
    fun divisaoEquilibraProteinaERespeitaRefeicoes() {
        val map = listOf(
            food("carne", 1.0, 30.0, setOf(Meal.ALMOCO, Meal.JANTAR)),
            food("leite", 1.0, 10.0, setOf(Meal.LANCHE)),
            food("fruta", 1.0, 0.0),
        ).associateBy { it.id }
        val portions = mapOf("carne" to 4.0, "leite" to 2.0, "fruta" to 3.0)
        val split = MealSplit.split(portions, map, Meal.LEGACY)

        assertTrue(split.all { it.meal in map.getValue(it.foodId).meals })
        assertEquals(portions, split.groupBy { it.foodId }.mapValues { (_, l) -> l.sumOf { it.portions } })
        assertTrue(split.all { it.portions == Math.rint(it.portions) })
        assertEquals(listOf(2.0, 2.0), split.filter { it.foodId == "carne" }.map { it.portions })
        // Sem proteína, a fruta é só espalhada: duas metades, e almoço e jantar pesam mais que o lanche.
        assertEquals(listOf(Meal.ALMOCO to 1.0, Meal.JANTAR to 2.0), split.filter { it.foodId == "fruta" }.map { it.meal to it.portions })
    }

    @Test
    fun divisaoNaoDependeDaOrdem() {
        val map = SampleData.foods.foods.associateBy { it.id }
        val portions = map.keys.associateWith { 3.0 }
        val reversed = portions.entries.reversed().associate { it.key to it.value }
        for (meals in listOf(Meal.LEGACY, Meal.DEFAULT, Meal.entries.toSet())) {
            assertEquals(MealSplit.split(portions, map, meals), MealSplit.split(reversed, map, meals))
        }
    }

    @Test
    fun cardapioComOsDadosDeExemplo() {
        val file = SampleData.foods
        assertTrue(file.example && file.foods.all { it.example })
        assertEquals(14, file.foods.size)
        val result = ok(MenuRequest(file.foods, file.targets))
        assertTrue(result.provenOptimal)
        assertEquals(listOf("ex_castanha"), result.skippedNoPrice)
        assertEquals(result.totalCost, result.items.sumOf { it.cost }, 1e-6)
        val byId = file.foods.associateBy { it.id }
        // Sem dizer as refeições, vale a escolha padrão (com café da manhã); o que só nomeia o
        // lanche cabe no café pela regra de MealFit.
        assertTrue(result.items.all { it.meal in Meal.DEFAULT && it.meal in MealFit.mealsOf(byId.getValue(it.foodId)) })
        assertEquals(Meal.DEFAULT, result.items.map { it.meal }.toSet())
        assertFalse(result.items.isEmpty())
        // Com as três de antes, cada alimento fica na refeição que ele mesmo nomeia.
        val legacy = ok(MenuRequest(file.foods, file.targets, meals = Meal.LEGACY))
        assertTrue(legacy.items.all { it.meal in Meal.LEGACY && it.meal in byId.getValue(it.foodId).meals })
        failed(MenuRequest(file.foods, file.targets, meals = emptySet()))
        // "Gerar de novo" com o exemplo continua viável.
        ok(MenuRequest(file.foods, file.targets, avoid = setOf("ex_frango")))
    }
}
