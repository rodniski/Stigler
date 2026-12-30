package app.stigler.core.price

import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

/** Valores fictícios, só para conferir a conta. */
class PriceMathTest {
    private fun food(price: Double?, portion: Double, yieldFactor: Double?) = Food(
        id = "ex",
        name = "Exemplo",
        portionGrams = portion,
        pricePerPortion = price,
        nutrients = emptyMap(),
        meals = setOf(Meal.ALMOCO),
        yieldFactor = yieldFactor,
    )

    // R$ 6 por kg cru, rende 2,5: 1 kg pronto custa 2,40, e 50 g custam 0,12.
    @Test
    fun porcaoProntaUsaORendimento() {
        assertEquals(0.12, PriceMath.portionPrice(food(null, 50.0, 2.5), 6.0), 1e-9)
    }

    // Carne que perde peso: R$ 40 por kg, rende 0,7: 100 g prontos custam 5,714...
    @Test
    fun rendimentoMenorQueUmEncareceAPorcao() {
        assertEquals(40.0 / 0.7 * 0.1, PriceMath.portionPrice(food(null, 100.0, 0.7), 40.0), 1e-9)
    }

    @Test
    fun semRendimentoValeUm() {
        assertEquals(1.0, PriceMath.portionPrice(food(null, 100.0, null), 10.0), 1e-9)
        assertEquals(1.0, PriceMath.portionPrice(food(null, 100.0, 0.0), 10.0), 1e-9)
    }

    @Test
    fun idaEVolta() {
        for (y in listOf(null, 0.7, 1.0, 2.5)) {
            val base = food(null, 25.0, y)
            val withPrice = base.copy(pricePerPortion = PriceMath.portionPrice(base, 18.9))
            assertEquals(18.9, PriceMath.pricePerKgBought(withPrice)!!, 1e-9)
        }
        assertNull(PriceMath.pricePerKgBought(food(null, 25.0, 1.0)))
    }
}
