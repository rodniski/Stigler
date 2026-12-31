package app.stigler.core.today

import app.stigler.core.foods.FoodBase
import app.stigler.core.menu.RayState
import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.workout.Routine
import app.stigler.core.workout.WorkoutPlan
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class TodaySummaryTest {

    private val monday = LocalDate.of(2026, 12, 28)
    private val protein = Nutrients.PROTEIN.id

    private fun food(id: String, value: Double?) =
        Food(id, id, portionGrams = 100.0, pricePerPortion = 1.0, nutrients = mapOf(protein to value))

    private val foods = listOf(food("a", 10.0), food("b", 20.0), food("c", 5.0), food("d", 5.0), food("x", null)).associateBy { it.id }
    private val targets = listOf(NutrientConstraint(protein, min = 40.0))
    private val routine = Routine(
        "Ficha",
        listOf(WorkoutPlan("a", "Treino A", weekday = 1, exercises = emptyList()), WorkoutPlan("b", "Treino B", weekday = 3, exercises = emptyList())),
    )

    private fun item(food: String, meal: Meal = Meal.ALMOCO, eaten: Boolean = false) = TodayItem(meal, food, 1.0, 100.0, eaten)

    private fun summary(
        menu: List<TodayItem> = emptyList(),
        date: LocalDate = monday,
        routine: Routine? = this.routine,
        finished: List<FinishedWorkout> = emptyList(),
    ) = TodaySummary.of(date, true, menu, foods, targets, routine, finished, emptySet()) as TodaySummary.Ready

    @Test
    fun `sem onboarding não mostra nada do dia`() {
        assertEquals(TodaySummary.NotReady, TodaySummary.of(monday, false, emptyList(), foods, targets, routine, emptyList(), emptySet()))
    }

    @Test
    fun `próxima refeição é a primeira com algo por comer, com até três alimentos`() {
        val menu = listOf(item("a", eaten = true)) + listOf("a", "b", "c", "d").map { item(it, Meal.LANCHE) } + item("a", Meal.JANTAR)
        val next = summary(menu).next as NextMeal.Pending
        assertEquals(Meal.LANCHE, next.meal)
        assertEquals(listOf("a", "b", "c"), next.foods.map { it.name })
        assertEquals(1, next.more)
    }

    @Test
    fun `próxima refeição traz o nome do prato, o da refeição inteira`() {
        val base = FoodBase.load().associateBy { it.id }
        fun line(id: String, grams: Double, eaten: Boolean = false) = TodayItem(Meal.ALMOCO, id, grams / base.getValue(id).portionGrams, grams, eaten)
        val menu = listOf(line("peito_de_frango_grelhado", 150.0), line("arroz_branco_cozido", 150.0, eaten = true), line("feijao_carioca_cozido", 100.0))
        val next = TodaySummary.of(monday, true, menu, base, targets, routine, emptyList(), emptySet()).let { it as TodaySummary.Ready }.next as NextMeal.Pending
        assertEquals("Frango grelhado com arroz e feijão", next.dish)
        // A lista continua só com o que falta comer.
        assertEquals(listOf("Peito de frango", "Feijão-carioca"), next.foods.map { it.name })
    }

    @Test
    fun `dia registrado e dia sem cardápio`() {
        assertEquals(NextMeal.AllLogged, summary(listOf(item("a", eaten = true))).next)
        assertEquals(NextMeal.NoMenu, summary().next)
    }

    @Test
    fun `proteína conta só o comido`() {
        val p = summary(listOf(item("a", eaten = true), item("b", Meal.JANTAR))).protein
        assertEquals(10.0, p.amount)
        assertEquals(40.0, p.min)
        assertEquals(0.25f, p.fraction)
    }

    @Test
    fun `proteína desconhecida é sem dado, nunca zero`() {
        assertNull(summary(listOf(item("x"))).protein.amount)
        assertNull(summary(listOf(item("x", eaten = true), item("a", Meal.JANTAR))).protein.amount)
        assertNull(summary().protein.amount)
        val partial = summary(listOf(item("a", eaten = true), item("x", eaten = true))).protein
        assertEquals(10.0, partial.amount)
        assertEquals(true, partial.incomplete)
    }

    @Test
    fun `raios do dia são os do início do app, e sem cardápio não há raio`() {
        assertEquals(emptyList(), summary().rays)
        val fiber = Nutrients.FIBER.id
        val foods = listOf(
            Food("a", "a", portionGrams = 100.0, pricePerPortion = 1.0, nutrients = mapOf(protein to 10.0)),
            Food("b", "b", portionGrams = 100.0, pricePerPortion = 1.0, nutrients = mapOf(protein to 30.0)),
        ).associateBy { it.id }
        val targets = listOf(NutrientConstraint(protein, min = 40.0), NutrientConstraint(fiber, min = 25.0))
        fun of(menu: List<TodayItem>) = TodaySummary.of(monday, true, menu, foods, targets, null, emptyList(), emptySet()) as TodaySummary.Ready

        val half = of(listOf(item("a", eaten = true), item("b", Meal.JANTAR)))
        assertEquals(listOf(protein, fiber), half.rays.map { it.nutrient.id })
        assertEquals(listOf(RayState.IN_PROGRESS, RayState.NO_DATA), half.rays.map { it.state })
        assertEquals(0.25f, half.rays[0].fraction)
        // Sem dado não vira zero nem trava o sol: o raio fica de fora da conta.
        assertNull(half.rays[1].fraction)
        assertEquals(false, half.full)

        val all = of(listOf(item("a", eaten = true), item("b", Meal.JANTAR, eaten = true)))
        assertEquals(RayState.CLOSED, all.rays[0].state)
        assertEquals(true, all.full)
    }

    @Test
    fun `treino do dia, feito ou por fazer, e descanso`() {
        assertEquals(WorkoutToday("Treino A", done = false), summary().workout)
        assertEquals(WorkoutToday("Treino A", done = true), summary(finished = listOf(FinishedWorkout(monday, "a"))).workout)
        assertNull(summary(date = monday.plusDays(1)).workout)
        assertNull(summary(routine = null).workout)
    }
}
