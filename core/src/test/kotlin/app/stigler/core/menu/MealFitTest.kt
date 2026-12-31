package app.stigler.core.menu

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class MealFitTest {
    private val base = FoodBase.load().associateBy { it.id }

    private fun fit(id: String) = MealFit.mealsOf(base.getValue(id))

    private fun food(meals: Set<Meal>, group: FoodGroup? = null) =
        Food("x", "x", portionGrams = 100.0, pricePerPortion = 1.0, nutrients = emptyMap(), meals = meals, group = group)

    @Test
    fun ordemDoDiaEAsConstantesDeAntes() {
        assertEquals(listOf("CAFE", "LANCHE_MANHA", "ALMOCO", "LANCHE", "JANTAR", "CEIA"), Meal.entries.map { it.name })
        assertEquals("Lanche da tarde", Meal.LANCHE.label)
        assertEquals(setOf(Meal.ALMOCO, Meal.JANTAR), Meal.entries.filter { it.main }.toSet())
        assertEquals(setOf(Meal.CAFE, Meal.ALMOCO, Meal.LANCHE, Meal.JANTAR), Meal.DEFAULT)
    }

    @Test
    fun escolhaDeRefeicoes() {
        assertEquals(Meal.DEFAULT, Meal.selection(null))
        assertEquals(Meal.DEFAULT, Meal.selection(setOf(Meal.CEIA)), "uma refeição só não vale")
        assertEquals(Meal.LEGACY, Meal.selection(emptySet(), fallback = Meal.LEGACY))
        assertEquals(listOf(Meal.CAFE, Meal.CEIA), Meal.selection(listOf(Meal.CEIA, Meal.CAFE)).toList(), "sai na ordem do dia")
    }

    @Test
    fun pratoDeAlmocoEJantarFicaOndeEsta() {
        for (id in listOf("arroz_branco_cozido", "feijao_carioca_cozido", "peito_de_frango_grelhado", "tilapia_grelhada", "couve_cozida", "brocolis_cozido", "azeite_de_oliva")) {
            assertEquals(setOf(Meal.ALMOCO, Meal.JANTAR), fit(id), id)
        }
    }

    @Test
    fun cafeDaManhaLancheDaManhaECeia() {
        val light = setOf(Meal.CAFE, Meal.LANCHE_MANHA, Meal.LANCHE, Meal.CEIA)
        // Pão, aveia, tapioca, leite, iogurte, queijo, fruta e castanhas: todas as refeições leves.
        for (id in listOf("pao_frances", "aveia_em_flocos", "taco_tapioca_com_manteiga", "leite_integral", "iogurte_natural_integral", "queijo_minas_frescal", "banana", "mamao", "castanha_do_para", "pasta_de_amendoim")) {
            assertEquals(light, fit(id), id)
        }
        // Ovo, cuscuz, mandioca, manteiga e presunto entram no café, mas não na ceia.
        for (id in listOf("ovo_cozido", "taco_mandioca", "batata_doce_cozida", "manteiga", "margarina", "taco_presunto")) {
            assertTrue(Meal.CAFE in fit(id) && Meal.LANCHE_MANHA in fit(id), id)
            assertFalse(Meal.CEIA in fit(id), id)
        }
        assertTrue(Meal.CAFE in fit("taco_cuscuz_de_milho"))
        // Peixe em lata é de lanche, não de café nem de ceia.
        for (id in listOf("atum_ao_natural", "sardinha_em_oleo")) {
            assertEquals(setOf(Meal.LANCHE_MANHA, Meal.ALMOCO, Meal.LANCHE, Meal.JANTAR), fit(id), id)
        }
        // Exceções da base.
        assertEquals(setOf(Meal.LANCHE_MANHA, Meal.LANCHE, Meal.CEIA), fit("pipoca_sem_oleo"))
        assertEquals(setOf(Meal.LANCHE_MANHA, Meal.ALMOCO, Meal.LANCHE, Meal.JANTAR), fit("suco_de_limao"))
        assertTrue(MealFit.EXCEPTIONS.keys.all { it in base }, "exceção para um id que não existe na base")
    }

    @Test
    fun todaABaseCabeNoDiaPadraoENasTresDeAntes() {
        for (food in base.values) {
            val fit = MealFit.mealsOf(food)
            assertTrue(fit.containsAll(food.meals), "${food.id} perdeu refeição")
            assertTrue(fit.any { it in Meal.DEFAULT } && fit.any { it in Meal.LEGACY }, food.id)
            // A base só nomeia as três de antes; o resto sai da regra.
            assertTrue(food.meals.all { it in Meal.LEGACY }, food.id)
        }
        // Há o que servir em cada refeição nova.
        for (meal in listOf(Meal.CAFE, Meal.LANCHE_MANHA, Meal.CEIA)) {
            assertTrue(base.values.count { meal in MealFit.mealsOf(it) } >= 30, "$meal com pouca opção")
        }
    }

    @Test
    fun alimentoImportado() {
        // Só nomeia as de antes e não tem grupo: se é de lanche, serve em todas as leves.
        assertEquals(setOf(Meal.CAFE, Meal.LANCHE_MANHA, Meal.LANCHE, Meal.CEIA), MealFit.mealsOf(food(setOf(Meal.LANCHE))))
        assertEquals(setOf(Meal.ALMOCO, Meal.JANTAR), MealFit.mealsOf(food(setOf(Meal.ALMOCO, Meal.JANTAR))))
        // Quem nomeia uma refeição nova é levado ao pé da letra.
        assertEquals(setOf(Meal.LANCHE, Meal.CEIA), MealFit.mealsOf(food(setOf(Meal.LANCHE, Meal.CEIA), FoodGroup.FRUTAS)))
        assertEquals(Meal.entries.toSet(), MealFit.mealsOf(food(Meal.entries.toSet(), FoodGroup.PEIXES)))
        assertTrue(MealFit.mealsOf(food(emptySet())).isEmpty())
    }

    @Test
    fun refeicoesPossiveisEntreAsEscolhidas() {
        val rice = food(setOf(Meal.ALMOCO, Meal.JANTAR), FoodGroup.CEREAIS)
        val fruit = food(setOf(Meal.LANCHE), FoodGroup.FRUTAS)
        assertEquals(listOf(Meal.ALMOCO, Meal.JANTAR), MealFit.eligible(rice, Meal.entries))
        assertEquals(listOf(Meal.CAFE, Meal.LANCHE), MealFit.eligible(fruit, Meal.DEFAULT))
        assertTrue(MealFit.isLight(fruit) && !MealFit.isLight(rice))
        // Nenhuma refeição do alimento foi escolhida.
        assertEquals(listOf(Meal.ALMOCO, Meal.JANTAR), MealFit.eligible(fruit, setOf(Meal.JANTAR, Meal.ALMOCO)))
        assertEquals(listOf(Meal.CAFE, Meal.CEIA), MealFit.eligible(rice, setOf(Meal.CAFE, Meal.CEIA)))
        val dinnerOnly = food(setOf(Meal.JANTAR))
        assertEquals(listOf(Meal.ALMOCO), MealFit.eligible(dinnerOnly, setOf(Meal.CAFE, Meal.ALMOCO, Meal.LANCHE)))
        val supperOnly = food(setOf(Meal.CEIA))
        assertEquals(listOf(Meal.CAFE, Meal.LANCHE), MealFit.eligible(supperOnly, Meal.DEFAULT))
        assertTrue(MealFit.eligible(rice, emptySet()).isEmpty())
    }
}
