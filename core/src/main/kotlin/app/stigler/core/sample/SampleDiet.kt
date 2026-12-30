package app.stigler.core.sample

import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.DietProblem
import app.stigler.core.solver.FoodOption
import app.stigler.core.solver.NutrientConstraint

/**
 * DADOS DE EXEMPLO — NÃO SÃO DADOS REAIS.
 *
 * Os alimentos, preços, porções e valores nutricionais abaixo são números redondos, inventados
 * só para exercitar o solver. Não vêm de tabela nutricional nenhuma (TACO, USDA, rótulo...) e
 * não devem ser usados para montar uma dieta de verdade. Os dados reais entram na Fase 2,
 * importados pelo usuário via JSON.
 *
 * Alguns valores são `null` de propósito, para exercitar o caminho "nutriente desconhecido".
 */
object SampleDiet {
    const val IS_EXAMPLE: Boolean = true
    const val DISCLAIMER: String =
        "Dados de exemplo: alimentos, preços e nutrientes fictícios, só para testar o solver."

    private fun food(
        id: String,
        name: String,
        cost: Double,
        maxPortions: Double,
        kcal: Double?,
        protein: Double?,
        carbs: Double?,
        fat: Double?,
        fiber: Double?,
        calcium: Double?,
        iron: Double?,
        vitaminC: Double?,
        sodium: Double?,
    ): FoodOption = FoodOption(
        id = id,
        name = name,
        costPerPortion = cost,
        nutrientsPerPortion = mapOf<NutrientId, Double?>(
            Nutrients.ENERGY.id to kcal,
            Nutrients.PROTEIN.id to protein,
            Nutrients.CARBS.id to carbs,
            Nutrients.FAT.id to fat,
            Nutrients.FIBER.id to fiber,
            Nutrients.CALCIUM.id to calcium,
            Nutrients.IRON.id to iron,
            Nutrients.VITAMIN_C.id to vitaminC,
            Nutrients.SODIUM.id to sodium,
        ),
        minPortions = 0.0,
        maxPortions = maxPortions,
        integerPortions = true,
    )

    /** 10 alimentos fictícios. Valores por porção. `null` = desconhecido. */
    val foods: List<FoodOption> = listOf(
        //    id            nome                          R$   máx  kcal   prot  carb   gord  fibra cálcio ferro vitC  sódio
        food("ex_arroz",   "Arroz (exemplo)",            0.60, 6.0, 200.0,  4.0, 44.0,  0.5,  1.0,  10.0, 0.5,  0.0,   5.0),
        food("ex_feijao",  "Feijão (exemplo)",           0.90, 4.0, 150.0,  9.0, 27.0,  1.0,  8.0,  50.0, 2.5,  0.0,  10.0),
        food("ex_frango",  "Frango (exemplo)",           3.50, 4.0, 180.0, 32.0,  0.0,  5.0,  0.0,  10.0, 1.0,  0.0,  80.0),
        food("ex_ovo",     "Ovo (exemplo)",              0.80, 6.0,  70.0,  6.0,  0.5,  5.0,  0.0,  25.0, 1.0,  0.0,  70.0),
        food("ex_leite",   "Leite (exemplo)",            1.20, 4.0, 120.0,  6.0, 10.0,  6.0,  0.0, 240.0, 0.0, null, 100.0),
        food("ex_banana",  "Banana (exemplo)",           0.50, 5.0,  90.0,  1.0, 23.0,  0.0,  2.5,   5.0, 0.5, 10.0,   0.0),
        food("ex_aveia",   "Aveia (exemplo)",            0.70, 4.0, 150.0,  5.0, 26.0,  3.0,  4.0,  20.0, 1.5,  0.0,   0.0),
        food("ex_azeite",  "Azeite (exemplo)",           1.00, 4.0, 120.0,  0.0,  0.0, 13.5,  0.0,  null, null, null,   0.0),
        food("ex_laranja", "Laranja (exemplo)",          0.80, 4.0,  60.0,  1.0, 15.0,  0.0,  3.0,  50.0, 0.0, 70.0,   0.0),
        food("ex_pao",     "Pão integral (exemplo)",     0.90, 6.0, 130.0,  5.0, 24.0,  2.0,  3.5,  40.0, 1.5,  0.0, 220.0),
    )

    /** Metas fictícias de um dia, só para o teste do solver. Não são recomendação nutricional. */
    val constraints: List<NutrientConstraint> = listOf(
        NutrientConstraint(Nutrients.ENERGY.id, min = 2000.0, max = 2300.0),
        NutrientConstraint(Nutrients.PROTEIN.id, min = 120.0),
        NutrientConstraint(Nutrients.CARBS.id, min = 200.0, max = 320.0),
        NutrientConstraint(Nutrients.FAT.id, min = 50.0, max = 85.0),
        NutrientConstraint(Nutrients.FIBER.id, min = 25.0),
        NutrientConstraint(Nutrients.CALCIUM.id, min = 800.0),
        NutrientConstraint(Nutrients.IRON.id, min = 10.0),
        NutrientConstraint(Nutrients.VITAMIN_C.id, min = 80.0),
        NutrientConstraint(Nutrients.SODIUM.id, max = 2000.0),
    )

    val problem: DietProblem = DietProblem(foods = foods, constraints = constraints)
}
