package app.stigler.core.profile

import app.stigler.core.model.Nutrient
import app.stigler.core.model.NutrientFamily
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

// Perfis fictícios, só para os testes. Nenhum é de pessoa real.
class ReferenceIntakesTest {

    private val today = LocalDate.of(2026, 12, 30)

    private fun plan(sex: Sex?, age: Int?): TargetPlan =
        TargetCalculator.calculate(Profile(70.0, 170.0, age?.let { today.minusYears(it.toLong()).minusDays(40) }, sex, Goal.MAINTAIN, 3), today)

    private fun TargetPlan.of(nutrient: Nutrient): NutrientConstraint = targets.single { it.nutrient == nutrient.id }

    private fun assertTarget(plan: TargetPlan, nutrient: Nutrient, min: Double?, max: Double?) =
        assertEquals(NutrientConstraint(nutrient.id, min, max), plan.of(nutrient), nutrient.name)

    @Test
    fun `metas novas do homem adulto`() {
        val p = plan(Sex.MALE, 34)
        assertTarget(p, Nutrients.VITAMIN_A, 900.0, null)
        assertTarget(p, Nutrients.RETINOL, null, 3000.0)
        assertTarget(p, Nutrients.THIAMIN, 1.2, null)
        assertTarget(p, Nutrients.RIBOFLAVIN, 1.3, null)
        assertTarget(p, Nutrients.NIACIN, 16.0, null)
        assertTarget(p, Nutrients.VITAMIN_B6, 1.3, null)
        assertTarget(p, Nutrients.FOLATE, 400.0, null)
        assertTarget(p, Nutrients.VITAMIN_B12, 2.4, null)
        assertTarget(p, Nutrients.VITAMIN_D, 15.0, null)
        assertTarget(p, Nutrients.VITAMIN_E, 15.0, null)
        assertTarget(p, Nutrients.MAGNESIUM, 420.0, null)
        assertTarget(p, Nutrients.PHOSPHORUS, 700.0, 4000.0)
        assertTarget(p, Nutrients.POTASSIUM, 3400.0, null)
        assertTarget(p, Nutrients.COPPER, 0.9, 10.0)
        assertTarget(p, Nutrients.MANGANESE, 2.3, 11.0)
        assertTarget(p, Nutrients.SELENIUM, 55.0, 400.0)
    }

    @Test
    fun `metas novas da mulher adulta`() {
        val p = plan(Sex.FEMALE, 25)
        assertTarget(p, Nutrients.VITAMIN_A, 700.0, null)
        assertTarget(p, Nutrients.RETINOL, null, 3000.0)
        assertTarget(p, Nutrients.THIAMIN, 1.1, null)
        assertTarget(p, Nutrients.RIBOFLAVIN, 1.1, null)
        assertTarget(p, Nutrients.NIACIN, 14.0, null)
        assertTarget(p, Nutrients.VITAMIN_B6, 1.3, null)
        assertTarget(p, Nutrients.FOLATE, 400.0, null)
        assertTarget(p, Nutrients.VITAMIN_B12, 2.4, null)
        assertTarget(p, Nutrients.VITAMIN_D, 15.0, null)
        assertTarget(p, Nutrients.VITAMIN_E, 15.0, null)
        assertTarget(p, Nutrients.MAGNESIUM, 310.0, null)
        assertTarget(p, Nutrients.PHOSPHORUS, 700.0, 4000.0)
        assertTarget(p, Nutrients.POTASSIUM, 2600.0, null)
        assertTarget(p, Nutrients.COPPER, 0.9, 10.0)
        assertTarget(p, Nutrients.MANGANESE, 1.8, 11.0)
        assertTarget(p, Nutrients.SELENIUM, 55.0, 400.0)
    }

    @Test
    fun `faixas de idade`() {
        // Vitamina B6 sobe a partir dos 51.
        assertEquals(1.3, plan(Sex.MALE, 50).of(Nutrients.VITAMIN_B6).min)
        assertEquals(1.7, plan(Sex.MALE, 51).of(Nutrients.VITAMIN_B6).min)
        assertEquals(1.5, plan(Sex.FEMALE, 51).of(Nutrients.VITAMIN_B6).min)
        // Magnésio: 19 a 30 e de 31 em diante.
        assertEquals(400.0, plan(Sex.MALE, 30).of(Nutrients.MAGNESIUM).min)
        assertEquals(420.0, plan(Sex.MALE, 31).of(Nutrients.MAGNESIUM).min)
        assertEquals(310.0, plan(Sex.FEMALE, 30).of(Nutrients.MAGNESIUM).min)
        assertEquals(320.0, plan(Sex.FEMALE, 31).of(Nutrients.MAGNESIUM).min)
        // Vitamina D sobe a partir dos 71, e o teto de fósforo desce.
        assertEquals(15.0, plan(Sex.FEMALE, 70).of(Nutrients.VITAMIN_D).min)
        assertEquals(20.0, plan(Sex.FEMALE, 71).of(Nutrients.VITAMIN_D).min)
        assertEquals(4000.0, plan(Sex.MALE, 70).of(Nutrients.PHOSPHORUS).max)
        assertEquals(3000.0, plan(Sex.MALE, 71).of(Nutrients.PHOSPHORUS).max)
    }

    @Test
    fun `sem sexo vale o maior minimo e sem idade vale a faixa de 19 a 50`() {
        val noSex = plan(null, 34)
        assertEquals(900.0, noSex.of(Nutrients.VITAMIN_A).min)
        assertEquals(3400.0, noSex.of(Nutrients.POTASSIUM).min)
        assertEquals(2.3, noSex.of(Nutrients.MANGANESE).min)
        assertEquals(420.0, noSex.of(Nutrients.MAGNESIUM).min)

        val noAge = plan(Sex.FEMALE, null)
        // Magnésio tem duas faixas até os 50: vale a maior. A de 51 em diante da B6 não entra.
        assertEquals(320.0, noAge.of(Nutrients.MAGNESIUM).min)
        assertEquals(1.3, noAge.of(Nutrients.VITAMIN_B6).min)
        assertEquals(15.0, noAge.of(Nutrients.VITAMIN_D).min)
        // Teto: o menor de todas as faixas.
        assertEquals(3000.0, noAge.of(Nutrients.PHOSPHORUS).max)

        val nothing = plan(null, null)
        assertEquals(420.0, nothing.of(Nutrients.MAGNESIUM).min)
        assertEquals(16.0, nothing.of(Nutrients.NIACIN).min)
    }

    @Test
    fun `menor de idade entra na primeira faixa de adulto`() {
        val teen = plan(Sex.MALE, 16)
        assertEquals(plan(Sex.MALE, 19).of(Nutrients.MAGNESIUM), teen.of(Nutrients.MAGNESIUM))
        assertEquals(400.0, teen.of(Nutrients.MAGNESIUM).min)
        assertEquals(1.3, teen.of(Nutrients.VITAMIN_B6).min)
    }

    @Test
    fun `a tabela cobre toda vitamina e mineral e nada mais`() {
        val micronutrients = Nutrients.all.filter { Nutrients.family(it.id) != NutrientFamily.MACROS }
        assertEquals(micronutrients.map { it.id }, ReferenceIntakes.table.map { it.nutrient.id })
        for (row in ReferenceIntakes.table) {
            val name = row.nutrient.name
            assertTrue(row.minimum.isNotEmpty() || row.ceiling.isNotEmpty(), name)
            // Mínimo tem de dizer de que tipo é (RDA ou AI); teto sozinho não tem tipo.
            assertEquals(row.minimum.isNotEmpty(), row.basis != null, name)
            assertEquals(row.minimum.sortedBy { it.fromAge }, row.minimum, name)
            assertEquals(row.ceiling.sortedBy { it.fromAge }, row.ceiling, name)
            row.minimum.forEach { assertTrue(it.male > 0.0 && it.female > 0.0 && it.fromAge >= 19, name) }
            // O teto fica sempre acima do mínimo, em qualquer idade.
            for (age in listOf(19, 30, 31, 50, 51, 70, 71, 90)) for (sex in Sex.entries) {
                val min = row.minimumFor(sex, age)
                val max = row.ceilingFor(age)
                if (min != null && max != null) assertTrue(max > min, "$name aos $age")
            }
            assertTrue(row.report.title.startsWith("Dietary Reference Intakes"), name)
        }
        assertEquals(setOf(NutrientFamily.MACROS, NutrientFamily.VITAMINS, NutrientFamily.MINERALS), Nutrients.all.mapNotNull { Nutrients.family(it.id) }.toSet())
        assertNull(Nutrients.family(NutrientId("iodo_ug")))
    }

    @Test
    fun `a conta mostra a fonte e nao da conselho`() {
        val p = plan(Sex.FEMALE, 34)
        assertTrue(p.notes.any { ReferenceIntakes.SOURCE in it.text }, p.notes.toString())
        for (row in ReferenceIntakes.table) {
            val step = p.steps.single { it.title == row.nutrient.name }
            assertTrue("DRI" in step.formula, step.formula)
        }
        val everything = (p.steps.map { it.formula + " " + it.result } + p.notes.map { it.text }).joinToString(" ").lowercase()
        for (word in listOf("suplement", "tome ", "cápsula", "comprimido")) assertFalse(word in everything, word)
    }

    @Test
    fun `vitamina D e niacina sao acompanhadas e o resto e exigido`() {
        val tracked = ReferenceIntakes.table.filter { it.role == TargetRole.TRACKED }.map { it.nutrient }
        assertEquals(listOf(Nutrients.NIACIN, Nutrients.VITAMIN_D), tracked)
        assertTrue(ReferenceIntakes.isTracked(Nutrients.VITAMIN_D.id))
        assertFalse(ReferenceIntakes.isTracked(Nutrients.VITAMIN_E.id))
        // Energia, macros e nutriente de arquivo importado: sempre exigidos.
        assertEquals(TargetRole.REQUIRED, ReferenceIntakes.role(Nutrients.PROTEIN.id))
        assertEquals(TargetRole.REQUIRED, ReferenceIntakes.role(NutrientId("iodo_ug")))
        // Toda meta acompanhada explica por quê, em uma frase, na conta.
        val p = plan(Sex.MALE, 34)
        for (nutrient in tracked) {
            val note = assertNotNull(ReferenceIntakes.find(nutrient.id)?.note, nutrient.name)
            val step = p.steps.single { it.title == nutrient.name }
            assertTrue(note in step.formula, step.formula)
            assertTrue("só para acompanhar" in step.result, step.result)
        }
        assertTrue(p.notes.any { "niacina (B3) e vitamina D" in it.text }, p.notes.toString())
    }

    @Test
    fun `o gerador nao recebe o minimo das metas acompanhadas`() {
        val p = plan(Sex.MALE, 34)
        val solver = ReferenceIntakes.solverTargets(p.targets)
        assertTrue(solver.none { it.nutrient == Nutrients.VITAMIN_D.id || it.nutrient == Nutrients.NIACIN.id })
        // O resto passa igual, na mesma ordem.
        assertEquals(p.targets.filter { !ReferenceIntakes.isTracked(it.nutrient) }, solver)
        // A meta que a tela mostra continua lá, com o mínimo.
        assertEquals(15.0, p.of(Nutrients.VITAMIN_D).min)

        // Meta acompanhada com teto: o mínimo sai, o teto fica.
        val custom = listOf(
            NutrientConstraint(Nutrients.VITAMIN_D.id, min = 15.0, max = 100.0),
            NutrientConstraint(Nutrients.PROTEIN.id, min = 120.0),
        )
        assertEquals(
            listOf(NutrientConstraint(Nutrients.VITAMIN_D.id, min = null, max = 100.0), NutrientConstraint(Nutrients.PROTEIN.id, min = 120.0)),
            ReferenceIntakes.solverTargets(custom),
        )
    }

    @Test
    fun `nenhuma meta antiga mudou de valor`() {
        // Os valores que o app já usava antes da tabela única, para homem e mulher de 19 a 50 anos.
        val man = plan(Sex.MALE, 34)
        assertTarget(man, Nutrients.CALCIUM, 1000.0, 2500.0)
        assertTarget(man, Nutrients.IRON, 8.0, 45.0)
        assertTarget(man, Nutrients.VITAMIN_C, 90.0, 2000.0)
        assertTarget(man, Nutrients.ZINC, 11.0, 40.0)
        assertTarget(man, Nutrients.VITAMIN_K, 120.0, null)
        assertTarget(man, Nutrients.SODIUM, null, 2300.0)
        val woman = plan(Sex.FEMALE, 34)
        assertTarget(woman, Nutrients.IRON, 18.0, 45.0)
        assertTarget(woman, Nutrients.VITAMIN_C, 75.0, 2000.0)
        assertTarget(woman, Nutrients.ZINC, 8.0, 40.0)
        assertTarget(woman, Nutrients.VITAMIN_K, 90.0, null)
        assertTarget(plan(Sex.FEMALE, 51), Nutrients.CALCIUM, 1200.0, 2000.0)
        assertTarget(plan(Sex.FEMALE, 51), Nutrients.IRON, 8.0, 45.0)
        assertTarget(plan(Sex.MALE, 71), Nutrients.CALCIUM, 1200.0, 2000.0)
    }
}
