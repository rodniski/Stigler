package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrient
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.NutrientTotal
import kotlin.math.abs
import kotlin.math.max

/** Situação de um nutriente no dia. */
enum class RayState { NO_DATA, IN_PROGRESS, CLOSED, OVER }

/**
 * Um "raio" do progresso do dia: uma meta e quanto dela já foi comido.
 *
 * @property amount soma dos valores conhecidos; `null` quando não há dado nenhum.
 * @property fraction de 0 a 1; `null` quando não há dado.
 * @property incomplete algum alimento comido tem valor desconhecido: [amount] é só um piso.
 * @property tracked meta só acompanhada ([app.stigler.core.profile.TargetRole.TRACKED]): o cardápio
 * não promete o mínimo, então ela não segura o "dia fechado".
 */
data class Ray(
    val nutrient: Nutrient,
    val amount: Double?,
    val min: Double?,
    val max: Double?,
    val fraction: Float?,
    val state: RayState,
    val incomplete: Boolean,
    val tracked: Boolean = false,
) {
    /** Meta com dado que ainda falta fechar e que o cardápio promete fechar. */
    val pending: Boolean get() = state == RayState.IN_PROGRESS && !tracked
}

/** Uma meta que o cardápio planejado de um dia não cumpre. [above]: passou do teto; senão ficou abaixo do mínimo. */
data class OffTarget(val nutrient: Nutrient, val amount: Double, val limit: Double, val above: Boolean)

/** Progresso do dia a partir do que foi comido. */
object DayProgress {

    /** Folga para não acusar diferença de arredondamento. */
    private const val OFF_TARGET_TOLERANCE = 0.02

    /** A próxima refeição do dia: a primeira, na ordem do dia, que ainda tem algo por comer. */
    fun nextMeal(pending: Collection<Meal>): Meal? = pending.minOrNull()

    /**
     * Metas que o cardápio de um dia inteiro não cumpre. Serve para avisar que um dia ficou de um
     * plano anterior, quando as metas mudaram e ele não foi refeito.
     *
     * Acima do teto vale mesmo com dado faltando (a soma conhecida já passou). Abaixo do mínimo só
     * vale quando todos os alimentos têm o dado: desconhecido não é zero. O mínimo de uma meta só
     * acompanhada não entra: o gerador nunca prometeu cumpri-lo, e avisar todo dia não diria nada.
     */
    fun offTargets(planned: List<NutrientTotal>): List<OffTarget> = planned.mapNotNull { total ->
        val nutrient = Nutrients.find(total.nutrient) ?: return@mapNotNull null
        val max = total.max
        val min = total.min
        when {
            max != null && total.knownAmount > max * (1 + OFF_TARGET_TOLERANCE) + 1e-9 -> OffTarget(nutrient, total.knownAmount, max, above = true)
            ReferenceIntakes.isTracked(total.nutrient) -> null
            min != null && total.isComplete && total.knownAmount < min * (1 - OFF_TARGET_TOLERANCE) - 1e-9 -> OffTarget(nutrient, total.knownAmount, min, above = false)
            else -> null
        }
    }

    /**
     * Totais do que foi comido. [portions]: foodId -> porções. Soma só valores conhecidos e lista
     * quem tem valor desconhecido (inclusive ids que não estão em [foods]).
     */
    fun totals(
        portions: Map<String, Double>,
        foods: Map<String, Food>,
        targets: List<NutrientConstraint>,
    ): List<NutrientTotal> {
        val eaten = portions.filterValues { it > 0.0 }
        return targets.map { target ->
            var sum = 0.0
            val unknown = mutableListOf<String>()
            for ((id, amount) in eaten) {
                val value = foods[id]?.nutrients?.get(target.nutrient)
                if (value == null) unknown += id else sum += value * amount
            }
            NutrientTotal(target.nutrient, sum, target.min, target.max, unknown.sorted())
        }
    }

    /**
     * Um raio por meta. [RayState.NO_DATA] quando nenhum alimento do cardápio do dia
     * ([menuFoodIds]) tem valor conhecido para o nutriente.
     */
    fun rays(totals: List<NutrientTotal>, menuFoodIds: Set<String>, foods: Map<String, Food>): List<Ray> =
        totals.map { total ->
            val nutrient = Nutrients.find(total.nutrient) ?: Nutrient(total.nutrient, total.nutrient.value, "")
            val hasData = menuFoodIds.any { foods[it]?.nutrients?.get(total.nutrient) != null }
            val incomplete = !total.isComplete
            val tracked = ReferenceIntakes.isTracked(total.nutrient)
            if (!hasData) {
                return@map Ray(nutrient, null, total.min, total.max, null, RayState.NO_DATA, incomplete, tracked)
            }
            val amount = total.knownAmount
            val min = total.min
            val max = total.max
            // Meta que é só teto (sódio, por exemplo): com nada registrado ainda não há o que
            // comemorar, então o raio começa apagado em vez de já nascer "fechado".
            val onlyCeiling = (min == null || min <= 0.0) && max != null
            val nothingYet = onlyCeiling && totals.all { it.knownAmount <= 0.0 }
            val state = when {
                max != null && amount > max + slack(max) -> RayState.OVER
                min != null && amount < min - slack(min) -> RayState.IN_PROGRESS
                nothingYet -> RayState.IN_PROGRESS
                else -> RayState.CLOSED
            }
            val fraction = when {
                nothingYet -> 0f
                min == null || min <= 0.0 || amount >= min - slack(min) -> 1f
                else -> (amount / min).toFloat().coerceIn(0f, 1f)
            }
            Ray(nutrient, amount, min, max, fraction, state, incomplete, tracked)
        }

    /**
     * Sol inteiro: toda meta com dado que o cardápio promete está fechada, e pelo menos uma existe.
     * Meta só acompanhada que ainda não fechou não segura o dia; passar de um teto segura sempre.
     */
    fun full(rays: List<Ray>): Boolean =
        rays.any { it.state == RayState.CLOSED && !it.tracked } && rays.none { it.pending || it.state == RayState.OVER }

    /** Folga de arredondamento, igual à conferência do solver. */
    private fun slack(limit: Double): Double = 1e-6 * max(1.0, abs(limit))
}
