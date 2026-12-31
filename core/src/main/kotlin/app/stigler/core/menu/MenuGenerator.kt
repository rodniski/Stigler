package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.solver.CountLimit
import app.stigler.core.solver.DietProblem
import app.stigler.core.solver.DietSolution
import app.stigler.core.solver.DietSolver
import app.stigler.core.solver.FailureReason
import app.stigler.core.solver.FoodOption
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.NutrientTotal

/**
 * Pedido de cardápio para um dia.
 *
 * @property locked foodId -> porções mínimas (alimento travado).
 * @property banned alimentos que nunca entram.
 * @property avoid "gerar de novo": ficam fora desta vez, a não ser que estejam travados.
 */
data class MenuRequest(
    val foods: List<Food>,
    val targets: List<NutrientConstraint>,
    val locked: Map<String, Double> = emptyMap(),
    val banned: Set<String> = emptySet(),
    val avoid: Set<String> = emptySet(),
    val optimalityTolerance: Double = 0.03,
    val timeLimitMillis: Long = 10_000,
    /** foodId -> porções mínimas QUANDO o alimento entra (ver [MenuShape]). */
    val minPortionsIfUsed: Map<String, Double> = emptyMap(),
    /** Limites de variedade: no máximo N alimentos diferentes por conjunto. */
    val countLimits: List<CountLimit> = emptyList(),
    /** Refeições que a pessoa faz: o dia é dividido só entre elas (ver [MealSplit]). */
    val meals: Set<Meal> = Meal.DEFAULT,
)

/** Porções de um alimento em uma refeição. */
data class MenuItem(
    val foodId: String,
    val meal: Meal,
    val portions: Double,
    val grams: Double,
    val cost: Double,
    val locked: Boolean,
)

/** Resultado de [MenuGenerator.generate]. */
sealed interface MenuResult {
    /**
     * @property nutrients totais do dia, na ordem das metas do pedido.
     * @property skippedNoPrice ids dos alimentos deixados de fora por não terem preço.
     */
    data class Ok(
        val items: List<MenuItem>,
        val totalCost: Double,
        val nutrients: List<NutrientTotal>,
        val provenOptimal: Boolean,
        val skippedNoPrice: List<String>,
        val solveTimeMillis: Double,
    ) : MenuResult

    /** Não há cardápio que cumpra todas as metas. Nada é afrouxado. */
    data class Infeasible(val solveTimeMillis: Double, val skippedNoPrice: List<String>) : MenuResult

    /** Pedido inválido ou falha do solver. */
    data class Failed(val reason: FailureReason, val message: String) : MenuResult
}

/** Monta o cardápio de menor custo com o [DietSolver] e o divide em refeições. */
class MenuGenerator(private val solver: DietSolver) {

    /** Resultado de [generateShaped]. [structured] = a estrutura de prato foi cumprida. */
    data class Shaped(val result: MenuResult, val structured: Boolean)

    /**
     * Cardápio com cara de prato ([MenuRequest.minPortionsIfUsed] e [MenuRequest.countLimits]),
     * sem deixar a busca lenta. Resolver a estrutura sobre a base inteira custa muitos segundos,
     * então a busca é em etapas:
     *
     * 1. cardápio livre de menor custo, sem a estrutura (rápido);
     * 2. [rounds] cardápio(s) livre(s) alternativo(s), cada um sem os alimentos dos anteriores, para
     *    juntar um conjunto pequeno de bons candidatos (cerca de 30 com a base embarcada);
     * 3. cardápio com a estrutura, escolhendo só entre esses candidatos.
     *
     * A estrutura é preferência: se a etapa 3 não fecha, vale o cardápio livre da etapa 1. As metas
     * valem em todas as etapas. O custo da etapa 3 pode ficar acima do menor possível com a base
     * inteira, porque ela só enxerga os candidatos.
     */
    fun generateShaped(request: MenuRequest, rounds: Int = 1): Shaped {
        val free = request.copy(minPortionsIfUsed = emptyMap(), countLimits = emptyList())
        val first = generate(free)
        if (first !is MenuResult.Ok) return Shaped(first, false)
        if (request.minPortionsIfUsed.isEmpty() && request.countLimits.isEmpty()) return Shaped(first, true)

        val candidates = LinkedHashSet<String>(request.locked.keys)
        candidates += first.items.map { it.foodId }
        repeat(rounds) {
            val other = generate(free.copy(banned = free.banned + (candidates - request.locked.keys)))
            if (other is MenuResult.Ok) candidates += other.items.map { it.foodId }
        }
        val shaped = generate(request.copy(foods = request.foods.filter { it.id in candidates }))
        return if (shaped is MenuResult.Ok) Shaped(shaped.copy(skippedNoPrice = first.skippedNoPrice), true) else Shaped(first, false)
    }

    fun generate(request: MenuRequest): MenuResult {
        val byId = request.foods.associateBy { it.id }
        validate(request, byId)?.let { return MenuResult.Failed(FailureReason.INVALID_PROBLEM, it) }

        val skippedNoPrice = request.foods
            .filter { it.pricePerPortion == null && it.id !in request.banned }
            .map { it.id }

        val options = request.foods.mapNotNull { food ->
            val price = food.pricePerPortion
            val min = request.locked[food.id] ?: 0.0
            val excluded = food.id in request.banned ||
                (food.id in request.avoid && food.id !in request.locked) ||
                food.meals.isEmpty()
            if (price == null || excluded) {
                null
            } else {
                FoodOption(food.id, food.name, price, food.nutrients, min, food.maxPortionsPerDay, minPortionsIfUsed = request.minPortionsIfUsed[food.id])
            }
        }

        if (options.isEmpty()) {
            // O solver recusa um problema sem alimentos; a resposta aqui é direta.
            return if (request.targets.any { (it.min ?: 0.0) > 0.0 }) {
                MenuResult.Infeasible(0.0, skippedNoPrice)
            } else {
                val totals = request.targets.map { NutrientTotal(it.nutrient, 0.0, it.min, it.max, emptyList()) }
                MenuResult.Ok(emptyList(), 0.0, totals, true, skippedNoPrice, 0.0)
            }
        }

        val problem = DietProblem(options, request.targets, request.timeLimitMillis, request.optimalityTolerance, request.countLimits)
        return when (val solution = solver.solve(problem)) {
            is DietSolution.Infeasible -> MenuResult.Infeasible(solution.solveTimeMillis, skippedNoPrice)
            is DietSolution.Failed -> MenuResult.Failed(solution.reason, solution.message)
            is DietSolution.Solved -> {
                val portions = solution.portions.associate { it.foodId to it.portions }
                val items = MealSplit.split(portions, byId, request.meals).map { part ->
                    val food = byId.getValue(part.foodId)
                    MenuItem(
                        foodId = food.id,
                        meal = part.meal,
                        portions = part.portions,
                        grams = part.portions * food.portionGrams,
                        cost = part.portions * food.pricePerPortion!!,
                        locked = food.id in request.locked,
                    )
                }
                MenuResult.Ok(
                    items,
                    solution.totalCost,
                    solution.nutrients,
                    solution.provenOptimal,
                    skippedNoPrice,
                    solution.solveTimeMillis,
                )
            }
        }
    }

    /** Mensagem do primeiro erro do pedido, ou `null`. O restante é conferido pelo solver. */
    private fun validate(request: MenuRequest, byId: Map<String, Food>): String? {
        if (byId.size != request.foods.size) return "Há alimentos com id repetido."
        if (request.meals.isEmpty()) return "Nenhuma refeição escolhida."
        for (food in request.foods) {
            if (!(food.portionGrams > 0.0 && food.portionGrams.isFinite())) {
                return "Porção inválida em \"${food.name}\"."
            }
        }
        for ((id, portions) in request.locked) {
            val food = byId[id] ?: return "Alimento travado não existe: $id."
            val name = food.name
            if (id in request.banned) return "\"$name\" está travado e banido ao mesmo tempo."
            if (food.pricePerPortion == null) {
                return "\"$name\" está travado, mas não tem preço. Informe o preço ou destrave."
            }
            if (food.meals.isEmpty()) return "\"$name\" está travado, mas não tem nenhuma refeição permitida."
            val max = food.maxPortionsPerDay
            if (max != null && portions > max) {
                return "\"$name\" está travado em mais porções do que o máximo do dia."
            }
        }
        return null
    }
}
