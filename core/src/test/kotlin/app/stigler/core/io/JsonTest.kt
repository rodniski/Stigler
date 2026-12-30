package app.stigler.core.io

import app.stigler.core.menu.MenuGenerator
import app.stigler.core.menu.MenuRequest
import app.stigler.core.menu.MenuResult
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.sample.SampleData
import app.stigler.core.solver.OjAlgoDietSolver
import app.stigler.core.workout.Movement
import app.stigler.core.xp.XpEvent
import app.stigler.core.xp.XpReason
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class JsonTest {

    private fun <T> ok(result: ImportResult<T>): ImportResult.Ok<T> =
        assertIs<ImportResult.Ok<T>>(result, result.toString())

    private fun assertError(result: ImportResult<*>, vararg fragments: String) {
        val message = assertIs<ImportResult.Error>(result, result.toString()).message
        fragments.forEach { assertTrue(it in message, "\"$it\" não está em: $message") }
    }

    private fun foodsJson(food: String, targets: String = "[]") =
        """{"formato":"stigler.alimentos","versao":1,"alimentos":[$food],"metas":$targets}"""

    private val base = """"id":"a","nome":"A","porcao_g":100"""

    private fun ficha(exercise: String, extra: String = "") =
        """{"formato":"stigler.ficha","versao":1,"nome":"F"$extra,
            "treinos":[{"id":"A","nome":"Treino A","dia_semana":1,"exercicios":[$exercise]}]}"""

    private val exercise = """"id":"supino","nome":"Supino","series":3,"min":8,"max":12"""

    @Test
    fun alimentosValidos() {
        val result = ok(
            FoodsJson.decode(
                "\uFEFF" + foodsJson(
                    """{$base,"preco_kg":20,"novidade":1,"nutrientes":{"proteina_g":2.5,"ferro_mg":null}}""",
                    """[{"nutriente":"proteina_g","min":150,"obs":"x"}]""",
                ),
            ),
        )
        val food = result.value.foods.single()
        assertEquals(2.0, food.pricePerPortion!!, 1e-9)
        assertEquals("A", food.shortName)
        assertEquals(Meal.entries.toSet(), food.meals)
        assertNull(food.nutrients.getValue(NutrientId("ferro_mg")))
        assertNull(food.nutrients[NutrientId("sodio_mg")])
        assertEquals(150.0, result.value.targets.single().min)
        assertTrue(result.warnings.isEmpty(), result.warnings.toString())
    }

    @Test
    fun avisos() {
        val result = ok(FoodsJson.decode(foodsJson("""{$base,"nutrientes":{"protena_g":1}}""", """[{"nutriente":"x"}]""")))
        assertNull(result.value.foods.single().pricePerPortion)
        assertEquals(3, result.warnings.size, result.warnings.toString())
    }

    @Test
    fun errosDeAlimentos() {
        fun check(food: String, vararg fragments: String) = assertError(FoodsJson.decode(foodsJson(food)), *fragments)
        check("""{$base},{$base}""", "id", "\"a\"", "repetido")
        check("""{"nome":"A","porcao_g":1}""", "id", "nº 1")
        check("""{"id":"a","porcao_g":1}""", "nome", "\"a\"")
        check("""{"id":"a","nome":"A"}""", "porcao_g")
        check("""{"id":"a","nome":"A","porcao_g":0}""", "porcao_g", "maior que zero")
        check("""{$base,"preco_porcao":-1}""", "preco_porcao", "negativo")
        check("""{$base,"preco_porcao":NaN}""", "preco_porcao")
        check("""{$base,"preco_porcao":1e999}""", "preco_porcao")
        check("""{$base,"preco_porcao":"1,50"}""", "preco_porcao")
        check("""{$base,"refeicoes":["ceia"]}""", "refeicoes", "ceia")
        check("""{$base,"nutrientes":{"ferro_mg":-2}}""", "ferro_mg", "nutrientes")
        check("""{$base,"nutrientes":[]}""", "nutrientes")
        check("""{$base,"max_porcoes_dia":"2"}""", "max_porcoes_dia")
        check("""3""", "alimentos")

        fun target(targets: String, vararg fragments: String) =
            assertError(FoodsJson.decode(foodsJson("""{$base}""", targets)), *fragments)
        target("""[{"min":1}]""", "nutriente")
        target("""[{"nutriente":"x","min":2,"max":1}]""", "min", "x")
        target("""[{"nutriente":"x","min":1},{"nutriente":"x","max":2}]""", "duas metas")
    }

    @Test
    fun errosGerais() {
        assertError(FoodsJson.decode("{"), "JSON")
        assertError(FoodsJson.decode("[]"), "objeto")
        assertError(FoodsJson.decode("""{"formato":"stigler.ficha","versao":1}"""), "formato")
        assertError(FoodsJson.decode("""{"formato":"stigler.alimentos"}"""), "versao")
        assertError(FoodsJson.decode("""{"formato":"stigler.alimentos","versao":2}"""), "Atualize o app")
        assertError(FoodsJson.decode("""{"formato":"stigler.alimentos","versao":1}"""), "alimentos")
        assertError(BackupJson.decode("""{"formato":"stigler.backup","versao":2}"""), "Atualize o app")
    }

    @Test
    fun fichaComChavesExtras() {
        val text = ficha(
            """{$exercise,"tipo":"repeticoes","por_lado":false,"rir_min":1,"rir_max":2,"descanso_s":120,
                "alternativa":"Flexão de braço","nota":"x"},
               {"id":"p","nome":"Prancha","tipo":"tempo","series":3,"min":20,"max":40,"movimento":"other"}""",
            ""","inicio":"2000-01-01","duracao_min":60,"equipamento":["x"],"aviso":"y","aquecimento":{"a":1},
                "fases":[{"n":1}],"progressao":{"tipo":"dupla","passo_carga_kg_min":1,"passo_carga_kg_max":2.5,"deload":{}}""",
        )
        val result = ok(RoutineJson.decode(text))
        assertTrue(result.warnings.isEmpty(), result.warnings.toString())
        assertEquals(2.5, result.value.loadStepKg)
        val (supino, prancha) = result.value.workouts.single().exercises
        assertEquals(Movement.PUSH_HORIZONTAL, supino.movement)
        assertEquals("Flexão de braço", supino.alternative)
        assertEquals(Movement.OTHER, prancha.movement)
        assertTrue(prancha.timed)
    }

    @Test
    fun errosDeFicha() {
        fun check(ex: String, vararg fragments: String) = assertError(RoutineJson.decode(ficha(ex)), *fragments)
        check("""{"id":"s","nome":"S","min":8,"max":12}""", "series", "\"s\"", "treino \"A\"")
        check("""{"id":"s","nome":"S","series":0,"min":8,"max":12}""", "series")
        check("""{"id":"s","nome":"S","series":2.5,"min":8,"max":12}""", "inteiro")
        check("""{"id":"s","nome":"S","series":3,"min":12,"max":8}""", "min")
        check("""{$exercise,"tipo":"x"}""", "tipo")
        check("""{$exercise,"rir_min":3,"rir_max":1}""", "rir_min")
        check("""{$exercise,"por_lado":"sim"}""", "por_lado")
        check("""{$exercise},{$exercise}""", "repetido")
        assertError(RoutineJson.decode(ficha("{$exercise}").replace("\"dia_semana\":1", "\"dia_semana\":8")), "dia_semana")
        assertError(
            RoutineJson.decode(ficha("{$exercise}", ""","progressao":{"passo_carga_kg_max":0}""")),
            "passo_carga_kg_max",
        )
        assertEquals(2.0, ok(RoutineJson.decode(ficha("{$exercise}"))).value.loadStepKg)
    }

    @Test
    fun idaEVoltaDeAlimentosEFicha() {
        assertEquals(SampleData.foods, ok(FoodsJson.decode(FoodsJson.encode(SampleData.foods))).value)
        assertEquals(SampleData.routine, ok(RoutineJson.decode(RoutineJson.encode(SampleData.routine))).value)
    }

    private val backup = Backup(
        exportedAt = "2000-01-01T12:00:00Z",
        appVersion = "0.0-exemplo",
        foods = SampleData.foods.foods,
        targets = SampleData.foods.targets,
        banned = setOf("ex_pao", "ex_ovo"),
        routine = SampleData.routine,
        menu = listOf(BackupMenuItem("2000-01-01", "ex_arroz", Meal.ALMOCO, 2.0, locked = true, eaten = false)),
        sessions = listOf(
            BackupSession("2000-01-01", "A", true, listOf(BackupSet("supino", 0, null, 10, null), BackupSet("supino", 1, 12.5, 8, 2))),
        ),
        weights = listOf(BackupWeight("2000-01-01", 100.0)),
        xp = XpReason.entries.map { XpEvent(LocalDate.of(2000, 1, 3), it) },
    )

    @Test
    fun idaEVoltaDoBackup() {
        assertEquals(backup, ok(BackupJson.decode(BackupJson.encode(backup))).value)
        val empty = Backup("", "", emptyList(), emptyList(), emptySet(), null, emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(empty, ok(BackupJson.decode(BackupJson.encode(empty))).value)
    }

    @Test
    fun errosDeBackup() {
        val text = BackupJson.encode(backup)
        assertError(BackupJson.decode(text.replace("\"data\": \"2000-01-01\"", "\"data\": \"01/01/2000\"")), "data")
        assertError(BackupJson.decode(text.replace("\"cardapio\"", "\"outro\"")), "cardapio")
        val warned = ok(BackupJson.decode(text.replace("\"week_closed\"", "\"novo_motivo\"")))
        assertEquals(3, warned.value.xp.size)
        assertTrue(warned.warnings.any { "novo_motivo" in it })
    }

    @Test
    fun exemplosDeDocsSaoValidos() {
        val foods = ok(FoodsJson.decode(File("../docs/exemplo-alimentos.json").readText())).value
        assertTrue(foods.example)
        assertIs<MenuResult.Ok>(MenuGenerator(OjAlgoDietSolver()).generate(MenuRequest(foods.foods, foods.targets)))

        val routine = ok(RoutineJson.decode(File("../docs/exemplo-ficha.json").readText()))
        assertTrue(routine.value.example)
        assertTrue(routine.warnings.isEmpty(), routine.warnings.toString())

        // Os blocos JSON do guia também precisam ser válidos.
        val blocks = Regex("```json\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
            .findAll(File("../docs/formatos.md").readText()).map { it.groupValues[1] }.toList()
        assertEquals(3, blocks.size)
        ok(FoodsJson.decode(blocks[0]))
        ok(RoutineJson.decode(blocks[1]))
        ok(BackupJson.decode(blocks[2]))
    }
}
