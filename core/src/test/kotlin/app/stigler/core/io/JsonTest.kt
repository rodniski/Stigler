package app.stigler.core.io

import app.stigler.core.profile.Sex
import app.stigler.core.profile.Goal
import app.stigler.core.foods.FoodBase
import app.stigler.core.menu.MenuGenerator
import app.stigler.core.menu.MenuRequest
import app.stigler.core.menu.MenuResult
import app.stigler.core.model.Allergen
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.FoodSource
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

    /** Alimento fictício com todos os campos opcionais preenchidos. */
    private val tagged = Food(
        id = "ex_marcado",
        name = "Alimento marcado (exemplo)",
        shortName = "Marcado",
        portionGrams = 25.0,
        pricePerPortion = 0.5,
        nutrients = mapOf(NutrientId("proteina_g") to 2.0, NutrientId("ferro_mg") to null),
        meals = setOf(Meal.LANCHE),
        maxPortionsPerDay = 4.0,
        group = FoodGroup.CARNE_BOVINA,
        allergens = setOf(Allergen.LACTOSE, Allergen.LEITE, Allergen.GLUTEN),
        priceEstimated = true,
        yieldFactor = 0.7,
        source = FoodSource("Fonte de exemplo", "123", "Licença de exemplo", "https://example.org/123"),
    )

    @Test
    fun camposOpcionaisDoAlimento() {
        val result = ok(
            FoodsJson.decode(
                foodsJson(
                    """{$base,"preco_porcao":1,"grupo":"Carne_Bovina","alergenicos":["leite","LACTOSE"],
                        "preco_estimado":true,"rendimento":2.5,
                        "fonte":{"nome":"Fonte","id":"42","licenca":"Livre","url":"https://example.org","extra":1}}""",
                ),
            ),
        )
        assertTrue(result.warnings.isEmpty(), result.warnings.toString())
        val food = result.value.foods.single()
        assertEquals(FoodGroup.CARNE_BOVINA, food.group)
        assertEquals(setOf(Allergen.LEITE, Allergen.LACTOSE), food.allergens)
        assertTrue(food.priceEstimated)
        assertEquals(2.5, food.yieldFactor)
        assertEquals(FoodSource("Fonte", "42", "Livre", "https://example.org"), food.source)

        // Sem os campos, valem os padrões do modelo; a fonte pode vir só com nome e licença.
        val plain = ok(FoodsJson.decode(foodsJson("""{$base,"preco_porcao":1,"fonte":{"nome":"F","licenca":"L"}}""")))
            .value.foods.single()
        assertNull(plain.group)
        assertTrue(plain.allergens.isEmpty())
        assertTrue(!plain.priceEstimated)
        assertNull(plain.yieldFactor)
        assertEquals(FoodSource("F", null, "L", null), plain.source)
        assertNull(ok(FoodsJson.decode(foodsJson("""{$base,"preco_porcao":1}"""))).value.foods.single().source)
    }

    @Test
    fun grupoOuAlergenicoDesconhecidoViraAviso() {
        val result = ok(
            FoodsJson.decode(foodsJson("""{$base,"preco_porcao":1,"grupo":"insetos","alergenicos":["leite","mostarda"]}""")),
        )
        val food = result.value.foods.single()
        assertNull(food.group)
        assertEquals(setOf(Allergen.LEITE), food.allergens)
        assertEquals(2, result.warnings.size, result.warnings.toString())
        assertTrue(result.warnings.any { "insetos" in it } && result.warnings.any { "mostarda" in it })
    }

    @Test
    fun idaEVoltaDosCamposOpcionais() {
        val simple = tagged.copy(
            id = "ex_simples",
            group = null,
            allergens = emptySet(),
            priceEstimated = false,
            yieldFactor = null,
            source = null,
        )
        val file = FoodsFile(listOf(tagged, simple), emptyList(), example = false)
        val text = FoodsJson.encode(file)
        assertEquals(file, ok(FoodsJson.decode(text)).value)
        // O alimento sem os campos novos não ganha chaves novas.
        assertEquals(1, Regex("\"grupo\"").findAll(text).count())
        assertEquals(1, Regex("\"fonte\"").findAll(text).count())
        assertTrue("\"carne_bovina\"" in text && "\"preco_estimado\": true" in text)

        // A base embarcada passa inteira pela gravação e pela leitura, sem avisos.
        val base = FoodsFile(FoodBase.load(), emptyList(), example = false)
        val again = ok(FoodsJson.decode(FoodsJson.encode(base)))
        assertEquals(base, again.value)
        assertTrue(again.warnings.isEmpty(), again.warnings.toString())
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
        check("""{$base,"refeicoes":["brunch"]}""", "refeicoes", "brunch")
        check("""{$base,"nutrientes":{"ferro_mg":-2}}""", "ferro_mg", "nutrientes")
        check("""{$base,"nutrientes":[]}""", "nutrientes")
        check("""{$base,"max_porcoes_dia":"2"}""", "max_porcoes_dia")
        check("""{$base,"rendimento":0}""", "rendimento", "maior que zero")
        check("""{$base,"rendimento":"muito"}""", "rendimento")
        check("""{$base,"grupo":3}""", "grupo")
        check("""{$base,"alergenicos":"leite"}""", "alergenicos", "lista")
        check("""{$base,"preco_estimado":"sim"}""", "preco_estimado")
        check("""{$base,"fonte":"USDA"}""", "fonte")
        check("""{$base,"fonte":{"licenca":"L"}}""", "nome", "fonte")
        check("""{$base,"fonte":{"nome":"F"}}""", "licenca", "fonte")
        check("""{$base,"fonte":{"nome":"F","licenca":"L","id":42}}""", "id", "texto")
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
        foods = SampleData.foods.foods + tagged,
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
        val restored = ok(BackupJson.decode(BackupJson.encode(backup))).value
        assertEquals(backup, restored)
        // Grupo, alergênicos, preço estimado, rendimento e fonte sobrevivem ao backup.
        assertEquals(tagged, restored.foods.last())
        val withBase = backup.copy(foods = FoodBase.load())
        assertEquals(withBase, ok(BackupJson.decode(BackupJson.encode(withBase))).value)
        val empty = Backup("", "", emptyList(), emptyList(), emptySet(), null, emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(empty, ok(BackupJson.decode(BackupJson.encode(empty))).value)
        // Perfil fictício: respostas do onboarding vão e voltam, inclusive as não respondidas.
        val profile = BackupProfile(100.0, 170.0, "2000-01-01", Sex.FEMALE, Goal.GAIN_MUSCLE, 4, setOf(Allergen.LACTOSE, Allergen.SOJA), setOf(FoodGroup.MIUDOS), true, app.stigler.core.profile.MenuStyle.LOW_CARB)
        for (p in listOf(profile, BackupProfile(null, null, null, null, null, null, emptySet(), emptySet(), false))) {
            val withProfile = backup.copy(profile = p)
            assertEquals(withProfile, ok(BackupJson.decode(BackupJson.encode(withProfile))).value)
        }
    }

    /** Um backup como o app gravava antes das vitaminas e minerais novos: onze nutrientes, onze metas. */
    private val oldBackup = """
        {"formato": "stigler.backup", "versao": 1,
         "exportado_em": "2000-01-01T12:00:00Z", "versao_app": "0.0-exemplo",
         "alimentos": [
           {"id": "ex_arroz", "nome": "Arroz de exemplo", "porcao_g": 100, "preco_porcao": 0.5,
            "nutrientes": {"energia_kcal": 130, "proteina_g": 2.5, "carboidrato_g": 28, "gordura_g": 0.2,
                           "fibra_g": 1.6, "calcio_mg": 4, "ferro_mg": 0.1, "vitamina_c_mg": null,
                           "sodio_mg": 1, "zinco_mg": 0.5, "vitamina_k_ug": null}}],
         "metas": [
           {"nutriente": "energia_kcal", "min": 1900, "max": 2100}, {"nutriente": "proteina_g", "min": 120},
           {"nutriente": "carboidrato_g", "min": 130}, {"nutriente": "gordura_g", "min": 44, "max": 78},
           {"nutriente": "fibra_g", "min": 28}, {"nutriente": "calcio_mg", "min": 1000, "max": 2500},
           {"nutriente": "ferro_mg", "min": 8, "max": 45}, {"nutriente": "vitamina_c_mg", "min": 90, "max": 2000},
           {"nutriente": "sodio_mg", "max": 2300}, {"nutriente": "zinco_mg", "min": 11, "max": 40},
           {"nutriente": "vitamina_k_ug", "min": 120}],
         "banidos": ["ex_arroz"], "ficha": null,
         "cardapio": [{"data": "2000-01-01", "alimento": "ex_arroz", "refeicao": "almoco",
                       "porcoes": 2, "travado": false, "comido": true}],
         "sessoes": [], "pesos": [], "xp": []}
    """.trimIndent()

    @Test
    fun backupDeAntesDosNutrientesNovosContinuaSendoLido() {
        val result = ok(BackupJson.decode(oldBackup))
        assertTrue(result.warnings.isEmpty(), result.warnings.toString())
        val food = result.value.foods.single()
        // O que o arquivo não traz fica desconhecido: nem a chave aparece, e nada vira zero.
        assertEquals(11, food.nutrients.size)
        assertNull(food.nutrients[NutrientId("magnesio_mg")])
        assertTrue(NutrientId("magnesio_mg") !in food.nutrients)
        assertNull(food.nutrients.getValue(NutrientId("vitamina_c_mg")))
        assertEquals(11, result.value.targets.size)
        assertEquals(setOf("ex_arroz"), result.value.banned)
        assertEquals(1, result.value.menu.size)
        // Gravar de novo e ler dá o mesmo backup.
        assertEquals(result.value, ok(BackupJson.decode(BackupJson.encode(result.value))).value)
    }

    @Test
    fun nutrientesNovosVaoEVoltamSemAviso() {
        val keys = app.stigler.core.model.Nutrients.all.map { it.id.value }
        assertEquals(27, keys.size)
        // Um valor por chave, com um desconhecido no meio.
        val values = keys.mapIndexed { i, key -> "\"$key\": ${if (key == "selenio_ug") "null" else "${i + 0.5}"}" }.joinToString(", ")
        val targets = """[{"nutriente":"vitamina_d_ug","min":15},{"nutriente":"retinol_ug","max":3000},{"nutriente":"vitamina_b12_ug","min":2.4}]"""
        val result = ok(FoodsJson.decode(foodsJson("""{$base,"preco_porcao":1,"nutrientes":{$values}}""", targets)))
        assertTrue(result.warnings.isEmpty(), result.warnings.toString())
        val food = result.value.foods.single()
        assertEquals(keys.toSet(), food.nutrients.keys.map { it.value }.toSet())
        assertNull(food.nutrients.getValue(NutrientId("selenio_ug")))
        assertEquals(0.5, food.nutrients.getValue(NutrientId("energia_kcal")))
        assertEquals(2.4, result.value.targets.last().min)
        assertEquals(result.value, ok(FoodsJson.decode(FoodsJson.encode(result.value))).value)
        // A base embarcada inteira, com todos os nutrientes, vai e volta pelo backup sem aviso.
        val whole = backup.copy(foods = FoodBase.load())
        val again = ok(BackupJson.decode(BackupJson.encode(whole)))
        assertTrue(again.warnings.isEmpty(), again.warnings.toString())
        assertEquals(whole, again.value)
    }

    @Test
    fun refeicoesNovasNosArquivos() {
        // As seis chaves, com ou sem acento, e os nomes por extenso.
        val food = ok(
            FoodsJson.decode(
                foodsJson("""{$base,"preco_porcao":1,"refeicoes":["Café","lanche_manha","almoço","lanche da tarde","JANTAR","ceia"]}"""),
            ),
        ).value.foods.single()
        assertEquals(Meal.entries.toSet(), food.meals)
        val named = ok(FoodsJson.decode(foodsJson("""{$base,"preco_porcao":1,"refeicoes":["cafe_da_manha","lanche_da_manha"]}"""))).value
        assertEquals(setOf(Meal.CAFE, Meal.LANCHE_MANHA), named.foods.single().meals)
        // Ida e volta com as chaves novas.
        assertEquals(named, ok(FoodsJson.decode(FoodsJson.encode(named))).value)
        assertTrue("\"cafe\", \"lanche_manha\"" in FoodsJson.encode(named).replace("\n", " ").replace(Regex(" +"), " "))
        // Arquivo antigo, só com as três de antes, continua valendo como está escrito.
        val old = ok(FoodsJson.decode(foodsJson("""{$base,"preco_porcao":1,"refeicoes":["almoco","lanche","jantar"]}"""))).value
        assertEquals(Meal.LEGACY, old.foods.single().meals)
        assertError(FoodsJson.decode(foodsJson("""{$base,"refeicoes":["brunch"]}""")), "brunch", "cafe", "ceia")
    }

    @Test
    fun refeicoesDoPerfilNoBackup() {
        val answers = BackupProfile(null, null, null, null, null, null, emptySet(), emptySet(), true)
        // Cada escolha plausível vai e volta.
        for (meals in listOf(setOf(Meal.ALMOCO, Meal.JANTAR), Meal.LEGACY, Meal.DEFAULT, Meal.entries.toSet())) {
            val withMeals = backup.copy(profile = answers.copy(meals = meals))
            val text = BackupJson.encode(withMeals)
            val restored = ok(BackupJson.decode(text))
            assertTrue(restored.warnings.none { "refeicoes" in it }, restored.warnings.toString())
            assertEquals(withMeals, restored.value)
            assertEquals(meals, restored.value.profile!!.mealsOrLegacy)
        }
        val text = BackupJson.encode(backup.copy(profile = answers.copy(meals = Meal.entries.toSet())))
        assertTrue(
            Regex("\"refeicoes\":\\s*\\[\\s*\"cafe\",\\s*\"lanche_manha\",\\s*\"almoco\",\\s*\"lanche\",\\s*\"jantar\",\\s*\"ceia\"")
                .containsMatchIn(text.substringAfter("\"perfil\"")),
            text.takeLast(400),
        )
        // Cardápio com as refeições novas também vai e volta.
        val menu = Meal.entries.map { BackupMenuItem("2000-01-01", "ex_arroz", it, 1.0, locked = false, eaten = false) }
        assertEquals(menu, ok(BackupJson.decode(BackupJson.encode(backup.copy(menu = menu)))).value.menu)

        // Backup de antes da escolha: perfil sem o campo. Valem as três refeições de antes.
        val old = ok(BackupJson.decode(BackupJson.encode(backup.copy(profile = answers))))
        assertNull(old.value.profile!!.meals)
        assertEquals(Meal.LEGACY, old.value.profile!!.mealsOrLegacy)
        // Valor desconhecido vira aviso; com menos de duas válidas, vale a escolha padrão.
        val at = text.indexOf("\"perfil\"")
        val odd = ok(BackupJson.decode(text.take(at) + text.drop(at).replace(Regex("\"refeicoes\":\\s*\\[[^\\]]*\\]"), "\"refeicoes\": [\"brunch\", \"ceia\"]")))
        assertTrue(odd.warnings.any { "brunch" in it }, odd.warnings.toString())
        assertEquals(setOf(Meal.CEIA), odd.value.profile!!.meals)
        assertEquals(Meal.DEFAULT, odd.value.profile!!.mealsOrLegacy)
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
