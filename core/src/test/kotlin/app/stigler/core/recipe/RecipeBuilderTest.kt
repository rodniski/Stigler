package app.stigler.core.recipe

import app.stigler.core.foods.FoodBase
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/**
 * O texto inteiro de cada receita, palavra por palavra: aqui se vê se o português está de pé.
 * Os alimentos são os da base embutida, com a quantidade pronta que o cardápio daria.
 */
class RecipeBuilderTest {
    private val base = FoodBase.load().associateBy { it.id }

    private fun food(id: String, grams: Int) = RecipeItem.of(base.getValue(id), grams.toDouble())

    private fun almoco(vararg items: RecipeItem) = RecipeBuilder.build(main = true, items = items.toList())!!

    private fun lanche(vararg items: RecipeItem) = RecipeBuilder.build(main = false, items = items.toList())!!

    private fun assertRecipe(recipe: Recipe, title: String, minutes: Int, vararg steps: String) {
        assertEquals(title, recipe.title)
        assertEquals(steps.toList(), recipe.steps)
        assertEquals(minutes, recipe.minutes)
        assertTrue(recipe.title.length <= MAX_TITLE, "título comprido demais: ${recipe.title}")
        assertTrue(recipe.shortTitle.length <= MAX_SHORT_TITLE, "título curto comprido demais: ${recipe.shortTitle}")
    }

    // ------------------------------------------------------------------------- almoço e jantar

    @Test
    fun `frango com arroz feijao e salada de tomate`() {
        val recipe = almoco(
            food("peito_de_frango_grelhado", 150),
            food("arroz_branco_cozido", 150),
            food("feijao_carioca_cozido", 100),
            food("tomate", 100),
        )
        assertRecipe(
            recipe,
            title = "Frango grelhado com arroz e feijão",
            minutes = 40,
            "Cozinhe o feijão-carioca (100 g pronto, cerca de 40 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Grelhe o peito de frango (150 g pronto, cerca de 215 g cru) em frigideira antiaderente por cerca de 5 min de cada lado.",
            "Pique o tomate (100 g, cerca de 105 g na compra) para a salada.",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `prato completo com salada temperada e sobremesa`() {
        val recipe = almoco(
            food("peito_de_frango_grelhado", 150),
            food("arroz_branco_cozido", 150),
            food("feijao_carioca_cozido", 100),
            food("tomate", 100),
            food("alface_crespa", 50),
            food("azeite_de_oliva", 10),
            food("suco_de_limao", 10),
            food("banana", 100),
        )
        assertRecipe(
            recipe,
            title = "Frango grelhado com arroz e salada",
            minutes = 40,
            "Cozinhe o feijão-carioca (100 g pronto, cerca de 40 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Grelhe o peito de frango (150 g pronto, cerca de 215 g cru) em metade do azeite (10 g) por cerca de 5 min de cada lado.",
            "Pique o tomate (100 g, cerca de 105 g na compra) e a alface (50 g, cerca de 70 g na compra) para a salada e tempere com o suco de limão (10 g, cerca de 25 g de limão) e a outra metade do azeite.",
            "Monte o prato com tudo lado a lado.",
            "Deixe a banana (100 g, cerca de 155 g na compra) para a sobremesa.",
        )
    }

    @Test
    fun `tilapia com batata e brocolis`() {
        val recipe = almoco(
            food("tilapia_grelhada", 125),
            food("batata_cozida", 200),
            food("brocolis_cozido", 100),
            food("azeite_de_oliva", 10),
            food("suco_de_limao", 10),
        )
        assertRecipe(
            recipe,
            title = "Tilápia grelhada com batata e brócolis refogado",
            minutes = 30,
            "Cozinhe a batata (200 g pronta, cerca de 235 g crua) em água por cerca de 20 min.",
            "Grelhe o filé de tilápia (125 g pronto, cerca de 155 g cru) em metade do azeite (10 g) por cerca de 4 min de cada lado.",
            "Refogue o brócolis (100 g pronto, cerca de 165 g cru) na outra metade do azeite por cerca de 4 min.",
            "Monte o prato com tudo lado a lado e regue com o suco de limão (10 g, cerca de 25 g de limão).",
        )
    }

    @Test
    fun `macarrao ao molho com carne moida`() {
        val recipe = almoco(
            food("carne_moida_refogada", 100),
            food("macarrao_cozido", 200),
            food("molho_de_tomate", 75),
            food("queijo_parmesao_ralado", 10),
            food("oleo_de_soja", 5),
            food("alho", 5),
        )
        assertRecipe(
            recipe,
            title = "Carne moída refogada com macarrão",
            minutes = 20,
            "Cozinhe o macarrão (200 g pronto, cerca de 85 g cru) em água fervente por cerca de 10 min e escorra; aqueça o molho de tomate (75 g) e misture ao macarrão.",
            "Refogue a carne moída (100 g pronta, cerca de 140 g crua) no óleo de soja (5 g) por cerca de 8 min, mexendo para soltar; na mesma frigideira, doure o alho (5 g).",
            "Monte o prato com tudo lado a lado e polvilhe o parmesão ralado (10 g) por cima.",
        )
    }

    @Test
    fun `bife de figado acebolado`() {
        val recipe = almoco(
            food("figado_bovino_na_frigideira", 100),
            food("cebola", 50),
            food("arroz_branco_cozido", 150),
            food("feijao_preto_cozido", 100),
            food("taco_couve_refogada", 50),
            food("oleo_de_soja", 10),
        )
        assertRecipe(
            recipe,
            title = "Bife de fígado acebolado com arroz e feijão-preto",
            minutes = 40,
            "Cozinhe o feijão-preto (100 g pronto, cerca de 40 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Grelhe o fígado bovino (100 g pronto, cerca de 145 g cru) em bifes finos em metade do óleo de soja (10 g) por cerca de 2 min de cada lado; na mesma frigideira, doure a cebola (50 g, cerca de 55 g na compra).",
            "Refogue a couve (50 g pronta, cerca de 70 g crua) na outra metade do óleo por cerca de 3 min.",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `ovos fritos com arroz e feijao`() {
        val recipe = almoco(
            food("ovo_frito", 100),
            food("arroz_branco_cozido", 150),
            food("feijao_carioca_cozido", 100),
            food("manteiga", 5),
        )
        assertRecipe(
            recipe,
            title = "Ovos fritos com arroz e feijão",
            minutes = 40,
            "Cozinhe o feijão-carioca (100 g pronto, cerca de 40 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Frite os 2 ovos (100 g) na manteiga (5 g) por cerca de 3 min.",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `prato sem proteina`() {
        val recipe = almoco(
            food("arroz_integral_cozido", 150),
            food("feijao_preto_cozido", 150),
            food("abobora_cozida", 100),
            food("couve_cozida", 50),
        )
        assertRecipe(
            recipe,
            title = "Arroz integral com feijão-preto e abóbora",
            minutes = 40,
            "Cozinhe o feijão-preto (150 g pronto, cerca de 65 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o arroz integral (150 g pronto, cerca de 60 g cru) em água por cerca de 30 min.",
            "Cozinhe a abóbora (100 g pronta, cerca de 145 g crua) em água por cerca de 15 min e a couve (50 g pronta, cerca de 70 g crua) no vapor por cerca de 5 min.",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `tofu com arroz e legumes`() {
        val recipe = almoco(
            food("tofu_firme", 150),
            food("arroz_integral_cozido", 150),
            food("brocolis_cozido", 100),
            food("cenoura_crua", 50),
            food("gergelim", 10),
        )
        assertRecipe(
            recipe,
            title = "Tofu grelhado com arroz integral e brócolis",
            minutes = 40,
            "Cozinhe o arroz integral (150 g pronto, cerca de 60 g cru) em água por cerca de 30 min.",
            "Grelhe o tofu (150 g) em fatias em frigideira antiaderente por cerca de 3 min de cada lado.",
            "Cozinhe o brócolis (100 g pronto, cerca de 165 g cru) no vapor por cerca de 5 min.",
            "Pique a cenoura crua (50 g, cerca de 60 g na compra) para a salada.",
            "Monte o prato com tudo lado a lado e polvilhe o gergelim (10 g) por cima.",
        )
    }

    @Test
    fun `contrafile com mandioca e vinagrete`() {
        val recipe = almoco(
            food("taco_contra_file_grelhado", 150),
            food("taco_mandioca", 150),
            food("tomate", 100),
            food("cebola", 25),
            food("pimentao_verde", 25),
            food("salsinha", 5),
            food("suco_de_limao", 10),
            food("azeite_de_oliva", 5),
        )
        assertRecipe(
            recipe,
            title = "Contrafilé grelhado com mandioca e vinagrete",
            minutes = 40,
            "Cozinhe a mandioca (150 g pronta, cerca de 190 g crua) em água por cerca de 30 min.",
            "Grelhe o contrafilé (150 g pronto, cerca de 215 g cru) em frigideira antiaderente por cerca de 3 min de cada lado.",
            "Pique bem miúdo o tomate (100 g, cerca de 105 g na compra), a cebola (25 g, cerca de 30 g na compra), o pimentão (25 g, cerca de 30 g na compra) e a salsinha (5 g) para o vinagrete e tempere com o suco de limão (10 g, cerca de 25 g de limão) e o azeite (5 g).",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `sobrecoxa e coracao viram tabua de grelhados`() {
        val recipe = almoco(
            food("sobrecoxa_de_frango_assada", 150),
            food("coracao_bovino_cozido", 50),
        )
        assertRecipe(
            recipe,
            title = "Tábua de grelhados: sobrecoxa e coração",
            minutes = 50,
            "Asse a sobrecoxa de frango (150 g pronta, cerca de 300 g crua) no forno a 200 °C por cerca de 40 min, ou grelhe em fogo médio por cerca de 10 min de cada lado.",
            "Corte o coração bovino (50 g pronto, cerca de 85 g cru) em cubos e grelhe em frigideira antiaderente em fogo alto por cerca de 3 min de cada lado.",
            "Arrume as carnes lado a lado numa tábua.",
        )
    }

    @Test
    fun `tabua de grelhados com acompanhamentos e vinagrete`() {
        val recipe = almoco(
            food("sobrecoxa_de_frango_assada", 150),
            food("coracao_bovino_cozido", 50),
            food("arroz_branco_cozido", 150),
            food("feijao_carioca_cozido", 100),
            food("tomate", 100),
            food("cebola", 25),
            food("oleo_de_soja", 10),
            food("gergelim", 10),
        )
        assertRecipe(
            recipe,
            title = "Tábua de grelhados: sobrecoxa e coração, com arroz",
            minutes = 50,
            "Cozinhe o feijão-carioca (100 g pronto, cerca de 40 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Asse a sobrecoxa de frango (150 g pronta, cerca de 300 g crua) no forno a 200 °C por cerca de 40 min, ou grelhe em fogo médio por cerca de 10 min de cada lado.",
            "Corte o coração bovino (50 g pronto, cerca de 85 g cru) em cubos e grelhe em metade do óleo de soja (10 g) em fogo alto por cerca de 3 min de cada lado.",
            "Pique bem miúdo o tomate (100 g, cerca de 105 g na compra) e a cebola (25 g, cerca de 30 g na compra) para o vinagrete e tempere com a outra metade do óleo.",
            "Arrume tudo lado a lado numa tábua, com as carnes no centro e os acompanhamentos em volta; polvilhe o gergelim (10 g) por cima.",
        )
    }

    @Test
    fun `coracao ovos e repolho com oleo`() {
        val recipe = almoco(
            food("coracao_bovino_cozido", 100),
            food("ovo_cozido", 200),
            food("repolho_cozido", 100),
            food("oleo_de_soja", 10),
        )
        assertRecipe(
            recipe,
            title = "Tábua de coração, ovos cozidos e repolho refogado",
            minutes = 20,
            "Cozinhe os 4 ovos (200 g) em água fervente por cerca de 10 min e descasque.",
            "Corte o coração bovino (100 g pronto, cerca de 165 g cru) em cubos e grelhe em metade do óleo de soja (10 g) em fogo alto por cerca de 3 min de cada lado.",
            "Refogue o repolho (100 g pronto, cerca de 125 g cru) na outra metade do óleo por cerca de 5 min.",
            "Arrume tudo lado a lado numa tábua.",
        )
    }

    @Test
    fun `coracao ovos e repolho sem gordura`() {
        val recipe = almoco(
            food("coracao_bovino_cozido", 100),
            food("ovo_cozido", 200),
            food("repolho_cozido", 100),
        )
        assertRecipe(
            recipe,
            title = "Tábua de coração, ovos cozidos e repolho",
            minutes = 20,
            "Cozinhe os 4 ovos (200 g) em água fervente por cerca de 10 min e descasque.",
            "Corte o coração bovino (100 g pronto, cerca de 165 g cru) em cubos e grelhe em frigideira antiaderente em fogo alto por cerca de 3 min de cada lado.",
            "Cozinhe o repolho (100 g pronto, cerca de 125 g cru) em água por cerca de 5 min.",
            "Arrume tudo lado a lado numa tábua.",
        )
    }

    @Test
    fun `frango ovos couve e arroz`() {
        val recipe = almoco(
            food("peito_de_frango_grelhado", 100),
            food("ovo_cozido", 100),
            food("couve_cozida", 100),
            food("arroz_branco_cozido", 150),
            food("azeite_de_oliva", 10),
        )
        assertRecipe(
            recipe,
            title = "Tábua de frango e ovos cozidos, com arroz e couve",
            minutes = 25,
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Grelhe o peito de frango (100 g pronto, cerca de 145 g cru) em metade do azeite (10 g) por cerca de 5 min de cada lado.",
            "Cozinhe os 2 ovos (100 g) em água fervente por cerca de 10 min e descasque.",
            "Refogue a couve (100 g pronta, cerca de 145 g crua) na outra metade do azeite por cerca de 3 min.",
            "Arrume tudo lado a lado numa tábua.",
        )
    }

    @Test
    fun `figado e carne bovina`() {
        val recipe = almoco(
            food("figado_bovino_na_frigideira", 50),
            food("patinho_assado", 100),
            food("batata_assada", 150),
            food("alface_crespa", 50),
        )
        assertRecipe(
            recipe,
            title = "Tábua de patinho e fígado, com batata e salada",
            minutes = 55,
            "Asse a batata (150 g pronta, cerca de 190 g crua) com casca no forno a 200 °C por cerca de 45 min.",
            "Asse o patinho (100 g pronto, cerca de 145 g cru) no forno a 180 °C por cerca de 40 min.",
            "Grelhe o fígado bovino (50 g pronto, cerca de 70 g cru) em bifes finos em frigideira antiaderente por cerca de 2 min de cada lado.",
            "Pique a alface (50 g, cerca de 70 g na compra) para a salada.",
            "Arrume tudo lado a lado numa tábua, com as carnes no centro e os acompanhamentos em volta.",
        )
    }

    @Test
    fun `peixe e frango`() {
        val recipe = almoco(
            food("tilapia_grelhada", 100),
            food("peito_de_frango_grelhado", 100),
            food("arroz_branco_cozido", 100),
            food("pepino", 100),
            food("suco_de_limao", 10),
        )
        assertRecipe(
            recipe,
            title = "Tábua de grelhados: tilápia e frango, com arroz",
            minutes = 25,
            "Cozinhe o arroz (100 g pronto, cerca de 35 g cru) em água por cerca de 15 min.",
            "Grelhe o peito de frango (100 g pronto, cerca de 145 g cru) em frigideira antiaderente por cerca de 5 min de cada lado.",
            "Grelhe o filé de tilápia (100 g pronto, cerca de 125 g cru) em frigideira antiaderente por cerca de 4 min de cada lado.",
            "Pique o pepino (100 g, cerca de 105 g na compra) para a salada e tempere com o suco de limão (10 g, cerca de 25 g de limão).",
            "Arrume tudo lado a lado numa tábua, com as carnes no centro e os acompanhamentos em volta.",
        )
    }

    @Test
    fun `duas carnes e ovos`() {
        val recipe = almoco(
            food("sobrecoxa_de_frango_assada", 150),
            food("coracao_bovino_cozido", 100),
            food("ovo_frito", 50),
            food("oleo_de_soja", 15),
            food("taco_mandioca", 150),
        )
        assertRecipe(
            recipe,
            title = "Tábua de sobrecoxa e coração, com mandioca",
            minutes = 50,
            "Cozinhe a mandioca (150 g pronta, cerca de 190 g crua) em água por cerca de 30 min.",
            "Asse a sobrecoxa de frango (150 g pronta, cerca de 300 g crua) no forno a 200 °C por cerca de 40 min, ou grelhe em fogo médio por cerca de 10 min de cada lado.",
            "Corte o coração bovino (100 g pronto, cerca de 165 g cru) em cubos e grelhe em metade do óleo de soja (15 g) em fogo alto por cerca de 3 min de cada lado.",
            "Frite o ovo (50 g) na outra metade do óleo por cerca de 3 min.",
            "Arrume tudo lado a lado numa tábua, com as carnes no centro e os acompanhamentos em volta.",
        )
    }

    @Test
    fun `carnes de panela`() {
        val recipe = almoco(
            food("acem_cozido", 100),
            food("moela_de_frango_cozida", 50),
            food("angu_de_fuba", 150),
        )
        assertRecipe(
            recipe,
            title = "Tábua de acém e moela, com angu",
            minutes = 50,
            "Prepare o angu (150 g pronto, cerca de 25 g de fubá) cozinhando o fubá em água por cerca de 20 min, sem parar de mexer.",
            "Cozinhe o acém (100 g pronto, cerca de 165 g cru) na pressão por cerca de 40 min.",
            "Cozinhe a moela (50 g pronta, cerca de 85 g crua) na pressão por cerca de 25 min e doure em frigideira antiaderente por cerca de 3 min.",
            "Arrume tudo lado a lado numa tábua, com as carnes no centro e os acompanhamentos em volta.",
        )
    }

    @Test
    fun `sardinha em lata e figado de frango`() {
        val recipe = almoco(
            food("sardinha_em_oleo", 50),
            food("figado_de_frango_cozido", 25),
            food("gergelim", 5),
            food("arroz_branco_cozido", 150),
        )
        assertRecipe(
            recipe,
            title = "Sardinha com arroz",
            minutes = 25,
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Grelhe o fígado de frango (25 g pronto, cerca de 35 g cru) em frigideira antiaderente por cerca de 3 min de cada lado, sem deixar passar do ponto.",
            "Escorra a sardinha em lata (50 g, cerca de 75 g na compra).",
            "Monte o prato com tudo lado a lado e polvilhe o gergelim (5 g) por cima.",
        )
    }

    @Test
    fun `so verduras`() {
        val recipe = almoco(
            food("couve_cozida", 100),
            food("tomate", 100),
            food("pepino", 50),
            food("alface_crespa", 25),
        )
        assertRecipe(
            recipe,
            title = "Couve com salada",
            minutes = 15,
            "Cozinhe a couve (100 g pronta, cerca de 145 g crua) no vapor por cerca de 5 min.",
            "Pique o tomate (100 g, cerca de 105 g na compra), o pepino (50 g, cerca de 55 g na compra) e a alface (25 g, cerca de 35 g na compra) para a salada.",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `refeicao enorme junta passos ate caber em seis`() {
        val recipe = almoco(
            food("arroz_branco_cozido", 75),
            food("beterraba_cozida", 50),
            food("feijao_carioca_cozido", 25),
            food("macarrao_cozido", 150),
            food("moela_de_frango_cozida", 50),
            food("oleo_de_soja", 5),
            food("peito_de_frango_grelhado", 75),
            food("repolho_cozido", 50),
            food("taco_sardinha_assada", 75),
            food("cebola", 25),
            food("laranja", 150),
        )
        assertRecipe(
            recipe,
            title = "Tábua de frango e sardinha, com macarrão",
            minutes = 50,
            "Cozinhe o feijão-carioca (25 g pronto, cerca de 10 g cru) na pressão por cerca de 30 min, junte a cebola (25 g, cerca de 30 g na compra) picada ao feijão enquanto cozinha, cozinhe o arroz (75 g pronto, cerca de 30 g cru) em água por cerca de 15 min e o macarrão (150 g pronto, cerca de 65 g cru) em água fervente por cerca de 10 min e escorra.",
            "Cozinhe a moela (50 g pronta, cerca de 85 g crua) na pressão por cerca de 25 min e doure em frigideira antiaderente por cerca de 3 min.",
            "Asse a sardinha (75 g pronta, cerca de 135 g crua) no forno a 200 °C por cerca de 20 min.",
            "Grelhe o peito de frango (75 g pronto, cerca de 105 g cru) no óleo de soja (5 g) por cerca de 5 min de cada lado.",
            "Cozinhe a beterraba (50 g pronta, cerca de 60 g crua) em água por cerca de 40 min e o repolho (50 g pronto, cerca de 65 g cru) em água por cerca de 5 min.",
            "Arrume tudo lado a lado numa tábua, com as carnes no centro e os acompanhamentos em volta; deixe a laranja (150 g, cerca de 215 g na compra) para a sobremesa.",
        )
    }

    @Test
    fun `sobras fora do padrao no almoco`() {
        val recipe = almoco(
            food("musculo_cozido", 100),
            food("inhame_cozido", 150),
            food("quiabo_cozido", 100),
            food("suco_de_laranja", 200),
            food("queijo_mucarela", 30),
            food("pao_frances", 50),
        )
        assertRecipe(
            recipe,
            title = "Músculo cozido com inhame e quiabo",
            minutes = 50,
            "Cozinhe o inhame (150 g pronto, cerca de 190 g cru) em água por cerca de 25 min.",
            "Cozinhe o músculo (100 g pronto, cerca de 165 g cru) na pressão por cerca de 40 min.",
            "Cozinhe o quiabo (100 g pronto, cerca de 120 g cru) em água por cerca de 8 min.",
            "Monte o prato com tudo lado a lado, junte a muçarela (30 g) e sirva com o pão francês (50 g) e o suco de laranja (200 g, cerca de 445 g de laranja).",
        )
    }

    @Test
    fun `alimento importado sem grupo`() {
        val recipe = almoco(
            RecipeItem("x1", "Hambúrguer de soja caseiro", 120.0, yieldFactor = 0.8),
            food("arroz_branco_cozido", 150),
        )
        assertRecipe(
            recipe,
            title = "Arroz com hambúrguer de soja caseiro",
            minutes = 25,
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Monte o prato com tudo lado a lado e sirva também hambúrguer de soja caseiro (120 g, cerca de 150 g na compra).",
        )
    }

    @Test
    fun `alimentos importados reconhecidos pelo nome`() {
        val recipe = almoco(
            RecipeItem("x2", "Arroz parboilizado cozido", 150.0, FoodGroup.CEREAIS),
            RecipeItem("x3", "Peito de frango desfiado", 100.0),
            RecipeItem("x4", "Ovo caipira", 100.0, FoodGroup.OVOS, portionGrams = 100.0),
            RecipeItem("x5", "Azeite extravirgem", 10.0),
        )
        assertRecipe(
            recipe,
            title = "Tábua de frango e ovos fritos, com arroz",
            minutes = 25,
            "Cozinhe o arroz (150 g) em água por cerca de 15 min.",
            "Grelhe o peito de frango (100 g) em metade do azeite (10 g) por cerca de 5 min de cada lado.",
            "Frite os ovos (100 g) na outra metade do azeite por cerca de 3 min.",
            "Arrume tudo lado a lado numa tábua.",
        )
    }

    @Test
    fun `punhado de miudos nao faz tabua nem entra no nome`() {
        val recipe = almoco(
            food("peito_de_frango_grelhado", 125),
            food("moela_de_frango_cozida", 25),
            food("arroz_branco_cozido", 150),
            food("feijao_carioca_cozido", 100),
            food("repolho_cru", 50),
        )
        assertRecipe(
            recipe,
            title = "Frango grelhado com arroz e feijão",
            minutes = 40,
            "Cozinhe o feijão-carioca (100 g pronto, cerca de 40 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.",
            "Cozinhe a moela (25 g pronta, cerca de 40 g crua) na pressão por cerca de 25 min e doure em frigideira antiaderente por cerca de 3 min.",
            "Grelhe o peito de frango (125 g pronto, cerca de 180 g cru) em frigideira antiaderente por cerca de 5 min de cada lado.",
            "Pique o repolho cru (50 g, cerca de 65 g na compra) para a salada.",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `proteina pequena sozinha deixa o nome para a base`() {
        val recipe = almoco(
            food("figado_de_frango_cozido", 25),
            food("macarrao_integral_cozido", 125),
            food("feijao_carioca_cozido", 50),
            food("chuchu_cozido", 100),
            food("oleo_de_soja", 15),
        )
        assertRecipe(
            recipe,
            title = "Macarrão integral com feijão e chuchu refogado",
            minutes = 40,
            "Cozinhe o feijão-carioca (50 g pronto, cerca de 20 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o macarrão integral (125 g pronto, cerca de 55 g cru) em água fervente por cerca de 10 min e escorra.",
            "Grelhe o fígado de frango (25 g pronto, cerca de 35 g cru) em metade do óleo de soja (15 g) por cerca de 3 min de cada lado, sem deixar passar do ponto.",
            "Refogue o chuchu (100 g pronto, cerca de 120 g cru) na outra metade do óleo por cerca de 10 min.",
            "Monte o prato com tudo lado a lado.",
        )
    }

    @Test
    fun `manteiga sem uso derrete sobre o que esta quente`() {
        val recipe = almoco(
            food("acem_cozido", 100),
            food("feijao_carioca_cozido", 100),
            food("alface_crespa", 50),
            food("manteiga", 10),
        )
        assertRecipe(
            recipe,
            title = "Acém de panela com feijão e salada de alface",
            minutes = 50,
            "Cozinhe o feijão-carioca (100 g pronto, cerca de 40 g cru) na pressão por cerca de 30 min, ou só aqueça se já estiver cozido.",
            "Cozinhe o acém (100 g pronto, cerca de 165 g cru) na pressão por cerca de 40 min.",
            "Pique a alface (50 g, cerca de 70 g na compra) para a salada.",
            "Monte o prato com tudo lado a lado e derreta a manteiga (10 g) sobre o feijão.",
        )
    }

    @Test
    fun `ovo cozido vai para a frigideira quando sobra gordura`() {
        val recipe = lanche(
            food("ovo_cozido", 100),
            food("laranja", 150),
            food("linhaca", 20),
            food("margarina", 20),
        )
        assertRecipe(
            recipe,
            title = "Ovos fritos com laranja e linhaça",
            minutes = 10,
            "Frite os 2 ovos (100 g) na margarina (20 g) por cerca de 3 min.",
            "Descasque a laranja (150 g, cerca de 215 g na compra) e separe em gomos.",
            "Polvilhe a linhaça (20 g) sobre a laranja.",
        )
    }

    // ------------------------------------------------------------------ refeições leves

    @Test
    fun `mingau de aveia com banana`() {
        val recipe = lanche(
            food("aveia_em_flocos", 40),
            food("leite_integral", 200),
            food("banana", 100),
        )
        assertRecipe(
            recipe,
            title = "Mingau de aveia com banana",
            minutes = 10,
            "Leve ao fogo a aveia (40 g) com o leite integral (200 g) e cozinhe, mexendo, por cerca de 5 min, até engrossar.",
            "Junte a banana (100 g, cerca de 155 g na compra) em pedaços.",
        )
    }

    @Test
    fun `iogurte com fruta e castanha`() {
        val recipe = lanche(
            food("iogurte_natural_integral", 200),
            food("banana", 100),
            food("castanha_do_para", 10),
        )
        assertRecipe(
            recipe,
            title = "Iogurte com banana e castanha-do-pará",
            minutes = 5,
            "Coloque o iogurte natural (200 g) numa tigela e junte a banana (100 g, cerca de 155 g na compra) em pedaços.",
            "Finalize com a castanha-do-pará (10 g) por cima.",
        )
    }

    @Test
    fun `tigela de iogurte com aveia`() {
        val recipe = lanche(
            food("iogurte_natural_integral", 200),
            food("aveia_em_flocos", 30),
            food("taco_morango", 100),
            food("chia", 5),
        )
        assertRecipe(
            recipe,
            title = "Iogurte com morango, aveia e chia",
            minutes = 5,
            "Coloque o iogurte natural (200 g) numa tigela e misture a aveia (30 g); junte o morango (100 g, cerca de 105 g na compra) em pedaços.",
            "Finalize com a chia (5 g) por cima.",
        )
    }

    @Test
    fun `pao com ovo frito`() {
        val recipe = lanche(
            food("pao_frances", 50),
            food("ovo_frito", 50),
            food("manteiga", 5),
        )
        assertRecipe(
            recipe,
            title = "Pão francês com ovo frito",
            minutes = 10,
            "Frite o ovo (50 g) na manteiga (5 g) por cerca de 3 min.",
            "Abra o pão francês (50 g) e recheie com o ovo.",
        )
    }

    @Test
    fun `pao recheado com fruta`() {
        val recipe = lanche(
            food("pao_de_forma_integral", 50),
            food("queijo_minas_frescal", 30),
            food("taco_presunto", 15),
            food("taco_requeijao", 15),
            food("laranja", 150),
        )
        assertRecipe(
            recipe,
            title = "Pão com queijo minas, requeijão e presunto",
            minutes = 5,
            "Abra o pão de forma integral (50 g), passe o requeijão (15 g) e recheie com o queijo minas (30 g) e o presunto (15 g).",
            "Descasque a laranja (150 g, cerca de 215 g na compra) e separe em gomos.",
        )
    }

    @Test
    fun `tapioca com queijo`() {
        val recipe = lanche(
            food("taco_tapioca_com_manteiga", 100),
            food("queijo_mucarela", 30),
        )
        assertRecipe(
            recipe,
            title = "Tapioca com muçarela",
            minutes = 10,
            "Faça a tapioca (100 g) na frigideira quente, por cerca de 2 min de cada lado e recheie com a muçarela (30 g).",
        )
    }

    @Test
    fun `cuscuz com ovos cozidos`() {
        val recipe = lanche(
            food("taco_cuscuz_de_milho", 150),
            food("ovo_cozido", 100),
            food("manteiga", 10),
        )
        assertRecipe(
            recipe,
            title = "Cuscuz com ovos fritos",
            minutes = 25,
            "Umedeça o flocão com água e uma pitada de sal, espere cerca de 10 min e cozinhe o cuscuz (150 g pronto, cerca de 70 g de flocão de milho) no vapor por cerca de 10 min; derreta metade da manteiga (10 g) por cima.",
            "Frite os 2 ovos (100 g) na outra metade da manteiga por cerca de 3 min.",
        )
    }

    @Test
    fun `vitamina`() {
        val recipe = lanche(
            food("leite_integral", 200),
            food("banana", 100),
            food("mamao", 100),
            food("chia", 5),
            food("pasta_de_amendoim", 10),
        )
        assertRecipe(
            recipe,
            title = "Vitamina de banana e mamão",
            minutes = 5,
            "Bata no liquidificador o leite integral (200 g), a banana (100 g, cerca de 155 g na compra), o mamão (100 g, cerca de 155 g na compra), a chia (5 g) e a pasta de amendoim (10 g) por cerca de 1 min.",
        )
    }

    @Test
    fun `laranja com amendoim e gergelim`() {
        val recipe = lanche(
            food("amendoim_torrado", 30),
            food("gergelim", 10),
            food("laranja", 150),
        )
        assertRecipe(
            recipe,
            title = "Laranja com amendoim e gergelim",
            minutes = 5,
            "Descasque a laranja (150 g, cerca de 215 g na compra) e separe em gomos.",
            "Sirva a laranja com o amendoim (30 g) e polvilhe o gergelim (10 g) por cima.",
        )
    }

    @Test
    fun `pipoca com copo de leite`() {
        val recipe = lanche(
            food("pipoca_sem_oleo", 50),
            food("leite_desnatado", 200),
            food("leite_em_po_integral", 40),
            food("gergelim", 15),
            food("laranja", 150),
        )
        assertRecipe(
            recipe,
            title = "Pipoca com gergelim, laranja e copo de leite",
            minutes = 10,
            "Estoure a pipoca (50 g pronta, cerca de 55 g de milho de pipoca) em panela tampada, em fogo médio, por cerca de 5 min; misture o gergelim (15 g) à pipoca.",
            "Descasque a laranja (150 g, cerca de 215 g na compra) e separe em gomos.",
            "Dissolva o leite em pó (40 g) no leite desnatado (200 g) e complete com água a gosto.",
        )
    }

    @Test
    fun `ovos cozidos com queijo e tomate`() {
        val recipe = lanche(
            food("ovo_cozido", 100),
            food("queijo_mucarela", 30),
            food("tomate", 50),
        )
        assertRecipe(
            recipe,
            title = "Ovos cozidos com muçarela e tomate",
            minutes = 15,
            "Cozinhe os 2 ovos (100 g) em água fervente por cerca de 10 min e descasque.",
            "Pique o tomate (50 g, cerca de 55 g na compra) para acompanhar; sirva a muçarela (30 g) em fatias, ao lado.",
        )
    }

    @Test
    fun `pao com sardinha`() {
        val recipe = lanche(
            food("sardinha_em_oleo", 50),
            food("pao_frances", 50),
        )
        assertRecipe(
            recipe,
            title = "Pão francês com sardinha",
            minutes = 5,
            "Abra o pão francês (50 g) e recheie com a sardinha em lata (50 g, cerca de 75 g na compra).",
        )
    }

    @Test
    fun `lanche estranho de sardinha e banana`() {
        val recipe = lanche(
            food("sardinha_em_oleo", 50),
            food("banana", 100),
            food("margarina", 5),
        )
        assertRecipe(
            recipe,
            title = "Sardinha com banana",
            minutes = 5,
            "Escorra a sardinha em lata (50 g, cerca de 75 g na compra).",
            "Descasque a banana (100 g, cerca de 155 g na compra).",
            "Use a margarina (5 g) no preparo de outra refeição do dia: nesta não há onde pôr.",
        )
    }

    @Test
    fun `pao com pasta de amendoim e vitamina`() {
        val recipe = lanche(
            food("pao_de_forma", 50),
            food("pasta_de_amendoim", 20),
            food("banana", 100),
            food("leite_integral", 200),
        )
        assertRecipe(
            recipe,
            title = "Pão com pasta de amendoim e vitamina de banana",
            minutes = 5,
            "Bata no liquidificador o leite integral (200 g) e a banana (100 g, cerca de 155 g na compra) por cerca de 1 min.",
            "Abra o pão de forma (50 g) e passe a pasta de amendoim (20 g).",
        )
    }

    @Test
    fun `batata doce com ovos`() {
        val recipe = lanche(
            food("batata_doce_cozida", 150),
            food("ovo_cozido", 100),
        )
        assertRecipe(
            recipe,
            title = "Batata-doce com ovos cozidos",
            minutes = 30,
            "Cozinhe a batata-doce (150 g pronta, cerca de 175 g crua) em água por cerca de 25 min.",
            "Cozinhe os 2 ovos (100 g) em água fervente por cerca de 10 min e descasque.",
        )
    }

    @Test
    fun `pao de queijo com suco`() {
        val recipe = lanche(
            food("taco_pao_de_queijo", 100),
            food("suco_de_laranja", 200),
            food("mamao", 100),
        )
        assertRecipe(
            recipe,
            title = "Pão de queijo com mamão e suco de laranja",
            minutes = 30,
            "Asse o pão de queijo (100 g, cerca de 120 g na compra) no forno a 180 °C por cerca de 25 min.",
            "Corte o mamão (100 g, cerca de 155 g na compra) em pedaços.",
            "Sirva com o suco de laranja (200 g, cerca de 445 g de laranja).",
        )
    }

    @Test
    fun `so uma fruta`() {
        val recipe = lanche(
            food("banana", 100),
        )
        assertRecipe(
            recipe,
            title = "Banana",
            minutes = 5,
            "Descasque a banana (100 g, cerca de 155 g na compra).",
        )
    }

    @Test
    fun `so uma colher de sementes`() {
        val recipe = lanche(
            food("gergelim", 10),
        )
        assertRecipe(
            recipe,
            title = "Gergelim",
            minutes = 5,
            "Sirva o gergelim (10 g).",
        )
    }

    @Test
    fun `lanche com de tudo um pouco`() {
        val recipe = lanche(
            food("aveia_em_flocos", 70),
            food("laranja", 150),
            food("leite_integral", 100),
            food("linhaca", 20),
            food("margarina", 20),
            food("ovo_frito", 50),
            food("taco_queijo_prato", 45),
        )
        assertRecipe(
            recipe,
            title = "Mingau de aveia com ovo frito e laranja",
            minutes = 10,
            "Frite o ovo (50 g) em metade da margarina (20 g) por cerca de 3 min.",
            "Leve ao fogo a aveia (70 g) com o leite integral (100 g) e um pouco de água e cozinhe, mexendo, por cerca de 5 min, até engrossar; misture a outra metade da margarina.",
            "Finalize com a linhaça (20 g) por cima.",
            "Descasque a laranja (150 g, cerca de 215 g na compra) e separe em gomos.",
            "Sirva o queijo prato (45 g) em fatias, ao lado.",
        )
    }

    @Test
    fun `frutas com castanha e queijo`() {
        val recipe = lanche(
            food("uva", 100),
            food("maca", 100),
            food("castanha_de_caju", 20),
            food("queijo_minas_frescal", 30),
        )
        assertRecipe(
            recipe,
            title = "Uvas com maçã, queijo minas e castanha de caju",
            minutes = 5,
            "Lave as uvas (100 g, cerca de 105 g na compra) e a maçã (100 g, cerca de 110 g na compra).",
            "Sirva as frutas com a castanha de caju (20 g).",
            "Sirva o queijo minas (30 g) em fatias, ao lado.",
        )
    }

    @Test
    fun `lanche so de importados`() {
        val recipe = lanche(
            RecipeItem("y1", "Granola caseira", 40.0),
            RecipeItem("y2", "Kefir", 200.0),
        )
        assertRecipe(
            recipe,
            title = "Granola caseira com kefir",
            minutes = 5,
            "Sirva granola caseira (40 g) e kefir (200 g).",
        )
    }

    @Test
    fun `ovo sem porcao conhecida nao ganha contagem`() {
        val recipe = lanche(
            RecipeItem("y3", "Ovo", 90.0, FoodGroup.OVOS),
            RecipeItem("y4", "Manteiga ghee", 5.0, FoodGroup.OLEOS),
            RecipeItem("y5", "Pão sírio", 60.0, FoodGroup.CEREAIS),
        )
        assertRecipe(
            recipe,
            title = "Pão com ovos fritos",
            minutes = 10,
            "Frite os ovos (90 g) na manteiga (5 g) por cerca de 3 min.",
            "Abra o pão (60 g) e recheie com os ovos.",
        )
    }

    @Test
    fun `gordura sem par na refeicao nao e servida sozinha`() {
        val recipe = lanche(
            food("laranja", 150),
            food("linhaca", 10),
            food("margarina", 20),
        )
        assertRecipe(
            recipe,
            title = "Laranja com linhaça",
            minutes = 5,
            "Descasque a laranja (150 g, cerca de 215 g na compra) e separe em gomos.",
            "Polvilhe a linhaça (10 g) sobre a laranja.",
            "Use a margarina (20 g) no preparo de outra refeição do dia: nesta não há onde pôr.",
        )
    }

    @Test
    fun `so sementes e leite em po`() {
        val recipe = lanche(
            food("amendoim_torrado", 20),
            food("leite_em_po_integral", 10),
        )
        assertRecipe(
            recipe,
            title = "Amendoim com copo de leite",
            minutes = 5,
            "Dissolva o leite em pó (10 g) em um copo de água.",
            "Sirva com o amendoim (20 g).",
        )
    }

    // ----------------------------------------------------------------------------------- regras

    @Test
    fun `nome curto do prato cabe no widget`() {
        val board = almoco(
            food("sobrecoxa_de_frango_assada", 150),
            food("coracao_bovino_cozido", 50),
            food("arroz_branco_cozido", 150),
            food("feijao_carioca_cozido", 100),
        )
        assertEquals("Tábua de grelhados: sobrecoxa e coração, com arroz", board.title)
        assertEquals("Tábua de sobrecoxa e coração", board.shortTitle)
        val plate = almoco(food("peito_de_frango_grelhado", 150), food("arroz_branco_cozido", 150), food("feijao_carioca_cozido", 100))
        assertEquals("Frango grelhado com arroz e feijão", plate.title)
        assertEquals(plate.title, plate.shortTitle)
        val snack = lanche(food("pao_de_forma_integral", 50), food("queijo_minas_frescal", 30), food("taco_presunto", 15), food("taco_requeijao", 15))
        assertEquals("Pão com queijo minas, requeijão e presunto", snack.title)
        assertEquals("Pão com queijo minas e requeijão", snack.shortTitle)
    }

    @Test
    fun `refeicao sem alimentos nao tem receita`() {
        assertNull(RecipeBuilder.build(Meal.ALMOCO, emptyList()))
    }

    @Test
    fun `almoco e jantar sao refeicoes principais e as demais sao leves`() {
        val items = listOf(food("ovo_cozido", 100), food("banana", 100))
        val main = RecipeBuilder.build(main = true, items = items)
        val light = RecipeBuilder.build(main = false, items = items)
        for (meal in Meal.entries) {
            val expected = if (meal.name == "ALMOCO" || meal.name == "JANTAR") main else light
            assertEquals(expected, RecipeBuilder.build(meal, items), meal.name)
        }
    }

    @Test
    fun `o tempo e sempre aproximado`() {
        val recipe = almoco(food("peito_de_frango_grelhado", 150), food("arroz_branco_cozido", 150))
        assertEquals("cerca de 25 min", recipe.time)
        assertEquals("Sugestão de preparo", Recipe.LABEL)
    }

    @Test
    fun `ovo nunca vira omelete nem mexido`() {
        val meals = listOf(
            listOf(RecipeItem("o1", "Omelete simples", 100.0, FoodGroup.OVOS), food("queijo_mucarela", 30), food("tomate", 50)),
            listOf(RecipeItem("o2", "Ovo mexido", 100.0, FoodGroup.OVOS), food("pao_frances", 50)),
            listOf(RecipeItem("o3", "Ovos de galinha", 100.0), food("manteiga", 5)),
            listOf(food("ovo_cozido", 100), food("ovo_frito", 100), food("coracao_bovino_cozido", 75)),
        )
        for (items in meals) for (main in listOf(true, false)) {
            val recipe = RecipeBuilder.build(main, items)!!
            val text = (listOf(recipe.title) + recipe.steps).joinToString(" ").lowercase()
            assertTrue("omelete" !in text && "mexid" !in text && "bata os ovos" !in text, text)
            assertTrue("ovos fritos" in text || "ovos cozidos" in text || "ovo frito" in text || "ovo cozido" in text, text)
        }
    }

    @Test
    fun `quantidade crua so aparece quando o rendimento e conhecido`() {
        val known = almoco(RecipeItem("a", "Arroz branco cozido", 150.0, FoodGroup.CEREAIS, yieldFactor = 2.8))
        val unknown = almoco(RecipeItem("a", "Arroz branco cozido", 150.0, FoodGroup.CEREAIS))
        assertEquals("Cozinhe o arroz (150 g pronto, cerca de 55 g cru) em água por cerca de 15 min.", known.steps[0])
        assertEquals("Cozinhe o arroz (150 g) em água por cerca de 15 min.", unknown.steps[0])
    }
}
