package app.stigler.core.foods

import app.stigler.core.menu.MenuGenerator
import app.stigler.core.menu.MenuRequest
import app.stigler.core.menu.MenuResult
import app.stigler.core.model.Allergen
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Nutrient
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import app.stigler.core.solver.OjAlgoDietSolver
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class FoodBaseTest {

    private val foods = FoodBase.load()

    /** Metas fixas de um adulto, só para provar que a base fecha um cardápio. Não são recomendação. */
    private val targets = listOf(
        NutrientConstraint(Nutrients.ENERGY.id, min = 1900.0, max = 2100.0),
        NutrientConstraint(Nutrients.PROTEIN.id, min = 120.0),
        NutrientConstraint(Nutrients.FAT.id, min = 44.0, max = 78.0),
        NutrientConstraint(Nutrients.CARBS.id, min = 130.0),
        NutrientConstraint(Nutrients.FIBER.id, min = 28.0),
        NutrientConstraint(Nutrients.CALCIUM.id, min = 1000.0, max = 2500.0),
        NutrientConstraint(Nutrients.IRON.id, min = 8.0, max = 45.0),
        NutrientConstraint(Nutrients.VITAMIN_C.id, min = 90.0, max = 2000.0),
        NutrientConstraint(Nutrients.ZINC.id, min = 11.0, max = 40.0),
        NutrientConstraint(Nutrients.SODIUM.id, max = 2300.0),
        NutrientConstraint(Nutrients.VITAMIN_K.id, min = 120.0),
    )

    private val meatAndFish = setOf(
        FoodGroup.CARNE_BOVINA,
        FoodGroup.CARNE_SUINA,
        FoodGroup.AVES,
        FoodGroup.MIUDOS,
        FoodGroup.PEIXES,
    )

    /**
     * Alimentos em que a energia da fonte foge de 4·proteína + 4·carboidrato + 9·gordura por mais
     * de 25%. A USDA usa fatores de Atwater específicos de cada alimento, e o carboidrato dela é
     * "por diferença" (inclui fibra e ácidos orgânicos, que rendem menos de 4 kcal/g).
     */
    private val energyExceptions = mapOf(
        "agriao" to "folha com quase nada de energia: a USDA usa fatores menores para hortaliças (0,72)",
        "suco_de_limao" to "o carboidrato por diferença inclui o ácido cítrico, que rende menos de 4 kcal/g (0,69)",
    )

    @Test
    fun carregaComTamanhoEsperado() {
        assertEquals(152, foods.size)
        assertEquals(117, foods.count { it.source?.name == FoodBase.SOURCE_NAME })
        assertEquals(35, foods.count { it.source?.name == FoodBase.TACO_NAME })
        assertTrue(foods === FoodBase.load(), "load() deve devolver sempre a mesma lista.")
    }

    @Test
    fun idsUnicosEEstaveis() {
        assertEquals(foods.size, foods.map { it.id }.toSet().size)
        val pattern = Regex("[a-z][a-z0-9]*(_[a-z0-9]+)*")
        foods.forEach { assertTrue(pattern.matches(it.id), "id fora do padrão: ${it.id}") }
        assertEquals(foods.size, foods.map { it.name }.toSet().size, "Há nomes repetidos.")
    }

    @Test
    fun todoItemTemFonteLicencaGrupoPrecoERendimento() {
        val itemIds = HashSet<Pair<String, String>>()
        for (food in foods) {
            val source = assertNotNull(food.source, food.id)
            val itemId = assertNotNull(source.itemId, food.id)
            assertTrue(itemId.all { it.isDigit() } && itemIds.add(source.name to itemId), "código inválido ou repetido em ${food.id}")
            if (source.name == FoodBase.TACO_NAME) {
                assertEquals(FoodBase.TACO_LICENSE, source.license, food.id)
                assertEquals(FoodBase.TACO_URL, source.url, food.id)
                assertTrue(food.id.startsWith("taco_"), food.id)
            } else {
                assertEquals(FoodBase.SOURCE_NAME, source.name, food.id)
                assertEquals(FoodBase.SOURCE_LICENSE, source.license, food.id)
                assertEquals("https://fdc.nal.usda.gov/food-details/$itemId/nutrients", source.url, food.id)
            }

            assertNotNull(food.group, food.id)
            val price = assertNotNull(food.pricePerPortion, food.id)
            assertTrue(price > 0.0, "preço de ${food.id}")
            assertTrue(food.priceEstimated, "${food.id} deveria ter o preço marcado como estimado")
            val yieldFactor = assertNotNull(food.yieldFactor, food.id)
            assertTrue(yieldFactor > 0.0 && yieldFactor < 10.0, "rendimento de ${food.id}")
            assertTrue(!food.example, "${food.id} não é exemplo")
            assertTrue(food.meals.isNotEmpty(), "${food.id} sem refeição")
            assertTrue(food.portionGrams > 0.0, "porção de ${food.id}")
            val max = assertNotNull(food.maxPortionsPerDay, "${food.id} sem teto diário")
            assertTrue(max >= 1.0 && max * food.portionGrams <= 600.0, "teto diário de ${food.id}")
            assertTrue(food.name.isNotBlank() && food.shortName.isNotBlank(), food.id)
        }
    }

    @Test
    fun nutrientesConhecidosOuNulosNuncaNegativos() {
        val keys = Nutrients.all.map { it.id }.toSet()
        val macros = listOf(Nutrients.ENERGY, Nutrients.PROTEIN, Nutrients.CARBS, Nutrients.FAT)
        for (food in foods) {
            // Todas as chaves vêm escritas: o que a fonte não informa é null, não chave ausente.
            assertEquals(keys, food.nutrients.keys, food.id)
            food.nutrients.forEach { (id, value) ->
                assertTrue(value == null || (value.isFinite() && value >= 0.0), "$id de ${food.id}: $value")
            }
            macros.forEach { assertNotNull(food.nutrients[it.id], "${it.name} de ${food.id}") }
        }
        // A base tem de exercitar o "desconhecido": se nenhum item tiver null, desconfie do gerador.
        assertTrue(foods.any { food -> food.nutrients.values.any { it == null } })
    }

    @Test
    fun tacoSemDadoFicaNulo() {
        val taco = foods.filter { it.source?.name == FoodBase.TACO_NAME }
        // A TACO não tem vitamina K, folato, B12, D, E nem selênio: sem dado, nunca zero.
        val absent = listOf(
            Nutrients.VITAMIN_K, Nutrients.FOLATE, Nutrients.VITAMIN_B12, Nutrients.VITAMIN_D, Nutrients.VITAMIN_E, Nutrients.SELENIUM,
        )
        taco.forEach { food -> absent.forEach { assertNull(food.nutrients.getValue(it.id), "${it.name} de ${food.id}") } }
        // E tem, em todos os itens escolhidos, os minerais e as vitaminas B que ela analisa.
        val present = listOf(
            Nutrients.MAGNESIUM, Nutrients.PHOSPHORUS, Nutrients.POTASSIUM, Nutrients.COPPER, Nutrients.MANGANESE,
            Nutrients.THIAMIN, Nutrients.RIBOFLAVIN, Nutrients.NIACIN, Nutrients.VITAMIN_B6,
        )
        taco.forEach { food -> present.forEach { assertNotNull(food.nutrients.getValue(it.id), "${it.name} de ${food.id}") } }
        // "NA" e célula vazia na planilha viram nulo: fibra e vitamina C das carnes, por exemplo.
        val beef = taco.first { it.id == "taco_contra_file_grelhado" }
        assertNull(beef.nutrients.getValue(Nutrients.FIBER.id))
        assertNull(beef.nutrients.getValue(Nutrients.VITAMIN_C.id))
        // "Tr" (traço) é medido e vira zero.
        val pear = taco.first { it.id == "taco_pera" }
        assertEquals(0.0, pear.nutrients.getValue(Nutrients.SODIUM.id))
    }

    @Test
    fun energiaCoerenteComOsMacronutrientes() {
        val out = foods.mapNotNull { food ->
            val kcal = food.nutrients.getValue(Nutrients.ENERGY.id)!!
            val estimate = 4 * food.nutrients.getValue(Nutrients.PROTEIN.id)!! +
                4 * food.nutrients.getValue(Nutrients.CARBS.id)!! +
                9 * food.nutrients.getValue(Nutrients.FAT.id)!!
            val ratio = kcal / estimate
            if (ratio in 0.75..1.25) null else food.id to ratio
        }.toMap()
        assertEquals(
            energyExceptions.keys,
            out.keys,
            "Energia fora de 0,75 a 1,25 da conta dos macronutrientes: " +
                out.entries.joinToString { "${it.key} = ${"%.2f".format(Locale.ROOT, it.value)}" },
        )
    }

    @Test
    fun todoGrupoTemAlimento() {
        val present = foods.mapNotNull { it.group }.toSet()
        assertEquals((FoodGroup.entries - FoodGroup.OUTROS).toSet(), present - FoodGroup.OUTROS)
    }

    @Test
    fun alergenicosCoerentesComOGrupo() {
        for (food in foods) {
            if (Allergen.LACTOSE in food.allergens) assertTrue(Allergen.LEITE in food.allergens, food.id)
            when (food.group) {
                FoodGroup.LATICINIOS -> assertTrue(Allergen.LEITE in food.allergens, food.id)
                FoodGroup.PEIXES -> assertTrue(Allergen.PEIXE in food.allergens, food.id)
                FoodGroup.OVOS -> assertTrue(Allergen.OVO in food.allergens, food.id)
                else -> Unit
            }
        }
        Allergen.entries.filter { it != Allergen.CRUSTACEOS }.forEach { allergen ->
            assertTrue(foods.any { allergen in it.allergens }, "Nenhum alimento marcado com $allergen.")
        }
    }

    @Test
    fun vitaminasEMineraisVemDaFonteComValoresPlausiveis() {
        val byId = foods.associateBy { it.id }
        fun value(food: String, nutrient: Nutrient): Double = assertNotNull(byId.getValue(food).nutrients[nutrient.id], "$food ${nutrient.name}")
        // Valores por porção, conferidos contra o arquivo da fonte (USDA SR Legacy, por 100 g × porção,
        // com quatro algarismos significativos).
        // Fígado bovino, porção de 25 g: 7.730 µg de retinol por 100 g.
        assertEquals(1932.0, value("figado_bovino_na_frigideira", Nutrients.RETINOL))
        // Castanha-do-pará, porção de 5 g: 1.920 µg de selênio por 100 g.
        assertEquals(96.0, value("castanha_do_para", Nutrients.SELENIUM))
        // Semente de girassol, porção de 10 g: 35,2 mg de vitamina E por 100 g.
        assertEquals(3.52, value("semente_de_girassol", Nutrients.VITAMIN_E))
        // Retinol nunca passa da vitamina A total (RAE), a menos de arredondamento.
        for (food in foods) {
            val a = food.nutrients[Nutrients.VITAMIN_A.id] ?: continue
            val retinol = food.nutrients[Nutrients.RETINOL.id] ?: continue
            assertTrue(retinol <= a * 1.02 + 0.5, "${food.id}: retinol $retinol > vitamina A $a")
        }
        // Cada nutriente novo tem dado na maior parte da base: senão a meta não teria como fechar.
        for (nutrient in Nutrients.all) {
            val known = foods.count { it.nutrients[nutrient.id] != null }
            assertTrue(known >= foods.size * 0.7, "${nutrient.name}: só $known de ${foods.size} com dado")
        }
    }

    @Test
    fun notaDaFonteCitaOrigemELicenca() {
        assertTrue("USDA FoodData Central" in FoodBase.sourceNote)
        assertTrue("domínio público" in FoodBase.sourceNote)
        assertTrue("estimativas" in FoodBase.sourceNote)
        assertTrue("TACO" in FoodBase.sourceNote)
        assertTrue("citação da fonte" in FoodBase.sourceNote)
        assertTrue("https://fdc.nal.usda.gov/" in FoodBase.SOURCE_CITATION)
    }

    @Test
    fun fechaCardapioComABaseInteira() {
        menu("base inteira", foods)
    }

    @Test
    fun fechaCardapioSemLeiteNemLactose() {
        val allowed = foods.filter { Allergen.LEITE !in it.allergens && Allergen.LACTOSE !in it.allergens }
        assertTrue(allowed.size < foods.size)
        menu("sem leite nem lactose", allowed)
    }

    @Test
    fun fechaCardapioVegetariano() {
        val allowed = foods.filter { it.group !in meatAndFish }
        assertTrue(allowed.size < foods.size)
        menu("vegetariano", allowed)
    }

    /** Gera o cardápio com o solver real, confere que saiu e imprime para leitura humana. */
    private fun menu(label: String, allowed: List<Food>): MenuResult.Ok {
        val result = MenuGenerator(OjAlgoDietSolver()).generate(MenuRequest(allowed, targets))
        val ok = assertIs<MenuResult.Ok>(result, "Cardápio \"$label\" não fechou: $result")
        val byId = allowed.associateBy { it.id }
        val grams = ok.items.groupBy { it.foodId }.mapValues { (_, parts) -> parts.sumOf { it.grams } }
        val cost = ok.items.groupBy { it.foodId }.mapValues { (_, parts) -> parts.sumOf { it.cost } }
        println("== Cardápio de teste ($label): ${grams.size} alimentos, R$ ${"%.2f".format(Locale.ROOT, ok.totalCost)}" +
            " (preços estimados), ótimo comprovado = ${ok.provenOptimal}, ${ok.solveTimeMillis.toInt()} ms")
        grams.entries.sortedByDescending { it.value }.forEach { (id, g) ->
            println("   %-42s %5.0f g  R$ %5.2f".format(Locale.ROOT, byId.getValue(id).name, g, cost.getValue(id)))
        }
        println("   " + ok.nutrients.joinToString("; ") { total ->
            val nutrient = Nutrients.find(total.nutrient)!!
            "${nutrient.name} ${"%.0f".format(Locale.ROOT, total.knownAmount)} ${nutrient.unit}" +
                if (total.isComplete) "" else " (+ desconhecido)"
        })
        // Nenhum alimento passa do próprio teto, e nada de montanhas de um item só.
        grams.forEach { (id, g) ->
            val food = byId.getValue(id)
            assertTrue(g <= food.maxPortionsPerDay!! * food.portionGrams + 1e-6, "$id passou do teto: $g g")
        }
        return ok
    }
}
