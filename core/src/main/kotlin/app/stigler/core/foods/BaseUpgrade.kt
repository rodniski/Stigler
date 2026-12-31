package app.stigler.core.foods

import app.stigler.core.model.Food
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint

/**
 * O que falta num aparelho que instalou o app antes de a base embarcada e as metas crescerem.
 *
 * Só acrescenta, nunca troca: valor de nutriente que já está gravado fica como está, e meta que já
 * existe fica com o mínimo e o máximo que tem. Rodar de novo depois de aplicar não devolve nada.
 */
object BaseUpgrade {

    /** Um valor de nutriente a gravar num alimento já instalado. [amount] `null` = a fonte não informa. */
    data class NutrientFill(val foodId: String, val nutrient: NutrientId, val amount: Double?)

    /**
     * `true` se o alimento instalado é o mesmo item da base: mesmo id, mesma fonte, mesmo código na
     * fonte e mesma porção. Alimento que a pessoa importou com o id de um item da base, mas de outra
     * origem ou com outra porção, é dela e não é tocado (os valores são por porção: com outra porção,
     * os da base estariam errados).
     */
    fun isSameItem(installed: Food, base: Food): Boolean {
        val a = installed.source
        val b = base.source
        return installed.id == base.id && a != null && b != null && a.name == b.name && a.itemId == b.itemId &&
            installed.portionGrams == base.portionGrams
    }

    /**
     * Valores que a base tem e o alimento instalado ainda não: a chave que falta (mesmo que a base
     * diga "sem dado", para o alimento ficar com todas as chaves) e o desconhecido que a base passou
     * a conhecer. Valor conhecido no aparelho nunca é trocado.
     */
    fun missingNutrients(installed: List<Food>, base: List<Food>): List<NutrientFill> {
        val byId = installed.associateBy { it.id }
        return base.flatMap { item ->
            val mine = byId[item.id]?.takeIf { isSameItem(it, item) } ?: return@flatMap emptyList()
            item.nutrients.mapNotNull { (nutrient, amount) ->
                val known = nutrient in mine.nutrients
                when {
                    !known -> NutrientFill(item.id, nutrient, amount)
                    mine.nutrients[nutrient] == null && amount != null -> NutrientFill(item.id, nutrient, amount)
                    else -> null
                }
            }
        }
    }

    /**
     * As metas gravadas mais as de [calculated] que ainda não existem, na ordem de [Nutrients.all]
     * (meta de nutriente que o app não conhece vai para o fim, na ordem em que estava). `null` se
     * não falta nenhuma: nada a gravar.
     */
    fun withMissingTargets(stored: List<NutrientConstraint>, calculated: List<NutrientConstraint>): List<NutrientConstraint>? {
        val have = stored.map { it.nutrient }.toSet()
        val missing = calculated.filter { it.nutrient !in have && (it.min != null || it.max != null) }
        if (missing.isEmpty()) return null
        val order = Nutrients.all.withIndex().associate { (index, nutrient) -> nutrient.id to index }
        // sortedBy é estável: quem empata (os desconhecidos) mantém a ordem em que estava.
        return (stored + missing).sortedBy { order[it.nutrient] ?: Int.MAX_VALUE }
    }
}
