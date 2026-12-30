package app.stigler.ui.app

import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.stigler.data.StiglerDatabase
import app.stigler.data.StiglerRepository
import app.stigler.ui.theme.StiglerTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * O app inteiro, do primeiro uso ao treino concluído, com banco em memória e dados de exemplo.
 * Grava PNGs de cada tela em app/build/capturas/. Roda só com -Pcapturas.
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

    private fun espera(texto: String, ms: Long = 30_000) {
        rule.waitUntil(ms) { rule.onAllNodesWithText(texto, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun doPrimeiroUsoAoTreinoConcluido() {
        val context = RuntimeEnvironment.getApplication()
        // Animações desligadas: as cenas param no quadro final e o teste consegue ficar ocioso.
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val db = Room.inMemoryDatabaseBuilder<StiglerDatabase>(context).setDriver(AndroidSQLiteDriver()).build()
        val repo = StiglerRepository(db, appVersion = "teste")
        rule.setContent { StiglerTheme { StiglerRoot(repo) } }

        espera("Comece")
        foto("01-primeiro-uso")
        rule.onNodeWithText("Usar dados de exemplo", ignoreCase = true).performClick()
        espera("Semana", 60_000)
        foto("02-inicio")

        // Refeição
        rule.onNodeWithText("Registrar", substring = true, ignoreCase = true).performClick()
        espera("Tá na mesa")
        foto("03-refeicao")
        rule.onNodeWithText("Comer tudo", ignoreCase = true).performClick()
        espera("Registrado", 30_000)
        foto("04-refeicao-registrada")
        rule.onNodeWithText("Voltar para o Stig", ignoreCase = true).performClick()
        espera("Semana")
        foto("05-inicio-depois")

        // Semana e folha de comida
        rule.onNodeWithText("Semana", ignoreCase = true).performClick()
        espera("toque num dia")
        foto("06-semana")
        rule.onNodeWithText("Lista de compras", ignoreCase = true).performScrollTo()
        foto("07-semana-fim")
        rule.onNodeWithText("Lista de compras", ignoreCase = true).performClick()
        foto("08-compras")
        rule.onNodeWithContentDescription("Fechar", substring = true).performClick()
        rule.onNodeWithContentDescription("Voltar para o Stig").performClick()
        espera("Dados")

        // Treino
        rule.onAllNodesWithText("Treino", substring = true, ignoreCase = true).fetchSemanticsNodes().let { assertTrue("sem treino na tela inicial", it.isNotEmpty()) }
        rule.onAllNodesWithText("Treino", substring = true, ignoreCase = true)[0].performClick()
        espera("Série 1 feita")
        foto("09-treino")
        rule.onNodeWithTag("demo").performClick()
        espera("Junto comigo")
        foto("10-demonstracao")
        rule.onNodeWithContentDescription("Fechar a demonstração").performClick()
        var guarda = 0
        while (rule.onAllNodesWithText("Concluir treino", ignoreCase = true).fetchSemanticsNodes().isEmpty() && guarda++ < 40) {
            val serie = rule.onAllNodesWithText("feita", substring = true, ignoreCase = true).fetchSemanticsNodes()
            val botao = rule.onAllNodesWithText("Próximo exercício", ignoreCase = true).fetchSemanticsNodes()
            if (botao.isNotEmpty()) {
                rule.onNodeWithText("Próximo exercício", ignoreCase = true).performClick()
            } else {
                assertTrue("sem botão de série", serie.isNotEmpty())
                rule.onNode(androidx.compose.ui.test.hasText("Série", substring = true, ignoreCase = true) and androidx.compose.ui.test.hasText("feita", substring = true, ignoreCase = true) and androidx.compose.ui.test.hasClickAction()).performClick()
            }
            rule.waitForIdle()
            Thread.sleep(120)
        }
        foto("11-treino-completo")
        rule.onNodeWithText("Concluir treino", ignoreCase = true).performClick()
        espera("treino concluído")
        foto("12-treino-concluido")
        rule.onNodeWithText("Voltar para o Stig", ignoreCase = true).performClick()
        espera("Dados")
        foto("13-inicio-final")

        // Dados e poses
        rule.onNodeWithText("Dados", ignoreCase = true).performClick()
        espera("Arquivos")
        foto("14-dados")
        rule.onNodeWithText("Folha de poses", ignoreCase = true).performScrollTo().performClick()
        espera("Poses")
        foto("15-poses")
        rule.onNodeWithContentDescription("Voltar").performClick()
        espera("Arquivos")
        rule.onNodeWithText("Arquivos", ignoreCase = true).assertIsDisplayed()
        db.close()
    }
}
