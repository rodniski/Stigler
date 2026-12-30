package app.stigler.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SolveRunDao {
    @Insert
    suspend fun insert(run: SolveRunEntity)

    @Query("SELECT * FROM solve_runs ORDER BY timestampMillis DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<SolveRunEntity>>

    @Query("SELECT COUNT(*) FROM solve_runs")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM solve_runs")
    suspend fun clear()
}
