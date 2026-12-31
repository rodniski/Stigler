package app.stigler.core.menu

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.sample.SampleData
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

/** Alimentos fictícios, em números redondos, só para exercitar a divisão. */
class MealSplitTest {
    private val main = setOf(Meal.ALMOCO, Meal.JANTAR)
    private val snack = setOf(Meal.LANCHE)
    private val all = Meal.entries.toSet()

    private fun food(id: String, protein: Double?, meals: Set<Meal>, group: FoodGroup? = null, grams: Double = 100.0) =
        Food(id, id, portionGrams = grams, pricePerPortion = 1.0, nutrients = mapOf(Nutrients.PROTEIN.id to protein), meals = meals, group = group)

    /** Um dia comum: prato de almoço e jantar e seis alimentos de lanche. */
    private val day = listOf(
        food("arroz", 3.0, main, FoodGroup.CEREAIS),
        food("feijao", 6.0, main, FoodGroup.LEGUMINOSAS),
        food("frango", 30.0, main, FoodGroup.AVES),
        food("couve", 1.0, main, FoodGroup.VERDURAS),
        food("ovo", 6.0, Meal.LEGACY, FoodGroup.OVOS, grams = 50.0),
        food("leite", 6.0, snack, FoodGroup.LATICINIOS),
        food("iogurte", 8.0, snack, FoodGroup.LATICINIOS),
        food("banana", 1.0, snack, FoodGroup.FRUTAS),
        food("laranja", 1.0, snack, FoodGroup.FRUTAS),
        food("pao", 5.0, snack, FoodGroup.CEREAIS, grams = 50.0),
        food("amendoim", 5.0, snack, FoodGroup.OLEAGINOSAS, grams = 20.0),
    ).associateBy { it.id }

    private val portions = mapOf(
        "arroz" to 4.0, "feijao" to 2.0, "frango" to 3.0, "couve" to 2.0, "ovo" to 2.0,
        "leite" to 2.0, "iogurte" to 1.0, "banana" to 2.0, "laranja" to 1.0, "pao" to 2.0, "amendoim" to 1.0,
    )

    private fun split(meals: Set<Meal>, portions: Map<String, Double> = this.portions, foods: Map<String, Food> = day) =
        MealSplit.split(portions, foods, meals)

    private fun List<MealPortion>.byFood() = groupBy { it.foodId }.mapValues { (_, l) -> l.sumOf { it.portions } }

    private fun List<MealPortion>.foodsIn(meal: Meal) = filter { it.meal == meal }.map { it.foodId }.toSet()

    private fun List<MealPortion>.grams(meals: (Meal) -> Boolean) =
        filter { meals(it.meal) }.sumOf { it.portions * day.getValue(it.foodId).portionGrams }

    /** O que vale para qualquer escolha: nada some, nada vai para refeição não escolhida. */
    private fun check(meals: Set<Meal>): List<MealPortion> {
        val result = split(meals)
        assertEquals(portions, result.byFood(), "as porções do dia mudaram com $meals")
        assertTrue(result.all { it.meal in meals }, "refeição não escolhida em $meals")
        assertTrue(result.all { it.portions > 0.0 })
        assertEquals(result, result.sortedWith(compareBy<MealPortion> { it.meal.ordinal }.thenBy { it.foodId }))
        // Função pura: a mesma entrada, em qualquer ordem, dá a mesma saída.
        val reversed = portions.entries.reversed().associate { it.key to it.value }
        assertEquals(result, split(meals, reversed))
        return result
    }

    @Test
    fun soAlmocoEJantar() {
        val result = check(main)
        // Sem refeição leve escolhida, o que é de lanche vai para as principais, não some.
        assertTrue(result.foodsIn(Meal.ALMOCO).any { it in setOf("leite", "iogurte", "banana", "laranja", "pao", "amendoim") })
        assertEquals(setOf(Meal.ALMOCO, Meal.JANTAR), result.map { it.meal }.toSet())
    }

    @Test
    fun asTresDeAntes() {
        val result = check(Meal.LEGACY)
        // Cada alimento na refeição que ele mesmo nomeia: nada mudou para quem não tem café.
        assertTrue(result.all { it.meal in day.getValue(it.foodId).meals })
        // Seis alimentos de lanche e um lanche só: não há outra refeição para eles, o teto não vale.
        assertEquals(setOf("leite", "iogurte", "banana", "laranja", "pao", "amendoim"), result.foodsIn(Meal.LANCHE) - "ovo")
    }

    @Test
    fun comCafeDaManha() {
        val result = check(Meal.DEFAULT)
        assertEquals(Meal.DEFAULT, result.map { it.meal }.toSet(), "toda refeição escolhida recebe comida")
        // Arroz, feijão, frango e couve só no almoço e no jantar.
        for (id in listOf("arroz", "feijao", "frango", "couve")) {
            assertTrue(result.filter { it.foodId == id }.all { it.meal.main }, "$id fora do almoço e do jantar")
        }
        // O que é de lanche se reparte entre o café e o lanche, sem estourar o teto de nenhum.
        assertTrue(result.foodsIn(Meal.CAFE).size <= MealSplit.MAX_FOODS_BREAKFAST, result.foodsIn(Meal.CAFE).toString())
        assertTrue(result.foodsIn(Meal.LANCHE).size <= MealSplit.MAX_FOODS_SNACK, result.foodsIn(Meal.LANCHE).toString())
        assertTrue(result.grams { it.main } > result.grams { !it.main }, "almoço e jantar levam a maior parte")
    }

    @Test
    fun asSeis() {
        val result = check(all)
        for (id in listOf("arroz", "feijao", "frango", "couve")) {
            assertTrue(result.filter { it.foodId == id }.all { it.meal.main }, "$id fora do almoço e do jantar")
        }
        for (meal in all.filter { !it.main }) {
            val max = MealSplit.maxFoods(meal)!!
            assertTrue(result.foodsIn(meal).size <= max, "$meal com ${result.foodsIn(meal)}")
        }
        // O ovo não vai para a ceia, nem o pão com amendoim some do dia.
        assertFalse("ovo" in result.foodsIn(Meal.CEIA))
        assertTrue(result.grams { it.main } > result.grams { !it.main }, "almoço e jantar levam a maior parte")
    }

    @Test
    fun outrasEscolhasPlausiveis() {
        check(setOf(Meal.CAFE, Meal.ALMOCO, Meal.JANTAR))
        check(setOf(Meal.CAFE, Meal.ALMOCO, Meal.JANTAR, Meal.CEIA))
        check(setOf(Meal.CAFE, Meal.LANCHE_MANHA, Meal.ALMOCO, Meal.LANCHE, Meal.JANTAR))
        check(setOf(Meal.ALMOCO, Meal.LANCHE))
        // Só refeições leves: o prato principal não tem para onde ir e mesmo assim não some.
        val light = check(setOf(Meal.CAFE, Meal.LANCHE))
        assertTrue(light.any { it.foodId == "frango" })
    }

    @Test
    fun semRefeicaoDoAlimentoEntreAsEscolhidas() {
        fun mealsOf(id: String, chosen: Set<Meal>) = split(chosen, mapOf(id to 2.0)).map { it.meal }.toSet()

        // Alimento leve: vai para uma refeição leve escolhida; sem nenhuma, para as principais.
        val ceia = food("cha", 0.0, setOf(Meal.CEIA))
        val foods = day + ("cha" to ceia) + ("jantar_so" to food("jantar_so", 20.0, setOf(Meal.JANTAR), FoodGroup.AVES))
        assertEquals(setOf(Meal.CAFE), MealSplit.split(mapOf("cha" to 1.0), foods, setOf(Meal.CAFE, Meal.ALMOCO)).map { it.meal }.toSet())
        assertEquals(setOf(Meal.ALMOCO), MealSplit.split(mapOf("cha" to 1.0), foods, setOf(Meal.ALMOCO, Meal.JANTAR)).map { it.meal }.toSet())

        // Alimento de prato: vai para uma principal escolhida; sem nenhuma, para qualquer uma.
        assertEquals(setOf(Meal.ALMOCO), MealSplit.split(mapOf("jantar_so" to 1.0), foods, setOf(Meal.CAFE, Meal.ALMOCO)).map { it.meal }.toSet())
        assertEquals(setOf(Meal.CAFE), MealSplit.split(mapOf("jantar_so" to 1.0), foods, setOf(Meal.CAFE, Meal.LANCHE)).map { it.meal }.toSet())
        assertTrue(mealsOf("frango", setOf(Meal.CAFE, Meal.CEIA)).all { it in setOf(Meal.CAFE, Meal.CEIA) })
        assertEquals(setOf(Meal.ALMOCO, Meal.JANTAR), mealsOf("leite", main))
    }

    @Test
    fun lancheNaoViraPratoCheioQuandoHaOutraRefeicao() {
        // Cinco alimentos que cabem no almoço e no lanche. O almoço já está cheio de proteína,
        // então a conta sozinha mandaria os cinco para o lanche.
        val both = setOf(Meal.ALMOCO, Meal.LANCHE)
        val foods = (1..5).associate { "f$it" to food("f$it", it.toDouble(), both) } + ("frango" to day.getValue("frango"))
        val result = MealSplit.split(foods.keys.associateWith { 1.0 } + ("frango" to 10.0), foods, both)
        assertEquals(MealSplit.MAX_FOODS_SNACK, result.foodsIn(Meal.LANCHE).size, result.toString())
        assertEquals(setOf("f1", "f2", "f3", "f4", "f5", "frango"), result.foodsIn(Meal.ALMOCO) + result.foodsIn(Meal.LANCHE))
        // Sem o teto, só o lanche: os cinco ficam nele, porque não há outra refeição para eles.
        val only = (1..5).associate { "f$it" to food("f$it", it.toDouble(), setOf(Meal.LANCHE)) } + ("frango" to day.getValue("frango"))
        assertEquals(5, MealSplit.split(only.keys.associateWith { 1.0 }, only, both).foodsIn(Meal.LANCHE).size)

        // Doze alimentos que cabem em tudo: nenhuma refeição leve passa do teto dela.
        val many = (1..12).associate { "g$it" to food("g$it", 1.0, all) }
        val spread = MealSplit.split(many.keys.associateWith { 2.0 }, many, all)
        for (meal in all.filter { !it.main }) assertTrue(spread.foodsIn(meal).size <= MealSplit.maxFoods(meal)!!, "$meal: ${spread.foodsIn(meal)}")
        assertEquals(12, spread.map { it.foodId }.toSet().size)
        assertEquals(24.0, spread.sumOf { it.portions }, 1e-9)
        assertEquals(null, MealSplit.maxFoods(Meal.ALMOCO))
        assertEquals(null, MealSplit.maxFoods(Meal.JANTAR))
    }

    @Test
    fun almocoEJantarLevamAMaiorParte() {
        // Um alimento só, que cabe em tudo: as duas metades vão para o almoço e o jantar.
        val foods = mapOf("x" to food("x", 10.0, all))
        val result = MealSplit.split(mapOf("x" to 11.0), foods, all).associate { it.meal to it.portions }
        assertEquals(mapOf(Meal.ALMOCO to 6.0, Meal.JANTAR to 5.0), result)
        // Sem proteína conhecida, espalha do mesmo jeito.
        val unknown = mapOf("x" to food("x", null, all))
        assertEquals(result, MealSplit.split(mapOf("x" to 11.0), unknown, all).associate { it.meal to it.portions })
        // Com o café no lugar do jantar, o almoço fica com a metade maior.
        val morning = MealSplit.split(mapOf("x" to 11.0), foods, setOf(Meal.CAFE, Meal.ALMOCO)).associate { it.meal to it.portions }
        assertEquals(mapOf(Meal.CAFE to 5.0, Meal.ALMOCO to 6.0), morning)
        // Vários alimentos iguais que cabem em tudo: a proteína segue os pesos das refeições.
        val same = (1..10).associate { "p$it" to food("p$it", 10.0, all) }
        val protein = MealSplit.split(same.keys.associateWith { 1.0 }, same, all).groupBy { it.meal }.mapValues { (_, l) -> l.sumOf { it.portions } }
        assertTrue(protein.getValue(Meal.ALMOCO) >= protein.getValue(Meal.CAFE) && protein.getValue(Meal.CAFE) >= protein.getValue(Meal.LANCHE), protein.toString())
        assertTrue(protein.getValue(Meal.ALMOCO) + protein.getValue(Meal.JANTAR) > 5.0, protein.toString())
    }

    @Test
    fun aEnergiaTambemPesaNaDivisao() {
        // Quatro alimentos de café e lanche, sem proteína conhecida: um de 300 kcal e três de 100.
        fun light(id: String, kcal: Double?) = Food(
            id, id, portionGrams = 50.0, pricePerPortion = 1.0,
            nutrients = mapOf(Nutrients.ENERGY.id to kcal, Nutrients.PROTEIN.id to null), meals = snack,
        )
        val foods = listOf(light("grande", 300.0), light("p1", 100.0), light("p2", 100.0), light("p3", 100.0)).associateBy { it.id }
        val result = MealSplit.split(foods.keys.associateWith { 1.0 }, foods, setOf(Meal.CAFE, Meal.LANCHE))
        fun kcal(meal: Meal) = result.filter { it.meal == meal }.sumOf { it.portions * foods.getValue(it.foodId).nutrients[Nutrients.ENERGY.id]!! }
        // O café pesa o dobro do lanche: 400 e 200 kcal. Contando só alimentos, seriam 500 e 100.
        assertEquals(400.0, kcal(Meal.CAFE), 1e-9)
        assertEquals(200.0, kcal(Meal.LANCHE), 1e-9)
        assertTrue("grande" in result.foodsIn(Meal.CAFE))

        // Energia desconhecida não vira zero: o alimento é só espalhado, e nada some.
        val unknown = foods + ("misterio" to light("misterio", null))
        val spread = MealSplit.split(unknown.keys.associateWith { 1.0 }, unknown, setOf(Meal.CAFE, Meal.LANCHE))
        assertEquals(5.0, spread.sumOf { it.portions }, 1e-9)
        assertEquals(1, spread.count { it.foodId == "misterio" })
    }

    @Test
    fun almocoEJantarDividemOPratoDeProteina() {
        fun grams(result: List<MealPortion>, foods: Map<String, Food>, meal: Meal, vararg ids: String) =
            result.filter { it.meal == meal && it.foodId in ids }.sumOf { it.portions * foods.getValue(it.foodId).portionGrams }
        val plate = mapOf(
            "frango" to food("frango", 15.0, main, FoodGroup.AVES, grams = 50.0),
            "ovo" to food("ovo", 6.0, Meal.LEGACY, FoodGroup.OVOS, grams = 50.0),
            "macarrao" to food("macarrao", 3.0, main, FoodGroup.CEREAIS),
            "beterraba" to food("beterraba", 1.0, main, FoodGroup.VERDURAS, grams = 50.0),
            "pao" to food("pao", 5.0, snack, FoodGroup.CEREAIS, grams = 50.0),
        )
        // 200 g de frango: 100 g no almoço e 100 g no jantar, nunca tudo num prato só.
        val chicken = MealSplit.split(mapOf("frango" to 4.0, "macarrao" to 3.0, "beterraba" to 2.0, "pao" to 2.0), plate, Meal.DEFAULT)
        assertEquals(100.0, grams(chicken, plate, Meal.ALMOCO, "frango"), 1e-9)
        assertEquals(100.0, grams(chicken, plate, Meal.JANTAR, "frango"), 1e-9)

        // 150 g de frango não se divide (cada metade teria menos de 100 g): o frango vai para uma
        // refeição e os dois ovos para a outra, em vez de irem para o café ou o lanche.
        val mixed = MealSplit.split(mapOf("frango" to 3.0, "ovo" to 2.0, "macarrao" to 3.0, "pao" to 2.0), plate, Meal.DEFAULT)
        val withChicken = Meal.entries.single { grams(mixed, plate, it, "frango") > 0.0 }
        val withEggs = if (withChicken == Meal.ALMOCO) Meal.JANTAR else Meal.ALMOCO
        assertTrue(withChicken.main)
        assertEquals(150.0, grams(mixed, plate, withChicken, "frango"), 1e-9)
        assertEquals(100.0, grams(mixed, plate, withEggs, "ovo"), 1e-9)

        // Com o prato de cada um garantido, o que sobra de ovo pode ir para o café.
        val extra = MealSplit.split(mapOf("frango" to 4.0, "ovo" to 2.0, "macarrao" to 3.0), plate, Meal.DEFAULT)
        assertEquals(100.0, grams(extra, plate, Meal.ALMOCO, "frango"), 1e-9)
        assertEquals(100.0, grams(extra, plate, Meal.JANTAR, "frango"), 1e-9)
        assertEquals(100.0, extra.filter { it.foodId == "ovo" }.sumOf { it.portions * 50.0 }, 1e-9)

        // Num dia sem carne nem ovo o feijão faz esse papel: uma leguminosa em cada refeição.
        val legumes = plate + mapOf(
            "feijao" to food("feijao", 6.0, main, FoodGroup.LEGUMINOSAS),
            "lentilha" to food("lentilha", 7.0, main, FoodGroup.LEGUMINOSAS),
        )
        val vegan = MealSplit.split(mapOf("feijao" to 1.0, "lentilha" to 1.0, "macarrao" to 3.0, "pao" to 2.0), legumes, Meal.DEFAULT)
        assertEquals(100.0, grams(vegan, legumes, Meal.ALMOCO, "feijao", "lentilha"), 1e-9)
        assertEquals(100.0, grams(vegan, legumes, Meal.JANTAR, "feijao", "lentilha"), 1e-9)
        // Com carne no dia, o feijão volta a ser acompanhamento e segue a regra de todos.
        val both = MealSplit.split(mapOf("frango" to 4.0, "feijao" to 1.0, "macarrao" to 3.0), legumes, main)
        assertEquals(100.0, grams(both, legumes, Meal.ALMOCO, "frango"), 1e-9)
        assertEquals(100.0, grams(both, legumes, Meal.JANTAR, "frango"), 1e-9)

        // Só o jantar entre as principais: o prato de proteína é todo dele.
        val dinner = MealSplit.split(mapOf("frango" to 4.0, "pao" to 2.0), plate, setOf(Meal.CAFE, Meal.JANTAR))
        assertEquals(200.0, grams(dinner, plate, Meal.JANTAR, "frango"), 1e-9)
    }

    @Test
    fun semMigalhaENoMaximoDuasRefeicoes() {
        // Arroz em porções de 25 g: duas metades, cada uma com pelo menos 50 g (a porção mínima
        // de prato do grupo), uma no almoço e outra no jantar.
        val foods = mapOf("arroz" to food("arroz", 1.0, all, FoodGroup.CEREAIS, grams = 25.0))
        val result = MealSplit.split(mapOf("arroz" to 7.0), foods, all)
        assertEquals(listOf(Meal.ALMOCO to 4.0, Meal.JANTAR to 3.0), result.map { it.meal to it.portions })
        // Menos que duas porções mínimas: vai inteiro para uma refeição só.
        assertEquals(listOf(3.0), MealSplit.split(mapOf("arroz" to 3.0), foods, all).map { it.portions })
        assertEquals(1, MealSplit.split(mapOf("arroz" to 1.5), foods, all).size)
        // Porção quebrada: a sobra acompanha uma metade em vez de virar um item à parte.
        val chicken = mapOf("frango" to food("frango", 30.0, main, FoodGroup.AVES))
        assertEquals(listOf(1.3, 1.0), MealSplit.split(mapOf("frango" to 2.3), chicken, main).map { Math.round(it.portions * 10) / 10.0 })
        // Nenhum alimento do dia aparece em mais de duas refeições, com qualquer escolha.
        for (meals in listOf(main, Meal.LEGACY, Meal.DEFAULT, all)) {
            val big = split(meals, portions.mapValues { it.value * 4 })
            assertTrue(big.groupBy { it.foodId }.all { it.value.size <= 2 }, big.toString())
        }
    }

    @Test
    fun entradasInvalidas() {
        assertFailsWith<IllegalArgumentException> { split(emptySet()) }
        assertFailsWith<IllegalArgumentException> { MealSplit.split(mapOf("nao_existe" to 1.0), day, main) }
        val none = mapOf("x" to food("x", 1.0, emptySet()))
        assertFailsWith<IllegalArgumentException> { MealSplit.split(mapOf("x" to 1.0), none, main) }
        assertTrue(MealSplit.split(mapOf("arroz" to 0.0), day, main).isEmpty())
    }

    @Test
    fun exemploEBaseDividemEmQualquerEscolha() {
        val choices = listOf(main, Meal.LEGACY, Meal.DEFAULT, all, setOf(Meal.CAFE, Meal.CEIA))
        for (foods in listOf(SampleData.foods.foods, FoodBase.load())) {
            val map = foods.associateBy { it.id }
            val two = map.keys.associateWith { 2.0 }
            for (meals in choices) {
                val result = MealSplit.split(two, map, meals)
                assertEquals(two, result.groupBy { it.foodId }.mapValues { (_, l) -> l.sumOf { it.portions } })
                assertTrue(result.all { it.meal in meals })
            }
        }
    }
}
