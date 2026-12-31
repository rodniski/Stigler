package app.stigler.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** Alimento importado pelo usuário (ou de exemplo). Nutrientes ficam em [FoodNutrientEntity]. */
@Entity(tableName = "foods")
data class FoodEntity(
    @PrimaryKey val id: String,
    val name: String,
    val shortName: String,
    val portionGrams: Double,
    /** `null` = preço desconhecido: o alimento fica fora do gerador. */
    val pricePerPortion: Double?,
    /** Nomes de [app.stigler.core.model.Meal] separados por vírgula. */
    val meals: String,
    val maxPortionsPerDay: Double?,
    val example: Boolean,
    val banned: Boolean,
    val position: Int,
    /** Nome de [app.stigler.core.model.FoodGroup]; `null` = não informado. */
    val foodGroup: String? = null,
    /** Nomes de [app.stigler.core.model.Allergen] separados por vírgula. */
    @ColumnInfo(defaultValue = "") val allergens: String = "",
    /** `true` = preço estimado, ainda não confirmado por uma compra. */
    @ColumnInfo(defaultValue = "0") val priceEstimated: Boolean = false,
    /** Gramas prontas por grama comprada; `null` = desconhecido. */
    val yieldFactor: Double? = null,
    val sourceName: String? = null,
    val sourceItemId: String? = null,
    val sourceLicense: String? = null,
    val sourceUrl: String? = null,
)

/**
 * Respostas do onboarding. Uma linha só ([id] = 1). Dado pessoal: fica no aparelho e no backup
 * que o próprio usuário exporta. Campo `null` = não respondido.
 */
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = 1,
    val weightKg: Double? = null,
    val heightCm: Double? = null,
    /** Data ISO (aaaa-mm-dd). */
    val birthDate: String? = null,
    /** Nome de `Sex`; só para o cálculo das metas. */
    val sex: String? = null,
    /** Nome de `Goal`. */
    val goal: String? = null,
    val trainingDays: Int? = null,
    /** Nomes de [app.stigler.core.model.Allergen] separados por vírgula. */
    @ColumnInfo(defaultValue = "") val allergens: String = "",
    /** Nomes de [app.stigler.core.model.FoodGroup] separados por vírgula. */
    @ColumnInfo(defaultValue = "") val avoidedGroups: String = "",
    /** `true` depois que o onboarding terminou (respondido ou pulado). */
    @ColumnInfo(defaultValue = "0") val done: Boolean = false,
    /** Nome de [app.stigler.core.profile.MenuStyle]; `null` = equilibrado. */
    val menuStyle: String? = null,
    /**
     * Refeições que a pessoa faz: nomes de [app.stigler.core.model.Meal] separados por vírgula.
     * Quem já usava o app antes de existir a escolha fica com as três de sempre (o padrão da
     * coluna, aplicado na migração 4 → 5), para a semana dele não mudar sozinha. Perfil novo
     * nasce com [DEFAULT_MEALS].
     */
    @ColumnInfo(defaultValue = LEGACY_MEALS) val meals: String = DEFAULT_MEALS,
) {
    companion object {
        /** Igual a `Meal.LEGACY`, escrito por extenso porque vai no esquema do banco. */
        const val LEGACY_MEALS = "ALMOCO,LANCHE,JANTAR"

        /** Igual a `Meal.DEFAULT`. */
        const val DEFAULT_MEALS = "CAFE,ALMOCO,LANCHE,JANTAR"
    }
}

/** Um nutriente de um alimento, por porção. [amount] `null` = DESCONHECIDO, nunca zero. */
@Entity(tableName = "food_nutrients", primaryKeys = ["foodId", "nutrientId"])
data class FoodNutrientEntity(
    val foodId: String,
    val nutrientId: String,
    val amount: Double?,
)

@Entity(tableName = "targets")
data class TargetEntity(
    @PrimaryKey val nutrientId: String,
    val min: Double?,
    val max: Double?,
    val position: Int,
)

/** Alimento travado: o gerador mantém pelo menos [portions] porções por dia. */
@Entity(tableName = "locks")
data class LockEntity(
    @PrimaryKey val foodId: String,
    val portions: Double,
)

/** Um alimento numa refeição de um dia do cardápio. [date] em ISO (2026-12-30). */
@Entity(tableName = "menu_items", indices = [Index("date")])
data class MenuItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val foodId: String,
    val meal: String,
    val portions: Double,
    val grams: Double,
    val cost: Double,
    val locked: Boolean,
    val eaten: Boolean,
)

/** A ficha de treino inteira, no formato `stigler.ficha` (uma linha só, id = 1). */
@Entity(tableName = "routine")
data class RoutineEntity(
    @PrimaryKey val id: Int = 1,
    val json: String,
)

@Entity(tableName = "sessions", indices = [Index("date")])
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val workoutId: String,
    val finished: Boolean,
)

/** Uma série registrada. [loadKg] `null` = peso do corpo. */
@Entity(tableName = "session_sets", indices = [Index("sessionId"), Index("exerciseId")])
data class SetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val setIndex: Int,
    val loadKg: Double?,
    val reps: Int,
    val rir: Int?,
)

/** Peso corporal de um dia. Fica só no aparelho e no backup do usuário. Nunca vale XP. */
@Entity(tableName = "weights")
data class WeightEntity(
    @PrimaryKey val date: String,
    val kg: Double,
)

/** XP concedido: no máximo um por data e motivo ([app.stigler.core.xp.XpReason]). */
@Entity(tableName = "xp_events", primaryKeys = ["date", "reason"])
data class XpEntity(
    val date: String,
    val reason: String,
)
