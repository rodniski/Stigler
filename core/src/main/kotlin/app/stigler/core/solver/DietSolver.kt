package app.stigler.core.solver

/**
 * Resolve o problema da dieta de custo mínimo (programação linear inteira mista).
 *
 * Contrato:
 * - Minimiza a soma de `custo × porções`, exatamente ou dentro da folga de
 *   [DietProblem.optimalityTolerance].
 * - Respeita mínimos e máximos de cada nutriente, limites por alimento e porções inteiras.
 * - Nutriente desconhecido (`null`) não ajuda a cumprir mínimos e é reportado em
 *   [NutrientTotal.foodsWithUnknownValue].
 * - Se não houver solução, devolve [DietSolution.Infeasible]. NUNCA afrouxa restrição.
 * - Não lança exceção para problemas mal formados ou falha interna: devolve [DietSolution.Failed].
 * - É bloqueante e pode demorar: chame fora da thread principal.
 */
interface DietSolver {
    fun solve(problem: DietProblem): DietSolution
}
