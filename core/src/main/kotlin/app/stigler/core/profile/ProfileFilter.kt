package app.stigler.core.profile

import app.stigler.core.model.Allergen
import app.stigler.core.model.Food

/**
 * Tira do cardápio o que o perfil não pode ou não quer comer.
 *
 * Vale o que está marcado no alimento ([Food.allergens] e [Food.group]). Alimento sem marcação não
 * é barrado: a marcação vem da base de alimentos, e o filtro não adivinha ingrediente pelo nome.
 */
object ProfileFilter {

    /** `false` se o alimento tem alergênico marcado no perfil ou é de um grupo evitado. */
    fun allows(food: Food, profile: Profile): Boolean =
        blockedAllergens(food, profile).isEmpty() && !blockedByGroup(food, profile)

    /**
     * Por que o alimento ficou de fora, em texto curto, ou `null` se ele pode entrar. A alergia vem
     * antes do grupo.
     */
    fun blockedReason(food: Food, profile: Profile): String? {
        val allergens = blockedAllergens(food, profile)
        // Vírgula entre os itens: há rótulo que já tem "e" ("castanhas e nozes").
        if (allergens.isNotEmpty()) return "Contém ${allergens.joinToString(", ") { it.label.lowercase() }}."
        val group = food.group
        if (group != null && group in profile.avoidedGroups) return "Você não come ${group.label.lowercase()}."
        return null
    }

    /** Os alimentos que o perfil deixa entrar, na mesma ordem. */
    fun allowed(foods: List<Food>, profile: Profile): List<Food> = foods.filter { allows(it, profile) }

    /**
     * Alergênicos do alimento que batem com o perfil, na ordem de [Allergen].
     *
     * Quem marcou alergia a leite também fica sem os alimentos marcados só com lactose: lactose vem
     * do leite. O contrário não vale: intolerância a lactose não barra um derivado de leite que a
     * base marcou sem lactose.
     */
    private fun blockedAllergens(food: Food, profile: Profile): List<Allergen> =
        Allergen.entries.filter { allergen ->
            allergen in food.allergens &&
                (allergen in profile.allergens || (allergen == Allergen.LACTOSE && Allergen.LEITE in profile.allergens))
        }

    private fun blockedByGroup(food: Food, profile: Profile): Boolean =
        food.group != null && food.group in profile.avoidedGroups
}
