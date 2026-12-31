package app.stigler.ui.stig

import app.stigler.core.model.Nutrients
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class DisplayCaseTest {

    @Test
    fun tituloVaiParaCaixaAlta() {
        assertEquals("FALTAM 25 METAS", displayCase("Faltam 25 metas"))
        assertEquals("VITAMINA B12", displayCase("Vitamina B12"))
        assertEquals("SEM DADO", displayCase("sem dado"))
    }

    @Test
    fun unidadeDepoisDeNumeroFicaComoEsta() {
        assertEquals("≥ 164 g", displayCase("≥ 164 g"))
        assertEquals("≥ 420 mg", displayCase("≥ 420 mg"))
        assertEquals("≥ 2,4 µg", displayCase("≥ 2,4 µg"))
        assertEquals("700–3.000 µg", displayCase("700–3.000 µg"))
        // No meio da frase também, e sem engolir palavra que começa com a mesma letra.
        assertEquals("2,4 µg POR DIA", displayCase("2,4 µg por dia"))
        assertEquals("3 GEMAS", displayCase("3 gemas"))
        assertEquals("1.848–2.042 KCAL", displayCase("1.848–2.042 kcal"))
    }

    @Test
    fun microgramaNuncaViraMaiuscula() {
        // "µ" em caixa alta é o mi grego maiúsculo, que se lê como M: "µg" passaria por "MG".
        for (nutrient in Nutrients.all) {
            val shown = displayCase("≥ 55 ${nutrient.unit}")
            assertFalse('\u039C' in shown, shown)
            if (nutrient.unit == "µg") assertTrue(shown.endsWith(" µg"), shown)
        }
    }
}
