package app.stigler.core.model

/**
 * Refeição do dia, na ordem em que acontece.
 *
 * O banco e o backup guardam o nome da constante. Por isso [ALMOCO], [LANCHE] e [JANTAR] não
 * mudam de nome, e [LANCHE] continua sendo o lanche da tarde.
 *
 * @property shortLabel rótulo para lugares estreitos; os dois lanches ficam iguais e só a ordem
 * do dia os separa.
 * @property main refeição principal (almoço e jantar). As outras são as leves: café, lanches e
 * ceia.
 * @property share peso da refeição na divisão do dia; ver `MealSplit`.
 */
enum class Meal(val label: String, val shortLabel: String, val main: Boolean, val share: Int) {
    CAFE("Café da manhã", "Café", false, 2),
    LANCHE_MANHA("Lanche da manhã", "Lanche", false, 1),
    ALMOCO("Almoço", "Almoço", true, 3),
    LANCHE("Lanche da tarde", "Lanche", false, 1),
    JANTAR("Jantar", "Jantar", true, 3),
    CEIA("Ceia", "Ceia", false, 1),
    ;

    companion object {
        /** Quantas refeições a pessoa precisa manter: com uma só não há o que dividir. */
        const val MIN_SELECTED = 2

        /** O que vem marcado para quem responde agora. */
        val DEFAULT: Set<Meal> = setOf(CAFE, ALMOCO, LANCHE, JANTAR)

        /** As três refeições de antes de a pessoa poder escolher. Valem para dados antigos. */
        val LEGACY: Set<Meal> = setOf(ALMOCO, LANCHE, JANTAR)

        /**
         * A escolha de refeições que vale: [chosen] se tem pelo menos [MIN_SELECTED], senão
         * [fallback]. O resultado sai na ordem do dia.
         */
        fun selection(chosen: Collection<Meal>?, fallback: Set<Meal> = DEFAULT): Set<Meal> {
            val set = chosen.orEmpty().toSet()
            return entries.filter { it in if (set.size >= MIN_SELECTED) set else fallback }.toSet()
        }
    }
}

/**
 * Um alimento do usuário.
 *
 * @property portionGrams gramas de UMA porção, no peso pronto para comer.
 * @property pricePerPortion `null` = preço desconhecido: o alimento fica fora do gerador de cardápio.
 * @property nutrients quantidade por porção. `null` ou chave ausente = DESCONHECIDO, nunca zero.
 * @property meals refeições em que o alimento pode ser servido, como foi informado. Quem só
 * nomeia almoço, lanche e jantar ganha as refeições novas pela regra de `MealFit`.
 * @property maxPortionsPerDay teto diário; `null` = sem limite.
 * @property example `true` = dado fictício de exemplo.
 * @property group grupo do alimento; `null` = não informado.
 * @property allergens alergênicos que o alimento contém.
 * @property priceEstimated `true` = o preço é uma estimativa, ainda não confirmada por uma compra.
 * @property yieldFactor gramas prontas para comer por grama comprada (carne crua com osso rende
 * menos de 1; arroz e feijão secos rendem mais de 1). `null` = desconhecido.
 * @property source de onde veio a composição nutricional; `null` = informada pelo usuário.
 */
data class Food(
    val id: String,
    val name: String,
    val shortName: String = name,
    val portionGrams: Double,
    val pricePerPortion: Double?,
    val nutrients: Map<NutrientId, Double?>,
    val meals: Set<Meal> = Meal.entries.toSet(),
    val maxPortionsPerDay: Double? = null,
    val example: Boolean = false,
    val group: FoodGroup? = null,
    val allergens: Set<Allergen> = emptySet(),
    val priceEstimated: Boolean = false,
    val yieldFactor: Double? = null,
    val source: FoodSource? = null,
)
