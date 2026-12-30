package app.stigler.core.sample

import app.stigler.core.io.FoodsFile
import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.workout.ExercisePlan
import app.stigler.core.workout.MovementGuess
import app.stigler.core.workout.Routine
import app.stigler.core.workout.WorkoutPlan

/**
 * DADOS DE EXEMPLO — NÃO SÃO DADOS REAIS.
 *
 * Alimentos, preços, valores nutricionais, metas e ficha são fictícios, em números redondos, sem
 * origem em tabela nenhuma e sem valor de recomendação. Os `null` são de propósito.
 */
object SampleData {
    private val main = setOf(Meal.ALMOCO, Meal.JANTAR)
    private val snack = setOf(Meal.LANCHE)

    private fun food(
        id: String,
        short: String,
        grams: Double,
        price: Double?,
        max: Double,
        meals: Set<Meal>,
        kcal: Double?,
        protein: Double?,
        carbs: Double?,
        fat: Double?,
        fiber: Double?,
        calcium: Double?,
        iron: Double?,
        vitaminC: Double?,
        sodium: Double?,
        zinc: Double?,
        vitaminK: Double?,
    ) = Food(
        id = id,
        name = "$short (exemplo)",
        shortName = short,
        portionGrams = grams,
        pricePerPortion = price,
        nutrients = mapOf<NutrientId, Double?>(
            Nutrients.ENERGY.id to kcal,
            Nutrients.PROTEIN.id to protein,
            Nutrients.CARBS.id to carbs,
            Nutrients.FAT.id to fat,
            Nutrients.FIBER.id to fiber,
            Nutrients.CALCIUM.id to calcium,
            Nutrients.IRON.id to iron,
            Nutrients.VITAMIN_C.id to vitaminC,
            Nutrients.SODIUM.id to sodium,
            Nutrients.ZINC.id to zinc,
            Nutrients.VITAMIN_K.id to vitaminK,
        ),
        meals = meals,
        maxPortionsPerDay = max,
        example = true,
    )

    val foods: FoodsFile = FoodsFile(
        foods = listOf(
            //    id           nome       g      R$   máx refeições kcal prot carb gord fib cálc ferro vitC sód zinco vitK
            food("ex_arroz",   "Arroz",   100.0, 0.50, 6.0, main,  150.0, 3.0, 30.0, 0.0, 1.0,  10.0, 0.5,  0.0,   0.0, 0.5,  0.0),
            food("ex_feijao",  "Feijão",  100.0, 1.00, 4.0, main,  100.0, 6.0, 15.0, 1.0, 8.0,  40.0, 2.0,  0.0,  10.0, 1.0,  null),
            food("ex_frango",  "Frango",  100.0, 3.00, 4.0, main,  150.0, 30.0, 0.0, 3.0, 0.0,  10.0, 1.0,  0.0,  80.0, 1.0,  0.0),
            food("ex_carne",   "Carne",   100.0, 4.00, 3.0, main,  200.0, 28.0, 0.0, 10.0, 0.0, 10.0, 3.0,  0.0,  60.0, 5.0,  null),
            food("ex_ovo",     "Ovo",      50.0, 0.80, 4.0, Meal.entries.toSet(), 80.0, 6.0, 0.0, 5.0, 0.0, 25.0, 1.0, 0.0, 70.0, 0.5, 0.0),
            food("ex_leite",   "Leite",   200.0, 1.20, 4.0, snack, 120.0, 6.0, 10.0, 6.0, 0.0, 250.0, 0.0, null, 100.0, 1.0, 0.0),
            food("ex_iogurte", "Iogurte", 150.0, 2.00, 3.0, snack, 100.0, 8.0, 10.0, 3.0, 0.0, 200.0, 0.0, 0.0,  70.0, null, null),
            food("ex_banana",  "Banana",  100.0, 0.50, 4.0, snack,  90.0, 1.0, 20.0, 0.0, 3.0,  5.0,  0.5, 10.0,   0.0, 0.0,  0.0),
            food("ex_aveia",   "Aveia",    40.0, 0.60, 3.0, snack, 150.0, 5.0, 25.0, 3.0, 4.0,  20.0, 2.0,  0.0,   0.0, 1.5,  0.0),
            food("ex_pao",     "Pão",      50.0, 0.90, 4.0, snack, 130.0, 5.0, 25.0, 2.0, 3.0,  40.0, 1.5,  0.0, 200.0, 0.5,  null),
            food("ex_couve",   "Couve",    50.0, 0.60, 2.0, main,   20.0, 1.0,  3.0, 0.0, 2.0, 100.0, 0.5, 40.0,  10.0, null, 200.0),
            food("ex_laranja", "Laranja", 150.0, 0.80, 3.0, Meal.entries.toSet(), 60.0, 1.0, 15.0, 0.0, 3.0, 50.0, 0.0, 60.0, 0.0, 0.0, 0.0),
            food("ex_azeite",  "Azeite",   10.0, 0.60, 4.0, main,   90.0, 0.0,  0.0, 10.0, 0.0, null, null, null,   0.0, null, 5.0),
            // Sem preço de propósito: fica fora do gerador.
            food("ex_castanha", "Castanha", 20.0, null, 2.0, snack, 130.0, 3.0, 5.0, 12.0, 2.0, 30.0, 0.5,  0.0,   0.0, 1.0,  null),
        ),
        targets = listOf(
            NutrientConstraint(Nutrients.ENERGY.id, min = 1800.0, max = 2400.0),
            NutrientConstraint(Nutrients.PROTEIN.id, min = 120.0),
            NutrientConstraint(Nutrients.FIBER.id, min = 25.0),
            NutrientConstraint(Nutrients.CALCIUM.id, min = 800.0),
            NutrientConstraint(Nutrients.IRON.id, min = 10.0),
            NutrientConstraint(Nutrients.VITAMIN_C.id, min = 80.0),
            NutrientConstraint(Nutrients.VITAMIN_K.id, min = 100.0),
            NutrientConstraint(Nutrients.SODIUM.id, max = 2300.0),
        ),
        example = true,
    )

    private fun exercise(id: String, name: String, sets: Int, min: Int, max: Int, timed: Boolean = false) =
        ExercisePlan(
            id = id,
            name = name,
            sets = sets,
            repMin = min,
            repMax = max,
            timed = timed,
            rirMin = if (timed) null else 1,
            rirMax = if (timed) null else 2,
            restSeconds = 90,
            movement = MovementGuess.fromName(name),
        )

    val routine: Routine = Routine(
        name = "Ficha de exemplo",
        workouts = listOf(
            WorkoutPlan(
                "A", "Treino A", 1,
                listOf(
                    exercise("agachamento", "Agachamento com halteres", 3, 8, 12),
                    exercise("supino", "Supino com halteres", 3, 8, 12),
                    exercise("prancha", "Prancha", 3, 20, 40, timed = true),
                ),
            ),
            WorkoutPlan(
                "B", "Treino B", 3,
                listOf(
                    exercise("terra_romeno", "Levantamento terra romeno", 3, 8, 12),
                    exercise("remada", "Remada curvada", 3, 8, 12),
                    exercise("rosca", "Rosca direta", 2, 10, 15),
                ),
            ),
            WorkoutPlan(
                "C", "Treino C", 5,
                listOf(
                    exercise("desenvolvimento", "Desenvolvimento com halteres", 3, 8, 12),
                    exercise("puxada", "Puxada na frente", 3, 8, 12),
                    exercise("triceps", "Tríceps na polia", 2, 10, 15),
                ),
            ),
        ),
        loadStepKg = 2.0,
        example = true,
    )
}
