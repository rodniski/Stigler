package app.stigler.ui.solver

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.stigler.core.sample.SampleDiet
import app.stigler.core.solver.DietSolution
import app.stigler.core.solver.DietSolver
import app.stigler.data.SolveRunDao
import app.stigler.data.SolveRunEntity
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BenchmarkSummary(
    val times: Int,
    val minMillis: Double,
    val medianMillis: Double,
    val maxMillis: Double,
    val sameCostCount: Int,
)

data class SolverUiState(
    val solution: DietSolution? = null,
    val wallClockMillis: Double? = null,
    val crashText: String? = null,
    val databaseError: String? = null,
    val benchmark: BenchmarkSummary? = null,
    val isRunning: Boolean = false,
    val history: List<SolveRunEntity> = emptyList(),
    val totalRuns: Int = 0,
)

private data class TimedSolution(val solution: DietSolution, val wallClockMillis: Double)

class SolverViewModel(
    daoProvider: () -> SolveRunDao,
    private val solverFactory: () -> DietSolver,
    private val appVersion: String,
) : ViewModel() {

    private val _state = MutableStateFlow(SolverUiState())
    val state: StateFlow<SolverUiState> = _state.asStateFlow()

    // Se o banco não abrir (ex.: biblioteca nativa do SQLite ausente), o erro vai para a tela
    // e o teste do solver continua funcionando sem histórico.
    private val dao: SolveRunDao? = try {
        daoProvider()
    } catch (t: Throwable) {
        reportDatabaseError(t)
        null
    }

    init {
        if (dao != null) {
            viewModelScope.launch {
                dao.observeRecent(HISTORY_LIMIT)
                    .catch { e -> reportDatabaseError(e) }
                    .collect { runs -> _state.update { it.copy(history = runs) } }
            }
            viewModelScope.launch {
                dao.observeCount()
                    .catch { e -> reportDatabaseError(e) }
                    .collect { count -> _state.update { it.copy(totalRuns = count) } }
            }
        }
    }

    fun solveOnce() = runGuarded {
        val result = withContext(Dispatchers.Default) { timedSolve(solverFactory()) }
        _state.update {
            it.copy(solution = result.solution, wallClockMillis = result.wallClockMillis)
        }
        save(toEntity(result.solution))
    }

    fun benchmark(times: Int = 10) = runGuarded {
        require(times > 0)
        val results = withContext(Dispatchers.Default) {
            val solver = solverFactory()
            List(times) { timedSolve(solver) }
        }
        val sorted = results.map { it.wallClockMillis }.sorted()
        val median = (sorted[(times - 1) / 2] + sorted[times / 2]) / 2.0
        val costs = results.mapNotNull { (it.solution as? DietSolution.Solved)?.totalCost }
        val reference = costs.firstOrNull()
        val same = if (reference == null) 0 else costs.count { abs(it - reference) < 1e-6 }
        val summary = BenchmarkSummary(times, sorted.first(), median, sorted.last(), same)
        val last = results.last()
        _state.update {
            it.copy(
                solution = last.solution,
                wallClockMillis = last.wallClockMillis,
                benchmark = summary,
            )
        }
        // Uma única linha-resumo; o tempo salvo é a mediana.
        save(
            toEntity(last.solution).copy(
                solveTimeMillis = median,
                message = "Repetição ${times}×: $same/$times com o mesmo custo",
            ),
        )
    }

    fun clearHistory() {
        val dao = dao ?: return
        viewModelScope.launch {
            try {
                dao.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                reportDatabaseError(t)
            }
        }
    }

    private fun runGuarded(block: suspend () -> Unit) {
        if (_state.value.isRunning) return
        _state.update {
            it.copy(
                isRunning = true,
                solution = null,
                wallClockMillis = null,
                crashText = null,
                databaseError = if (dao == null) it.databaseError else null,
                benchmark = null,
            )
        }
        viewModelScope.launch {
            val start = System.nanoTime()
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // Throwable de propósito: no ART, classe ausente vira Error e precisa aparecer na tela.
                val elapsed = millisSince(start)
                _state.update { it.copy(crashText = t.stackTraceToString()) }
                save(
                    SolveRunEntity(
                        timestampMillis = System.currentTimeMillis(),
                        status = "CRASH",
                        provenOptimal = null,
                        totalCost = null,
                        solveTimeMillis = elapsed,
                        foodsCount = 0,
                        appVersion = appVersion,
                        message = "${t.javaClass.name}: ${t.message}",
                    ),
                )
            } finally {
                _state.update { it.copy(isRunning = false) }
            }
        }
    }

    private fun timedSolve(solver: DietSolver): TimedSolution {
        val start = System.nanoTime()
        val solution = solver.solve(SampleDiet.problem)
        return TimedSolution(solution, millisSince(start))
    }

    private fun millisSince(startNanos: Long): Double = (System.nanoTime() - startNanos) / 1_000_000.0

    private fun toEntity(solution: DietSolution): SolveRunEntity {
        val solved = solution as? DietSolution.Solved
        val status = when (solution) {
            is DietSolution.Solved -> "SOLVED"
            is DietSolution.Infeasible -> "INFEASIBLE"
            is DietSolution.Failed -> "FAILED"
        }
        val message = (solution as? DietSolution.Failed)?.let { "${it.reason}: ${it.message}" }
        return SolveRunEntity(
            timestampMillis = System.currentTimeMillis(),
            status = status,
            provenOptimal = solved?.provenOptimal,
            totalCost = solved?.totalCost,
            solveTimeMillis = solution.solveTimeMillis,
            foodsCount = solved?.portions?.size ?: 0,
            appVersion = appVersion,
            message = message,
        )
    }

    private suspend fun save(run: SolveRunEntity) {
        val dao = dao ?: return
        try {
            dao.insert(run)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Throwable: falha de biblioteca nativa do SQLite é Error, não Exception.
            reportDatabaseError(t)
        }
    }

    private fun reportDatabaseError(error: Throwable) {
        _state.update { it.copy(databaseError = error.stackTraceToString()) }
    }

    private companion object {
        const val HISTORY_LIMIT = 10
    }
}
