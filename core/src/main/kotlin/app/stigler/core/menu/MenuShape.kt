package app.stigler.core.menu

import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.NutrientId
import app.stigler.core.profile.MenuStyle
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

    /** Mais carne: os tetos de carne sobem para o mínimo diário caber com folga. */
    val moreMeat: List<GroupLimit> = defaults.map {
        when (it.group) {
            FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.PEIXES -> it.copy(maxGrams = 500.0)
            FoodGroup.AVES -> it.copy(maxGrams = 600.0)
            else -> it
        }
    }

    /** Pouco carboidrato: a energia vem mais de gordura, então ovo, castanha e óleo têm mais espaço. */
    val lowCarb: List<GroupLimit> = defaults.map {
        when (it.group) {
            FoodGroup.OVOS -> it.copy(maxGrams = 250.0)
            FoodGroup.OLEAGINOSAS -> it.copy(maxGrams = 90.0)
            FoodGroup.OLEOS -> it.copy(maxGrams = 60.0)
            else -> it
        }
    }

    /**
     * O que faz o centro do prato de almoço e de jantar: carne, ave, peixe, miúdos e ovos. Sem
     * isso o cardápio mais barato tira a proteína de leite em pó, aveia e sementes, e o almoço
     * vira macarrão com chuchu.
     */
    val proteinDish: Set<FoodGroup> = meat + FoodGroup.OVOS

    /** Quem não come nenhum dos grupos de [proteinDish] tem o feijão no centro do prato. */
    val proteinDishWithoutMeat: Set<FoodGroup> = setOf(FoodGroup.LEGUMINOSAS)

    /**
     * Gramas prontas de prato de proteína por almoço ou jantar que a pessoa faz: 100 g, uma porção
     * de carne ou dois ovos. Com as duas refeições são 200 g por dia. É regra de bom senso do
     * projeto, como os limites acima, e não recomendação nutricional; a meta de proteína é outra
     * conta, e continua valendo. "Mais carne" já pede 300 g de carne por dia, que é mais.
     *
     * A exigência é montada em [MealShape], junto das outras que dependem das refeições
     * escolhidas, porque é preferência: se o dia não fecha com ela, o cardápio sai sem.
     */
    const val PROTEIN_DISH_GRAMS_PER_MAIN_MEAL = 100.0

    /** Limite diário da soma de vários grupos (todas as carnes, por exemplo). */
    data class SetLimit(val key: String, val label: String, val groups: Set<FoodGroup>, val minGrams: Double? = null, val maxGrams: Double? = null)

    private fun hasMeat(foods: List<Food>) = foods.any { it.group in meat && it.pricePerPortion != null }

    /**
     * Limites que valem para um conjunto de alimentos e um estilo: [withoutMeat] se não sobrou
     * carne (qualquer que seja o estilo), senão os do [style].
     */
    fun limitsFor(foods: List<Food>, style: MenuStyle = MenuStyle.BALANCED): List<GroupLimit> = when {
        !hasMeat(foods) -> withoutMeat
        style == MenuStyle.MORE_MEAT -> moreMeat
        style == MenuStyle.LOW_CARB -> lowCarb
        else -> defaults
    }

    /** Cortes de carne: boi, porco, ave e peixe. Miúdos ficam de fora da conta do "mais carne". */
    val meatCuts: Set<FoodGroup> = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.PEIXES)

    /**
     * Limites sobre a soma de grupos. Só "mais carne" tem um, e só se houver corte de carne
     * disponível. Miúdos não contam: o cardápio mais barato já usa muito miúdo, e contar miúdo
     * deixaria o estilo sem efeito.
     */
    fun setLimitsFor(foods: List<Food>, style: MenuStyle = MenuStyle.BALANCED): List<SetLimit> =
        if (style == MenuStyle.MORE_MEAT && foods.any { it.group in meatCuts && it.pricePerPortion != null }) {
            listOf(SetLimit("carnes", "carne, sem contar miúdos", meatCuts, minGrams = MenuStyle.MORE_MEAT_MIN_GRAMS))
        } else {
            emptyList()
        }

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

    /** Quantas leguminosas diferentes cabem no dia quando elas são o prato de proteína. */
    const val LEGUME_DISH_MAX_FOODS = 2

    /** Estrutura do prato para um conjunto de alimentos. */
    data class Structure(val minPortionsIfUsed: Map<String, Double>, val countLimits: List<CountLimit>)

    /**
     * Traduz [rules] para os alimentos dados. O mínimo de uso nunca passa do teto do próprio
     * alimento (fígado, por exemplo, tem teto baixo por causa da vitamina A).
     */
    fun structure(foods: List<Food>): Structure {
        val mins = HashMap<String, Double>()
        val counts = ArrayList<CountLimit>()
        // Sem carne nem ovo o feijão é o prato de proteína do almoço e do jantar: cabem dois
        // tipos no dia, um para cada refeição.
        val legumesAreDish = MealShape.dishGroups(foods.filter { it.pricePerPortion != null && it.meals.isNotEmpty() }) == proteinDishWithoutMeat
        for (base in rules) {
            val rule = if (legumesAreDish && base.groups == proteinDishWithoutMeat) base.copy(maxFoods = LEGUME_DISH_MAX_FOODS) else base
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
        style: MenuStyle = MenuStyle.BALANCED,
    ): Pair<List<Food>, List<NutrientConstraint>> {
        val available = foods.filter { it.pricePerPortion != null && it.meals.isNotEmpty() }.mapNotNull { it.group }.toSet()
        val used = limitsFor(foods, style).filter { it.group in available }
        val sets = setLimitsFor(foods, style).filter { set -> set.groups.any { it in available } }
        if (used.isEmpty() && sets.isEmpty()) return foods to targets
        val ids = used.associate { it.group to idOf(it.group) }
        val shaped = foods.map { food ->
            val extra = HashMap<NutrientId, Double?>()
            ids[food.group]?.let { extra[it] = food.portionGrams }
            sets.filter { food.group in it.groups }.forEach { extra[idOf(it)] = food.portionGrams }
            if (extra.isEmpty()) food else food.copy(nutrients = food.nutrients + extra)
        }
        return shaped to targets +
            used.map { NutrientConstraint(ids.getValue(it.group), it.minGrams, it.maxGrams) } +
            sets.map { NutrientConstraint(idOf(it), it.minGrams, it.maxGrams) }
    }

    private const val SET_PREFIX = "conjunto_"

    fun idOf(set: SetLimit): NutrientId = NutrientId(SET_PREFIX + set.key + "_g")

    /**
     * Texto para o usuário quando um limite criado por [apply] trava o cardápio, ou `null` se o
     * [id] é de um nutriente de verdade.
     */
    fun describe(id: NutrientId, min: Boolean, foods: List<Food>, style: MenuStyle = MenuStyle.BALANCED): String? {
        val set = setLimitsFor(foods, style).firstOrNull { idOf(it) == id }
        val group = groupOf(id)
        val (what, limitMin, limitMax) = when {
            set != null -> Triple(set.label, set.minGrams, set.maxGrams)
            group != null -> limitsFor(foods, style).firstOrNull { it.group == group }.let { Triple(group.label.lowercase(), it?.minGrams, it?.maxGrams) }
            else -> return null
        }
        val grams = (if (min) limitMin else limitMax)?.toInt()
        return if (min) {
            "O mínimo de $grams g de $what por dia não fecha com as outras metas e os alimentos disponíveis." +
                if (set != null) " Em Ajustes, troque o estilo do cardápio para Equilibrado." else ""
        } else {
            "O teto de $grams g de $what por dia impede fechar as metas."
        }
    }
}
