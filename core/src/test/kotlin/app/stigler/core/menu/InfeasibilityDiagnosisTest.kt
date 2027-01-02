package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.DietProblem
import app.stigler.core.solver.DietSolution
import app.stigler.core.solver.DietSolver
import app.stigler.core.solver.FailureReason
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

private val PROTEIN = Nutrients.PROTEIN.id
private val ENERGY = Nutrients.ENERGY.id
private val CALCIUM = Nutrients.CALCIUM.id
private val IRON = Nutrients.IRON.id
private val VITAMIN_C = Nutrients.VITAMIN_C.id
private val SODIUM = Nutrients.SODIUM.id

/** Alimento FICTÍCIO de exemplo: números redondos, sem origem em tabela nenhuma. */
private fun food(id: String, price: Double? = 1.0, max: Double? = 5.0, vararg nutrients: Pair<NutrientId, Double?>) = Food(
    id = id,
    name = "$id (exemplo)",
    portionGrams = 100.0,
    pricePerPortion = price,
    nutrients = mapOf(*nutrients),
    maxPortionsPerDay = max,
    example = true,
)

/** Conta as resoluções e confere que cada uma tem tempo curto. */
private class CountingSolver(private val delegate: DietSolver = OjAlgoDietSolver()) : DietSolver {
    var solves = 0
    var longestLimit = 0L

    override fun solve(problem: DietProblem): DietSolution {
        solves++
        longestLimit = maxOf(longestLimit, problem.timeLimitMillis)
        return delegate.solve(problem)
    }
}

class InfeasibilityDiagnosisTest {

    private val solver = CountingSolver()

    // Até 5 porções: no máximo 100 g de proteína, 500 kcal, 50 mg de cálcio; sem ferro e sem vitamina C.
    private val basic = food(
        "ex_basico", 1.0, 5.0,
        PROTEIN to 20.0, ENERGY to 100.0, CALCIUM to 10.0, IRON to 0.0, VITAMIN_C to 0.0, SODIUM to 100.0,
    )

    private fun diagnose(request: MenuRequest): Diagnosis {
        assertIs<MenuResult.Infeasible>(MenuGenerator(OjAlgoDietSolver()).generate(request))
        return InfeasibilityDiagnosis.diagnose(request, solver)
    }

    private fun Diagnosis.limits() = blocking.map { it.nutrient to it.side }

    @Test
    fun umMinimoSozinhoTrava() {
        val request = MenuRequest(
            listOf(basic),
            listOf(NutrientConstraint(PROTEIN, min = 60.0), NutrientConstraint(CALCIUM, min = 1000.0, max = 2500.0)),
        )
        val diagnosis = diagnose(request)
        assertEquals(listOf(CALCIUM to Side.MIN), diagnosis.limits())
        assertEquals("O mínimo de cálcio (1.000 mg) não fecha com os alimentos disponíveis.", diagnosis.blocking.single().text)
        assertEquals(diagnosis.blocking.single().text, diagnosis.summary)
    }

    @Test
    fun umMaximoSozinhoTrava() {
        // Travado em 3 porções: 3 × 900 mg de sódio passam do máximo.
        val salty = food("ex_salgado", 1.0, 5.0, PROTEIN to 10.0, SODIUM to 900.0)
        val request = MenuRequest(
            listOf(basic, salty),
            listOf(NutrientConstraint(PROTEIN, min = 60.0), NutrientConstraint(SODIUM, max = 2300.0)),
            locked = mapOf("ex_salgado" to 3.0),
        )
        val diagnosis = diagnose(request)
        assertEquals(listOf(SODIUM to Side.MAX), diagnosis.limits())
        assertEquals("O máximo de sódio (2.300 mg) não fecha com os alimentos disponíveis.", diagnosis.summary)
    }

    @Test
    fun doisLimitesQueBrigamEntreSi() {
        // 80 g de proteína pedem 4 porções (400 kcal), e o máximo de energia é 350.
        val request = MenuRequest(
            listOf(basic),
            listOf(NutrientConstraint(ENERGY, min = 100.0, max = 350.0), NutrientConstraint(PROTEIN, min = 80.0)),
        )
        val diagnosis = diagnose(request)
        // Soltar qualquer um dos dois já destrava; o mínimo de energia não tem nada com isso.
        assertEquals(listOf(ENERGY to Side.MAX, PROTEIN to Side.MIN), diagnosis.limits())
        assertEquals(
            "Estes limites não fecham juntos com os alimentos disponíveis: máximo de energia (350 kcal) e " +
                "mínimo de proteína (80 g). Mudar qualquer um deles já destrava.",
            diagnosis.summary,
        )
    }

    @Test
    fun parDeLimitesIndependentes() {
        // Cálcio e vitamina C são impossíveis cada um por si: soltar um só não resolve.
        val request = MenuRequest(
            listOf(basic),
            listOf(
                NutrientConstraint(PROTEIN, min = 60.0),
                NutrientConstraint(CALCIUM, min = 1000.0),
                NutrientConstraint(VITAMIN_C, min = 90.0, max = 2000.0),
            ),
        )
        val diagnosis = diagnose(request)
        assertEquals(listOf(CALCIUM to Side.MIN, VITAMIN_C to Side.MIN), diagnosis.limits())
        assertEquals(
            "Dois limites travam ao mesmo tempo: mínimo de cálcio (1.000 mg) e mínimo de vitamina C (90 mg). " +
                "É preciso mudar os dois.",
            diagnosis.summary,
        )
    }

    @Test
    fun maisDeDoisLimitesViraFaltaDeAlimento() {
        val noPrice = food("ex_sem_preco", null, 5.0, CALCIUM to 500.0, IRON to 10.0, VITAMIN_C to 50.0)
        val banned = food("ex_banido", 2.0, 5.0, CALCIUM to 500.0, IRON to 10.0, VITAMIN_C to 50.0)
        val other = food("ex_outro", 2.0, 5.0, PROTEIN to 5.0, ENERGY to 50.0)
        val request = MenuRequest(
            listOf(basic, noPrice, banned, other),
            listOf(
                NutrientConstraint(PROTEIN, min = 60.0),
                NutrientConstraint(CALCIUM, min = 1000.0),
                NutrientConstraint(IRON, min = 8.0),
                NutrientConstraint(VITAMIN_C, min = 90.0),
            ),
            banned = setOf("ex_banido"),
        )
        val diagnosis = diagnose(request)
        val first = diagnosis.blocking.first()
        assertEquals(Side.FOODS, first.side)
        assertNull(first.nutrient)
        assertEquals(diagnosis.summary, first.text)
        // Sobram dois com preço: o sem preço e o banido não contam.
        assertEquals(
            "A combinação dos 2 alimentos com preço não fecha as metas. Seria preciso mudar 3 limites ao mesmo " +
                "tempo: mínimo de cálcio (1.000 mg), mínimo de ferro (8 mg) e mínimo de vitamina C (90 mg). " +
                "Inclua mais alimentos ou reveja as metas.",
            diagnosis.summary,
        )
        assertEquals(listOf(null to Side.FOODS, CALCIUM to Side.MIN, IRON to Side.MIN, VITAMIN_C to Side.MIN), diagnosis.limits())
    }

    @Test
    fun valorDesconhecidoNaoContaComoZeroNemComoFonte() {
        // Cálcio desconhecido (null) não ajuda a cumprir o mínimo.
        val unknown = food("ex_desconhecido", 1.0, 5.0, PROTEIN to 20.0, CALCIUM to null)
        val request = MenuRequest(listOf(unknown), listOf(NutrientConstraint(PROTEIN, min = 60.0), NutrientConstraint(CALCIUM, min = 100.0)))
        assertEquals(listOf(CALCIUM to Side.MIN), diagnose(request).limits())
    }

    @Test
    fun semAlimentoComPreco() {
        val request = MenuRequest(
            listOf(food("ex_sem_preco", null, 5.0, PROTEIN to 20.0), basic),
            listOf(NutrientConstraint(PROTEIN, min = 60.0)),
            banned = setOf("ex_basico"),
        )
        val diagnosis = diagnose(request)
        assertEquals(listOf(null to Side.FOODS), diagnosis.limits())
        assertEquals("Não sobrou nenhum alimento com preço para montar o cardápio.", diagnosis.summary)
        assertEquals(0, solver.solves)
    }

    @Test
    fun pedidoComSolucaoNaoApontaNada() {
        val request = MenuRequest(listOf(basic), listOf(NutrientConstraint(PROTEIN, min = 60.0)))
        val diagnosis = InfeasibilityDiagnosis.diagnose(request, solver)
        assertTrue(diagnosis.blocking.isEmpty())
        assertEquals("Há cardápio com os limites atuais: nenhum limite travou.", diagnosis.summary)
        assertEquals(1, solver.solves)
    }

    @Test
    fun pedidoInvalidoNaoApontaNada() {
        val request = MenuRequest(listOf(basic), listOf(NutrientConstraint(PROTEIN, min = 60.0)), locked = mapOf("nao_existe" to 1.0))
        val diagnosis = InfeasibilityDiagnosis.diagnose(request, solver)
        assertTrue(diagnosis.blocking.isEmpty())
        assertTrue("não pôde ser analisado" in diagnosis.summary, diagnosis.summary)
    }

    @Test
    fun custoLimitado() {
        // Onze nutrientes com mínimo e máximo, todos impossíveis: o pior caso para a busca.
        val targets = Nutrients.all.map { NutrientConstraint(it.id, min = 1_000_000.0, max = 2_000_000.0) }
        val everything = food("ex_tudo", 1.0, 5.0, *Nutrients.all.map { it.id to 1.0 }.toTypedArray())
        val request = MenuRequest(listOf(everything), targets, timeLimitMillis = 60_000)
        val diagnosis = diagnose(request)
        assertTrue(solver.solves in 1..InfeasibilityDiagnosis.MAX_SOLVES, "${solver.solves} resoluções")
        assertTrue(solver.longestLimit <= InfeasibilityDiagnosis.SOLVE_TIME_LIMIT_MILLIS)
        assertEquals(Side.FOODS, diagnosis.blocking.first().side)
        assertTrue("do único alimento com preço" in diagnosis.summary, diagnosis.summary)
    }

    @Test
    fun metasDoAppCabemNoTetoDeResolucoes() {
        // Dezoito limites, como nas metas calculadas pelo perfil; três travam.
        val targets = listOf(
            NutrientConstraint(ENERGY, min = 100.0, max = 5000.0),
            NutrientConstraint(PROTEIN, min = 60.0, max = 300.0),
            NutrientConstraint(Nutrients.CARBS.id, min = 1.0),
            NutrientConstraint(Nutrients.FAT.id, min = 1.0, max = 100.0),
            NutrientConstraint(Nutrients.FIBER.id, min = 1.0),
            NutrientConstraint(CALCIUM, min = 1000.0, max = 2500.0),
            NutrientConstraint(IRON, min = 8.0, max = 45.0),
            NutrientConstraint(VITAMIN_C, min = 90.0, max = 2000.0),
            NutrientConstraint(SODIUM, max = 2300.0),
            NutrientConstraint(Nutrients.ZINC.id, min = 1.0, max = 40.0),
            NutrientConstraint(Nutrients.VITAMIN_K.id, min = 1.0),
        )
        val complete = food(
            "ex_completo", 1.0, 5.0,
            PROTEIN to 20.0, ENERGY to 100.0, CALCIUM to 10.0, IRON to 0.0, VITAMIN_C to 0.0, SODIUM to 100.0,
            Nutrients.CARBS.id to 10.0, Nutrients.FAT.id to 2.0, Nutrients.FIBER.id to 2.0,
            Nutrients.ZINC.id to 1.0, Nutrients.VITAMIN_K.id to 5.0,
        )
        val diagnosis = diagnose(MenuRequest(listOf(complete), targets))
        assertTrue(solver.solves <= InfeasibilityDiagnosis.MAX_SOLVES, "${solver.solves} resoluções")
        assertEquals(listOf(null to Side.FOODS, CALCIUM to Side.MIN, IRON to Side.MIN, VITAMIN_C to Side.MIN), diagnosis.limits())
    }

    @Test
    fun tempoEsgotadoNaoViraAcusacao() {
        // Solver que nunca responde: nenhum limite pode ser apontado.
        val timeout = CountingSolver(object : DietSolver {
            override fun solve(problem: DietProblem): DietSolution =
                DietSolution.Failed(FailureReason.TIME_LIMIT, "Tempo esgotado.", problem.timeLimitMillis.toDouble())
        })
        val request = MenuRequest(
            listOf(basic),
            listOf(NutrientConstraint(PROTEIN, min = 60.0), NutrientConstraint(CALCIUM, min = 1000.0, max = 2500.0)),
        )
        val diagnosis = InfeasibilityDiagnosis.diagnose(request, timeout)
        assertEquals(listOf(null to Side.FOODS), diagnosis.limits())
        assertTrue("não terminou a tempo" in diagnosis.summary, diagnosis.summary)
        assertTrue(timeout.solves <= InfeasibilityDiagnosis.MAX_SOLVES)
    }

    @Test
    fun nutrienteForaDaListaUsaOId() {
        // Iodo não está na lista do app: nenhuma das fontes da base traz o dado.
        val custom = NutrientId("iodo_ug")
        val request = MenuRequest(listOf(basic), listOf(NutrientConstraint(custom, min = 3500.5)))
        assertEquals(
            "O mínimo de iodo_ug (3.500,5) não fecha com os alimentos disponíveis.",
            diagnose(request).summary,
        )
    }
}
