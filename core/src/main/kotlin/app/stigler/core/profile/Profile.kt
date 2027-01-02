package app.stigler.core.profile

import app.stigler.core.model.Allergen
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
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
 * Jeito de comer que a pessoa prefere. Muda a forma do cardápio, nunca os limites de segurança:
 * energia, proteína, fibra, vitaminas e minerais valem em todos.
 *
 * - [MORE_MEAT] pede carne todo dia ([MORE_MEAT_MIN_GRAMS]) e sobe os tetos de carne. Não é dieta
 *   só de carne: verdura, fruta e fibra continuam obrigatórias.
 * - [LOW_CARB] troca o mínimo de carboidrato por um teto ([LOW_CARB_MAX_FRACTION] da energia) e
 *   deixa a gordura chegar a [LOW_CARB_FAT_MAX_FRACTION] da energia. É moderado, não cetogênico.
 */
enum class MenuStyle(val label: String) {
    BALANCED("Equilibrado"),
    MORE_MEAT("Mais carne"),
    LOW_CARB("Pouco carboidrato"),
    ;

    companion object {
        /** Carne pronta para comer, por dia, no estilo [MORE_MEAT]. */
        const val MORE_MEAT_MIN_GRAMS = 300.0

        /** Teto de carboidrato no estilo [LOW_CARB], como fração da energia alvo. */
        const val LOW_CARB_MAX_FRACTION = 0.26

        /** Piso de carboidrato no estilo [LOW_CARB], em gramas: fica longe de dieta cetogênica. */
        const val LOW_CARB_MIN_GRAMS = 50.0

        /** Teto de gordura no estilo [LOW_CARB], como fração da energia alvo. */
        const val LOW_CARB_FAT_MAX_FRACTION = 0.50
    }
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
 * @property menuStyle jeito de comer preferido; ver [MenuStyle].
 * @property meals refeições que a pessoa faz, pelo menos [Meal.MIN_SELECTED]. O cardápio do dia é
 * dividido só entre elas.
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
    val menuStyle: MenuStyle = MenuStyle.BALANCED,
    val meals: Set<Meal> = Meal.DEFAULT,
)
