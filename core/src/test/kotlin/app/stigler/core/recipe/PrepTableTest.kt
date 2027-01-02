package app.stigler.core.recipe

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.FoodGroup
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class PrepTableTest {
    private val base = FoodBase.load()

    private fun kind(id: String): Kind? = PrepTable.find(RecipeItem.of(base.first { it.id == id }, 100.0))?.kind

    @Test
    fun `todo alimento da base embutida tem preparo`() {
        val missing = base.filter { PrepTable.find(RecipeItem.of(it, it.portionGrams)) == null }
        assertTrue(missing.isEmpty(), "Sem preparo na tabela: " + missing.joinToString { "${it.id} (${it.name})" })
    }

    @Test
    fun `todo alimento da base rende uma receita que o cita com a quantidade`() {
        for (food in base) {
            val grams = food.portionGrams * 2
            for (main in listOf(true, false)) {
                val recipe = assertNotNull(RecipeBuilder.build(main, listOf(RecipeItem.of(food, grams))), food.id)
                val text = recipe.steps.joinToString(" ")
                assertTrue(recipe.title.isNotBlank() && recipe.steps.isNotEmpty(), food.id)
                assertTrue(recipe.title.length <= MAX_TITLE, "${food.id}: ${recipe.title}")
                assertTrue("${grams.toInt()} g" in text, "${food.id}: $text")
            }
        }
    }

    @Test
    fun `nomes parecidos caem no preparo certo`() {
        assertEquals(Kind.GRAIN, kind("taco_cuscuz_de_milho"))
        assertEquals(Kind.POPCORN, kind("pipoca_sem_oleo"))
        assertEquals(Kind.MILK_POWDER, kind("leite_em_po_integral"))
        assertEquals(Kind.MILK, kind("leite_integral"))
        assertEquals(Kind.NUT_BUTTER, kind("pasta_de_amendoim"))
        assertEquals(Kind.NUT, kind("amendoim_torrado"))
        assertEquals(Kind.CANNED, kind("sardinha_em_oleo"))
        assertEquals(Kind.MEAT, kind("taco_sardinha_assada"))
        assertEquals(Kind.JUICE, kind("suco_de_laranja"))
        assertEquals(Kind.FRUIT, kind("laranja"))
        assertEquals(Kind.ACID, kind("suco_de_limao"))
        assertEquals(Kind.VEG_RAW, kind("repolho_cru"))
        assertEquals(Kind.VEG_COOKED, kind("repolho_cozido"))
        assertEquals(Kind.TUBER, kind("batata_doce_cozida"))
        assertEquals(Kind.BREAD, kind("taco_pao_de_queijo"))
        assertEquals(Kind.CHEESE, kind("queijo_mucarela"))
        assertEquals(Kind.SAUCE, kind("molho_de_tomate"))
        assertEquals(Kind.VEG_RAW, kind("tomate"))
    }

    @Test
    fun `alimento importado e reconhecido pelo nome ou fica sem preparo`() {
        assertEquals(Kind.GRAIN, PrepTable.find(RecipeItem("u1", "Arroz agulhinha cozido", 100.0))?.kind)
        assertEquals(Kind.MEAT, PrepTable.find(RecipeItem("u2", "Filé de merluza", 100.0, FoodGroup.PEIXES))?.kind)
        assertNull(PrepTable.find(RecipeItem("u3", "Barra de proteína", 40.0)))
        assertNull(PrepTable.find(RecipeItem("u4", "Kefir", 200.0)))
    }

    @Test
    fun `alimento desconhecido e servido como esta`() {
        val recipe = RecipeBuilder.build(main = false, items = listOf(RecipeItem("u3", "Barra de proteína", 40.0)))!!
        assertEquals("Barra de proteína", recipe.title)
        assertEquals(listOf("Sirva barra de proteína (40 g)."), recipe.steps)
    }
}
