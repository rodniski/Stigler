package app.stigler.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StiglerDao {
    // Alimentos e metas
    @Query("SELECT * FROM foods ORDER BY position, id")
    fun observeFoods(): Flow<List<FoodEntity>>

    @Query("SELECT * FROM foods ORDER BY position, id")
    suspend fun foods(): List<FoodEntity>

    @Query("SELECT * FROM food_nutrients")
    fun observeFoodNutrients(): Flow<List<FoodNutrientEntity>>

    @Query("SELECT * FROM food_nutrients")
    suspend fun foodNutrients(): List<FoodNutrientEntity>

    @Query("SELECT * FROM targets ORDER BY position")
    fun observeTargets(): Flow<List<TargetEntity>>

    @Query("SELECT * FROM targets ORDER BY position")
    suspend fun targets(): List<TargetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoods(items: List<FoodEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoodNutrients(items: List<FoodNutrientEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTargets(items: List<TargetEntity>)

    @Query("DELETE FROM foods")
    suspend fun clearFoods()

    @Query("DELETE FROM food_nutrients")
    suspend fun clearFoodNutrients()

    @Query("DELETE FROM targets")
    suspend fun clearTargets()

    @Query("UPDATE foods SET banned = :banned WHERE id = :foodId")
    suspend fun setBanned(foodId: String, banned: Boolean)

    @Query("UPDATE foods SET pricePerPortion = :pricePerPortion, priceEstimated = :estimated WHERE id = :foodId")
    suspend fun setPrice(foodId: String, pricePerPortion: Double?, estimated: Boolean)

    /** Refaz o custo do que ainda não foi comido; o que já foi registrado fica com o preço do dia. */
    @Query("UPDATE menu_items SET cost = portions * :pricePerPortion WHERE foodId = :foodId AND eaten = 0")
    suspend fun repriceMenu(foodId: String, pricePerPortion: Double)

    // Perfil
    @Query("SELECT * FROM profile WHERE id = 1")
    fun observeProfile(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = 1")
    suspend fun profile(): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: ProfileEntity)

    @Query("DELETE FROM profile")
    suspend fun clearProfile()

    // Travas
    @Query("SELECT * FROM locks")
    fun observeLocks(): Flow<List<LockEntity>>

    @Query("SELECT * FROM locks")
    suspend fun locks(): List<LockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLocks(items: List<LockEntity>)

    @Query("DELETE FROM locks WHERE foodId = :foodId")
    suspend fun deleteLock(foodId: String)

    @Query("DELETE FROM locks")
    suspend fun clearLocks()

    // Cardápio
    @Query("SELECT * FROM menu_items WHERE date BETWEEN :from AND :to ORDER BY date, id")
    fun observeMenu(from: String, to: String): Flow<List<MenuItemEntity>>

    @Query("SELECT * FROM menu_items WHERE date BETWEEN :from AND :to ORDER BY date, id")
    suspend fun menu(from: String, to: String): List<MenuItemEntity>

    @Query("SELECT * FROM menu_items ORDER BY date, id")
    suspend fun allMenu(): List<MenuItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMenu(items: List<MenuItemEntity>)

    @Query("DELETE FROM menu_items WHERE date = :date")
    suspend fun deleteMenu(date: String)

    @Query("DELETE FROM menu_items WHERE id = :id")
    suspend fun deleteMenuItem(id: Long)

    @Query("DELETE FROM menu_items")
    suspend fun clearMenu()

    @Query("UPDATE menu_items SET eaten = :eaten WHERE id = :id")
    suspend fun setEaten(id: Long, eaten: Boolean)

    @Query("UPDATE menu_items SET eaten = :eaten WHERE date = :date AND meal = :meal")
    suspend fun setMealEaten(date: String, meal: String, eaten: Boolean)

    @Query("UPDATE menu_items SET locked = :locked WHERE foodId = :foodId AND date >= :fromDate")
    suspend fun setMenuLocked(foodId: String, fromDate: String, locked: Boolean)

    // Ficha
    @Query("SELECT * FROM routine WHERE id = 1")
    fun observeRoutine(): Flow<RoutineEntity?>

    @Query("SELECT * FROM routine WHERE id = 1")
    suspend fun routine(): RoutineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutine(item: RoutineEntity)

    @Query("DELETE FROM routine")
    suspend fun clearRoutine()

    // Treinos
    @Query("SELECT * FROM sessions WHERE date BETWEEN :from AND :to ORDER BY date, id")
    fun observeSessions(from: String, to: String): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE date BETWEEN :from AND :to ORDER BY date, id")
    suspend fun sessions(from: String, to: String): List<SessionEntity>

    @Query("SELECT * FROM sessions ORDER BY date, id")
    suspend fun allSessions(): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE date = :date AND workoutId = :workoutId ORDER BY id DESC LIMIT 1")
    suspend fun session(date: String, workoutId: String): SessionEntity?

    @Insert
    suspend fun insertSession(item: SessionEntity): Long

    @Query("UPDATE sessions SET finished = 1 WHERE id = :id")
    suspend fun finishSession(id: Long)

    @Query("DELETE FROM sessions")
    suspend fun clearSessions()

    @Query("SELECT * FROM session_sets WHERE sessionId = :sessionId ORDER BY exerciseId, setIndex")
    fun observeSets(sessionId: Long): Flow<List<SetEntity>>

    @Query("SELECT * FROM session_sets ORDER BY sessionId, exerciseId, setIndex")
    suspend fun allSets(): List<SetEntity>

    /** Séries da sessão mais recente (antes de [beforeSessionId]) em que o exercício apareceu. */
    @Query(
        "SELECT * FROM session_sets WHERE exerciseId = :exerciseId AND sessionId = (" +
            "SELECT MAX(sessionId) FROM session_sets WHERE exerciseId = :exerciseId AND sessionId < :beforeSessionId" +
            ") ORDER BY setIndex",
    )
    suspend fun lastSets(exerciseId: String, beforeSessionId: Long): List<SetEntity>

    @Query("DELETE FROM session_sets WHERE sessionId = :sessionId AND exerciseId = :exerciseId AND setIndex = :setIndex")
    suspend fun deleteSet(sessionId: Long, exerciseId: String, setIndex: Int)

    @Query("DELETE FROM session_sets WHERE sessionId = :sessionId AND exerciseId = :exerciseId")
    suspend fun deleteSets(sessionId: Long, exerciseId: String)

    @Insert
    suspend fun insertSet(item: SetEntity)

    @Insert
    suspend fun insertSets(items: List<SetEntity>)

    @Query("DELETE FROM session_sets")
    suspend fun clearSets()

    // Peso
    @Query("SELECT * FROM weights ORDER BY date DESC")
    fun observeWeights(): Flow<List<WeightEntity>>

    @Query("SELECT * FROM weights ORDER BY date")
    suspend fun weights(): List<WeightEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWeights(items: List<WeightEntity>)

    @Query("DELETE FROM weights WHERE date = :date")
    suspend fun deleteWeight(date: String)

    @Query("DELETE FROM weights")
    suspend fun clearWeights()

    // XP
    @Query("SELECT * FROM xp_events ORDER BY date")
    fun observeXp(): Flow<List<XpEntity>>

    @Query("SELECT * FROM xp_events ORDER BY date")
    suspend fun xp(): List<XpEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertXp(items: List<XpEntity>)

    @Query("DELETE FROM xp_events")
    suspend fun clearXp()
}
