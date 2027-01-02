package app.stigler.ui.stig

import java.util.Locale

private val PT_BR = Locale.forLanguageTag("pt-BR")

/** Unidade de massa logo depois de um número: "75 g", "420 mg", "2,4 µg". */
private val MASS_UNIT = Regex("(?<=\\d) (g|mg|µg)(?![\\p{L}\\d])")

/**
 * Caixa alta dos títulos, menos a unidade de massa depois de um número ("75 g", "2,4 µg"). Em caixa
 * alta, "µg" vira "ΜG" (um mi grego maiúsculo, igual a um M) e passaria por miligrama.
 */
internal fun displayCase(text: String): String {
    val out = StringBuilder(text.length)
    var from = 0
    for (unit in MASS_UNIT.findAll(text)) {
        out.append(text.substring(from, unit.range.first).uppercase(PT_BR)).append(unit.value)
        from = unit.range.last + 1
    }
    return out.append(text.substring(from).uppercase(PT_BR)).toString()
}
