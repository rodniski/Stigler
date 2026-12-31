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

    @Test
    fun `meta so acompanhada nao acusa o dia nem segura o dia fechado`() {
        val d = Nutrients.VITAMIN_D
        // Vitamina D é acompanhada: ficar abaixo do mínimo não é "fora da meta", mesmo com todo o dado.
        assertEquals(emptyList(), DayProgress.offTargets(listOf(NutrientTotal(d.id, 3.0, 15.0, null, emptyList()))))
        // Um teto vale para qualquer meta, acompanhada ou não.
        val over = DayProgress.offTargets(listOf(NutrientTotal(d.id, 120.0, 15.0, 100.0, emptyList())))
        assertEquals(listOf(true), over.map { it.above })
        // E uma meta exigida com os mesmos números continua acusando.
        assertEquals(1, DayProgress.offTargets(listOf(NutrientTotal(Nutrients.VITAMIN_E.id, 3.0, 15.0, null, emptyList()))).size)

        val foods = listOf(food("x", PROTEIN to 50.0, d.id to 2.0)).associateBy { it.id }
        val targets = listOf(NutrientConstraint(PROTEIN, min = 40.0), NutrientConstraint(d.id, min = 15.0))
        val rays = DayProgress.rays(DayProgress.totals(mapOf("x" to 1.0), foods, targets), foods.keys, foods)
        val (protein, vitaminD) = rays
        assertFalse(protein.tracked)
        assertTrue(vitaminD.tracked)
        // O progresso aparece do mesmo jeito: 2 de 15, em andamento.
        assertEquals(RayState.IN_PROGRESS, vitaminD.state)
        assertEquals(2.0, vitaminD.amount)
        assertEquals((2.0 / 15.0).toFloat(), vitaminD.fraction)
        // Mas ela não conta como "falta", e o dia fecha sem ela.
        assertFalse(vitaminD.pending)
        assertTrue(DayProgress.full(rays))
        // Só metas acompanhadas fechadas não fazem um dia fechado.
        assertFalse(DayProgress.full(listOf(vitaminD.copy(state = RayState.CLOSED))))
        // Meta exigida em andamento segura o dia; passar de um teto também, seja de qual meta for.
        assertFalse(DayProgress.full(listOf(protein.copy(state = RayState.IN_PROGRESS), vitaminD)))
        assertTrue(protein.copy(state = RayState.IN_PROGRESS).pending)
        assertFalse(DayProgress.full(listOf(protein, vitaminD.copy(state = RayState.OVER))))
    }

    @Test
    fun `meta acompanhada sem dado continua sem dado`() {
        val d = Nutrients.VITAMIN_D
        val foods = listOf(food("x", PROTEIN to 50.0, d.id to null)).associateBy { it.id }
        val targets = listOf(NutrientConstraint(d.id, min = 15.0))
        val ray = DayProgress.rays(DayProgress.totals(mapOf("x" to 1.0), foods, targets), foods.keys, foods).single()
        assertEquals(RayState.NO_DATA, ray.state)
        assertNull(ray.amount)
        assertNull(ray.fraction)
        assertTrue(ray.incomplete)
    }
}
