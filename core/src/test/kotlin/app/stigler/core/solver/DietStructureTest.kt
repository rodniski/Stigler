package app.stigler.core.solver

import app.stigler.core.model.NutrientId
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Test

private val PROTEIN = NutrientId("proteina_g")

private fun food(id: String, cost: Double, protein: Double, max: Double? = null, min: Double = 0.0, minIfUsed: Double? = null) =
    FoodOption(id, id, cost, mapOf(PROTEIN to protein), min, max, minPortionsIfUsed = minIfUsed)

/** Porção mínima quando o alimento entra e limite de variedade. Valores fictícios, só para o teste. */
class DietStructureTest {
    private val solver: DietSolver = OjAlgoDietSolver()

    private fun portions(problem: DietProblem): Map<String, Double> =
        assertIs<DietSolution.Solved>(solver.solve(problem)).portions.associate { it.foodId to it.portions }

    // Sem a regra, o ótimo é 2 de "a" (barato, teto 2) e 1 de "b". Com mínimo de uso 3 em "b",
    // "b" entra com 3 ou não entra; só "b" com 3 fecha a meta pelo menor custo.
    @Test
    fun alimentoEntraComOMinimoDeUsoOuFicaDeFora() {
        val limit = listOf(NutrientConstraint(PROTEIN, min = 30.0))
        val free = portions(DietProblem(listOf(food("a", 1.0, 10.0, max = 2.0), food("b", 2.0, 10.0)), limit))
        assertEquals(mapOf("a" to 2.0, "b" to 1.0), free)
        val shaped = portions(DietProblem(listOf(food("a", 1.0, 10.0, max = 2.0), food("b", 2.0, 10.0, minIfUsed = 3.0)), limit))
        assertTrue(shaped["b"] == null || shaped.getValue("b") >= 3.0, shaped.toString())
        assertEquals(mapOf("a" to 0.0, "b" to 3.0).filterValues { it > 0 }, shaped)
    }

    // Três alimentos com teto 1 e meta de 30: precisaria dos três. Com variedade máxima de 2
    // não fecha; liberando "c" sem teto, fecha com dois.
    @Test
    fun limiteDeVariedadeContaAlimentosDiferentes() {
        val limit = listOf(NutrientConstraint(PROTEIN, min = 30.0))
        val group = CountLimit(setOf("a", "b", "c"), 2)
        val tight = listOf(food("a", 1.0, 10.0, max = 1.0), food("b", 1.0, 10.0, max = 1.0), food("c", 1.0, 10.0, max = 1.0))
        assertIs<DietSolution.Infeasible>(solver.solve(DietProblem(tight, limit, countLimits = listOf(group))))
        val loose = listOf(food("a", 1.0, 10.0, max = 1.0), food("b", 1.0, 10.0, max = 1.0), food("c", 5.0, 10.0))
        val result = portions(DietProblem(loose, limit, countLimits = listOf(group)))
        assertTrue(result.size <= 2, result.toString())
        assertTrue(result.entries.sumOf { it.value * 10.0 } >= 30.0)
    }

    // Alimento obrigatório (travado) conta para a variedade e não é derrubado pelo mínimo de uso.
    @Test
    fun alimentoTravadoContinuaValendo() {
        val limit = listOf(NutrientConstraint(PROTEIN, min = 20.0))
        val foods = listOf(food("a", 5.0, 10.0, min = 1.0, minIfUsed = 3.0), food("b", 1.0, 10.0))
        val result = portions(DietProblem(foods, limit, countLimits = listOf(CountLimit(setOf("a", "b"), 2))))
        assertTrue(result.getValue("a") >= 1.0, result.toString())
    }

    // O mínimo de uso maior que o teto tira o alimento do cardápio em vez de quebrar o problema.
    @Test
    fun minimoDeUsoAcimaDoTetoDeixaOAlimentoDeFora() {
        val limit = listOf(NutrientConstraint(PROTEIN, min = 20.0))
        val foods = listOf(food("a", 1.0, 10.0, max = 1.0, minIfUsed = 2.0), food("b", 3.0, 10.0))
        assertEquals(mapOf("b" to 2.0), portions(DietProblem(foods, limit)))
    }
}
