package app.stigler.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.stigler.core.menu.Ray
import app.stigler.core.menu.RayState
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.today.MealFood
import app.stigler.core.today.NextMeal
import app.stigler.core.today.ProteinToday
import app.stigler.core.today.TodaySummary
import app.stigler.core.today.WorkoutToday
import app.stigler.ui.theme.StiglerTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Capturas do widget "Hoje" para revisão visual: o mesmo bitmap que vai para a tela inicial, em
 * cada fundo, tamanho e estado do dia, sobre um papel de parede de mentira (preto com laranja)
 * para dar para julgar os cantos e a transparência. Não comparam nada: só gravam PNGs em
 * app/build/capturas/widget/. Rodam apenas com -Pcapturas (ver app/build.gradle.kts).
 *
 * `previa-seletor.png` é a origem de res/drawable-nodpi/widget_today_preview.png (a prévia no
 * seletor de widgets): depois de mexer no desenho, copie o arquivo novo para lá.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class TodayWidgetCapturasTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val pasta = File("build/capturas/widget")

    // ------------------------------------------------------------------------------------
    // Estados do dia
    // ------------------------------------------------------------------------------------

    /** Um raio por nutriente, na ordem do app; fração `null` = sem dado. */
    private fun raios(vararg fracoes: Float?): List<Ray> = Nutrients.all.mapIndexed { i, n ->
        val f = fracoes[i % fracoes.size]
        val estado = when {
            f == null -> RayState.NO_DATA
            f >= 1f -> RayState.CLOSED
            else -> RayState.IN_PROGRESS
        }
        Ray(n, f?.let { it * 100.0 }, 100.0, null, f, estado, incomplete = false)
    }

    private val almoco = NextMeal.Pending(
        Meal.ALMOCO,
        listOf(MealFood("Frango", 150), MealFood("Arroz", 120), MealFood("Feijão", 80)),
        more = 2,
        dish = "Frango grelhado com arroz e feijão",
    )

    private val estados: List<Pair<String, TodaySummary>> = listOf(
        "refeicao-pendente" to TodaySummary.Ready(
            next = almoco,
            protein = ProteinToday(82.0, 164.0, 0.5f, incomplete = false),
            workout = WorkoutToday("Treino A", done = false),
            streakWeeks = 3,
            rays = raios(0.45f, 0.5f, 0.4f, 0.55f, 1f, 0.35f, 0.6f, 1f, 0.3f, 0.5f, null),
        ),
        "dia-registrado" to TodaySummary.Ready(
            next = NextMeal.AllLogged,
            protein = ProteinToday(171.0, 164.0, 1f, incomplete = false),
            workout = WorkoutToday("Treino A", done = true),
            streakWeeks = 3,
            rays = raios(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, null),
        ),
        "sem-cardapio" to TodaySummary.Ready(
            next = NextMeal.NoMenu,
            protein = ProteinToday(null, 164.0, null, incomplete = false),
            workout = WorkoutToday("Treino B", done = false),
            streakWeeks = 0,
        ),
        "proteina-sem-dado" to TodaySummary.Ready(
            // Um nome de prato no limite do que o resumo de hoje entrega (36 letras).
            next = NextMeal.Pending(
                Meal.JANTAR,
                listOf(MealFood("Sobrecoxa", 150), MealFood("Coração", 100), MealFood("Arroz", 120)),
                more = 1,
                dish = "Contrafilé grelhado com batata-doce",
            ),
            protein = ProteinToday(null, 164.0, null, incomplete = false),
            workout = null,
            streakWeeks = 1,
            rays = raios(0.7f, null, 0.65f, 0.8f, 1f, 0.6f, 1f, 1f, 0.5f, 0.75f, null),
        ),
        "proteina-pelo-menos" to TodaySummary.Ready(
            // Sem receita (dado antigo): vale a lista de alimentos.
            next = NextMeal.Pending(Meal.LANCHE, listOf(MealFood("Iogurte", 170), MealFood("Banana", 110), MealFood("Aveia", 30)), more = 0),
            protein = ProteinToday(96.5, 164.0, 0.59f, incomplete = true),
            workout = WorkoutToday("Treino A", done = true),
            streakWeeks = 12,
            rays = raios(0.6f, 0.59f, 0.7f, 0.5f, 1f, 0.65f, 0.8f, 1f, 0.45f, 0.6f, 1f),
        ),
        // O nome mais comprido de refeição: o título quebra em duas linhas.
        "lanche-da-manha" to TodaySummary.Ready(
            next = NextMeal.Pending(Meal.LANCHE_MANHA, listOf(MealFood("Banana", 110), MealFood("Castanha", 20)), more = 0, dish = "Banana com castanha de caju"),
            protein = ProteinToday(22.0, 164.0, 0.13f, incomplete = false),
            workout = WorkoutToday("Treino A", done = false),
            streakWeeks = 2,
            rays = raios(0.2f, 0.13f, 0.25f, 0.2f, 0.4f, 0.3f, 0.2f, 0.5f, 0.1f, 0.2f, null),
        ),
        "onboarding" to TodaySummary.NotReady,
    )

    private val fundos = listOf(
        "colorido" to WidgetLook(WidgetBackground.COLOR, 1f),
        "escuro" to WidgetLook(WidgetBackground.DARK, 1f),
        "sem-fundo" to WidgetLook(WidgetBackground.NONE, 1f),
    )

    private val tamanhos = listOf("4x2" to DpSize(328.dp, 160.dp), "2x2" to DpSize(155.dp, 160.dp))

    // ------------------------------------------------------------------------------------
    // Papel de parede de mentira e gravação
    // ------------------------------------------------------------------------------------

    /** O widget de [tamanho] sobre o papel de parede, com [margem] dp em volta. */
    private fun sobrePapel(estado: TodaySummary, look: WidgetLook, tamanho: DpSize, densidade: Float, margem: Float = 16f): Bitmap {
        val arte = TodayWidgetArt.render(context, TodayWidgetModel.of(context, estado), look, tamanho, densidade, corner = 24f).asAndroidBitmap()
        return sobrePapel(arte, (margem * densidade).toInt())
    }

    private fun sobrePapel(arte: Bitmap, m: Int): Bitmap {
        val saida = Bitmap.createBitmap(arte.width + 2 * m, arte.height + 2 * m, Bitmap.Config.ARGB_8888)
        val c = Canvas(saida)
        val tinta = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.BLACK)
        tinta.color = 0xFFD9541E.toInt()
        c.drawCircle(saida.width * 0.84f, saida.height * 1.02f, saida.height * 0.86f, tinta)
        tinta.color = 0xFF8E2F12.toInt()
        c.drawCircle(saida.width * 0.08f, -saida.height * 0.05f, saida.height * 0.5f, tinta)
        c.drawBitmap(arte, m.toFloat(), m.toFloat(), null)
        return saida
    }

    private fun grava(nome: String, bitmap: Bitmap) {
        val arquivo = File(pasta, "$nome.png")
        arquivo.parentFile?.mkdirs()
        arquivo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun cadaFundoTamanhoEEstado() {
        for ((tamanhoNome, tamanho) in tamanhos) for ((fundoNome, look) in fundos) for ((estadoNome, estado) in estados) {
            grava("$tamanhoNome-$fundoNome-$estadoNome", sobrePapel(estado, look, tamanho, densidade = 3f))
        }
    }

    /** Uma folha por tamanho: estados nas linhas, fundos nas colunas. Para olhar tudo de uma vez. */
    @Test
    fun folhas() {
        for ((tamanhoNome, tamanho) in tamanhos) {
            val celulas = estados.map { (_, estado) -> fundos.map { (_, look) -> sobrePapel(estado, look, tamanho, densidade = 2f) } }
            val lw = celulas[0][0].width
            val lh = celulas[0][0].height
            val folha = Bitmap.createBitmap(lw * fundos.size, lh * estados.size, Bitmap.Config.ARGB_8888)
            val c = Canvas(folha)
            celulas.forEachIndexed { y, linha -> linha.forEachIndexed { x, b -> c.drawBitmap(b, null, Rect(x * lw, y * lh, (x + 1) * lw, (y + 1) * lh), null) } }
            grava("folha-$tamanhoNome", folha)
        }
    }

    /** Outros tamanhos (baixo, largo, alto, mínimo) e a opacidade no meio do caminho. */
    @Test
    fun outrosTamanhosEOpacidade() {
        val pendente = estados[0].second
        val registrado = estados[1].second
        val outros = listOf(
            "4x2-baixo" to DpSize(328.dp, 132.dp),
            "4x2-alto" to DpSize(328.dp, 190.dp),
            "5x2-deitado" to DpSize(520.dp, 150.dp),
            "4x3" to DpSize(328.dp, 250.dp),
            "4x4" to DpSize(328.dp, 340.dp),
            "3x2" to DpSize(240.dp, 160.dp),
            "2x1" to DpSize(155.dp, 110.dp),
            "minimo" to DpSize(110.dp, 110.dp),
        )
        for ((nome, tamanho) in outros) {
            grava("tamanho-$nome-escuro", sobrePapel(pendente, WidgetLook(WidgetBackground.DARK, 1f), tamanho, densidade = 3f))
            grava("tamanho-$nome-sem-fundo", sobrePapel(registrado, WidgetLook(WidgetBackground.NONE, 1f), tamanho, densidade = 3f))
        }
        val quatroPorDois = tamanhos[0].second
        for (opacidade in listOf(0, 30, 60, 85)) {
            grava("opacidade-escuro-$opacidade", sobrePapel(pendente, WidgetLook(WidgetBackground.DARK, opacidade / 100f), quatroPorDois, densidade = 3f))
            grava("opacidade-colorido-$opacidade", sobrePapel(pendente, WidgetLook(WidgetBackground.COLOR, opacidade / 100f), quatroPorDois, densidade = 3f))
        }
    }

    /** A prévia do seletor de widgets: fundo escuro e texto genérico, sem valores. */
    @Test
    fun previaDoSeletor() {
        val arte = TodayWidgetArt.render(context, TodayWidgetModel.sample(context), WidgetLook(), tamanhos[0].second, density = 2f, corner = 24f)
        grava("previa-seletor", arte.asAndroidBitmap())
    }

    @Test
    fun telaDeConfiguracao() {
        for ((fundoNome, look) in fundos + ("escuro-60" to WidgetLook(WidgetBackground.DARK, 0.6f))) {
            captureRoboImage(File(pasta, "config-$fundoNome.png").path) {
                StiglerTheme {
                    WidgetConfigScreen(
                        initial = look,
                        model = TodayWidgetModel.of(context, estados[0].second),
                        widgetSize = DefaultWidgetSize,
                        onSave = {},
                        onCancel = {},
                    )
                }
            }
        }
    }
}
