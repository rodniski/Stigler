package app.stigler.ui.app

import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.stigler.core.foods.FoodBase
import app.stigler.data.StiglerDatabase
import app.stigler.data.StiglerRepository
import app.stigler.ui.theme.StiglerTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * O app inteiro, do primeiro uso ao treino concluído, com banco em memória e a base de alimentos
 * embarcada. As respostas do onboarding são fictícias. Grava PNGs de cada tela em
 * app/build/capturas/. Roda só com -Pcapturas.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
class AppFluxoTest {
    @get:Rule
    val rule = createComposeRule()

    private fun foto(nome: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/capturas/app-$nome.png")
    }

    private fun tem(texto: String) = rule.onAllNodesWithText(texto, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()

    private fun espera(texto: String, ms: Long = 30_000) {
        try {
            rule.waitUntil(ms) { tem(texto) }
        } catch (e: Throwable) {
            // Mostra o que havia na tela, para dar para entender a falha pelo relatório.
            println("ESPERAVA \"$texto\". Na tela:\n" + rule.onRoot().printToString(maxDepth = 40).lines().filter { "Text =" in it || "ContentDescription" in it }.joinToString("\n").take(3000))
            throw e
        }
    }

    private fun toca(texto: String) {
        rule.onNode(hasText(texto, ignoreCase = true) and hasClickAction()).performClick()
        rule.waitForIdle()
    }

    private fun digita(numero: String) = numero.forEach { rule.onNodeWithContentDescription(it.toString()).performClick() }

    @Test
    fun doPrimeiroUsoAoTreinoConcluido() {
        val context = RuntimeEnvironment.getApplication()
        // Animações desligadas: as cenas param no quadro final e o teste consegue ficar ocioso.
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val db = Room.inMemoryDatabaseBuilder<StiglerDatabase>(context).setDriver(AndroidSQLiteDriver()).build()
        // A base começa sem um alimento, como numa versão antiga do app; ele tem de chegar depois.
        var baseCompleta = false
        val base = FoodBase.load()
        val repo = StiglerRepository(db, appVersion = "teste", baseFoods = { if (baseCompleta) base else base.dropLast(1) })
        rule.setContent { StiglerTheme { StiglerRoot(repo) } }

        // Onboarding: uma pergunta por tela
        espera("Começar")
        foto("01-boas-vindas")
        toca("Começar")
        espera("pesa")
        // Valor fora da faixa: o app diz por quê, em vez de só travar o botão.
        digita("500")
        espera("de 30 a 300")
        foto("02a-peso-fora-da-faixa")
        repeat(3) { rule.onNodeWithContentDescription("Apagar").performClick() }
        digita("82")
        foto("02-peso")
        toca("Continuar")
        espera("altura")
        digita("178")
        toca("Continuar")
        espera("nasceu")
        digita("01051992")
        foto("03-nascimento")
        toca("Continuar")
        espera("Sexo")
        toca("Masculino")
        foto("04-sexo")
        toca("Continuar")
        espera("objetivo")
        toca("Perder gordura")
        foto("05-objetivo")
        toca("Continuar")
        espera("dias")
        toca("3")
        toca("Continuar")
        espera("alergia")
        toca("Lactose")
        foto("06-alergias")
        toca("Continuar")
        espera("não come")
        foto("07-nao-come")
        toca("Como de tudo")
        espera("prefere comer")
        toca("Pouco carboidrato")
        espera("não cetogênico")
        foto("07a-estilo-pouco-carboidrato")
        toca("Mais carne")
        espera("de carne pronta por dia")
        foto("07b-estilo-mais-carne")
        toca("Continuar")
        // Refeições: vêm marcadas café, almoço, lanche da tarde e jantar.
        espera("você faz")
        fun refeicao(nome: String) = rule.onNode(hasText(nome, ignoreCase = true) and hasClickAction())
        listOf("Café da manhã", "Almoço", "Lanche da tarde", "Jantar").forEach { refeicao(it).assertIsSelected() }
        listOf("Lanche da manhã", "Ceia").forEach { refeicao(it).assertIsNotSelected() }
        foto("07c-refeicoes")
        // Com duas marcadas, tocar numa delas não tira: pelo menos duas ficam.
        toca("Almoço")
        toca("Jantar")
        toca("Café da manhã")
        refeicao("Café da manhã").assertIsSelected()
        refeicao("Lanche da tarde").assertIsSelected()
        foto("07d-refeicoes-minimo")
        toca("Almoço")
        toca("Jantar")
        toca("Continuar")
        espera("Montar meu plano")
        foto("08-a-conta")
        toca("Montar meu plano")
        rule.waitUntil(180_000) { tem("Ver meu dia") || tem("Não fechou") || tem("Deu erro") }
        foto("09-plano-montado")
        assertTrue("o plano não fechou", tem("Ver meu dia") && !tem("Não fechou"))
        toca("Ver meu dia")
        espera("Semana")
        // O dia começa pelo café da manhã, e só aparecem as refeições escolhidas.
        espera("Registrar café da manhã")
        assert(!tem("Ceia")) { "a ceia não foi escolhida e apareceu no início" }
        foto("10-inicio")

        // Ajustes: mais duas refeições. O app avisa que precisa gerar de novo, e gera.
        toca("Ajustes")
        espera("Rever respostas")
        refeicao("Lanche da manhã").performScrollTo().performClick()
        refeicao("Ceia").performScrollTo().performClick()
        espera("As refeições mudaram")
        rule.onNode(hasText("Montar de novo", ignoreCase = true) and hasClickAction()).performScrollTo()
        foto("10a-ajustes-refeicoes")
        toca("Montar de novo")
        espera("Cardápio de 7 dias pronto", 180_000)
        rule.waitUntil(15_000) { !tem("As refeições mudaram") }
        foto("10b-ajustes-refeicoes-gerado")
        rule.onNodeWithContentDescription("Voltar para o Stig").performClick()
        espera("Semana")
        espera("Registrar café da manhã")
        rule.waitUntil(15_000) { !tem("Cardápio de 7 dias pronto") }
        foto("10c-inicio-seis-refeicoes")

        // Refeição
        rule.onNodeWithText("Registrar", substring = true, ignoreCase = true).performClick()
        espera("Comer tudo")
        // A refeição chega como prato: nome, alimentos com gramas e o preparo fechado.
        assert(tem("Como fazer")) { "a refeição apareceu sem a sugestão de preparo" }
        assert(!tem("Sugestão de preparo")) { "o preparo devia começar fechado" }
        rule.mainClock.advanceTimeBy(2_000)
        foto("11-refeicao")
        toca("Como fazer")
        espera("Sugestão de preparo")
        rule.mainClock.advanceTimeBy(2_000)
        foto("11b-refeicao-como-fazer")
        toca("Como fazer")
        rule.waitUntil(30_000) { !tem("Sugestão de preparo") }
        toca("Comer tudo")
        rule.waitUntil(30_000) { !tem("Comer tudo") }
        foto("12-refeicao-registrada")
        rule.onNodeWithContentDescription("Voltar para o Stig").performClick()
        espera("Semana")

        // Almoço: o prato com mais alimentos, para ver a cena cheia com o preparo fechado e aberto.
        toca("Almoço")
        espera("Comer tudo")
        rule.mainClock.advanceTimeBy(2_000)
        foto("12a-almoco")
        toca("Como fazer")
        espera("Sugestão de preparo")
        rule.mainClock.advanceTimeBy(2_000)
        foto("12b-almoco-como-fazer")
        toca("Como fazer")
        rule.waitUntil(30_000) { !tem("Sugestão de preparo") }
        rule.onNodeWithContentDescription("Voltar para o Stig").performClick()
        espera("Semana")

        // Semana e compras
        toca("Semana")
        espera("toque num dia")
        // Um cardápio recém-gerado cumpre as metas: o aviso de dia antigo não pode aparecer.
        assert(!tem("não segue as metas")) { "o dia de hoje foi acusado de fora das metas logo depois de gerado" }
        foto("13-semana")
        // Preço: toca num alimento da semana e informa o que paga por kg.
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("gramas", substring = true) and hasClickAction())[0].performClick()
        espera("Preço estimado")
        foto("13a-folha-do-alimento")
        toca("Informar o preço que eu pago")
        digita("20")
        foto("13b-preco")
        rule.onNode(hasText("Salvar preço", ignoreCase = true) and hasClickAction()).assertIsDisplayed().performClick()
        rule.waitUntil(15_000) { !tem("Salvar preço") }
        // O aviso de preço salvo some sozinho depois de uns segundos.
        espera("salvo")
        rule.waitUntil(15_000) { !tem("Monte o cardápio de novo para ele entrar na conta") }
        rule.onNodeWithText("Lista de compras", ignoreCase = true).performScrollTo()
        foto("14-semana-fim")
        toca("Lista de compras")
        foto("15-compras")
        rule.onNodeWithContentDescription("Fechar").performClick()
        rule.waitForIdle()
        foto("15b-compras-fechada")
        rule.onNodeWithContentDescription("Voltar para o Stig").performClick()
        rule.waitForIdle()
        foto("15c-de-volta")
        espera("Ajustes")

        // Treino
        rule.onNode(hasText("Treino", substring = true, ignoreCase = true) and hasClickAction()).performClick()
        espera("Série 1 feita")
        foto("16-treino")
        rule.onNodeWithTag("demo").performClick()
        espera("Junto comigo")
        foto("17-demonstracao")
        rule.onNodeWithContentDescription("Fechar a demonstração").performClick()
        rule.waitForIdle()
        foto("17b-demonstracao-fechada")
        espera("Série 1 feita")
        // Gravar a série é assíncrono: espera o botão da vez aparecer antes de tocar.
        val serie = hasText("Série", substring = true, ignoreCase = true) and hasText("feita", substring = true, ignoreCase = true) and hasClickAction()
        var guarda = 0
        while (guarda++ < 80) {
            rule.waitUntil(20_000) { tem("Concluir treino") || tem("Próximo exercício") || rule.onAllNodes(serie).fetchSemanticsNodes().isNotEmpty() }
            if (tem("Concluir treino")) break
            // Entre a espera e o toque a tela pode ter avançado sozinha: nesse caso, só tenta de novo.
            try {
                if (tem("Próximo exercício")) toca("Próximo exercício") else rule.onNode(serie).performClick()
            } catch (e: AssertionError) {
                Thread.sleep(50)
            }
            rule.waitForIdle()
        }
        foto("18-treino-completo")
        rule.onNodeWithText("Concluir treino", substring = true, ignoreCase = true).performClick()
        rule.waitForIdle()
        foto("19-treino-concluido")
        rule.onNodeWithContentDescription("Voltar para o Stig").performClick()
        espera("Ajustes")
        // Treino feito vale 50 XP, e o início tem de mostrar.
        rule.waitUntil(15_000) {
            rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("50 de 500 XP", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        foto("20-inicio-final")

        // Ajustes, a conta e o avançado
        toca("Ajustes")
        espera("Rever respostas")
        espera("Cardápio: mais carne")
        // A base do teste tem um alimento a menos, e um preço foi informado.
        espera("${base.size - 2} alimentos estão com preço estimado")
        foto("21-ajustes")
        rule.onNodeWithText("Avançado", ignoreCase = true).performScrollTo().performClick()
        rule.onNodeWithText("Exercícios", ignoreCase = true).performScrollTo()
        foto("22-avancado")
        rule.onNodeWithText("Importar arquivo", ignoreCase = true).assertIsDisplayed()

        // Base nova: só o alimento que faltava entra, e uma segunda passada não muda nada.
        baseCompleta = true
        assertEquals(1, runBlocking { repo.syncBase() }.newFoods)
        assertEquals(false, runBlocking { repo.syncBase() }.changed)
        // O banco em memória não é fechado aqui: a tela ainda o observa, e ele some com o teste.
    }
}
