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

/** Nutrientes conhecidos pelo app. A lista pode crescer; o solver aceita qualquer [NutrientId]. */
object Nutrients {
    val ENERGY = Nutrient(NutrientId("energia_kcal"), "Energia", "kcal")
    val PROTEIN = Nutrient(NutrientId("proteina_g"), "Proteína", "g")
    val CARBS = Nutrient(NutrientId("carboidrato_g"), "Carboidrato", "g")
    val FAT = Nutrient(NutrientId("gordura_g"), "Gordura", "g")
    val FIBER = Nutrient(NutrientId("fibra_g"), "Fibra", "g")
    val CALCIUM = Nutrient(NutrientId("calcio_mg"), "Cálcio", "mg")
    val IRON = Nutrient(NutrientId("ferro_mg"), "Ferro", "mg")
    val VITAMIN_C = Nutrient(NutrientId("vitamina_c_mg"), "Vitamina C", "mg")
    val SODIUM = Nutrient(NutrientId("sodio_mg"), "Sódio", "mg")
    val ZINC = Nutrient(NutrientId("zinco_mg"), "Zinco", "mg")
    val VITAMIN_K = Nutrient(NutrientId("vitamina_k_ug"), "Vitamina K", "µg")

    val all: List<Nutrient> = listOf(ENERGY, PROTEIN, CARBS, FAT, FIBER, CALCIUM, IRON, VITAMIN_C, SODIUM, ZINC, VITAMIN_K)

    private val byId: Map<NutrientId, Nutrient> = all.associateBy { it.id }

    fun find(id: NutrientId): Nutrient? = byId[id]
}
