package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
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
    /**
     * Comida de cada refeição ([MealShape]), da exigência que vale mais para a que vale menos.
     * Valem como as metas em [generate]; em
     * [MenuGenerator.generateShaped] são preferência e saem se o dia não fechar com elas.
     */
    val mealTargets: List<NutrientConstraint> = emptyList(),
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
     * @property nutrients totais do dia, na ordem das metas do pedido, com as de
     *   [MenuRequest.mealTargets] no fim.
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

    /**
     * Resultado de [generateShaped].
     *
     * @property structured a estrutura de prato foi cumprida.
     * @property droppedMealTargets exigências de [MenuRequest.mealTargets] que saíram porque o
     *   dia não fechava com elas.
     */
    data class Shaped(val result: MenuResult, val structured: Boolean, val droppedMealTargets: List<NutrientId> = emptyList())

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
     *
     * A comida das refeições ([MenuRequest.mealTargets]) também é preferência, e vale menos que
     * a estrutura de prato. Quando é preciso abrir mão de alguma exigência, saem menos antes de
     * mais, e as do fim da lista antes das do começo ([droppable]):
     *
     * - se o dia não tem solução com elas, vale o primeiro cardápio com a estrutura; sem nenhum, o
     *   primeiro que fechou;
     * - se o dia fecha com elas, mas sem a estrutura, e sem elas a estrutura fecha, vale o primeiro
     *   cardápio com a estrutura.
     *
     * [Shaped.droppedMealTargets] diz quais exigências saíram. Se nem sem elas o dia fecha, ele
     * não tem solução por causa das metas de verdade.
     */
    fun generateShaped(request: MenuRequest, rounds: Int = 1): Shaped {
        val wanted = request.mealTargets
        val full = shapedOnce(request, rounds)
        if (wanted.isEmpty() || full.result is MenuResult.Failed) return full
        if (full.result is MenuResult.Ok && full.structured) return full

        fun without(dropped: List<NutrientConstraint>): Shaped {
            val attempt = shapedOnce(request.copy(mealTargets = wanted - dropped.toSet()), rounds)
            return if (attempt.result is MenuResult.Ok) attempt.copy(droppedMealTargets = dropped.map { it.nutrient }) else attempt
        }
        fun good(shaped: Shaped) = shaped.result is MenuResult.Ok && shaped.structured
        val some = droppable(wanted).dropLast(1)

        if (full.result is MenuResult.Ok) {
            // Fechou sem a estrutura. Se nem sem as exigências ela fecha, não são elas que atrapalham.
            val none = without(wanted)
            if (!good(none)) return full
            return some.asSequence().map(::without).firstOrNull(::good) ?: none
        }
        var best = full
        for (dropped in some + listOf(wanted)) {
            val attempt = without(dropped)
            if (good(attempt)) return attempt
            if (attempt.result is MenuResult.Ok && best.result !is MenuResult.Ok) best = attempt
        }
        return best
    }

    /**
     * Os conjuntos de exigências de que se pode abrir mão, na ordem de tentar: primeiro uma só,
     * depois duas, até todas; com o mesmo tamanho, primeiro o conjunto que mantém as do começo.
     */
    internal fun droppable(targets: List<NutrientConstraint>): List<List<NutrientConstraint>> {
        val n = targets.size
        return (1 until (1 shl n))
            .sortedWith(compareBy<Int> { Integer.bitCount(it) }.thenByDescending { it })
            .map { mask -> targets.filterIndexed { i, _ -> mask and (1 shl i) != 0 } }
    }

    /**
     * [generateShaped] evitando [avoid] para o dia variar. Variar vale menos que fechar o dia e
     * que a comida das refeições: se com [avoid] o dia não fecha, ou só fecha sem alguma exigência
     * das refeições que fecharia sem evitar nada, tenta de novo sem evitar e fica com o melhor.
     */
    fun generateVaried(request: MenuRequest, avoid: Set<String>, rounds: Int = 1): Shaped {
        val varied = generateShaped(request.copy(avoid = avoid), rounds)
        if (avoid.isEmpty() || (varied.result is MenuResult.Ok && varied.droppedMealTargets.isEmpty())) return varied
        if (varied.result is MenuResult.Ok) {
            // Refazer o dia inteiro custa caro. Antes, uma resolução rápida por exigência que saiu
            // (sem estrutura e sem procurar o mais barato) diz se evitar foi mesmo a causa.
            val kept = request.mealTargets.filter { it.nutrient !in varied.droppedMealTargets }
            val quick = request.copy(
                avoid = emptySet(),
                minPortionsIfUsed = emptyMap(),
                countLimits = emptyList(),
                optimalityTolerance = FEASIBILITY_TOLERANCE,
            )
            val recoverable = request.mealTargets.filter { it.nutrient in varied.droppedMealTargets }
                .any { generate(quick.copy(mealTargets = kept + it)) is MenuResult.Ok }
            if (!recoverable) return varied
        }
        val plain = generateShaped(request.copy(avoid = emptySet()), rounds)
        return when {
            plain.result !is MenuResult.Ok -> if (varied.result is MenuResult.Ok) varied else plain
            varied.result is MenuResult.Ok && plain.droppedMealTargets.size >= varied.droppedMealTargets.size -> varied
            else -> plain
        }
    }

    private fun shapedOnce(request: MenuRequest, rounds: Int): Shaped {
        val free = request.copy(minPortionsIfUsed = emptyMap(), countLimits = emptyList())
        val first = generate(free)
        if (first !is MenuResult.Ok) return Shaped(first, false)
        if (request.minPortionsIfUsed.isEmpty() && request.countLimits.isEmpty()) return Shaped(first, true)

        val candidates = LinkedHashSet<String>(request.locked.keys)
        candidates += first.items.map { it.foodId }
        repeat(rounds) {
            val others = free.copy(banned = free.banned + (candidates - request.locked.keys))
            // Sem os alimentos do primeiro cardápio pode não sobrar comida para alguma refeição
            // (os dois ovos da base, por exemplo). O alternativo só serve para juntar candidatos,
            // então nesse caso ele é procurado sem as exigências das refeições.
            val other = generate(others).takeIf { it is MenuResult.Ok }
                ?: if (others.mealTargets.isEmpty()) null else generate(others.copy(mealTargets = emptyList()))
            if (other is MenuResult.Ok) candidates += other.items.map { it.foodId }
        }
        val shaped = generate(request.copy(foods = request.foods.filter { it.id in candidates }))
        return if (shaped is MenuResult.Ok) Shaped(shaped.copy(skippedNoPrice = first.skippedNoPrice), true) else Shaped(first, false)
    }

    private companion object {
        // Só interessa saber se existe cardápio: com folga larga o solver para cedo.
        const val FEASIBILITY_TOLERANCE = 0.5
    }

    fun generate(request: MenuRequest): MenuResult {
        val byId = request.foods.associateBy { it.id }
        validate(request, byId)?.let { return MenuResult.Failed(FailureReason.INVALID_PROBLEM, it) }

        val targets = request.targets + request.mealTargets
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
            return if (targets.any { (it.min ?: 0.0) > 0.0 }) {
                MenuResult.Infeasible(0.0, skippedNoPrice)
            } else {
                val totals = targets.map { NutrientTotal(it.nutrient, 0.0, it.min, it.max, emptyList()) }
                MenuResult.Ok(emptyList(), 0.0, totals, true, skippedNoPrice, 0.0)
            }
        }

        val problem = DietProblem(options, targets, request.timeLimitMillis, request.optimalityTolerance, request.countLimits)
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
