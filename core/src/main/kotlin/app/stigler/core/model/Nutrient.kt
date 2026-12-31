package app.stigler.core.model

/** Identificador estável de um nutriente (ex.: "energia_kcal"). */
@JvmInline
value class NutrientId(val value: String) {
    override fun toString(): String = value
}

/** Descrição de um nutriente para exibição. */
data class Nutrient(
    val id: NutrientId,
    val name: String,
    val unit: String,
)

/**
 * Nutrientes conhecidos pelo app. A lista pode crescer; o solver aceita qualquer [NutrientId].
 *
 * O que cada um mede é o que a base de alimentos traz (`tools/base-alimentos/gera.py`):
 * - [VITAMIN_A] é a vitamina A total, em equivalentes de atividade de retinol (RAE): retinol mais
 *   os carotenoides que o corpo converte. [RETINOL] é só a vitamina A pré-formada, a de origem
 *   animal; é sobre ela que existe limite máximo.
 * - [NIACIN] é a niacina pré-formada do alimento; a que o corpo faz a partir do triptofano não
 *   entra na conta.
 * - [FOLATE] é o folato em equivalentes de folato dietético (DFE).
 * - [VITAMIN_E] é o alfa-tocoferol.
 * - [VITAMIN_D] é a soma de D2 e D3.
 * - [VITAMIN_K] é a filoquinona (K1).
 *
 * Iodo não está na lista: nenhuma das duas fontes da base (USDA SR Legacy e TACO) traz o dado.
 */
object Nutrients {
    val ENERGY = Nutrient(NutrientId("energia_kcal"), "Energia", "kcal")
    val PROTEIN = Nutrient(NutrientId("proteina_g"), "Proteína", "g")
    val CARBS = Nutrient(NutrientId("carboidrato_g"), "Carboidrato", "g")
    val FAT = Nutrient(NutrientId("gordura_g"), "Gordura", "g")
    val FIBER = Nutrient(NutrientId("fibra_g"), "Fibra", "g")

    val VITAMIN_A = Nutrient(NutrientId("vitamina_a_ug"), "Vitamina A", "µg")
    val RETINOL = Nutrient(NutrientId("retinol_ug"), "Retinol", "µg")
    val THIAMIN = Nutrient(NutrientId("tiamina_mg"), "Tiamina (B1)", "mg")
    val RIBOFLAVIN = Nutrient(NutrientId("riboflavina_mg"), "Riboflavina (B2)", "mg")
    val NIACIN = Nutrient(NutrientId("niacina_mg"), "Niacina (B3)", "mg")
    val VITAMIN_B6 = Nutrient(NutrientId("vitamina_b6_mg"), "Vitamina B6", "mg")
    val FOLATE = Nutrient(NutrientId("folato_ug"), "Folato", "µg")
    val VITAMIN_B12 = Nutrient(NutrientId("vitamina_b12_ug"), "Vitamina B12", "µg")
    val VITAMIN_C = Nutrient(NutrientId("vitamina_c_mg"), "Vitamina C", "mg")
    val VITAMIN_D = Nutrient(NutrientId("vitamina_d_ug"), "Vitamina D", "µg")
    val VITAMIN_E = Nutrient(NutrientId("vitamina_e_mg"), "Vitamina E", "mg")
    val VITAMIN_K = Nutrient(NutrientId("vitamina_k_ug"), "Vitamina K", "µg")

    val CALCIUM = Nutrient(NutrientId("calcio_mg"), "Cálcio", "mg")
    val IRON = Nutrient(NutrientId("ferro_mg"), "Ferro", "mg")
    val MAGNESIUM = Nutrient(NutrientId("magnesio_mg"), "Magnésio", "mg")
    val PHOSPHORUS = Nutrient(NutrientId("fosforo_mg"), "Fósforo", "mg")
    val POTASSIUM = Nutrient(NutrientId("potassio_mg"), "Potássio", "mg")
    val ZINC = Nutrient(NutrientId("zinco_mg"), "Zinco", "mg")
    val COPPER = Nutrient(NutrientId("cobre_mg"), "Cobre", "mg")
    val MANGANESE = Nutrient(NutrientId("manganes_mg"), "Manganês", "mg")
    val SELENIUM = Nutrient(NutrientId("selenio_ug"), "Selênio", "µg")
    val SODIUM = Nutrient(NutrientId("sodio_mg"), "Sódio", "mg")

    /** Energia e macronutrientes, depois as vitaminas, depois os minerais. É a ordem das metas na tela. */
    val all: List<Nutrient> = listOf(
        ENERGY, PROTEIN, CARBS, FAT, FIBER,
        VITAMIN_A, RETINOL, THIAMIN, RIBOFLAVIN, NIACIN, VITAMIN_B6, FOLATE, VITAMIN_B12, VITAMIN_C, VITAMIN_D, VITAMIN_E, VITAMIN_K,
        CALCIUM, IRON, MAGNESIUM, PHOSPHORUS, POTASSIUM, ZINC, COPPER, MANGANESE, SELENIUM, SODIUM,
    )

    private val byId: Map<NutrientId, Nutrient> = all.associateBy { it.id }

    fun find(id: NutrientId): Nutrient? = byId[id]

    private val macros = setOf(ENERGY.id, PROTEIN.id, CARBS.id, FAT.id, FIBER.id)
    private val minerals = setOf(
        CALCIUM.id, IRON.id, MAGNESIUM.id, PHOSPHORUS.id, POTASSIUM.id, ZINC.id, COPPER.id, MANGANESE.id, SELENIUM.id, SODIUM.id,
    )

    /** A família do nutriente, ou `null` para um nutriente que o app não conhece. */
    fun family(id: NutrientId): NutrientFamily? = when {
        id in macros -> NutrientFamily.MACROS
        id in minerals -> NutrientFamily.MINERALS
        id in byId -> NutrientFamily.VITAMINS
        else -> null
    }
}

/**
 * Família de nutrientes: [MACROS] é a energia, os macronutrientes e a fibra. Serve só para a tela
 * se orientar quando as metas são muitas: cada meta continua sendo uma meta, com o seu progresso.
 */
enum class NutrientFamily(val label: String) {
    MACROS("Macros"),
    VITAMINS("Vitaminas"),
    MINERALS("Minerais"),
}
