package app.stigler.data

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
)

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
