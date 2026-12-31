package app.stigler.core.menu

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.Allergen
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.profile.Goal
import app.stigler.core.profile.MenuStyle
import app.stigler.core.profile.Profile
import app.stigler.core.profile.ProfileFilter
import app.stigler.core.profile.Sex
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Comida de cada refeição: o que conta, quanto se pede e o que acontece quando não fecha. */
class MealShapeTest {
    private val energy = Nutrients.ENERGY.id
    private val main = setOf(Meal.ALMOCO, Meal.JANTAR)
    private val snack = setOf(Meal.LANCHE)
    private val old = Meal.LEGACY
    private val all = Meal.entries.toSet()

    private fun food(
        id: String,
        price: Double?,
        kcal: Double?,
        meals: Set<Meal>,
        group: FoodGroup?,
        max: Double? = null,
    ) = Food(id, id, portionGrams = 50.0, pricePerPortion = price, nutrients = mapOf(energy to kcal), meals = meals, maxPortionsPerDay = max, group = group)

    // Alimentos fictícios, só para a conta: 100 kcal por porção, o arroz é o mais barato.
    private val rice = food("arroz", 0.10, 100.0, main, FoodGroup.CEREAIS)
    private val bread = food("pao", 0.50, 100.0, snack, FoodGroup.CEREAIS)
    private val fruit = food("fruta", 0.60, 100.0, old, FoodGroup.FRUTAS)
    private val peanut = food("amendoim", 0.20, 100.0, snack, FoodGroup.OLEAGINOSAS)
    private val margarine = food("margarina", 0.05, 100.0, snack, FoodGroup.OLEOS)
    private val tuna = food("atum", 0.90, 100.0, old, FoodGroup.PEIXES)
    private val mystery = food("sem_energia", 0.01, null, snack, FoodGroup.CEREAIS)
    private val foods = listOf(rice, bread, fruit, peanut, margarine, tuna, mystery)

    private val day = listOf(NutrientConstraint(energy, min = 2000.0, max = 2100.0))
    private val generator = MenuGenerator(OjAlgoDietSolver())

    private fun min(applied: MealShape.Applied, id: app.stigler.core.model.NutrientId) = applied.targets.firstOrNull { it.nutrient == id }?.min

    @Test
    fun quantoSePedeEmCadaEscolha() {
        assertEquals(0.15, MealShape.BREAKFAST_ENERGY_SHARE)
        assertEquals(0.08, MealShape.SNACK_ENERGY_SHARE)
        assertEquals(0.0, MealShape.share(Meal.ALMOCO))
        assertEquals(0.0, MealShape.share(Meal.JANTAR))

        // Café, almoço, lanche da tarde e jantar: 15% no café e 23% nas duas leves juntas.
        // O atum faz o prato de proteína: a exigência dele vem primeiro, porque vale mais.
        val default = MealShape.apply(foods, day, Meal.DEFAULT)
        assertEquals(listOf(MealShape.PROTEIN_DISH, MealShape.BREAKFAST, MealShape.LIGHT), default.targets.map { it.nutrient })
        assertEquals(300.0, min(default, MealShape.BREAKFAST))
        assertEquals(460.0, min(default, MealShape.LIGHT))
        assertTrue(default.targets.all { it.max == null })

        // As seis: 15% + 3 × 8% = 39%.
        val six = MealShape.apply(foods, day, all)
        assertEquals(300.0, min(six, MealShape.BREAKFAST))
        assertEquals(780.0, min(six, MealShape.LIGHT))

        // As três de antes não têm café: só o lanche pede a parte dele.
        val legacy = MealShape.apply(foods, day, Meal.LEGACY)
        assertEquals(listOf(MealShape.PROTEIN_DISH, MealShape.LIGHT), legacy.targets.map { it.nutrient })
        assertEquals(160.0, min(legacy, MealShape.LIGHT))

        // Só o café entre as leves: uma exigência só, a do café.
        val breakfastOnly = MealShape.apply(foods, day, setOf(Meal.CAFE, Meal.ALMOCO, Meal.JANTAR))
        assertEquals(listOf(MealShape.PROTEIN_DISH, MealShape.BREAKFAST), breakfastOnly.targets.map { it.nutrient })

        // Só almoço e jantar: nada de café nem de lanche. Sem prato de proteína na lista, nada muda.
        assertEquals(listOf(MealShape.PROTEIN_DISH), MealShape.apply(foods, day, main).targets.map { it.nutrient })
        val plain = MealShape.apply(foods - tuna, day, main)
        assertTrue(plain.targets.isEmpty())
        assertEquals(foods - tuna, plain.foods)

        // Sem meta de energia não há do que tirar a parte; só com máximo, vale o máximo.
        assertTrue(MealShape.apply(foods - tuna, emptyList(), all).targets.isEmpty())
        assertEquals(150.0, min(MealShape.apply(foods, listOf(NutrientConstraint(energy, max = 1000.0)), Meal.DEFAULT), MealShape.BREAKFAST))
    }

    @Test
    fun oQueContaComoComidaDaRefeicao() {
        val shaped = MealShape.apply(foods, day, Meal.DEFAULT).foods.associateBy { it.id }
        fun breakfast(id: String) = shaped.getValue(id).nutrients[MealShape.BREAKFAST]
        fun light(id: String) = shaped.getValue(id).nutrients[MealShape.LIGHT]

        // Pão e fruta contam no café e nos lanches, com as calorias que têm.
        assertEquals(100.0, breakfast("pao"))
        assertEquals(100.0, light("pao"))
        assertEquals(100.0, breakfast("fruta"))
        // Amendoim é lanche, mas no café só acompanha.
        assertNull(breakfast("amendoim"))
        assertEquals(100.0, light("amendoim"))
        // Margarina acompanha: não conta em nenhuma.
        assertNull(breakfast("margarina"))
        assertNull(light("margarina"))
        // Atum em lata é lanche, não café. Arroz é só de almoço e jantar.
        assertNull(breakfast("atum"))
        assertEquals(100.0, light("atum"))
        assertNull(breakfast("arroz"))
        assertNull(light("arroz"))
        // Energia desconhecida não vira zero nem valor inventado: o alimento só não conta.
        val unknown = shaped.getValue("sem_energia")
        assertFalse(MealShape.BREAKFAST in unknown.nutrients)
        assertFalse(MealShape.LIGHT in unknown.nutrients)
        assertNull(unknown.nutrients[energy])
        // Nenhum nutriente de verdade foi mexido.
        for (food in foods) assertEquals(food.nutrients, shaped.getValue(food.id).nutrients - MealShape.BREAKFAST - MealShape.LIGHT - MealShape.PROTEIN_DISH)

        // Ceia: fruta cabe, ovo e atum não. O que conta acompanha as refeições escolhidas.
        val supper = setOf(Meal.ALMOCO, Meal.JANTAR, Meal.CEIA)
        assertTrue(MealShape.counts(fruit, supper))
        assertFalse(MealShape.counts(tuna, supper))
        assertTrue(MealShape.counts(tuna, Meal.LEGACY))
        assertFalse(MealShape.counts(rice, all))
        assertTrue(MealShape.countsForBreakfast(bread))
        assertFalse(MealShape.countsForBreakfast(peanut))
        assertFalse(MealShape.countsForBreakfast(margarine))
    }

    private fun request(applied: MealShape.Applied, meals: Set<Meal>, targets: List<NutrientConstraint> = day) =
        MenuRequest(applied.foods, targets, meals = meals, mealTargets = applied.targets)

    private fun MenuResult.Ok.kcal(meal: Meal, byId: Map<String, Food>) =
        items.filter { it.meal == meal }.sumOf { it.portions * (byId.getValue(it.foodId).nutrients[energy] ?: 0.0) }

    @Test
    fun oDiaPassaATerComidaDeCafeEDeLanche() {
        val known = foods - mystery
        val byId = known.associateBy { it.id }
        // Sem a regra, o dia mais barato é margarina e arroz: nada que faça um café da manhã.
        val before = assertIs<MenuResult.Ok>(generator.generate(MenuRequest(known, day, meals = Meal.DEFAULT)))
        assertTrue(before.items.none { it.foodId in setOf("pao", "fruta") }, before.items.toString())

        val applied = MealShape.apply(known, day, Meal.DEFAULT)
        val outcome = generator.generateShaped(request(applied, Meal.DEFAULT))
        val after = assertIs<MenuResult.Ok>(outcome.result)
        assertTrue(outcome.droppedMealTargets.isEmpty())
        // 300 kcal de comida de café (pão ou fruta) e 460 kcal de comida de lanche no dia.
        val portions = after.items.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }
        val breakfastFood = (portions["pao"] ?: 0.0) + (portions["fruta"] ?: 0.0)
        assertTrue(breakfastFood * 100.0 >= 300.0 - 1e-6, portions.toString())
        val lightFood = breakfastFood + (portions["amendoim"] ?: 0.0) + (portions["atum"] ?: 0.0)
        assertTrue(lightFood * 100.0 >= 460.0 - 1e-6, portions.toString())
        // E a divisão serve essa comida no café e no lanche, não no almoço.
        assertTrue(after.kcal(Meal.CAFE, byId) >= 300.0 - 1e-6, after.items.toString())
        assertTrue(after.kcal(Meal.LANCHE, byId) >= 160.0 - 1e-6, after.items.toString())
        assertTrue(after.items.filter { it.foodId == "pao" }.all { !it.meal.main })
        // As metas de verdade continuam valendo, e o custo sobe porque a comida mudou.
        val total = after.nutrients.first { it.nutrient == energy }.knownAmount
        assertTrue(total in 2000.0 - 1e-6..2100.0 + 1e-6, "energia $total")
        assertTrue(after.totalCost > before.totalCost)
        // Os totais das exigências vêm no fim, depois das metas do pedido.
        assertEquals(listOf(energy, MealShape.PROTEIN_DISH, MealShape.BREAKFAST, MealShape.LIGHT), after.nutrients.map { it.nutrient })
    }

    @Test
    fun seNaoFechaSaiSoAExigenciaQueTrava() {
        // Sem pão nem fruta não existe comida de café: sai a do café, fica a dos lanches.
        val noBreakfast = listOf(rice, peanut, margarine, tuna)
        val applied = MealShape.apply(noBreakfast, day, Meal.DEFAULT)
        assertIs<MenuResult.Infeasible>(generator.generate(request(applied, Meal.DEFAULT)))
        val outcome = generator.generateShaped(request(applied, Meal.DEFAULT))
        val result = assertIs<MenuResult.Ok>(outcome.result)
        assertEquals(listOf(MealShape.BREAKFAST), outcome.droppedMealTargets)
        val light = result.items.filter { it.foodId in setOf("amendoim", "atum") }.sumOf { it.portions } * 100.0
        assertTrue(light >= 460.0 - 1e-6, result.items.toString())

        // Só arroz: saem as duas, e o dia fecha com as metas de verdade.
        val onlyRice = MealShape.apply(listOf(rice), day, Meal.DEFAULT)
        val bare = generator.generateShaped(request(onlyRice, Meal.DEFAULT))
        assertIs<MenuResult.Ok>(bare.result)
        assertEquals(listOf(MealShape.BREAKFAST, MealShape.LIGHT), bare.droppedMealTargets)

        // Meta de verdade impossível: continua sem solução. Nada é afrouxado.
        val impossible = listOf(NutrientConstraint(energy, min = 2000.0, max = 2100.0), NutrientConstraint(Nutrients.PROTEIN.id, min = 50.0))
        val stuck = generator.generateShaped(request(MealShape.apply(foods, impossible, Meal.DEFAULT), Meal.DEFAULT, impossible))
        assertIs<MenuResult.Infeasible>(stuck.result)
        assertTrue(stuck.droppedMealTargets.isEmpty())
    }

    @Test
    fun aEstruturaDePratoValeMaisQueAComidaDaRefeicao() {
        // O pão só entra com 10 porções, e o teto dele é 5: com a estrutura de prato não há pão.
        val known = listOf(rice, bread.copy(maxPortionsPerDay = 5.0), peanut, tuna)
        val applied = MealShape.apply(known, day, Meal.DEFAULT)
        val structured = request(applied, Meal.DEFAULT).copy(minPortionsIfUsed = mapOf("pao" to 10.0))
        val outcome = generator.generateShaped(structured)
        val result = assertIs<MenuResult.Ok>(outcome.result)
        // Fica o prato com estrutura, sem a exigência do café; a dos lanches continua.
        assertTrue(outcome.structured)
        assertEquals(listOf(MealShape.BREAKFAST), outcome.droppedMealTargets)
        assertTrue(result.items.none { it.foodId == "pao" })
        // Sem a estrutura no pedido, o café fecha com 3 porções de pão e nada sai.
        val free = generator.generateShaped(request(applied, Meal.DEFAULT))
        assertTrue(free.droppedMealTargets.isEmpty())
        assertTrue(assertIs<MenuResult.Ok>(free.result).items.any { it.foodId == "pao" })
    }

    @Test
    fun evitarAlimentosValeMenosQueAComidaDaRefeicao() {
        val known = listOf(rice, bread, peanut)
        val applied = MealShape.apply(known, day, Meal.DEFAULT)
        // Evitando o pão não há comida de café: o gerador tenta de novo sem evitar e fica com o pão.
        val outcome = generator.generateVaried(request(applied, Meal.DEFAULT), avoid = setOf("pao"))
        val result = assertIs<MenuResult.Ok>(outcome.result)
        assertTrue(outcome.droppedMealTargets.isEmpty())
        assertTrue(result.items.any { it.foodId == "pao" })
        // Evitando o que não faz falta, o dia varia como antes.
        val varied = generator.generateVaried(request(applied, Meal.DEFAULT), avoid = setOf("amendoim"))
        assertTrue(assertIs<MenuResult.Ok>(varied.result).items.none { it.foodId == "amendoim" })
        // Quando a exigência não fecha de jeito nenhum, evitar continua valendo.
        val noBreakfast = MealShape.apply(listOf(rice, peanut, tuna), day, Meal.DEFAULT)
        val kept = generator.generateVaried(request(noBreakfast, Meal.DEFAULT), avoid = setOf("amendoim"))
        assertEquals(listOf(MealShape.BREAKFAST), kept.droppedMealTargets)
        assertTrue(assertIs<MenuResult.Ok>(kept.result).items.none { it.foodId == "amendoim" })
        // Evitar o atum tiraria o prato de proteína, que fecha sem evitar: o atum volta.
        val back = generator.generateVaried(request(noBreakfast, Meal.DEFAULT), avoid = setOf("atum"))
        assertEquals(listOf(MealShape.BREAKFAST), back.droppedMealTargets)
        assertTrue(assertIs<MenuResult.Ok>(back.result).items.any { it.foodId == "atum" })
    }

    @Test
    fun diagnosticoDizARefeicaoEmPortugues() {
        assertEquals("café da manhã com comida de café", MealShape.label(MealShape.BREAKFAST, Meal.DEFAULT))
        assertEquals("café da manhã e lanche da tarde com comida de lanche", MealShape.label(MealShape.LIGHT, Meal.DEFAULT))
        assertEquals("lanche da tarde com comida de lanche", MealShape.label(MealShape.LIGHT, Meal.LEGACY))
        assertEquals(
            "café da manhã, lanche da manhã, lanche da tarde e ceia com comida de lanche",
            MealShape.label(MealShape.LIGHT, all),
        )
        assertNull(MealShape.label(energy, all))
        assertEquals(
            "Em 2 dias não deu para fechar café da manhã com comida de café sem furar as metas: o cardápio saiu sem essa regra.",
            MealShape.droppedNote(MealShape.BREAKFAST, Meal.DEFAULT, 2),
        )
        assertTrue(MealShape.droppedNote(MealShape.LIGHT, Meal.LEGACY, 1)!!.startsWith("Em 1 dia não deu para fechar lanche da tarde"))
        assertNull(MealShape.droppedNote(energy, all, 1))
        assertEquals("almoço e jantar com carne, peixe, miúdos ou ovo", MealShape.label(MealShape.PROTEIN_DISH, Meal.DEFAULT))
        assertEquals("jantar com feijão, lentilha ou outra leguminosa", MealShape.label(MealShape.LEGUME_DISH, setOf(Meal.CAFE, Meal.JANTAR)))
        assertEquals("g", MealShape.unit(MealShape.PROTEIN_DISH))
        assertEquals("g", MealShape.unit(MealShape.LEGUME_DISH))
        assertEquals("kcal", MealShape.unit(MealShape.BREAKFAST))

        // Pedido sem preferência: a exigência do café vale como meta, trava, e o diagnóstico a nomeia.
        val noBreakfast = MealShape.apply(listOf(rice, peanut, margarine, tuna), day, Meal.DEFAULT)
        val diagnosis = InfeasibilityDiagnosis.diagnose(request(noBreakfast, Meal.DEFAULT), OjAlgoDietSolver())
        assertEquals(listOf(MealShape.BREAKFAST to Side.MIN), diagnosis.blocking.map { it.nutrient to it.side })
        assertEquals(
            "Não dá para fechar café da manhã com comida de café (pelo menos 300 kcal) com as outras metas e os alimentos disponíveis.",
            diagnosis.summary,
        )
    }

    // ------------------------------------------------------------------ prato de proteína

    private val chicken = food("frango", 2.00, 100.0, main, FoodGroup.AVES)
    private val egg = food("ovo", 0.90, 100.0, old, FoodGroup.OVOS)
    private val ham = food("presunto", 0.30, 100.0, snack, FoodGroup.CARNE_SUINA)
    private val beans = food("feijao", 0.20, 100.0, main, FoodGroup.LEGUMINOSAS)
    private val lentils = food("lentilha", 0.30, 100.0, main, FoodGroup.LEGUMINOSAS)

    @Test
    fun pratoDeProteinaQuantoEOQueConta() {
        assertEquals(100.0, MenuShape.PROTEIN_DISH_GRAMS_PER_MAIN_MEAL)
        val plate = listOf(rice, beans, chicken, egg, ham, tuna, bread)
        val applied = MealShape.apply(plate, day, Meal.DEFAULT)
        // 100 g por almoço e por jantar: 200 g no dia.
        assertEquals(200.0, min(applied, MealShape.PROTEIN_DISH))
        assertNull(min(applied, MealShape.LEGUME_DISH))
        val shaped = applied.foods.associateBy { it.id }
        fun grams(id: String) = shaped.getValue(id).nutrients[MealShape.PROTEIN_DISH]
        // Contam as gramas prontas de carne, peixe e ovo que cabem no almoço ou no jantar.
        assertEquals(50.0, grams("frango"))
        assertEquals(50.0, grams("ovo"))
        assertEquals(50.0, grams("atum"))
        // Presunto é só de lanche: não faz o prato. Com carne na lista, feijão também não conta.
        assertNull(grams("presunto"))
        assertNull(grams("feijao"))
        assertNull(grams("arroz"))

        // Uma refeição principal só: 100 g. Nenhuma: sem exigência de prato.
        assertEquals(100.0, min(MealShape.apply(plate, day, setOf(Meal.CAFE, Meal.JANTAR)), MealShape.PROTEIN_DISH))
        assertNull(min(MealShape.apply(plate, day, setOf(Meal.CAFE, Meal.LANCHE)), MealShape.PROTEIN_DISH))
        // Não depende da meta de energia.
        assertEquals(listOf(MealShape.PROTEIN_DISH), MealShape.apply(plate, emptyList(), Meal.DEFAULT).targets.map { it.nutrient })

        // Quem não come carne, peixe nem ovo tem o feijão no centro do prato.
        val vegan = MealShape.apply(listOf(rice, beans, lentils, bread, ham), day, Meal.DEFAULT)
        assertEquals(200.0, min(vegan, MealShape.LEGUME_DISH))
        assertNull(min(vegan, MealShape.PROTEIN_DISH))
        assertEquals(50.0, vegan.foods.first { it.id == "feijao" }.nutrients[MealShape.LEGUME_DISH])
        // Carne sem preço não entra no cardápio: não é com ela que o prato conta.
        val unpriced = MealShape.apply(listOf(rice, beans, chicken.copy(pricePerPortion = null)), day, Meal.DEFAULT)
        assertEquals(200.0, min(unpriced, MealShape.LEGUME_DISH))
        // Sem carne, ovo nem feijão não há o que pedir.
        assertTrue(MealShape.apply(listOf(rice, bread), day, main).targets.isEmpty())

        // E aí cabem dois tipos de leguminosa no dia, um para cada refeição; com ovo ou carne, um só.
        assertEquals(2, MenuShape.structure(listOf(rice, beans, lentils)).countLimits.first { "feijao" in it.foodIds }.max)
        assertEquals(1, MenuShape.structure(listOf(rice, beans, lentils, egg)).countLimits.first { "feijao" in it.foodIds }.max)

        assertEquals(MenuShape.proteinDish, MealShape.dishGroups(plate))
        assertEquals(setOf(FoodGroup.LEGUMINOSAS), MealShape.dishGroups(listOf(rice, beans, ham)))
        assertTrue(MealShape.dishGroups(listOf(rice, bread)).isEmpty())
    }

    @Test
    fun almocoEJantarGanhamPratoDeProteina() {
        val plate = listOf(rice, beans, chicken, egg)
        val byId = plate.associateBy { it.id }
        // Sem a regra o dia mais barato é só arroz: almoço e jantar sem nada no centro do prato.
        val before = assertIs<MenuResult.Ok>(generator.generate(MenuRequest(plate, day, meals = main)))
        assertTrue(before.items.none { it.foodId in setOf("frango", "ovo") }, before.items.toString())

        val applied = MealShape.apply(plate, day, main)
        val outcome = generator.generateShaped(request(applied, main))
        val after = assertIs<MenuResult.Ok>(outcome.result)
        assertTrue(outcome.droppedMealTargets.isEmpty())
        fun dish(meal: Meal) = after.items.filter { it.meal == meal && it.foodId in setOf("frango", "ovo") }.sumOf { it.grams }
        assertTrue(dish(Meal.ALMOCO) + dish(Meal.JANTAR) >= 200.0 - 1e-6, after.items.toString())
        // A divisão dá a cada um a sua parte.
        assertTrue(dish(Meal.ALMOCO) >= 100.0 - 1e-6, after.items.toString())
        assertTrue(dish(Meal.JANTAR) >= 100.0 - 1e-6, after.items.toString())
        assertTrue(after.kcal(Meal.ALMOCO, byId) > 0.0 && after.kcal(Meal.JANTAR, byId) > 0.0)

        // Ovo com teto de 100 g por dia e mais nada: a exigência não fecha, sai, e o dia fecha sem ela.
        val capped = listOf(rice, egg.copy(maxPortionsPerDay = 2.0))
        val dropped = generator.generateShaped(request(MealShape.apply(capped, day, main), main))
        assertIs<MenuResult.Ok>(dropped.result)
        assertEquals(listOf(MealShape.PROTEIN_DISH), dropped.droppedMealTargets)
        // No diagnóstico de um pedido sem preferência, ela aparece com nome e gramas.
        val diagnosis = InfeasibilityDiagnosis.diagnose(request(MealShape.apply(capped, day, main), main), OjAlgoDietSolver())
        assertEquals(
            "Não dá para fechar almoço e jantar com carne, peixe, miúdos ou ovo (pelo menos 200 g) com as outras metas e os alimentos disponíveis.",
            diagnosis.summary,
        )
        assertEquals(
            "Em 3 dias não deu para fechar almoço e jantar com carne, peixe, miúdos ou ovo sem furar as metas: o cardápio saiu sem essa regra.",
            MealShape.droppedNote(MealShape.PROTEIN_DISH, main, 3),
        )
    }

    @Test
    fun ordemDeAbrirMaoDasExigencias() {
        val targets = listOf(MealShape.PROTEIN_DISH, MealShape.BREAKFAST, MealShape.LIGHT).map { NutrientConstraint(it, min = 1.0) }
        val order = generator.droppable(targets).map { set -> set.map { it.nutrient } }
        val (p, b, l) = Triple(MealShape.PROTEIN_DISH, MealShape.BREAKFAST, MealShape.LIGHT)
        // Uma por vez, da que vale menos para a que vale mais; depois duas; por fim todas.
        assertEquals(listOf(listOf(l), listOf(b), listOf(p), listOf(b, l), listOf(p, l), listOf(p, b), listOf(p, b, l)), order)
        assertEquals(listOf(listOf(b)), generator.droppable(targets.subList(1, 2)).map { set -> set.map { it.nutrient } })
        assertTrue(generator.droppable(emptyList()).isEmpty())
    }

    /** Perfis fictícios, só para o teste, com a base embarcada. */
    @Test
    fun comABaseDeVerdadeCafeELanchesViramRefeicao() {
        val today = LocalDate.of(2026, 5, 1)
        val base = Profile(80.0, 175.0, LocalDate.of(1990, 5, 1), Sex.MALE, Goal.MAINTAIN, 3)
        val meat = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES)
        val profiles = listOf(
            base,
            base.copy(allergens = setOf(Allergen.LACTOSE), menuStyle = MenuStyle.MORE_MEAT, goal = Goal.LOSE_FAT, meals = all),
            base.copy(avoidedGroups = meat),
            base.copy(avoidedGroups = meat + FoodGroup.OVOS),
            base.copy(menuStyle = MenuStyle.LOW_CARB, meals = all),
            Profile(),
        )
        for (profile in profiles) {
            val plan = TargetCalculator.calculate(profile, today)
            val (grouped, targets) = MenuShape.apply(ProfileFilter.allowed(FoodBase.load(), profile), ReferenceIntakes.solverTargets(plan.targets), profile.menuStyle)
            val applied = MealShape.apply(grouped, targets, profile.meals)
            val structure = MenuShape.structure(applied.foods)
            val outcome = generator.generateShaped(
                MenuRequest(
                    applied.foods, targets, timeLimitMillis = 20_000,
                    minPortionsIfUsed = structure.minPortionsIfUsed, countLimits = structure.countLimits,
                    meals = profile.meals, mealTargets = applied.targets,
                ),
            )
            val result = assertIs<MenuResult.Ok>(outcome.result, "sem cardápio para $profile")
            assertTrue(outcome.droppedMealTargets.isEmpty(), "a comida das refeições não fechou para $profile")
            val byId = applied.foods.associateBy { it.id }
            val portions = result.items.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }
            // O dia tem a comida pedida...
            for (target in applied.targets) {
                val got = portions.entries.sumOf { (id, n) -> n * (byId.getValue(id).nutrients[target.nutrient] ?: 0.0) }
                assertTrue(got >= target.min!! - 1e-6, "${target.nutrient.value}: $got de ${target.min} para $profile")
            }
            // ...e a divisão a serve: toda refeição leve escolhida recebe comida, e o café fica
            // perto da parte dele (pelo menos dois terços dos 15%).
            val energyMin = targets.first { it.nutrient == energy }.min!!
            for (meal in profile.meals.filter { !it.main }) {
                assertTrue(result.items.any { it.meal == meal }, "${meal.label} vazio para $profile: ${result.items}")
            }
            val breakfast = result.kcal(Meal.CAFE, byId)
            assertTrue(breakfast >= energyMin * 0.10, "café com $breakfast kcal de $energyMin para $profile: ${result.items.filter { it.meal == Meal.CAFE }}")
            // Almoço e jantar têm cada um o seu prato de proteína (feijão, para quem não come carne nem ovo).
            val dish = MealShape.dishGroups(applied.foods.filter { it.pricePerPortion != null })
            for (meal in listOf(Meal.ALMOCO, Meal.JANTAR)) {
                val grams = result.items.filter { it.meal == meal && MealShape.isDish(byId.getValue(it.foodId), dish) }.sumOf { it.grams }
                assertTrue(grams >= 50.0, "${meal.label} com $grams g de prato de proteína para $profile: ${result.items.filter { it.meal == meal }}")
            }
            // Almoço e jantar continuam levando a maior parte.
            val mains = result.kcal(Meal.ALMOCO, byId) + result.kcal(Meal.JANTAR, byId)
            val lights = profile.meals.filter { !it.main }.sumOf { result.kcal(it, byId) }
            assertTrue(mains >= lights * 0.5, "almoço e jantar com $mains kcal, leves com $lights, para $profile")
        }
    }
}
