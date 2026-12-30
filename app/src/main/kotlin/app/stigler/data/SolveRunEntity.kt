package app.stigler.data

import androidx.room3.Entity
import androidx.room3.PrimaryKey

/** Uma execução do solver. [status]: SOLVED, INFEASIBLE, FAILED ou CRASH. */
@Entity(tableName = "solve_runs")
data class SolveRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMillis: Long,
    val status: String,
    val provenOptimal: Boolean?,
    val totalCost: Double?,
    val solveTimeMillis: Double,
    val foodsCount: Int,
    val appVersion: String,
    val message: String?,
)
