package app.stigler.core.today

import app.stigler.core.menu.DayProgress
import app.stigler.core.menu.Ray
import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.recipe.RecipeBuilder
import app.stigler.core.recipe.RecipeItem
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.workout.Routine
import app.stigler.core.workout.TodayWorkout
import app.stigler.core.xp.XpRules
import java.time.LocalDate

/** Um alimento do cardápio de hoje. */
data class TodayItem(
    val meal: Meal,
    val foodId: String,
    val portions: Double,
    val grams: Double,
    val eaten: Boolean,
)

/** Um treino concluído. */
data class FinishedWorkout(val date: LocalDate, val workoutId: String)

data class MealFood(val name: String, val grams: Int)

sealed interface NextMeal {
    data object NoMenu : NextMeal

    data object AllLogged : NextMeal

    /**
     * [foods]: até três alimentos ainda não comidos; [more]: quantos ficaram de fora. [dish]: o
     * nome do prato da refeição inteira (comida ou não), na versão curta, que cabe no widget;
     * `null` quando não há receita, e aí vale a lista de alimentos.
     */
    data class Pending(val meal: Meal, val foods: List<MealFood>, val more: Int, val dish: String? = null) : NextMeal
}

/**
 * Proteína comida hoje.
 *
 * @property amount `null` = sem dado. Nunca zero no lugar de desconhecido.
 * @property min meta mínima do dia; `null` = sem meta.
 * @property fraction de 0 a 1; `null` quando falta o dado ou a meta.
 * @property incomplete algum alimento comido não tem o dado: [amount] é só um piso.
 */
data class ProteinToday(val amount: Double?, val min: Double?, val fraction: Float?, val incomplete: Boolean)

data class WorkoutToday(val name: String, val done: Boolean)

/** O resumo de hoje que aparece fora do app. */
sealed interface TodaySummary {
    /** O onboarding ainda não terminou. */
    data object NotReady : TodaySummary

    /**
     * [workout] `null` = descanso. [rays] são os raios do dia como o início do app mostra: um por
     * meta, na ordem das metas, e vazio quando não há cardápio.
     */
    data class Ready(
        val next: NextMeal,
        val protein: ProteinToday,
        val workout: WorkoutToday?,
        val streakWeeks: Int,
        val rays: List<Ray> = emptyList(),
    ) : TodaySummary {
        /** Sol inteiro, pela mesma regra do início do app. */
        val full: Boolean get() = DayProgress.full(rays)
    }

    companion object {
        private const val MAX_FOODS = 3

        /**
         * [menu] é o cardápio de [date]; [finished] são os treinos concluídos (os de fora da semana
         * de [date] são ignorados); [closedWeeks] são as segundas-feiras das semanas fechadas.
         */
        fun of(
            date: LocalDate,
            onboarded: Boolean,
            menu: List<TodayItem>,
            foods: Map<String, Food>,
            targets: List<NutrientConstraint>,
            routine: Routine?,
            finished: List<FinishedWorkout>,
            closedWeeks: Set<LocalDate>,
        ): TodaySummary {
            if (!onboarded) return NotReady
            return Ready(
                next = nextMeal(menu, foods),
                protein = protein(menu, foods, targets),
                workout = routine?.let { workout(it, date, finished) },
                streakWeeks = XpRules.weeklyStreak(closedWeeks, date),
                rays = rays(menu, foods, targets),
            )
        }

        private fun eaten(menu: List<TodayItem>): Map<String, Double> =
            menu.filter { it.eaten }.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }

        private fun rays(menu: List<TodayItem>, foods: Map<String, Food>, targets: List<NutrientConstraint>): List<Ray> {
            if (menu.isEmpty() || targets.isEmpty()) return emptyList()
            return DayProgress.rays(DayProgress.totals(eaten(menu), foods, targets), menu.map { it.foodId }.toSet(), foods)
        }

        private fun nextMeal(menu: List<TodayItem>, foods: Map<String, Food>): NextMeal {
            if (menu.isEmpty()) return NextMeal.NoMenu
            val meal = DayProgress.nextMeal(menu.filter { !it.eaten }.map { it.meal }) ?: return NextMeal.AllLogged
            val all = menu.filter { it.meal == meal }
            val pending = all.filter { !it.eaten }
            val recipe = RecipeBuilder.build(
                meal,
                all.map { item -> foods[item.foodId]?.let { RecipeItem.of(it, item.grams) } ?: RecipeItem(item.foodId, item.foodId, item.grams) },
            )
            return NextMeal.Pending(
                meal = meal,
                foods = pending.take(MAX_FOODS).map { MealFood(foods[it.foodId]?.shortName ?: it.foodId, it.grams.toInt()) },
                more = (pending.size - MAX_FOODS).coerceAtLeast(0),
                dish = recipe?.shortTitle,
            )
        }

        private fun protein(menu: List<TodayItem>, foods: Map<String, Food>, targets: List<NutrientConstraint>): ProteinToday {
            val id = Nutrients.PROTEIN.id
            val target = targets.firstOrNull { it.nutrient == id } ?: NutrientConstraint(id)
            val eaten = eaten(menu)
            val ray = DayProgress.rays(DayProgress.totals(eaten, foods, listOf(target)), menu.map { it.foodId }.toSet(), foods).single()
            // Comeu, mas nada do que comeu tem o dado: a soma vazia não é "zero grama".
            val onlyUnknown = eaten.isNotEmpty() && eaten.keys.none { foods[it]?.nutrients?.get(id) != null }
            val amount = if (onlyUnknown) null else ray.amount
            val min = target.min?.takeIf { it > 0.0 }
            return ProteinToday(
                amount = amount,
                min = min,
                fraction = if (amount == null || min == null) null else ray.fraction,
                incomplete = ray.incomplete,
            )
        }

        private fun workout(routine: Routine, date: LocalDate, finished: List<FinishedWorkout>): WorkoutToday? {
            val monday = XpRules.mondayOf(date)
            val week = finished.filter { it.date >= monday && it.date <= monday.plusDays(6) }
            val doneToday = week.filter { it.date == date }.map { it.workoutId }.toSet()
            val doneThisWeek = week.map { it.workoutId }.toSet()
            // Ficha sem dia fixo não tem "marcado para hoje": vale o mesmo que o app oferece.
            val plan = if (routine.workouts.all { it.weekday == null }) {
                TodayWorkout.suggested(routine, date, doneToday, doneThisWeek)
            } else {
                TodayWorkout.scheduled(routine, date, doneToday, doneThisWeek)
            }
            return plan?.let { WorkoutToday(it.name, it.id in doneToday) }
        }
    }
}
