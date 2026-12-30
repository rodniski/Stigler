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
