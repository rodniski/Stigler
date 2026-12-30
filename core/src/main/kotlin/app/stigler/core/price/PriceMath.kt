package app.stigler.core.price

import app.stigler.core.model.Food

/**
 * Conversão entre o preço como se compra (R$ por kg, cru ou embalado) e o preço da porção pronta
 * para comer, que é o que o cardápio usa.
 *
 * O rendimento ([Food.yieldFactor]) é quantos gramas prontos saem de um grama comprado: arroz
 * cozido rende mais que 1, carne grelhada rende menos. Sem rendimento informado, vale 1.
 */
object PriceMath {
    /** Faixa aceita para o preço por kg digitado. Fora dela é quase certo erro de digitação. */
    val KG_PRICE_RANGE = 0.10..2000.0

    private fun yieldOf(food: Food): Double = food.yieldFactor?.takeIf { it > 0.0 } ?: 1.0

    /** Preço de uma porção pronta a partir do preço por kg na compra. */
    fun portionPrice(food: Food, pricePerKgBought: Double): Double =
        pricePerKgBought / yieldOf(food) * food.portionGrams / 1000.0

    /** Preço por kg na compra que corresponde ao preço da porção, ou `null` se não há preço. */
    fun pricePerKgBought(food: Food): Double? {
        val price = food.pricePerPortion ?: return null
        if (food.portionGrams <= 0.0) return null
        return price * yieldOf(food) * 1000.0 / food.portionGrams
    }
}
