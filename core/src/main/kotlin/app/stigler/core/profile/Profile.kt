package app.stigler.core.profile

import app.stigler.core.model.Allergen
import app.stigler.core.model.FoodGroup
import java.time.LocalDate

/** Sexo usado SÓ na conta de gasto de energia e nas referências de vitaminas e minerais. */
enum class Sex(val label: String) {
    MALE("Masculino"),
    FEMALE("Feminino"),
}

/** O que a pessoa quer com a dieta. Muda a energia e a proteína; ver [TargetCalculator]. */
enum class Goal(val label: String) {
    LOSE_FAT("Perder gordura"),
    MAINTAIN("Manter"),
    GAIN_MUSCLE("Ganhar massa"),
}

/**
 * O que o onboarding pergunta. Tudo pode ser pulado: `null` = não informado, e nunca se usa zero
 * no lugar de "não sei". O perfil fica só no aparelho.
 *
 * @property birthDate a idade é calculada na hora da conta, a partir desta data.
 * @property trainingDays dias de treino por semana, de 0 a 7. Fora disso, vale o extremo mais
 * próximo.
 * @property allergens alergias e intolerâncias: alimento marcado com uma delas sai do cardápio.
 * @property avoidedGroups grupos de alimento que a pessoa não come.
 */
data class Profile(
    val weightKg: Double? = null,
    val heightCm: Double? = null,
    val birthDate: LocalDate? = null,
    val sex: Sex? = null,
    val goal: Goal = Goal.MAINTAIN,
    val trainingDays: Int = 3,
    val allergens: Set<Allergen> = emptySet(),
    val avoidedGroups: Set<FoodGroup> = emptySet(),
)
