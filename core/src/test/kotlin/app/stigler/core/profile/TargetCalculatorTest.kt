package app.stigler.core.profile

import app.stigler.core.model.Nutrient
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
class TargetCalculatorTest {

    private val today = LocalDate.of(2026, 12, 30)

    /** Nascimento que dá [age] anos completos em [today]. */
    private fun born(age: Int): LocalDate = today.minusYears(age.toLong()).minusDays(40)

    private fun profile(
        weight: Double? = 82.0,
        height: Double? = 178.0,
        age: Int? = 34,
        sex: Sex? = Sex.MALE,
        goal: Goal = Goal.MAINTAIN,
        days: Int = 3,
    ) = Profile(weight, height, age?.let(::born), sex, goal, days)

    private fun plan(profile: Profile): TargetPlan = TargetCalculator.calculate(profile, today)

    private fun TargetPlan.of(nutrient: Nutrient): NutrientConstraint = targets.single { it.nutrient == nutrient.id }

    private fun TargetPlan.step(title: String): CalcStep =
        steps.singleOrNull { it.title.startsWith(title) } ?: error("Sem etapa \"$title\" em ${steps.map { it.title }}")

    private fun TargetPlan.limitedNotes(): List<String> = notes.filter { it.limited }.map { it.text }

    private fun assertTarget(plan: TargetPlan, nutrient: Nutrient, min: Double?, max: Double?) =
        assertEquals(NutrientConstraint(nutrient.id, min, max), plan.of(nutrient), nutrient.name)

    @Test
    fun poucoCarboidratoLimitaCarboidratoESobeOTetoDeGordura() {
        val base = plan(profile())
        val low = plan(profile().copy(menuStyle = MenuStyle.LOW_CARB))
        val energy = low.of(Nutrients.ENERGY)
        val carbs = low.of(Nutrients.CARBS)
        assertEquals(MenuStyle.LOW_CARB_MIN_GRAMS, carbs.min)
        assertNotNull(carbs.max)
        assertTrue(carbs.max!! * 4.0 <= MenuStyle.LOW_CARB_MAX_FRACTION * energy.max!! + 4.0, "teto de carboidrato: ${carbs.max}")
        assertNull(base.of(Nutrients.CARBS).max)
        assertTrue(low.of(Nutrients.FAT).max!! > base.of(Nutrients.FAT).max!!)
        // O estilo não mexe em energia, proteína nem fibra.
        for (n in listOf(Nutrients.ENERGY, Nutrients.PROTEIN, Nutrients.FIBER)) assertEquals(base.of(n), low.of(n), n.name)
        assertTrue(low.notes.any { "não cetogênico" in it.text && "médico" in it.text })
    }

    @Test
    fun maisCarneNaoMudaNenhumaMeta() {
        val base = plan(profile())
        val meat = plan(profile().copy(menuStyle = MenuStyle.MORE_MEAT))
        assertEquals(base.targets, meat.targets)
        assertNotNull(meat.step("Mais carne"))
        assertTrue(meat.notes.any { "não é dieta só de carne" in it.text })
    }

    @Test
    fun contaCompletaDePerderGordura() {
        val plan = plan(profile(goal = Goal.LOSE_FAT))

        // 10 × 82 + 6,25 × 178 − 5 × 34 + 5 = 1.767,5 → 1.768; × 1,375 = 2.431; − 20% (486) = 1.945.
        assertEquals("34 anos", plan.step("Idade").result)
        assertEquals("25,9", plan.step("IMC").result)
        val rest = plan.step("Gasto em repouso")
        assertEquals("10 × 82 kg + 6,25 × 178 cm − 5 × 34 anos + 5", rest.formula)
        assertEquals("1.768 kcal", rest.result)
        val total = plan.step("Gasto total")
        assertEquals("1.768 kcal × 1,375 (3 dias de treino por semana)", total.formula)
        assertEquals("2.431 kcal", total.result)
        val goal = plan.step("Objetivo")
        assertEquals("Objetivo: perder gordura", goal.title)
        assertEquals("2.431 kcal − 486 kcal (20% do gasto total)", goal.formula)
        assertEquals("1.945 kcal", goal.result)
        assertEquals("1.848 a 2.042 kcal", plan.step("Energia").result)
        assertEquals("2,0 g × 82 kg", plan.step("Proteína").formula)
        assertEquals("164 g ou mais por dia", plan.step("Proteína").result)
        assertEquals("2,2 g × 1,25 × 82 kg", plan.step("Teto de segurança da proteína").formula)
        assertEquals("43 a 76 g por dia", plan.step("Gordura").result)
        assertEquals("1.000 mg ou mais, no máximo 2.500 mg por dia", plan.step("Cálcio").result)
        assertEquals("no máximo 2.300 mg por dia", plan.step("Sódio").result)

        assertTarget(plan, Nutrients.ENERGY, 1848.0, 2042.0)
        assertTarget(plan, Nutrients.PROTEIN, 164.0, 226.0)
        assertTarget(plan, Nutrients.CARBS, 130.0, null)
        assertTarget(plan, Nutrients.FAT, 43.0, 76.0)
        assertTarget(plan, Nutrients.FIBER, 27.0, null)
        assertTarget(plan, Nutrients.CALCIUM, 1000.0, 2500.0)
        assertTarget(plan, Nutrients.IRON, 8.0, 45.0)
        assertTarget(plan, Nutrients.VITAMIN_C, 90.0, 2000.0)
        assertTarget(plan, Nutrients.SODIUM, null, 2300.0)
        assertTarget(plan, Nutrients.ZINC, 11.0, 40.0)
        assertTarget(plan, Nutrients.VITAMIN_K, 120.0, null)

        assertFalse(plan.usedDefaults)
        assertTrue(plan.limitedNotes().isEmpty(), plan.limitedNotes().toString())
    }

    @Test
    fun umaMetaPorNutrienteNaOrdem() {
        for (p in listOf(profile(), profile(weight = null), Profile())) {
            assertEquals(Nutrients.all.map { it.id }, plan(p).targets.map { it.nutrient })
        }
    }

    @Test
    fun sempreAvisaQueNaoEPrescricao() {
        for (p in listOf(profile(), Profile(), profile(age = 16), profile(weight = 5.0))) {
            val last = plan(p).notes.last()
            assertFalse(last.limited)
            assertTrue("estimativa geral" in last.text && "nutricionista ou médico" in last.text, last.text)
        }
    }

    @Test
    fun fatorDeAtividadePelosDiasDeTreino() {
        val expected = mapOf(0 to "1,2", 1 to "1,375", 3 to "1,375", 4 to "1,55", 5 to "1,55", 6 to "1,725", 7 to "1,725")
        for ((days, factor) in expected) {
            val formula = plan(profile(days = days)).step("Gasto total").formula
            assertTrue("× $factor (" in formula, "$days dias: $formula")
        }
        // Fora de 0 a 7 vale o extremo.
        assertEquals(plan(profile(days = 7)).targets, plan(profile(days = 12)).targets)
        assertEquals(plan(profile(days = 0)).targets, plan(profile(days = -2)).targets)
        assertTrue("sem treino na semana" in plan(profile(days = 0)).step("Gasto total").formula)
    }

    @Test
    fun sexoFemininoUsaMenos161() {
        // 10 × 60 + 6,25 × 165 − 5 × 30 − 161 = 1.320,25 → 1.320; × 1,375 = 1.815.
        val plan = plan(profile(weight = 60.0, height = 165.0, age = 30, sex = Sex.FEMALE))
        assertEquals("10 × 60 kg + 6,25 × 165 cm − 5 × 30 anos − 161", plan.step("Gasto em repouso").formula)
        assertEquals("1.320 kcal", plan.step("Gasto em repouso").result)
        assertEquals("1.815 kcal", plan.step("Objetivo: manter").result)
        assertTarget(plan, Nutrients.ENERGY, 1724.0, 1906.0)
        assertTarget(plan, Nutrients.PROTEIN, 96.0, 165.0)
        assertTarget(plan, Nutrients.IRON, 18.0, 45.0)
        assertTarget(plan, Nutrients.VITAMIN_C, 75.0, 2000.0)
        assertTarget(plan, Nutrients.ZINC, 8.0, 40.0)
        assertTarget(plan, Nutrients.VITAMIN_K, 90.0, null)
    }

    @Test
    fun deficitESuperavitTemTeto() {
        // 10 × 110 + 6,25 × 180 − 5 × 30 + 5 = 2.080; × 1,725 = 3.588.
        val lose = plan(profile(weight = 110.0, height = 180.0, age = 30, goal = Goal.LOSE_FAT, days = 6))
        assertEquals("3.088 kcal", lose.step("Objetivo").result)
        assertEquals("3.588 kcal − 500 kcal (20% seriam 718 kcal; o limite é 500 kcal por dia)", lose.step("Objetivo").formula)
        assertTrue(lose.limitedNotes().any { "500 kcal" in it }, lose.limitedNotes().toString())

        val gain = plan(profile(weight = 110.0, height = 180.0, age = 30, goal = Goal.GAIN_MUSCLE, days = 6))
        assertEquals("3.888 kcal", gain.step("Objetivo").result)
        assertTrue(gain.limitedNotes().any { "300 kcal" in it }, gain.limitedNotes().toString())

        // Sem bater no teto: 10% de 2.431 = 243.
        val small = plan(profile(goal = Goal.GAIN_MUSCLE))
        assertEquals("2.431 kcal + 243 kcal (10% do gasto total)", small.step("Objetivo").formula)
        assertEquals("2.674 kcal", small.step("Objetivo").result)
        assertTarget(small, Nutrients.PROTEIN, 148.0, 226.0)
        assertTrue(small.limitedNotes().isEmpty())
    }

    @Test
    fun imcAcimaDe30UsaPesoDeImc25NaProteina() {
        val plan = plan(profile(weight = 110.0, height = 180.0, age = 30, goal = Goal.LOSE_FAT, days = 6))
        assertEquals("34,0", plan.step("IMC").result)
        val base = plan.step("Peso usado na proteína")
        assertTrue("IMC 25" in base.formula && "25 × 1,80 m × 1,80 m" in base.formula, base.formula)
        assertEquals("81 kg", base.result)
        assertEquals("2,0 g × 81 kg", plan.step("Proteína").formula)
        // 2,0 × 81 = 162; teto 2,75 × 81 = 222,75 → 223.
        assertTarget(plan, Nutrients.PROTEIN, 162.0, 223.0)

        // IMC até 30 usa o peso informado.
        assertTrue(plan(profile()).steps.none { it.title == "Peso usado na proteína" })
    }

    @Test
    fun energiaNaoFicaAbaixoDoGastoEmRepouso() {
        // 10 × 75 + 6,25 × 165 − 5 × 50 − 161 = 1.370,25 → 1.370; × 1,2 = 1.644; − 329 = 1.315 < 1.370.
        val plan = plan(profile(weight = 75.0, height = 165.0, age = 50, sex = Sex.FEMALE, goal = Goal.LOSE_FAT, days = 0))
        assertEquals("1.315 kcal", plan.step("Objetivo").result)
        val floor = plan.step("Piso de segurança")
        assertEquals("O maior entre o gasto em repouso (1.370 kcal) e 1.200 kcal", floor.formula)
        assertTrue(floor.result.startsWith("1.370 kcal: a meta subiu"), floor.result)
        assertTarget(plan, Nutrients.ENERGY, 1370.0, 1439.0)
        assertTrue("sem descer abaixo do piso" in plan.step("Energia").formula)
        assertTrue(plan.limitedNotes().any { "1.315 kcal para 1.370 kcal" in it }, plan.limitedNotes().toString())

        // 2,0 × 75 = 150 g não cabe com 130 g de carboidrato e 30 g de gordura em 1.370 kcal:
        // (1.370 − 520 − 270) ÷ 4 = 145.
        assertEquals("145 g ou mais por dia", plan.step("Ajuste da proteína").result)
        assertTarget(plan, Nutrients.PROTEIN, 145.0, 206.0)
        assertTrue(plan.limitedNotes().any { "150 g para 145 g" in it }, plan.limitedNotes().toString())
    }

    @Test
    fun energiaNaoFicaAbaixoDoPisoAbsoluto() {
        // Feminino: 10 × 45 + 6,25 × 150 − 5 × 80 − 161 = 826,5 → 827; × 1,2 = 992 < 1.200.
        val woman = plan(profile(weight = 45.0, height = 150.0, age = 80, sex = Sex.FEMALE, days = 0))
        assertTarget(woman, Nutrients.ENERGY, 1200.0, 1260.0)
        assertTrue(woman.limitedNotes().any { "1.200 kcal" in it })

        // Masculino: 10 × 50 + 6,25 × 160 − 5 × 85 + 5 = 1.080; × 1,2 = 1.296 < 1.500.
        val man = plan(profile(weight = 50.0, height = 160.0, age = 85, sex = Sex.MALE, days = 0))
        assertTarget(man, Nutrients.ENERGY, 1500.0, 1575.0)
        assertTrue(man.limitedNotes().any { "1.500 kcal" in it })
    }

    @Test
    fun imcBaixoNaoTemDeficit() {
        // 48 kg com 1,70 m: IMC 16,6.
        val lose = plan(profile(weight = 48.0, height = 170.0, sex = Sex.FEMALE, goal = Goal.LOSE_FAT))
        val keep = plan(profile(weight = 48.0, height = 170.0, sex = Sex.FEMALE, goal = Goal.MAINTAIN))
        assertEquals(keep.targets, lose.targets)
        assertEquals("Objetivo: manter", lose.step("Objetivo").title)
        assertTrue("IMC abaixo de 18,5" in lose.step("Objetivo").formula)
        assertTrue(lose.limitedNotes().any { "16,6" in it && "18,5" in it }, lose.limitedNotes().toString())
        assertTrue(keep.limitedNotes().isEmpty())

        // Ganhar massa continua valendo com IMC baixo.
        val gain = plan(profile(weight = 48.0, height = 170.0, sex = Sex.FEMALE, goal = Goal.GAIN_MUSCLE))
        assertEquals("Objetivo: ganhar massa", gain.step("Objetivo").title)
    }

    @Test
    fun menorDeIdadeNaoTemDeficitNemSuperavit() {
        val keep = plan(profile(age = 16))
        for (goal in listOf(Goal.LOSE_FAT, Goal.GAIN_MUSCLE)) {
            val plan = plan(profile(age = 16, goal = goal))
            assertEquals(keep.targets, plan.targets)
            val note = plan.notes.single { "feito para adultos" in it.text }
            assertTrue(note.limited)
            assertTrue("menor de 18 anos" in plan.step("Objetivo").formula)
        }
        // Sem objetivo de mudar o peso, o aviso entra, mas nenhum número mudou.
        assertFalse(keep.notes.single { "feito para adultos" in it.text }.limited)
        assertFalse(keep.usedDefaults)
        // Sem conta (faltou o peso), o aviso também entra.
        val reference = plan(profile(age = 16, weight = null, goal = Goal.LOSE_FAT))
        assertTrue(reference.usedDefaults)
        assertFalse(reference.notes.single { "feito para adultos" in it.text }.limited)
        // Com 18 anos já é adulto.
        assertTrue(plan(profile(age = 18, goal = Goal.LOSE_FAT)).notes.none { "feito para adultos" in it.text })
    }

    @Test
    fun micronutrientesPorSexoEIdade() {
        fun check(sex: Sex, age: Int, calciumMin: Double, calciumMax: Double, iron: Double) {
            val plan = plan(profile(sex = sex, age = age))
            assertTarget(plan, Nutrients.CALCIUM, calciumMin, calciumMax)
            assertTarget(plan, Nutrients.IRON, iron, 45.0)
        }
        check(Sex.FEMALE, 19, 1000.0, 2500.0, 18.0)
        check(Sex.FEMALE, 50, 1000.0, 2500.0, 18.0)
        check(Sex.FEMALE, 51, 1200.0, 2000.0, 8.0)
        check(Sex.MALE, 50, 1000.0, 2500.0, 8.0)
        check(Sex.MALE, 51, 1000.0, 2000.0, 8.0)
        check(Sex.MALE, 70, 1000.0, 2000.0, 8.0)
        check(Sex.MALE, 71, 1200.0, 2000.0, 8.0)
        // Menor de idade entra com a referência de adulto de 19 a 50 anos.
        check(Sex.FEMALE, 16, 1000.0, 2500.0, 18.0)
        assertTrue("mulher de 51 anos" in plan(profile(sex = Sex.FEMALE, age = 51)).step("Cálcio").formula)
    }

    @Test
    fun semDadoUsaValoresDeReferencia() {
        val plan = plan(Profile(goal = Goal.LOSE_FAT, trainingDays = 6))
        assertTrue(plan.usedDefaults)

        val first = plan.steps.first()
        assertEquals("Valores de referência", first.title)
        assertEquals("Faltou informar: peso, altura, data de nascimento e sexo", first.formula)
        assertTrue("não foram calculados para você" in first.result, first.result)
        assertTrue(plan.steps.none { "Mifflin" in it.title || it.title.startsWith("Objetivo") })

        assertTarget(plan, Nutrients.ENERGY, 1900.0, 2100.0)
        assertTarget(plan, Nutrients.PROTEIN, 60.0, null)
        assertTarget(plan, Nutrients.CARBS, 130.0, null)
        assertTarget(plan, Nutrients.FAT, 44.0, 78.0)
        assertTarget(plan, Nutrients.FIBER, 28.0, null)
        // O maior mínimo entre os sexos e o menor máximo.
        assertTarget(plan, Nutrients.CALCIUM, 1000.0, 2000.0)
        assertTarget(plan, Nutrients.IRON, 18.0, 45.0)
        assertTarget(plan, Nutrients.VITAMIN_C, 90.0, 2000.0)
        assertTarget(plan, Nutrients.ZINC, 11.0, 40.0)
        assertTarget(plan, Nutrients.VITAMIN_K, 120.0, null)
        assertTarget(plan, Nutrients.SODIUM, null, 2300.0)
        assertTrue(plan.limitedNotes().isEmpty())
    }

    @Test
    fun bastaFaltarUmDadoParaNaoHaverConta() {
        val cases = mapOf(
            profile(weight = null) to "peso",
            profile(height = null) to "altura",
            profile(age = null) to "data de nascimento",
            profile(sex = null) to "sexo",
        )
        for ((p, missing) in cases) {
            val plan = plan(p)
            assertTrue(plan.usedDefaults, missing)
            assertEquals("Faltou informar: $missing", plan.steps.first().formula)
            assertTarget(plan, Nutrients.ENERGY, 1900.0, 2100.0)
            assertTarget(plan, Nutrients.PROTEIN, 60.0, null)
        }
        // O que foi informado ainda serve para as vitaminas e os minerais.
        assertTarget(plan(profile(weight = null)), Nutrients.IRON, 8.0, 45.0)
        assertTarget(plan(profile(weight = null, sex = Sex.FEMALE, age = 60)), Nutrients.CALCIUM, 1200.0, 2000.0)
        assertTarget(plan(profile(sex = null, age = 60)), Nutrients.IRON, 8.0, 45.0)
        assertTarget(plan(profile(sex = null, age = 30)), Nutrients.IRON, 18.0, 45.0)
        assertTarget(plan(profile(age = null, sex = Sex.FEMALE)), Nutrients.CALCIUM, 1000.0, 2000.0)
    }

    @Test
    fun valorForaDaFaixaContaComoNaoInformado() {
        fun check(p: Profile, missing: String, fragment: String) {
            val plan = plan(p)
            assertTrue(plan.usedDefaults, missing)
            assertEquals("Faltou informar: $missing", plan.steps.first().formula)
            assertTrue(plan.limitedNotes().any { fragment in it }, plan.limitedNotes().toString())
        }
        check(profile(weight = 29.9), "peso", "O peso informado (29,9 kg) está fora da faixa aceita, de 30 a 300 kg")
        check(profile(weight = 300.5), "peso", "300,5 kg")
        check(profile(weight = Double.NaN), "peso", "O peso informado está fora da faixa")
        check(profile(height = 1.78), "altura", "A altura informada (1,78 cm) está fora da faixa aceita, de 120 a 230 cm")
        check(profile(height = 231.0), "altura", "231 cm")
        check(profile(age = 13), "data de nascimento", "13 anos")
        check(profile(age = 101), "data de nascimento", "de 14 a 100 anos")
        check(profile().copy(birthDate = today.plusDays(1)), "data de nascimento", "no futuro")

        // Os extremos da faixa valem.
        for (p in listOf(profile(weight = 30.0), profile(weight = 300.0), profile(height = 120.0), profile(height = 230.0), profile(age = 14), profile(age = 100))) {
            assertFalse(plan(p).usedDefaults, p.toString())
        }
    }

    @Test
    fun idadeContaAnosCompletos() {
        val birthday = LocalDate.of(1992, 12, 31)
        assertEquals("33 anos", plan(profile().copy(birthDate = birthday)).step("Idade").result)
        assertEquals("34 anos", plan(profile().copy(birthDate = birthday.minusDays(1))).step("Idade").result)
        assertEquals("De 30/12/1992 até 30/12/2026", plan(profile().copy(birthDate = birthday.minusDays(1))).step("Idade").formula)
    }

    @Test
    fun numerosEmPtBr() {
        val plans = listOf(
            plan(profile(weight = 82.5, height = 178.5, goal = Goal.LOSE_FAT)),
            plan(profile(weight = 110.0, height = 181.0, goal = Goal.GAIN_MUSCLE, days = 6)),
            plan(Profile()),
        )
        // Ponto só como separador de milhar (ou fim de frase); decimal é com vírgula.
        val decimalPoint = Regex("\\d\\.\\d{1,2}(?!\\d)")
        val unformattedThousand = Regex("(?<![\\d.,/])\\d{4,}(?![\\d/])")
        for (plan in plans) {
            val texts = plan.steps.flatMap { listOf(it.title, it.formula, it.result) } + plan.notes.map { it.text }
            for (text in texts) {
                assertNull(decimalPoint.find(text), text)
                assertNull(unformattedThousand.find(text), text)
                assertTrue(text.isNotBlank())
            }
        }
        val step = plans[0].step("Gasto em repouso")
        assertEquals("10 × 82,5 kg + 6,25 × 178,5 cm − 5 × 34 anos + 5", step.formula)
        assertEquals("82,5 kg ÷ (1,785 m × 1,785 m)", plans[0].step("IMC").formula)
    }

    @Test
    fun metasCoerentesEmMuitosPerfis() {
        var checked = 0
        for (sex in Sex.entries) for (goal in Goal.entries) for (days in 0..7) {
            for (weight in listOf(30.0, 45.0, 60.0, 82.0, 110.0, 160.0, 300.0)) {
                for (height in listOf(120.0, 150.0, 165.0, 180.0, 200.0, 230.0)) {
                    for (age in listOf(14, 17, 18, 30, 50, 51, 70, 71, 100)) {
                        val p = profile(weight, height, age, sex, goal, days)
                        val plan = plan(p)
                        val label = p.toString()
                        assertFalse(plan.usedDefaults, label)
                        for (target in plan.targets) {
                            val min = target.min
                            val max = target.max
                            // Meta zero não existe: "sem limite" é null.
                            assertTrue(min == null || (min.isFinite() && min > 0.0), "$label $target")
                            assertTrue(max == null || (max.isFinite() && max > 0.0), "$label $target")
                            assertTrue(min == null || max == null || min <= max, "$label $target")
                            assertTrue(min != null || max != null, "$label $target")
                        }
                        val energy = plan.of(Nutrients.ENERGY)
                        val floor = if (sex == Sex.MALE) 1500.0 else 1200.0
                        assertTrue(energy.min!! >= floor, "$label $energy")
                        // Os mínimos de proteína, carboidrato e gordura cabem na energia máxima.
                        val macros = plan.of(Nutrients.PROTEIN).min!! * 4 + plan.of(Nutrients.CARBS).min!! * 4 +
                            plan.of(Nutrients.FAT).min!! * 9
                        assertTrue(macros <= energy.max!!, "$label macros=$macros $energy")
                        assertNotNull(plan.notes.lastOrNull())
                        checked++
                    }
                }
            }
        }
        assertEquals(2 * 3 * 8 * 7 * 6 * 9, checked)
    }
}
