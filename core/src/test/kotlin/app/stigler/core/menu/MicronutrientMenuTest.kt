package app.stigler.core.menu

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.Food
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.Goal
import app.stigler.core.profile.Profile
import app.stigler.core.profile.ProfileFilter
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.profile.Sex
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Vitaminas e minerais com o solver de verdade e a base embarcada: os tetos seguram os alimentos
 * muito concentrados, e o que a fonte não informa nunca conta como zero nem como valor.
 */
class MicronutrientMenuTest {

    private val base = FoodBase.load().associateBy { it.id }
    private val generator = MenuGenerator(OjAlgoDietSolver())

    /** O alimento da base sem o teto de porções dele, para o teste exercitar só o teto do nutriente. */
    private fun uncapped(id: String): Food = base.getValue(id).copy(maxPortionsPerDay = null)

    private fun MenuResult.Ok.total(nutrient: app.stigler.core.model.Nutrient) = nutrients.single { it.nutrient == nutrient.id }

    @Test
    fun `teto de retinol segura o figado`() {
        val liver = uncapped("figado_bovino_na_frigideira")
        val rice = uncapped("arroz_branco_cozido")
        val perPortion = assertNotNull(liver.nutrients[Nutrients.RETINOL.id])
        val ceiling = assertNotNull(ReferenceIntakes.find(Nutrients.RETINOL.id)?.ceilingFor(34))
        // Duas porções de fígado já passam do teto: é esse o caso que a meta existe para segurar.
        assertTrue(perPortion * 2 > ceiling, "retinol por porção: $perPortion")
        val targets = listOf(
            NutrientConstraint(Nutrients.ENERGY.id, min = 300.0),
            // Tanta B12 só sai de quase três porções de fígado (o arroz não tem nenhuma).
            NutrientConstraint(Nutrients.VITAMIN_B12.id, min = 60.0),
            NutrientConstraint(Nutrients.RETINOL.id, max = ceiling),
        )
        val free = assertIs<MenuResult.Ok>(generator.generate(MenuRequest(listOf(liver, rice), targets.dropLast(1))))
        assertTrue(free.items.filter { it.foodId == liver.id }.sumOf { it.portions } >= 2.0, "sem o teto: ${free.items}")

        // Com o teto, não existe cardápio: a B12 pedida só sai de fígado acima do limite de retinol.
        val capped = MenuRequest(listOf(liver, rice), targets)
        assertIs<MenuResult.Infeasible>(generator.generate(capped))
        val diagnosis = InfeasibilityDiagnosis.diagnose(capped, OjAlgoDietSolver())
        assertTrue(diagnosis.blocking.any { it.nutrient == Nutrients.RETINOL.id && it.side == Side.MAX }, diagnosis.summary)

        // Uma porção travada cabe; duas, não.
        val one = assertIs<MenuResult.Ok>(generator.generate(MenuRequest(listOf(liver, rice), listOf(targets[0], targets[2]), locked = mapOf(liver.id to 1.0))))
        assertTrue(one.total(Nutrients.RETINOL).knownAmount <= ceiling)
        assertIs<MenuResult.Infeasible>(generator.generate(MenuRequest(listOf(liver, rice), listOf(targets[0], targets[2]), locked = mapOf(liver.id to 2.0))))
    }

    @Test
    fun `teto de selenio segura a castanha do para`() {
        val nut = uncapped("castanha_do_para")
        val rice = uncapped("arroz_branco_cozido")
        val perPortion = assertNotNull(nut.nutrients[Nutrients.SELENIUM.id])
        val reference = assertNotNull(ReferenceIntakes.find(Nutrients.SELENIUM.id))
        val ceiling = assertNotNull(reference.ceilingFor(34))
        val selenium = NutrientConstraint(Nutrients.SELENIUM.id, min = reference.minimumFor(Sex.MALE, 34), max = ceiling)
        val energy = NutrientConstraint(Nutrients.ENERGY.id, min = 300.0)

        // Uma castanha (5 g) já cobre o mínimo, e o cardápio não passa do teto.
        val ok = assertIs<MenuResult.Ok>(generator.generate(MenuRequest(listOf(nut, rice), listOf(energy, selenium))))
        val total = ok.total(Nutrients.SELENIUM)
        assertTrue(total.knownAmount >= 55.0 && total.knownAmount <= ceiling, "selênio: ${total.knownAmount}")

        // Um punhado travado passa do teto: o gerador recusa e o diagnóstico aponta o máximo de selênio.
        val portions = Math.ceil(ceiling / perPortion) + 1
        val handful = MenuRequest(listOf(nut, rice), listOf(energy, selenium), locked = mapOf(nut.id to portions))
        assertIs<MenuResult.Infeasible>(generator.generate(handful))
        // E o teto de porções da base já deixa a castanha longe do limite.
        val capped = base.getValue("castanha_do_para")
        assertTrue(assertNotNull(capped.maxPortionsPerDay) * perPortion <= ceiling)
    }

    @Test
    fun `nutriente que a fonte nao informa nao ajuda a fechar o minimo`() {
        // A TACO não traz folato: o valor é desconhecido, não zero e não "tem bastante".
        val cassava = uncapped("taco_mandioca")
        assertTrue(Nutrients.FOLATE.id in cassava.nutrients)
        assertNull(cassava.nutrients[Nutrients.FOLATE.id])
        val folate = NutrientConstraint(Nutrients.FOLATE.id, min = 400.0)
        val energy = NutrientConstraint(Nutrients.ENERGY.id, min = 300.0)

        // Só com mandioca, por mais que se coma, o folato pedido não fecha.
        assertIs<MenuResult.Infeasible>(generator.generate(MenuRequest(listOf(cassava), listOf(energy, folate))))

        // Com feijão (USDA, com folato), fecha só com o folato conhecido, e a mandioca que entrar
        // aparece como alimento sem o dado: o total é um piso.
        val beans = uncapped("feijao_carioca_cozido")
        val request = MenuRequest(listOf(cassava, beans), listOf(energy, folate), locked = mapOf(cassava.id to 2.0))
        val ok = assertIs<MenuResult.Ok>(generator.generate(request))
        val total = ok.total(Nutrients.FOLATE)
        val fromBeans = ok.items.filter { it.foodId == beans.id }.sumOf { it.portions } * beans.nutrients.getValue(Nutrients.FOLATE.id)!!
        assertEquals(fromBeans, total.knownAmount, 1e-6)
        assertTrue(total.knownAmount >= 400.0 - 1e-6)
        assertEquals(listOf(cassava.id), total.foodsWithUnknownValue)

        // No progresso do dia é a mesma regra: comer só mandioca não põe o folato em zero, põe "sem dado".
        val ray = DayProgress.rays(
            DayProgress.totals(mapOf(cassava.id to 3.0), mapOf(cassava.id to cassava), listOf(folate)),
            setOf(cassava.id),
            mapOf(cassava.id to cassava),
        ).single()
        assertEquals(RayState.NO_DATA, ray.state)
        assertNull(ray.amount)
        assertNull(ray.fraction)
    }

    @Test
    fun `cardapio do perfil cumpre todo minimo exigido e todo teto`() {
        // Perfil fictício. O cardápio sai das metas do perfil, como no app.
        val profile = Profile(82.0, 178.0, LocalDate.of(1992, 5, 1), Sex.MALE, Goal.MAINTAIN, 3)
        val plan = TargetCalculator.calculate(profile, LocalDate.of(2026, 12, 30))
        val foods = ProfileFilter.allowed(FoodBase.load(), profile)
        val (shaped, targets) = MenuShape.apply(foods, ReferenceIntakes.solverTargets(plan.targets), profile.menuStyle)
        val ok = assertIs<MenuResult.Ok>(generator.generate(MenuRequest(shaped, targets, timeLimitMillis = 30_000)))
        val eaten = ok.items.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }
        val byId = foods.associateBy { it.id }
        // Conferência por fora do solver, com TODAS as metas da tela (inclusive as acompanhadas).
        val totals = DayProgress.totals(eaten, byId, plan.targets)
        for (total in totals) {
            val name = Nutrients.find(total.nutrient)!!.name
            val max = total.max
            val min = total.min
            if (max != null) assertTrue(total.knownAmount <= max * 1.001, "$name passou do teto: ${total.knownAmount} > $max")
            if (min != null && !ReferenceIntakes.isTracked(total.nutrient)) {
                // O mínimo exigido fecha só com valores conhecidos: desconhecido não entra na soma.
                assertTrue(total.knownAmount >= min * 0.999, "$name abaixo do mínimo: ${total.knownAmount} < $min")
            }
        }
        // Um cardápio recém-gerado nunca é acusado de fora das metas, mesmo sem cumprir as acompanhadas.
        assertEquals(emptyList(), DayProgress.offTargets(totals))
    }
}
