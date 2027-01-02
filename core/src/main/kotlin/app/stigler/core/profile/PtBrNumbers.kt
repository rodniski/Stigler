package app.stigler.core.profile

import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Números escritos em pt-BR: vírgula decimal e ponto de milhar. Os símbolos são fixados aqui, sem
 * depender do idioma do aparelho.
 */
internal object PtBrNumbers {

    private val symbols = DecimalFormatSymbols(Locale.ROOT).apply {
        decimalSeparator = ','
        groupingSeparator = '.'
    }

    private fun format(value: Double, pattern: String): String =
        // DecimalFormat não é seguro entre threads: um por chamada.
        DecimalFormat(pattern, symbols).apply { roundingMode = RoundingMode.HALF_UP }.format(value)

    /** Até [maxDecimals] casas, sem zeros sobrando: 1742.0 vira "1.742", 82.5 vira "82,5". */
    fun number(value: Double, maxDecimals: Int = 1): String =
        format(value, if (maxDecimals > 0) "#,##0." + "#".repeat(maxDecimals) else "#,##0")

    /** Sempre com [decimals] casas: 2.0 vira "2,0". */
    fun fixed(value: Double, decimals: Int): String =
        format(value, if (decimals > 0) "#,##0." + "0".repeat(decimals) else "#,##0")

    fun number(value: Int): String = format(value.toDouble(), "#,##0")

    /** De [min] a [max] casas: com 2 e 3, 1.78 vira "1,78" e 1.785 vira "1,785". */
    fun decimals(value: Double, min: Int, max: Int): String =
        format(value, "#,##0." + "0".repeat(min) + "#".repeat(max - min))

    /** "a", "a e b", "a, b e c". */
    fun list(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " e " + items.last()
    }
}
