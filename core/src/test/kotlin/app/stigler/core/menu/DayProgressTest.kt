package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.NutrientTotal
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

private val PROTEIN = Nutrients.PROTEIN.id
private val IRON = Nutrients.IRON.id
private val SODIUM = Nutrients.SODIUM.id

private fun food(id: String, vararg values: Pair<NutrientId, Double?>) =
    Food(id, id, portionGrams = 100.0, pricePerPortion = 1.0, nutrients = mapOf(*values))

class DayProgressTest {

    private val foods = listOf(
        food("a", PROTEIN to 10.0, IRON to null, SODIUM to 100.0),
        food("b", PROTEIN to null, SODIUM to 500.0),
    ).associateBy { it.id }

    private val targets = listOf(
        NutrientConstraint(PROTEIN, min = 40.0),
        NutrientConstraint(IRON, min = 10.0),
        NutrientConstraint(SODIUM, max = 1000.0),
    )

    private fun rays(portions: Map<String, Double>) =
        DayProgress.rays(DayProgress.totals(portions, foods, targets), foods.keys, foods)

    @Test
    fun desconhecidoNaoViraZeroEMarcaIncompleto() {
        val totals = DayProgress.totals(mapOf("a" to 2.0, "b" to 1.0), foods, targets)
        assertEquals(20.0, totals[0].knownAmount)
        assertEquals(listOf("b"), totals[0].foodsWithUnknownValue)
        assertEquals(listOf("a", "b"), totals[1].foodsWithUnknownValue)
        assertTrue(totals[2].isComplete)
    }

    @Test
    fun semDadoNenhumEhNoData() {
        val iron = rays(mapOf("a" to 1.0))[1]
        assertEquals(RayState.NO_DATA, iron.state)
        assertNull(iron.amount)
        assertNull(iron.fraction)
        assertTrue(iron.incomplete)
    }

    @Test
    fun estados() {
        val (protein, _, sodium) = rays(mapOf("a" to 1.0))
        assertEquals(RayState.IN_PROGRESS, protein.state)
        assertEquals(0.25f, protein.fraction)
        assertFalse(protein.incomplete)
        assertEquals(RayState.CLOSED, sodium.state)
        assertEquals(1f, sodium.fraction)

        val (full, _, over) = rays(mapOf("a" to 5.0, "b" to 2.0))
        assertEquals(RayState.CLOSED, full.state)
        assertEquals(1f, full.fraction)
        assertTrue(full.incomplete)
        assertEquals(RayState.OVER, over.state)
    }

    @Test
    fun idForaDaListaContaComoDesconhecido() {
        val total = DayProgress.totals(mapOf("sumiu" to 1.0), foods, targets).first()
        assertEquals(listOf("sumiu"), total.foodsWithUnknownValue)
    }

    @Test
    fun `dia fora das metas acusa teto passado e minimo nao cumprido`() {
        fun total(n: app.stigler.core.model.Nutrient, amount: Double, min: Double?, max: Double?, unknown: List<String> = emptyList()) =
            NutrientTotal(n.id, amount, min, max, unknown)
        val off = DayProgress.offTargets(
            listOf(
                total(Nutrients.CARBS, 225.0, 50.0, 126.0),
                total(Nutrients.PROTEIN, 120.0, 164.0, 226.0),
                // Dentro da folga de 2%: não acusa.
                total(Nutrients.ENERGY, 2050.0, 1848.0, 2042.0),
                // Abaixo do mínimo, mas com alimento sem dado: desconhecido não é zero, não acusa.
                total(Nutrients.FIBER, 10.0, 27.0, null, unknown = listOf("x")),
                // Acima do teto mesmo com dado faltando: a soma conhecida já passou.
                total(Nutrients.FAT, 150.0, 43.0, 108.0, unknown = listOf("x")),
            ),
        )
        assertEquals(listOf(Nutrients.CARBS.id to true, Nutrients.PROTEIN.id to false, Nutrients.FAT.id to true), off.map { it.nutrient.id to it.above })
        assertEquals(126.0, off.first().limit)
    }

    @Test
    fun proximaRefeicaoSegueAOrdemDoDia() {
        val day = listOf(Meal.CAFE, Meal.LANCHE_MANHA, Meal.ALMOCO, Meal.LANCHE, Meal.JANTAR, Meal.CEIA)
        assertEquals(day, Meal.entries.toList())
        for (i in day.indices) assertEquals(day[i], DayProgress.nextMeal(day.drop(i).reversed()))
        assertEquals(Meal.LANCHE, DayProgress.nextMeal(listOf(Meal.CEIA, Meal.LANCHE, Meal.JANTAR)))
        assertNull(DayProgress.nextMeal(emptyList()))
    }
}
