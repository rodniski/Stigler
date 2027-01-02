package app.stigler.core.workout

import java.text.Normalizer

/** Adivinha o padrão de movimento pelo nome do exercício (pt-BR). */
object MovementGuess {

    // A ordem importa: o primeiro padrão que casar vence.
    private val rules: List<Pair<Regex, Movement>> = listOf(
        "\\belevac(ao|oes) latera(l|is)\\b" to Movement.LATERAL_RAISE,
        "\\bprancha\\b" to Movement.CORE_HOLD,
        "\\bfarmer|\\bfazendeiro\\b" to Movement.CARRY,
        "\\btriceps\\b" to Movement.TRICEPS,
        "\\brosca" to Movement.CURL,
        "\\bagachamento|\\bleg press\\b|\\bafundo\\b|\\bpassada\\b" to Movement.SQUAT,
        "\\bterra\\b|\\bstiff\\b|\\bromeno\\b|\\belevacao pelvica\\b|\\bhip thrust\\b" to Movement.HINGE,
        "\\bremada" to Movement.PULL_HORIZONTAL,
        "\\bpuxada|\\bbarra fixa\\b|\\bpulldown\\b|\\bpull[- ]?up\\b" to Movement.PULL_VERTICAL,
        "\\bdesenvolvimento\\b|\\bmilitar\\b" to Movement.PUSH_VERTICAL,
        // "Flexão" de joelho, plantar etc. não é flexão de braço.
        "\\bsupino\\b|\\bflex(ao|oes)\\b(?!.*\\b(joelhos?|plantar|quadril|tronco|punhos?|pernas?)\\b)"
            to Movement.PUSH_HORIZONTAL,
    ).map { (pattern, movement) -> Regex(pattern) to movement }

    private val accents = Regex("\\p{Mn}+")

    fun fromName(name: String): Movement {
        val plain = Normalizer.normalize(name, Normalizer.Form.NFD).replace(accents, "").lowercase()
        return rules.firstOrNull { (regex, _) -> regex.containsMatchIn(plain) }?.second ?: Movement.OTHER
    }
}
