package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.NutrientId
import app.stigler.core.solver.CountLimit
import app.stigler.core.solver.NutrientConstraint

/**
 * Limites de gramas por grupo de alimento, por dia, para o cardápio mais barato continuar sendo
 * um prato que alguém come. Sem isso o solver empilha tudo o que é barato e parecido (um quilo
 * de feijão, por exemplo).
 *
 * São regras de bom senso do projeto, não recomendação nutricional. O mínimo de verduras e de
 * frutas (350 g somados) fica perto dos 400 g por dia de frutas e hortaliças sugeridos pela OMS.
 *
 * Cada limite entra no problema como um "nutriente" a mais: as gramas do alimento contam para o
 * grupo dele. Assim o solver e o diagnóstico de "sem solução" tratam o limite como qualquer meta.
 */
object MenuShape {
    /** Limite diário de um grupo, em gramas prontas para comer. */
    data class GroupLimit(val group: FoodGroup, val minGrams: Double? = null, val maxGrams: Double? = null)

    val defaults: List<GroupLimit> = listOf(
        GroupLimit(FoodGroup.CEREAIS, maxGrams = 450.0),
        GroupLimit(FoodGroup.TUBERCULOS, maxGrams = 400.0),
        GroupLimit(FoodGroup.LEGUMINOSAS, maxGrams = 300.0),
        GroupLimit(FoodGroup.VERDURAS, minGrams = 200.0, maxGrams = 600.0),
        GroupLimit(FoodGroup.FRUTAS, minGrams = 150.0, maxGrams = 500.0),
        GroupLimit(FoodGroup.CARNE_BOVINA, maxGrams = 350.0),
        GroupLimit(FoodGroup.CARNE_SUINA, maxGrams = 350.0),
        GroupLimit(FoodGroup.AVES, maxGrams = 450.0),
        GroupLimit(FoodGroup.MIUDOS, maxGrams = 250.0),
        GroupLimit(FoodGroup.PEIXES, maxGrams = 350.0),
        GroupLimit(FoodGroup.OVOS, maxGrams = 200.0),
        GroupLimit(FoodGroup.LATICINIOS, maxGrams = 600.0),
        GroupLimit(FoodGroup.OLEAGINOSAS, maxGrams = 60.0),
        GroupLimit(FoodGroup.OLEOS, maxGrams = 40.0),
    )

    private val meat = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES)

    /** Sem nenhuma carne disponível, a proteína vem de feijões, ovos e leite: os tetos sobem. */
    val withoutMeat: List<GroupLimit> = defaults.map {
        when (it.group) {
            FoodGroup.LEGUMINOSAS -> it.copy(maxGrams = 600.0)
            FoodGroup.LATICINIOS -> it.copy(maxGrams = 900.0)
            FoodGroup.OVOS -> it.copy(maxGrams = 250.0)
            FoodGroup.OLEAGINOSAS -> it.copy(maxGrams = 90.0)
            else -> it
        }
    }

    /** Limites que valem para um conjunto de alimentos: [withoutMeat] se não sobrou carne. */
    fun limitsFor(foods: List<Food>): List<GroupLimit> =
        if (foods.none { it.group in meat && it.pricePerPortion != null }) withoutMeat else defaults

    /**
     * O prato como alguém monta: quantidade mínima quando o alimento entra e pouca variedade por
     * tipo. É preferência, não meta: se o dia não fechar assim, o app gera sem isto.
     *
     * @property minGramsIfUsed gramas mínimas de um alimento do grupo quando ele entra.
     * @property maxFoods quantos alimentos diferentes do conjunto [groups] cabem no dia.
     */
    data class Rule(val groups: Set<FoodGroup>, val minGramsIfUsed: Double?, val maxFoods: Int?)

    val rules: List<Rule> = listOf(
        Rule(setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.PEIXES), 100.0, 2),
        Rule(setOf(FoodGroup.MIUDOS), 50.0, 1),
        Rule(setOf(FoodGroup.LEGUMINOSAS), 100.0, 1),
        Rule(setOf(FoodGroup.CEREAIS), 50.0, 2),
        Rule(setOf(FoodGroup.TUBERCULOS), 100.0, 1),
        Rule(setOf(FoodGroup.VERDURAS), 50.0, 4),
        Rule(setOf(FoodGroup.FRUTAS), 100.0, 2),
        Rule(setOf(FoodGroup.LATICINIOS), null, 2),
        Rule(setOf(FoodGroup.OVOS), 50.0, 1),
        Rule(setOf(FoodGroup.OLEAGINOSAS), 10.0, 2),
        Rule(setOf(FoodGroup.OLEOS), null, 2),
    )

    /** Estrutura do prato para um conjunto de alimentos. */
    data class Structure(val minPortionsIfUsed: Map<String, Double>, val countLimits: List<CountLimit>)

    /**
     * Traduz [rules] para os alimentos dados. O mínimo de uso nunca passa do teto do próprio
     * alimento (fígado, por exemplo, tem teto baixo por causa da vitamina A).
     */
    fun structure(foods: List<Food>): Structure {
        val mins = HashMap<String, Double>()
        val counts = ArrayList<CountLimit>()
        for (rule in rules) {
            val members = foods.filter { it.group in rule.groups && it.pricePerPortion != null }
            if (members.isEmpty()) continue
            rule.minGramsIfUsed?.let { grams ->
                for (food in members) {
                    val wanted = kotlin.math.ceil(grams / food.portionGrams - 1e-9)
                    mins[food.id] = food.maxPortionsPerDay?.let { minOf(wanted, kotlin.math.floor(it + 1e-9)) } ?: wanted
                }
            }
            rule.maxFoods?.let { counts += CountLimit(members.map { it.id }.toSet(), it) }
        }
        return Structure(mins, counts)
    }

    private const val PREFIX = "grupo_"

    fun idOf(group: FoodGroup): NutrientId = NutrientId(PREFIX + group.name.lowercase() + "_g")

    /** Grupo de um limite criado por [apply], ou `null` se o id for de um nutriente de verdade. */
    fun groupOf(id: NutrientId): FoodGroup? =
        if (id.value.startsWith(PREFIX)) FoodGroup.entries.firstOrNull { idOf(it) == id } else null

    /**
     * Devolve os alimentos com as gramas contadas no grupo e as metas com os limites dos grupos
     * no fim. Um mínimo só entra se houver alimento com preço naquele grupo: grupo que o perfil
     * tirou do cardápio não pode travar o dia.
     */
    fun apply(
        foods: List<Food>,
        targets: List<NutrientConstraint>,
        limits: List<GroupLimit> = limitsFor(foods),
    ): Pair<List<Food>, List<NutrientConstraint>> {
        val available = foods.filter { it.pricePerPortion != null && it.meals.isNotEmpty() }.mapNotNull { it.group }.toSet()
        val used = limits.filter { it.group in available }
        if (used.isEmpty()) return foods to targets
        val ids = used.associate { it.group to idOf(it.group) }
        val shaped = foods.map { food ->
            val id = ids[food.group] ?: return@map food
            food.copy(nutrients = food.nutrients + (id to food.portionGrams))
        }
        return shaped to targets + used.map { NutrientConstraint(ids.getValue(it.group), it.minGrams, it.maxGrams) }
    }

    /** Texto para o usuário quando um limite de grupo trava o cardápio. */
    fun describe(group: FoodGroup, min: Boolean, limits: List<GroupLimit> = defaults): String {
        val limit = limits.firstOrNull { it.group == group }
        val grams = (if (min) limit?.minGrams else limit?.maxGrams)?.toInt()
        val what = group.label.lowercase()
        return if (min) {
            "O mínimo de $grams g de $what por dia não fecha com os alimentos disponíveis."
        } else {
            "O teto de $grams g de $what por dia impede fechar as metas."
        }
    }
}
