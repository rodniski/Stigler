package app.stigler.core.solver

import app.stigler.core.model.NutrientId
import app.stigler.core.sample.SampleDiet
import java.util.Random
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Test

private const val EPS = 1e-6

private val PROTEIN = NutrientId("proteina_g")
private val FAT = NutrientId("gordura_g")
private val KCAL = NutrientId("energia_kcal")

private fun food(
    id: String,
    cost: Double,
    vararg nutrients: Pair<NutrientId, Double?>,
    min: Double = 0.0,
    max: Double? = null,
    integer: Boolean = true,
) = FoodOption(id, id, cost, mapOf(*nutrients), min, max, integer)

class OjAlgoDietSolverTest {

    private val solver: DietSolver = OjAlgoDietSolver()

    private fun solved(problem: DietProblem): DietSolution.Solved =
        solver.solve(problem).let { assertIs<DietSolution.Solved>(it, it.toString()) }

    private fun DietSolution.Solved.portionsById() = portions.associate { it.foodId to it.portions }

    private fun assertPortions(expected: Map<String, Double>, solution: DietSolution.Solved) {
        val actual = solution.portionsById()
        assertEquals(expected.keys, actual.keys)
        expected.forEach { (id, value) -> assertEquals(value, actual.getValue(id), EPS, id) }
    }

    // 1. Caso viável: 10a + 20b >= 50, custo 2a + 3b.
    // Opções mínimas: (5,0)=10, (3,1)=9, (1,2)=8, (0,3)=9. Ótimo único: a=1, b=2.
    @Test
    fun casoViavelComOtimoConhecido() {
        val s = solved(
            DietProblem(
                listOf(food("a", 2.0, PROTEIN to 10.0, max = 5.0), food("b", 3.0, PROTEIN to 20.0, max = 5.0)),
                listOf(NutrientConstraint(PROTEIN, min = 50.0)),
            ),
        )
        assertTrue(s.provenOptimal)
        assertPortions(mapOf("a" to 1.0, "b" to 2.0), s)
        assertEquals(8.0, s.totalCost, EPS)
        assertEquals(50.0, s.nutrients.single().knownAmount, EPS)
        assertTrue(s.solveTimeMillis >= 0)
    }

    // 2a. Máximo possível de proteína: 3*10 + 2*5 = 40 < 50.
    @Test
    fun inviavelPorLimiteDePorcoes() {
        val result = solver.solve(
            DietProblem(
                listOf(food("a", 1.0, PROTEIN to 10.0, max = 3.0), food("b", 1.0, PROTEIN to 5.0, max = 2.0)),
                listOf(NutrientConstraint(PROTEIN, min = 50.0)),
            ),
        )
        assertIs<DietSolution.Infeasible>(result)
    }

    // 2b. Relaxação viável (a = 4/3), mas os totais inteiros são 0, 300, 500, 600...: nenhum em [350, 450].
    @Test
    fun inviavelSomentePelaIntegralidade() {
        val foods = listOf(food("a", 1.0, KCAL to 300.0), food("b", 1.0, KCAL to 500.0))
        val constraints = listOf(NutrientConstraint(KCAL, min = 350.0, max = 450.0))
        assertIs<DietSolution.Infeasible>(solver.solve(DietProblem(foods, constraints)))
        solved(DietProblem(foods.map { it.copy(integerPortions = false) }, constraints))
    }

    @Test
    fun inviavelSemInteiroEntreMinimoEMaximoDePorcoes() {
        val problem = DietProblem(listOf(food("a", 1.0, min = 0.2, max = 0.8)), emptyList())
        assertIs<DietSolution.Infeasible>(solver.solve(problem))
    }

    // 3. 20a + 12b >= 50, custo 3a + 2b.
    // Relaxação: a rende mais proteína por real (6,67 > 6), então a = 2,5 e custo 7,5.
    // Inteiro: (0,5)=10, (1,3)=9, (2,1)=8, (3,0)=9. Ótimo: a=2, b=1, custo 8.
    @Test
    fun porcoesInteiras() {
        val problem = DietProblem(
            listOf(food("a", 3.0, PROTEIN to 20.0), food("b", 2.0, PROTEIN to 12.0)),
            listOf(NutrientConstraint(PROTEIN, min = 50.0)),
        )
        val integer = solved(problem)
        assertTrue(integer.provenOptimal)
        assertPortions(mapOf("a" to 2.0, "b" to 1.0), integer)
        assertTrue(integer.portions.all { it.portions == Math.rint(it.portions) })
        assertEquals(8.0, integer.totalCost, EPS)

        val fractional = solved(problem.copy(foods = problem.foods.map { it.copy(integerPortions = false) }))
        assertPortions(mapOf("a" to 2.5), fractional)
        assertEquals(7.5, fractional.totalCost, EPS)
    }

    // 4. Sem o máximo de gordura, o ótimo seria 4a (custo 4) com 40 g. Com gordura <= 20: 2a + 2b = 10.
    private val cheapFatty = food("a", 1.0, PROTEIN to 10.0, FAT to 10.0)
    private val lean = food("b", 4.0, PROTEIN to 10.0, FAT to 0.0)
    private val protein40 = NutrientConstraint(PROTEIN, min = 40.0)

    @Test
    fun maximoDeNutrienteRespeitado() {
        val s = solved(
            DietProblem(listOf(cheapFatty, lean), listOf(protein40, NutrientConstraint(FAT, max = 20.0))),
        )
        assertPortions(mapOf("a" to 2.0, "b" to 2.0), s)
        assertEquals(10.0, s.totalCost, EPS)
    }

    // maxPortions de a = 1: 1a + 3b = 13.
    @Test
    fun maximoDePorcoesRespeitado() {
        val s = solved(DietProblem(listOf(cheapFatty.copy(maxPortions = 1.0), lean), listOf(protein40)))
        assertPortions(mapOf("a" to 1.0, "b" to 3.0), s)
        assertEquals(13.0, s.totalCost, EPS)
    }

    @Test
    fun alimentoBanidoNuncaEntraETravadoSempreEntra() {
        val banned = solved(DietProblem(listOf(cheapFatty.copy(maxPortions = 0.0), lean), listOf(protein40)))
        assertPortions(mapOf("b" to 4.0), banned)
        assertEquals(16.0, banned.totalCost, EPS)

        val locked = food("c", 10.0, PROTEIN to 0.0, min = 2.0)
        val s = solved(DietProblem(listOf(cheapFatty, locked), listOf(protein40)))
        assertPortions(mapOf("a" to 4.0, "c" to 2.0), s)
        assertEquals(24.0, s.totalCost, EPS)
    }

    // 5. "u" é o mais barato, mas sua proteína é desconhecida: não serve para o mínimo.
    @Test
    fun nutrienteDesconhecidoNaoCumpreMinimo() {
        val s = solved(
            DietProblem(
                listOf(food("u", 0.1, PROTEIN to null), food("k", 2.0, PROTEIN to 10.0)),
                listOf(NutrientConstraint(PROTEIN, min = 20.0)),
            ),
        )
        assertPortions(mapOf("k" to 2.0), s)
        assertEquals(4.0, s.totalCost, EPS)
        assertTrue(s.nutrients.single().isComplete)
    }

    @Test
    fun nutrienteDesconhecidoEhReportadoQuandoEscolhido() {
        // "u" entra pelas calorias; a chave de proteína está ausente (também é desconhecido).
        val s = solved(
            DietProblem(
                listOf(food("u", 1.0, KCAL to 100.0), food("k", 2.0, PROTEIN to 10.0, KCAL to 0.0)),
                listOf(NutrientConstraint(PROTEIN, min = 20.0), NutrientConstraint(KCAL, min = 100.0)),
            ),
        )
        assertPortions(mapOf("u" to 1.0, "k" to 2.0), s)
        val (protein, kcal) = s.nutrients
        assertEquals(listOf("u"), protein.foodsWithUnknownValue)
        assertFalse(protein.isComplete)
        assertEquals(20.0, protein.knownAmount, EPS)
        assertTrue(kcal.isComplete)
    }

    @Test
    fun minimoSemNenhumValorConhecidoEhInviavel() {
        val problem = DietProblem(
            listOf(food("u", 1.0, PROTEIN to null)),
            listOf(NutrientConstraint(PROTEIN, min = 1.0)),
        )
        assertIs<DietSolution.Infeasible>(solver.solve(problem))
    }

    // 6. Entradas inválidas.
    @Test
    fun problemasInvalidos() {
        val ok = food("a", 1.0, PROTEIN to 10.0)
        val min = listOf(NutrientConstraint(PROTEIN, min = 10.0))
        val invalid = listOf(
            DietProblem(emptyList(), min),
            DietProblem(listOf(ok, ok), min),
            DietProblem(listOf(ok.copy(costPerPortion = -1.0)), min),
            DietProblem(listOf(ok.copy(costPerPortion = Double.NaN)), min),
            DietProblem(listOf(ok.copy(maxPortions = Double.POSITIVE_INFINITY)), min),
            DietProblem(listOf(ok.copy(minPortions = -1.0)), min),
            DietProblem(listOf(ok.copy(minPortions = 3.0, maxPortions = 2.0)), min),
            DietProblem(listOf(ok.copy(nutrientsPerPortion = mapOf(PROTEIN to -1.0))), min),
            DietProblem(listOf(ok), listOf(NutrientConstraint(PROTEIN, min = 10.0, max = 5.0))),
            DietProblem(listOf(ok), listOf(NutrientConstraint(PROTEIN, min = Double.NaN))),
            DietProblem(listOf(ok), min + min),
            DietProblem(listOf(ok), min, timeLimitMillis = 0),
        )
        invalid.forEachIndexed { i, problem ->
            val result = assertIs<DietSolution.Failed>(solver.solve(problem), "caso $i")
            assertEquals(FailureReason.INVALID_PROBLEM, result.reason, "caso $i")
        }
    }

    // 7. Exemplo, conferido sem usar o código do solver.
    @Test
    fun dietaDeExemplo() {
        val problem = SampleDiet.problem
        val s = solved(problem)
        println("Dieta de EXEMPLO: custo R$ %.2f em %.1f ms".format(s.totalCost, s.solveTimeMillis))
        s.portions.forEach { println("  ${it.foodName}: ${it.portions} (R$ %.2f)".format(it.cost)) }
        s.nutrients.forEach {
            println("  ${it.nutrient}: ${it.knownAmount} [${it.min}, ${it.max}] desconhecidos=${it.foodsWithUnknownValue}")
        }
        assertTrue(s.provenOptimal)
        assertIndependentlyValid(problem, s)
    }

    private fun assertIndependentlyValid(problem: DietProblem, s: DietSolution.Solved) {
        val chosen = s.portionsById()
        assertTrue(problem.foods.map { it.id }.containsAll(chosen.keys))
        var cost = 0.0
        for (food in problem.foods) {
            val x = chosen[food.id] ?: 0.0
            assertTrue(x >= food.minPortions && x <= (food.maxPortions ?: Double.MAX_VALUE), food.id)
            if (food.integerPortions) assertEquals(Math.rint(x), x, 0.0, food.id)
            cost += x * food.costPerPortion
        }
        assertEquals(cost, s.totalCost, EPS)
        for (c in problem.constraints) {
            val sum = problem.foods.sumOf { (chosen[it.id] ?: 0.0) * (it.nutrientsPerPortion[c.nutrient] ?: 0.0) }
            c.min?.let { assertTrue(sum >= it - EPS, "${c.nutrient}: $sum < $it") }
            c.max?.let { assertTrue(sum <= it + EPS, "${c.nutrient}: $sum > $it") }
        }
    }

    // 8. Conferência por força bruta em problemas aleatórios com semente fixa.
    @Test
    fun confereComForcaBruta() {
        var feasible = 0
        var infeasible = 0
        for (seed in 1L..60L) {
            val problem = randomProblem(Random(seed))
            val best = bruteForce(problem)
            val result = solver.solve(problem)
            if (best == null) {
                infeasible++
                assertIs<DietSolution.Infeasible>(result, "semente $seed")
            } else {
                feasible++
                val s = assertIs<DietSolution.Solved>(result, "semente $seed")
                assertTrue(s.provenOptimal, "semente $seed")
                assertTrue(abs(best - s.totalCost) <= EPS, "semente $seed: esperado $best, veio ${s.totalCost}")
                assertIndependentlyValid(problem, s)
            }
        }
        println("Força bruta: $feasible viáveis, $infeasible inviáveis")
        assertTrue(feasible > 0 && infeasible > 0)
    }

    // 9. Tolerância de otimalidade.
    @Test
    fun toleranciaNuncaPassaDoPedidoContraForcaBruta() {
        for (tolerance in listOf(0.03, 0.10)) {
            var feasible = 0
            var infeasible = 0
            var aboveOptimum = 0
            for (seed in 1L..400L) {
                val label = "tolerância $tolerance, semente $seed"
                val problem = randomProblem(Random(seed)).copy(optimalityTolerance = tolerance)
                val best = bruteForce(problem)
                val result = solver.solve(problem)
                if (best == null) {
                    infeasible++
                    assertIs<DietSolution.Infeasible>(result, label)
                } else {
                    feasible++
                    val s = assertIs<DietSolution.Solved>(result, label)
                    assertTrue(s.provenOptimal, label)
                    assertTrue(s.optimalityTolerance <= tolerance, label)
                    assertTrue(s.totalCost <= best * (1 + tolerance) + EPS, "$label: ótimo $best, veio ${s.totalCost}")
                    assertIndependentlyValid(problem, s)
                    if (s.totalCost > best + EPS) aboveOptimum++
                }
            }
            println("Tolerância $tolerance: $feasible viáveis, $infeasible inviáveis, $aboveOptimum acima do ótimo")
            assertTrue(feasible > 0 && infeasible > 0)
        }
    }

    // A folga entregue ao ojAlgo garante custo <= ótimo / (1 - r) <= ótimo × (1 + t).
    @Test
    fun folgaDoOjAlgoNuncaEhMaisFrouxaQueATolerancia() {
        for (step in 1..999) {
            val tolerance = step / 1000.0
            val relative = gapTolerance(tolerance).relativeError
            assertTrue(1.0 / (1.0 - relative) <= 1.0 + tolerance, "tolerância $tolerance usou $relative")
        }
        assertEquals(1e-9, gapTolerance(0.0).relativeError, 1e-15)
    }

    @Test
    fun toleranciaInvalida() {
        val problem = DietProblem(
            listOf(food("a", 1.0, PROTEIN to 10.0)),
            listOf(NutrientConstraint(PROTEIN, min = 10.0)),
        )
        for (tolerance in listOf(-0.01, 1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val result = solver.solve(problem.copy(optimalityTolerance = tolerance))
            val failed = assertIs<DietSolution.Failed>(result, "tolerância $tolerance")
            assertEquals(FailureReason.INVALID_PROBLEM, failed.reason, "tolerância $tolerance")
        }
    }

    @Test
    fun dietaDeExemploComTolerancia() {
        val problem = SampleDiet.problem.copy(optimalityTolerance = 0.03)
        val exact = solved(SampleDiet.problem)
        val s = solved(problem)
        println("Exemplo exato: R$ %.2f em %.1f ms".format(exact.totalCost, exact.solveTimeMillis))
        println("Exemplo com 3%%: R$ %.2f em %.1f ms".format(s.totalCost, s.solveTimeMillis))
        assertEquals(16.40, exact.totalCost, EPS)
        assertEquals(0.0, exact.optimalityTolerance)
        assertTrue(s.provenOptimal)
        assertEquals(0.03, s.optimalityTolerance)
        assertTrue(s.totalCost <= 16.40 * 1.03 + EPS, "custo ${s.totalCost}")
        assertIndependentlyValid(problem, s)
    }

    private fun randomProblem(random: Random): DietProblem {
        val foods = List(2 + random.nextInt(4)) { i ->
            food(
                "f$i",
                (50 + random.nextInt(500)) / 100.0,
                PROTEIN to random.nextInt(30).toDouble(),
                FAT to random.nextInt(20).toDouble(),
                KCAL to (50 + random.nextInt(300)).toDouble(),
                max = (1 + random.nextInt(4)).toDouble(),
            )
        }
        val kcalMin = 200.0 + random.nextInt(800)
        return DietProblem(
            foods,
            listOf(
                NutrientConstraint(PROTEIN, min = 20.0 + random.nextInt(80)),
                NutrientConstraint(FAT, max = 20.0 + random.nextInt(80)),
                NutrientConstraint(KCAL, min = kcalMin, max = kcalMin + 100 + random.nextInt(600)),
            ),
        )
    }

    /** Menor custo entre todas as combinações inteiras, ou `null` se nenhuma for viável. */
    private fun bruteForce(problem: DietProblem): Double? {
        var best: Double? = null
        val x = IntArray(problem.foods.size)
        fun visit(i: Int) {
            if (i == x.size) {
                val ok = problem.constraints.all { c ->
                    val sum = problem.foods.indices.sumOf { x[it] * problem.foods[it].nutrientsPerPortion[c.nutrient]!! }
                    sum >= (c.min ?: 0.0) && sum <= (c.max ?: Double.MAX_VALUE)
                }
                if (ok) {
                    val cost = problem.foods.indices.sumOf { x[it] * problem.foods[it].costPerPortion }
                    if (best == null || cost < best!!) best = cost
                }
                return
            }
            for (n in 0..problem.foods[i].maxPortions!!.toInt()) {
                x[i] = n
                visit(i + 1)
            }
        }
        visit(0)
        return best
    }
}
