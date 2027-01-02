package app.stigler.ui.solver

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.stigler.R
import app.stigler.StiglerApp
import app.stigler.core.model.Nutrients
import app.stigler.core.sample.SampleDiet
import app.stigler.core.solver.DietSolution
import app.stigler.core.solver.NutrientTotal
import app.stigler.core.solver.OjAlgoDietSolver
import app.stigler.data.SolveRunEntity
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

private val ptBr: Locale = Locale.forLanguageTag("pt-BR")

private fun money(value: Double): String = NumberFormat.getCurrencyInstance(ptBr).format(value)

private fun millis(value: Double): String =
    NumberFormat.getNumberInstance(ptBr).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(value)

private fun quantity(value: Double): String =
    NumberFormat.getNumberInstance(ptBr).apply { maximumFractionDigits = 2 }.format(value)

private fun appVersion(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return "${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
}

@Composable
fun SolverRoute() {
    val context = LocalContext.current
    val app = context.applicationContext as StiglerApp
    val version = remember { appVersion(app) }
    val viewModel: SolverViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SolverViewModel(
                    daoProvider = { app.database.solveRunDao() },
                    solverFactory = { OjAlgoDietSolver() },
                    appVersion = version,
                )
            }
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    SolverScreen(
        state = state,
        appVersion = version,
        onSolve = viewModel::solveOnce,
        onBenchmark = { viewModel.benchmark() },
        onClear = viewModel::clearHistory,
        onCopy = {
            val report = buildReport(state, version, deviceDescription())
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText("Stigler", report))
        },
    )
}

private fun deviceDescription(): String =
    "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}" +
        " · ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"} · ${Runtime.getRuntime().availableProcessors()} núcleos"

@Composable
fun SolverScreen(
    state: SolverUiState,
    appVersion: String,
    onSolve: () -> Unit,
    onBenchmark: () -> Unit,
    onClear: () -> Unit,
    onCopy: () -> Unit,
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(appVersion) }
            item { Notice() }
            item { Actions(state, onSolve, onBenchmark, onCopy) }
            state.databaseError?.let { error ->
                item { ErrorCard(stringResource(R.string.erro_banco), error) }
            }
            state.crashText?.let { crash ->
                item { ErrorCard(stringResource(R.string.erro_solver), crash) }
            }
            state.solution?.let { solution ->
                item { ResultCard(solution, state.wallClockMillis) }
            }
            state.benchmark?.let { benchmark ->
                item { BenchmarkCard(benchmark) }
            }
            item { HistoryCard(state.history, state.totalRuns, state.isRunning, onClear) }
        }
    }
}

@Composable
private fun Header(appVersion: String) {
    Column {
        Text(stringResource(R.string.titulo), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.versao, appVersion))
        Text(
            stringResource(
                R.string.dispositivo,
                Build.MANUFACTURER,
                Build.MODEL,
                Build.VERSION.RELEASE,
                Build.VERSION.SDK_INT,
            ),
        )
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun Notice() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionTitle(stringResource(R.string.aviso_titulo))
            Text(SampleDiet.DISCLAIMER)
        }
    }
}

@Composable
private fun Actions(
    state: SolverUiState,
    onSolve: () -> Unit,
    onBenchmark: () -> Unit,
    onCopy: () -> Unit,
) {
    val isRunning = state.isRunning
    val hasSomethingToCopy = state.solution != null || state.crashText != null || state.databaseError != null
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onSolve, enabled = !isRunning, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.resolver))
        }
        OutlinedButton(onClick = onBenchmark, enabled = !isRunning, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.repetir))
        }
        TextButton(
            onClick = onCopy,
            enabled = !isRunning && hasSomethingToCopy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.copiar_relatorio))
        }
        if (isRunning) {
            Text(stringResource(R.string.resolvendo))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ErrorCard(title: String, details: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionTitle(title)
            SelectionContainer {
                Text(details, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ResultCard(solution: DietSolution, wallClockMillis: Double?) {
    SectionCard {
        SectionTitle(stringResource(R.string.resultado))
        when (solution) {
            is DietSolution.Solved -> SolvedContent(solution)
            is DietSolution.Infeasible -> Text(
                stringResource(R.string.sem_solucao),
                color = MaterialTheme.colorScheme.error,
            )
            is DietSolution.Failed -> SelectionContainer {
                Column {
                    Text(
                        stringResource(R.string.falha, solution.reason.name),
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(solution.message, fontFamily = FontFamily.Monospace)
                }
            }
        }
        Text(stringResource(R.string.tempo_solver, millis(solution.solveTimeMillis)))
        if (wallClockMillis != null) {
            Text(stringResource(R.string.tempo_relogio, millis(wallClockMillis)))
        }
    }
}

@Composable
private fun SolvedContent(solution: DietSolution.Solved) {
    Text(
        when {
            !solution.provenOptimal -> stringResource(R.string.solucao_viavel)
            solution.optimalityTolerance > 0 ->
                stringResource(R.string.solucao_otima_tolerancia, percent(solution.optimalityTolerance))
            else -> stringResource(R.string.solucao_otima)
        },
        style = MaterialTheme.typography.titleSmall,
    )
    Text(
        stringResource(R.string.custo_total, money(solution.totalCost)),
        style = MaterialTheme.typography.titleLarge,
    )
    HorizontalDivider()
    SectionTitle(stringResource(R.string.alimentos))
    solution.portions.forEach { portion ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(portion.foodName)
                Text(
                    stringResource(
                        if (portion.portions == 1.0) R.string.porcao_singular else R.string.porcao_plural,
                        quantity(portion.portions),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(money(portion.cost))
        }
    }
    HorizontalDivider()
    SectionTitle(stringResource(R.string.nutrientes))
    solution.nutrients.forEach { total -> NutrientRow(total) }
    HorizontalDivider()
}

@Composable
private fun NutrientRow(total: NutrientTotal) {
    val nutrient = Nutrients.find(total.nutrient)
    val min = total.min
    val max = total.max
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(nutrient?.name ?: total.nutrient.value, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.nutriente_total, quantity(total.knownAmount), nutrient?.unit ?: ""))
        Text(
            stringResource(
                R.string.nutriente_limites,
                if (min == null) "—" else quantity(min),
                if (max == null) "—" else quantity(max),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        if (!total.isComplete) {
            Text(
                stringResource(R.string.nutriente_parcial, total.foodsWithUnknownValue.size),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun BenchmarkCard(benchmark: BenchmarkSummary) {
    SectionCard {
        SectionTitle(stringResource(R.string.benchmark))
        Text(
            stringResource(
                R.string.benchmark_tempos,
                millis(benchmark.minMillis),
                millis(benchmark.medianMillis),
                millis(benchmark.maxMillis),
            ),
        )
        Text(stringResource(R.string.benchmark_iguais, benchmark.sameCostCount, benchmark.times))
    }
}

@Composable
private fun HistoryCard(
    history: List<SolveRunEntity>,
    totalRuns: Int,
    isRunning: Boolean,
    onClear: () -> Unit,
) {
    val dateFormat = remember {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM, ptBr)
    }
    SectionCard {
        SectionTitle(stringResource(R.string.historico, totalRuns))
        Text(stringResource(R.string.historico_dica), style = MaterialTheme.typography.bodySmall)
        if (history.isEmpty()) {
            Text(stringResource(R.string.historico_vazio))
        }
        history.forEach { run ->
            HorizontalDivider()
            Text("${dateFormat.format(Date(run.timestampMillis))} · ${run.status} · v${run.appVersion}")
            val cost = run.totalCost?.let { money(it) } ?: "—"
            Text("$cost · ${millis(run.solveTimeMillis)} ms")
            run.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        TextButton(onClick = onClear, enabled = !isRunning && totalRuns > 0) {
            Text(stringResource(R.string.limpar_historico))
        }
    }
}
