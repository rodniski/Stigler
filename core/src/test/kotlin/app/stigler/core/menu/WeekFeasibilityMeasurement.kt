package app.stigler.core.menu

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.Allergen
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.NutrientId
import app.stigler.core.profile.Goal
import app.stigler.core.profile.MenuStyle
import app.stigler.core.profile.Profile
import app.stigler.core.profile.ProfileFilter
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.core.profile.Sex
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Medição, não teste: gera a semana com o solver de verdade para homem e mulher, cada objetivo,
 * cada estilo e as exclusões mais comuns, e grava uma linha por combinação. Serve para decidir, com
 * número, quais mínimos de [ReferenceIntakes] o gerador pode exigir.
 *
 * Só roda quando pedido, porque leva minutos:
 *
 * ```sh
 * STIGLER_MEDIR=tabela STIGLER_MEDIR_SAIDA=/caminho/medicao.tsv ./gradlew :core:test --tests '*WeekFeasibilityMeasurement*' --rerun
 * ```
 *
 * `STIGLER_MEDIR` diz quais metas o solver recebe:
 * - `tabela`: as do app, por [ReferenceIntakes.solverTargets];
 * - `tudo`: todos os mínimos exigidos, inclusive os que o app só acompanha;
 * - `tudo-vitamina_d_ug,vitamina_e_mg`: todos exigidos, menos os mínimos listados;
 * - `so-energia_kcal,proteina_g,...`: só as metas listadas.
 *
 * `STIGLER_MEDIR_BANIDOS` (opcional) são ids de alimentos banidos, separados por vírgula, para ver
 * quanto uma meta depende de um alimento só. Quando o primeiro dia não fecha, a última coluna traz
 * o diagnóstico de [InfeasibilityDiagnosis].
 *
 * `STIGLER_MEDIR_FILTRO` (opcional) é uma expressão regular sobre "MALE/LOSE_FAT/BALANCED/sem carne":
 * só as combinações que casam são geradas.
 *
 * `STIGLER_MEDIR_DIAS` (padrão 7) é quantos dias gerar. A semana é gerada como no app: cada dia
 * evita os dois alimentos mais caros e as duas bases do prato do dia anterior, com cara de prato
 * quando fecha. Os perfis são fictícios.
 */
class WeekFeasibilityMeasurement {

    private val today = LocalDate.of(2026, 12, 30)
    private val meat = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES)
    private val staples = setOf(FoodGroup.CEREAIS, FoodGroup.TUBERCULOS, FoodGroup.LEGUMINOSAS)

    private data class Exclusion(val label: String, val allergens: Set<Allergen> = emptySet(), val groups: Set<FoodGroup> = emptySet())

    private val exclusions = listOf(
        Exclusion("nada"),
        Exclusion("sem peixe", setOf(Allergen.PEIXE), setOf(FoodGroup.PEIXES)),
        Exclusion("sem leite", setOf(Allergen.LEITE, Allergen.LACTOSE)),
        Exclusion("sem carne", groups = meat),
    )

    private data class Row(val key: String, val text: String)

    @Test
    fun mede() {
        val mode = System.getenv("STIGLER_MEDIR")
        assumeTrue("Medição desligada: defina STIGLER_MEDIR.", !mode.isNullOrBlank())
        val days = System.getenv("STIGLER_MEDIR_DIAS")?.toIntOrNull() ?: 7
        val out = File(System.getenv("STIGLER_MEDIR_SAIDA") ?: "build/medicao-$mode.tsv")
        val banned = System.getenv("STIGLER_MEDIR_BANIDOS").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val filter = System.getenv("STIGLER_MEDIR_FILTRO")?.takeIf { it.isNotBlank() }?.let(::Regex)
        val pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceAtLeast(1))
        val jobs = ArrayList<Callable<Row>>()
        for (sex in Sex.entries) for (goal in Goal.entries) for (style in MenuStyle.entries) for (exclusion in exclusions) {
            val profile = if (sex == Sex.MALE) {
                Profile(82.0, 178.0, LocalDate.of(1992, 5, 1), sex, goal, 3, exclusion.allergens, exclusion.groups, style)
            } else {
                Profile(60.0, 165.0, LocalDate.of(1996, 5, 1), sex, goal, 3, exclusion.allergens, exclusion.groups, style)
            }
            if (filter != null && !filter.containsMatchIn("$sex/$goal/$style/${exclusion.label}")) continue
            jobs += Callable { week(mode!!, days, profile, exclusion.label, banned) }
        }
        val rows = pool.invokeAll(jobs).map { it.get() }
        pool.shutdown()
        out.parentFile?.mkdirs()
        out.writeText(
            "modo\tsexo\tobjetivo\testilo\texclusao\tdias_ok\tdias_com_prato\tcusto_semana\tms\talimentos_g_na_semana\tdiagnostico\n" +
                rows.joinToString("\n") { it.text } + "\n",
        )
        println("Medição \"$mode\" gravada em ${out.absolutePath}")
    }

    private fun solverTargets(mode: String, targets: List<NutrientConstraint>): List<NutrientConstraint> = when {
        mode == "tabela" -> ReferenceIntakes.solverTargets(targets)
        mode == "tudo" -> targets
        mode.startsWith("tudo-") -> {
            val loose = mode.removePrefix("tudo-").split(',').map { NutrientId(it.trim()) }.toSet()
            targets.mapNotNull { t -> if (t.nutrient !in loose) t else t.max?.let { t.copy(min = null) } }
        }
        mode.startsWith("so-") -> {
            val kept = mode.removePrefix("so-").split(',').map { NutrientId(it.trim()) }.toSet()
            targets.filter { it.nutrient in kept }
        }
        else -> error("STIGLER_MEDIR desconhecido: $mode")
    }

    private fun week(mode: String, days: Int, profile: Profile, exclusion: String, banned: Set<String>): Row {
        val start = System.nanoTime()
        val plan = TargetCalculator.calculate(profile, today)
        val allowed = ProfileFilter.allowed(FoodBase.load(), profile)
        val (foods, targets) = MenuShape.apply(allowed, solverTargets(mode, plan.targets), profile.menuStyle)
        val structure = MenuShape.structure(foods)
        val byId: Map<String, Food> = foods.associateBy { it.id }
        val generator = MenuGenerator(OjAlgoDietSolver())
        var ok = 0
        var shapedDays = 0
        var cost = 0.0
        val grams = HashMap<String, Double>()
        var avoid = emptySet<String>()
        var diagnosis = ""
        for (day in 0 until days) {
            fun request(avoiding: Set<String>) = MenuRequest(
                foods = foods,
                targets = targets,
                banned = banned,
                avoid = avoiding,
                optimalityTolerance = 0.03,
                timeLimitMillis = 4_000,
                minPortionsIfUsed = structure.minPortionsIfUsed,
                countLimits = structure.countLimits,
            )
            var shaped = generator.generateShaped(request(avoid))
            if (shaped.result !is MenuResult.Ok && avoid.isNotEmpty()) shaped = generator.generateShaped(request(emptySet()))
            val result = shaped.result
            if (result !is MenuResult.Ok) {
                avoid = emptySet()
                if (day == 0) {
                    val free = request(emptySet()).copy(minPortionsIfUsed = emptyMap(), countLimits = emptyList())
                    diagnosis = InfeasibilityDiagnosis.diagnose(free, OjAlgoDietSolver()).blocking.joinToString(" | ") { limit ->
                        limit.nutrient?.let { MenuShape.describe(it, limit.side == Side.MIN, foods, profile.menuStyle) } ?: limit.text
                    }
                }
                continue
            }
            ok++
            if (shaped.structured) shapedDays++
            cost += result.totalCost
            val perFood = result.items.groupBy { it.foodId }
            perFood.forEach { (id, items) -> grams.merge(id, items.sumOf { it.grams }, Double::plus) }
            val priciest = perFood.mapValues { (_, v) -> v.sumOf { it.cost } }.entries.sortedByDescending { it.value }.take(2).map { it.key }
            val bases = perFood.filterKeys { byId.getValue(it).group in staples }.mapValues { (_, v) -> v.sumOf { it.grams } }
                .entries.sortedByDescending { it.value }.take(2).map { it.key }
            avoid = (priciest + bases).toSet()
        }
        val millis = (System.nanoTime() - start) / 1_000_000
        val list = grams.entries.sortedByDescending { it.value }.joinToString(" ") { "${it.key}=${it.value.toInt()}" }
        val key = "${profile.sex}/${profile.goal}/${profile.menuStyle}/$exclusion"
        return Row(
            key,
            listOf(mode, profile.sex!!.label, profile.goal.label, profile.menuStyle.label, exclusion, "$ok/$days", "$shapedDays/$days",
                String.format(Locale.ROOT, "%.2f", cost), millis.toString(), list, diagnosis).joinToString("\t"),
        )
    }
}
