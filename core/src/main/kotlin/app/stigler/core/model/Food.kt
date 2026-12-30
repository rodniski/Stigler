package app.stigler.core.model

/** Refeição do dia em que um alimento pode aparecer. */
enum class Meal(val label: String) {
    ALMOCO("Almoço"),
    LANCHE("Lanche"),
    JANTAR("Jantar"),
}

/**
 * Um alimento do usuário.
 *
 * @property portionGrams gramas de UMA porção, no peso pronto para comer.
 * @property pricePerPortion `null` = preço desconhecido: o alimento fica fora do gerador de cardápio.
 * @property nutrients quantidade por porção. `null` ou chave ausente = DESCONHECIDO, nunca zero.
 * @property meals refeições em que o alimento pode ser servido.
 * @property maxPortionsPerDay teto diário; `null` = sem limite.
 * @property example `true` = dado fictício de exemplo.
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
)
