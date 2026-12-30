package app.stigler.ui.solver

import app.stigler.core.sample.SampleDiet
import app.stigler.core.solver.DietProblem
import app.stigler.core.solver.DietSolution
import app.stigler.core.solver.DietSolver
import app.stigler.core.solver.OjAlgoDietSolver
import app.stigler.data.SolveRunDao
import app.stigler.data.SolveRunEntity
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SolverViewModelTest {

    private class FakeDao : SolveRunDao {
        val rows = MutableStateFlow<List<SolveRunEntity>>(emptyList())
        override suspend fun insert(run: SolveRunEntity) {
            rows.value = listOf(run.copy(id = rows.value.size + 1L)) + rows.value
        }
        override fun observeRecent(limit: Int): Flow<List<SolveRunEntity>> = rows.map { it.take(limit) }
        override fun observeCount(): Flow<Int> = rows.map { it.size }
        override suspend fun clear() {
            rows.value = emptyList()
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun SolverViewModel.awaitState(predicate: (SolverUiState) -> Boolean): SolverUiState =
        withTimeout(60_000) { state.first { !it.isRunning && predicate(it) } }

    @Test
    fun resolveDietaDeExemploESalvaNoHistorico() = runBlocking {
        val dao = FakeDao()
        val viewModel = SolverViewModel({ dao }, { OjAlgoDietSolver() }, "teste")

        viewModel.solveOnce()
        val state = viewModel.awaitState { it.solution != null && it.totalRuns == 1 }

        val solved = assertIs<DietSolution.Solved>(state.solution)
        assertTrue(solved.provenOptimal)
        assertNull(state.crashText)
        assertNull(state.databaseError)
        assertNotNull(state.wallClockMillis)
        assertEquals("SOLVED", state.history.single().status)
        assertEquals(solved.totalCost, state.history.single().totalCost)

        val report = buildReport(state, "teste", "aparelho de teste")
        assertTrue("Resultado: solução ótima" in report)
        assertTrue("parcial" in report, "nutriente com valor desconhecido precisa aparecer como parcial")
    }

    @Test
    fun relatorioInformaToleranciaSomenteQuandoHa() {
        val exact = assertIs<DietSolution.Solved>(OjAlgoDietSolver().solve(SampleDiet.problem))
        fun report(solved: DietSolution.Solved) =
            buildReport(SolverUiState(solution = solved), "teste", "aparelho de teste")

        assertTrue("Resultado: solução ótima\n" in report(exact))
        assertTrue("(tolerância de 3%)" in report(exact.copy(optimalityTolerance = 0.03)))
        assertTrue("(tolerância de 2,5%)" in report(exact.copy(optimalityTolerance = 0.025)))
    }

    @Test
    fun repeticaoRegistraUmaLinhaComTodasAsExecucoesIguais() = runBlocking {
        val dao = FakeDao()
        val viewModel = SolverViewModel({ dao }, { OjAlgoDietSolver() }, "teste")

        viewModel.benchmark(times = 5)
        val state = viewModel.awaitState { it.benchmark != null && it.totalRuns == 1 }

        val benchmark = assertNotNull(state.benchmark)
        assertEquals(5, benchmark.times)
        assertEquals(5, benchmark.sameCostCount)
        assertTrue(benchmark.minMillis <= benchmark.medianMillis && benchmark.medianMillis <= benchmark.maxMillis)
    }

    @Test
    fun classeAusenteNoSolverApareceNaTelaSemDerrubarOApp() = runBlocking {
        val dao = FakeDao()
        val broken = object : DietSolver {
            override fun solve(problem: DietProblem): DietSolution =
                throw NoClassDefFoundError("java/lang/management/ManagementFactory")
        }
        val viewModel = SolverViewModel({ dao }, { broken }, "teste")

        viewModel.solveOnce()
        val state = viewModel.awaitState { it.crashText != null && it.totalRuns == 1 }

        assertNull(state.solution)
        assertTrue("NoClassDefFoundError" in state.crashText.orEmpty())
        assertEquals("CRASH", state.history.single().status)
        assertTrue("ERRO NO SOLVER" in buildReport(state, "teste", "aparelho de teste"))
    }

    @Test
    fun bancoQuebradoNaoImpedeOSolver() = runBlocking {
        val viewModel = SolverViewModel(
            daoProvider = { throw UnsatisfiedLinkError("libsqliteJni.so") },
            solverFactory = { OjAlgoDietSolver() },
            appVersion = "teste",
        )

        viewModel.solveOnce()
        val state = viewModel.awaitState { it.solution != null }

        assertIs<DietSolution.Solved>(state.solution)
        assertNull(state.crashText)
        assertTrue("UnsatisfiedLinkError" in state.databaseError.orEmpty())
    }
}
