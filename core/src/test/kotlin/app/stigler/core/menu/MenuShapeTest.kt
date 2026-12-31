package app.stigler.core.menu

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.Goal
import app.stigler.core.profile.MenuStyle
import app.stigler.core.profile.Profile
import app.stigler.core.profile.ProfileFilter
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.profile.Sex
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MenuShapeTest {
    private val today = LocalDate.of(2026, 1, 15)

    @Test
    fun `limite de grupo vira meta e as gramas contam no grupo`() {
        val foods = FoodBase.load()
        val (shaped, targets) = MenuShape.apply(foods, listOf(NutrientConstraint(Nutrients.ENERGY.id, 1900.0, 2100.0)))
        val id = MenuShape.idOf(FoodGroup.LEGUMINOSAS)
        val bean = shaped.first { it.group == FoodGroup.LEGUMINOSAS }
        assertEquals(bean.portionGrams, bean.nutrients[id])
        assertEquals(300.0, targets.first { it.nutrient == id }.max)
        assertEquals(FoodGroup.LEGUMINOSAS, MenuShape.groupOf(id))
        assertNull(MenuShape.groupOf(Nutrients.ENERGY.id))
    }

    @Test
    fun `grupo sem alimento disponivel nao cria limite`() {
        val foods = FoodBase.load().filter { it.group != FoodGroup.FRUTAS }
        val (_, targets) = MenuShape.apply(foods, emptyList())
        assertTrue(targets.none { it.nutrient == MenuShape.idOf(FoodGroup.FRUTAS) })
    }

    /** Os perfis abaixo são fictícios, só para o teste. */
    private fun check(profile: Profile) {
        val plan = TargetCalculator.calculate(profile, today)
        val foods = ProfileFilter.allowed(FoodBase.load(), profile)
        // O gerador só recebe o que tem de cumprir, como no app: o mínimo das metas acompanhadas fica de fora.
        val (shaped, targets) = MenuShape.apply(foods, ReferenceIntakes.solverTargets(plan.targets), profile.menuStyle)
        val structure = MenuShape.structure(shaped)
        val outcome = MenuGenerator(OjAlgoDietSolver()).generateShaped(
            MenuRequest(shaped, targets, timeLimitMillis = 20_000, minPortionsIfUsed = structure.minPortionsIfUsed, countLimits = structure.countLimits),
        )
        val result = outcome.result
        assertTrue(outcome.structured, "a estrutura de prato não fechou para $profile")
        assertTrue(result is MenuResult.Ok, "sem cardápio para $profile: $result")
        val meats = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.PEIXES)
        val meatFoods = result.items.map { it.foodId }.toSet().filter { id -> foods.first { it.id == id }.group in meats }
        assertTrue(meatFoods.size <= 2, "carnes demais: $meatFoods")
        result.items.groupBy { it.foodId }.forEach { (id, v) ->
            val food = foods.first { it.id == id }
            if (food.group in meats) assertTrue(v.sumOf { it.grams } >= 100.0 - 1e-6, "pouca carne: ${food.name}")
        }
        val byId = foods.associateBy { it.id }
        val grams = result.items.groupBy { byId.getValue(it.foodId).group }.mapValues { (_, v) -> v.sumOf { it.grams } }
        val beanCap = MenuShape.limitsFor(foods, profile.menuStyle).first { it.group == FoodGroup.LEGUMINOSAS }.maxGrams!!
        assertTrue((grams[FoodGroup.LEGUMINOSAS] ?: 0.0) <= beanCap + 1e-6, "leguminosas demais: $grams")
        if (FoodGroup.VERDURAS in grams.keys || foods.any { it.group == FoodGroup.VERDURAS }) {
            assertTrue((grams[FoodGroup.VERDURAS] ?: 0.0) >= 200.0 - 1e-6, "verdura de menos: $grams")
        }
        val meatGrams = grams.filterKeys { it in MenuShape.meatCuts }.values.sum()
        if (profile.menuStyle == MenuStyle.MORE_MEAT && foods.any { it.group in MenuShape.meatCuts }) {
            assertTrue(meatGrams >= MenuStyle.MORE_MEAT_MIN_GRAMS - 1e-6, "carne de menos no estilo mais carne: $grams")
        }
        if (profile.menuStyle == MenuStyle.LOW_CARB) {
            val carbs = result.nutrients.first { it.nutrient == Nutrients.CARBS.id }
            val cap = plan.targets.first { it.nutrient == Nutrients.CARBS.id }.max
            assertTrue(cap != null && carbs.knownAmount <= cap + 1e-6, "carboidrato acima do teto: ${carbs.knownAmount} de $cap")
            val energy = plan.targets.first { it.nutrient == Nutrients.ENERGY.id }
            assertTrue(cap!! * 4.0 <= 0.27 * energy.max!!, "o teto de carboidrato passou de 26% da energia")
        }
    }

    /** Os estilos mudam a forma do cardápio e continuam fechando todas as metas. */
    @Test
    fun `estilos mais carne e pouco carboidrato fecham com a base embarcada`() {
        for (style in listOf(MenuStyle.MORE_MEAT, MenuStyle.LOW_CARB)) {
            check(Profile(82.0, 178.0, LocalDate.of(1992, 5, 1), Sex.MALE, Goal.LOSE_FAT, 3, menuStyle = style))
            check(Profile(60.0, 165.0, LocalDate.of(1996, 5, 1), Sex.FEMALE, Goal.MAINTAIN, 2, menuStyle = style))
            check(Profile(95.0, 185.0, LocalDate.of(1985, 5, 1), Sex.MALE, Goal.GAIN_MUSCLE, 5, menuStyle = style))
            check(Profile(menuStyle = style))
        }
    }

    /** Quem não come carne e marca "mais carne" recebe o cardápio sem carne, não um erro. */
    @Test
    fun `mais carne sem carne disponivel vale como equilibrado`() {
        val meat = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES)
        val foods = ProfileFilter.allowed(FoodBase.load(), Profile(avoidedGroups = meat))
        assertTrue(MenuShape.setLimitsFor(foods, MenuStyle.MORE_MEAT).isEmpty())
        assertEquals(MenuShape.withoutMeat, MenuShape.limitsFor(foods, MenuStyle.MORE_MEAT))
        check(Profile(70.0, 172.0, LocalDate.of(1990, 5, 1), Sex.FEMALE, Goal.MAINTAIN, 3, avoidedGroups = meat, menuStyle = MenuStyle.MORE_MEAT))
    }

    @Test
    fun `metas calculadas fecham com a base embarcada`() {
        check(Profile(82.0, 178.0, LocalDate.of(1992, 5, 1), Sex.MALE, Goal.LOSE_FAT, 3))
        check(Profile(60.0, 165.0, LocalDate.of(1996, 5, 1), Sex.FEMALE, Goal.MAINTAIN, 2))
        check(Profile(95.0, 185.0, LocalDate.of(1985, 5, 1), Sex.MALE, Goal.GAIN_MUSCLE, 5))
        check(Profile())
    }

    /**
     * Caso conhecido que não fecha: 2 g/kg de proteína num déficit, sem carne. O app tem de dizer
     * qual limite travou, e não afrouxar a meta por conta própria.
     */
    @Test
    fun `vegetariano em deficit nao fecha e o diagnostico aponta proteina ou energia`() {
        val meat = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES)
        val profile = Profile(70.0, 172.0, LocalDate.of(1990, 5, 1), Sex.FEMALE, Goal.LOSE_FAT, 3, avoidedGroups = meat)
        val plan = TargetCalculator.calculate(profile, today)
        val (shaped, targets) = MenuShape.apply(ProfileFilter.allowed(FoodBase.load(), profile), ReferenceIntakes.solverTargets(plan.targets))
        val request = MenuRequest(shaped, targets)
        assertTrue(MenuGenerator(OjAlgoDietSolver()).generate(request) is MenuResult.Infeasible)
        val diagnosis = InfeasibilityDiagnosis.diagnose(request, OjAlgoDietSolver())
        assertTrue(diagnosis.blocking.any { it.nutrient == Nutrients.PROTEIN.id || it.nutrient == Nutrients.ENERGY.id }, diagnosis.summary)
    }

    @Test
    fun `metas calculadas fecham para vegetariano e sem leite`() {
        val meat = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES)
        check(Profile(70.0, 172.0, LocalDate.of(1990, 5, 1), Sex.FEMALE, Goal.MAINTAIN, 3, avoidedGroups = meat))
        check(Profile(82.0, 178.0, LocalDate.of(1992, 5, 1), Sex.MALE, Goal.MAINTAIN, 3, allergens = setOf(app.stigler.core.model.Allergen.LEITE, app.stigler.core.model.Allergen.LACTOSE)))
    }
}
