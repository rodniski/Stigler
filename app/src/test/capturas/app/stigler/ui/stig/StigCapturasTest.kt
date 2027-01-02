package app.stigler.ui.stig

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.menu.Ray
import app.stigler.core.menu.RayState
import app.stigler.core.model.Nutrient
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.ReferenceIntakes
import app.stigler.ui.app.toUi
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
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
 * Capturas de tela do kit do Stig para revisão visual. Não comparam nada: só gravam PNGs em
 * app/build/capturas/. Rodam apenas com -Pcapturas (ver app/build.gradle.kts).
 *
 * Dois tipos: telas inteiras da galeria em Compose, com animação desligada (pose final), e
 * quadros do motor simulado passo a passo, para ver o que só existe em movimento (mordida,
 * levantamento, festa, troca de fundo).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
class StigCapturasTest {
    private fun tela(nome: String, conteudo: @Composable () -> Unit) {
        captureRoboImage("build/capturas/$nome.png") { StiglerTheme(conteudo) }
    }

    @Test
    fun telaInicio() = tela("tela-inicio") {
        StigGalleryScreen(initialTab = StigGalleryTab.INICIO, showTabs = false, reducedMotion = true)
    }

    @Test
    fun telaPrato() = tela("tela-prato") {
        StigGalleryScreen(initialTab = StigGalleryTab.PRATO, showTabs = false, reducedMotion = true)
    }

    @Test
    fun telaTreino() = tela("tela-treino") {
        StigGalleryScreen(initialTab = StigGalleryTab.TREINO, showTabs = false, reducedMotion = true)
    }

    @Test
    fun telaPecas() = tela("tela-pecas") {
        StigGalleryScreen(initialTab = StigGalleryTab.PECAS, showTabs = false, reducedMotion = true)
    }

    @Test
    fun telaGaleriaComAbas() = tela("tela-galeria-abas") {
        StigGalleryScreen(initialTab = StigGalleryTab.TREINO, reducedMotion = true)
    }

    @Test
    fun pecasSobrepostas() = tela("pecas-folha-aviso") {
        Box(Modifier.fillMaxSize()) {
            StigGalleryScreen(initialTab = StigGalleryTab.PECAS, showTabs = false, reducedMotion = true)
            StigSheet(visible = true, title = "Moela", onClose = {}) {
                Text("Moela de frango cozida", style = StigType.body, color = StigColors.ink)
                DisplayText("225 g", fontSize = 54.sp, color = StigColors.stig)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Travar", {}, Modifier.weight(1f), style = BigButtonStyle.CREAM)
                    BigButton("Banir", {}, Modifier.weight(1f), style = BigButtonStyle.RUBI)
                }
                Text(
                    "Travado fica neste dia mesmo se o cardápio for gerado de novo. Banido sai de todos os dias, e dá para desfazer.",
                    style = StigType.body.copy(fontSize = 12.5.sp),
                    color = StigColors.ink,
                )
            }
            StigToast("Banido: Moela", visible = true, onUndo = {})
        }
    }

    @Test
    fun pecasClarao() = tela("pecas-clarao") {
        Box(Modifier.fillMaxSize()) {
            StigGalleryScreen(initialTab = StigGalleryTab.PECAS, showTabs = false, reducedMotion = true)
            Flash(xp = 50, caption = "Treino A feito", visible = true, modifier = Modifier.padding(top = 140.dp))
        }
    }

    // ------------------------------------------------------------------------------------
    // Motor simulado: 360 × 780 dp a 2x, passos de 1/60 s.
    // ------------------------------------------------------------------------------------

    private val raios = listOf(
        RayUi("Sód", 1f, true), RayUi("Cálc", 0.72f, false), RayUi("Ferro", 1f, true), RayUi("Zinco", 0.6f, false),
        RayUi("Fibra", 1f, true), RayUi("Prot", 0.66f, false), RayUi("kcal", 0.62f, false), RayUi("Carb", 0.7f, false),
        RayUi("Gord", 0.74f, false), RayUi("Vit C", 1f, true), RayUi("Vit K", null, false),
    )
    private val prato = listOf(
        FoodBlobUi("frango", "Frango", 275, 4, 3),
        FoodBlobUi("azeite", "Azeite", 15, 4, 2),
        FoodBlobUi("oleo", "Óleo", 10, 4, 0),
        FoodBlobUi("couve", "Couve", 100, 1, 3, locked = true),
        FoodBlobUi("repolho", "Repolho", 150, 6, 2),
        FoodBlobUi("laranja", "Laranja", 260, 1, 3),
    )

    private class Cena(val motor: StigEngine) {
        val bitmap: Bitmap = Bitmap.createBitmap(720, 1560, Bitmap.Config.ARGB_8888)
        fun anda(segundos: Float) {
            var t = 0f
            while (t < segundos) {
                motor.step(1f / 60f)
                t += 1f / 60f
            }
        }

        fun grava(nome: String) {
            motor.draw(Canvas(bitmap), 720f, 1560f, 2f, 1f)
            val arquivo = File("build/capturas/$nome.png")
            arquivo.parentFile?.mkdirs()
            arquivo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun cena(modo: StigMode, topo: Float, base: Float, cheio: Boolean = false): Cena {
        val motor = StigEngine(RuntimeEnvironment.getApplication())
        motor.setSize(360f, 780f)
        motor.setMode(modo)
        motor.setStage(topo, base)
        motor.setBackground(stigBackground(modo, cheio).toArgb())
        motor.setRays(if (cheio) raios.map { if (it.fraction == null) it else it.copy(fraction = 1f, lit = true) } else raios)
        motor.setFull(cheio)
        return Cena(motor)
    }

    @Test
    fun motorInicio() {
        val c = cena(StigMode.HOME, 345f, 577f)
        c.anda(0.5f)
        c.grava("motor-inicio")
        c.motor.setSelected(5)
        c.anda(0.6f)
        c.grava("motor-inicio-raio-proteina")
        c.motor.setSelected(10)
        c.anda(0.6f)
        c.grava("motor-inicio-raio-sem-dado")
    }

    /** Uma meta por nutriente do app, na ordem e com os nomes da tela. [fracao] `null` = sem dado. */
    private fun todasAsMetas(fracao: (Nutrient) -> Float?): List<RayUi> = Nutrients.all.map { n ->
        val f = fracao(n)
        val estado = when {
            f == null -> RayState.NO_DATA
            f >= 1f -> RayState.CLOSED
            else -> RayState.IN_PROGRESS
        }
        Ray(n, f?.let { it * 100.0 }, 100.0, null, f, estado, incomplete = false, tracked = ReferenceIntakes.isTracked(n.id)).toUi()
    }

    private fun cenaDeMetas(metas: List<RayUi>, cheio: Boolean = false): Cena {
        val c = cena(StigMode.HOME, 345f, 577f, cheio)
        c.motor.setRays(metas)
        c.anda(0.8f)
        return c
    }

    /** O leque com todas as metas do app: de manhã, com uma escolhida, no fim do dia e fechado. */
    @Test
    fun motorInicioComTodasAsMetas() {
        // De manhã: nada fechado. Não cabe um nome por meta, então aparecem as famílias.
        val manha = todasAsMetas { 0.12f + (it.name.length % 5) * 0.07f }
        val c = cenaDeMetas(manha)
        c.grava("motor-metas-manha")
        // Uma meta escolhida no meio do leque, onde elas ficam mais juntas, e outra na ponta.
        c.motor.setSelected(Nutrients.all.indexOf(Nutrients.VITAMIN_B12))
        c.anda(0.6f)
        c.grava("motor-metas-escolhida-b12")
        c.motor.setSelected(0)
        c.anda(0.6f)
        c.grava("motor-metas-escolhida-kcal")
        c.motor.setSelected(Nutrients.all.lastIndex)
        c.anda(0.6f)
        c.grava("motor-metas-escolhida-sodio")

        // Meio do dia: metade fechada, e ainda faltam muitas para caber nome a nome.
        val tarde = todasAsMetas { if (it.name.length % 2 == 0) 1f else 0.55f + (it.name.length % 4) * 0.1f }
        cenaDeMetas(tarde).grava("motor-metas-tarde")

        // Fim do dia: faltam poucas, e cada uma ganha o nome. Vitamina D é só acompanhada: não conta.
        val faltam = setOf(Nutrients.FIBER, Nutrients.VITAMIN_E, Nutrients.MAGNESIUM, Nutrients.POTASSIUM, Nutrients.VITAMIN_D)
        val noite = todasAsMetas { if (it in faltam) 0.7f else 1f }
        cenaDeMetas(noite).grava("motor-metas-faltam-poucas")

        // Duas metas vizinhas no alto do leque: o segundo nome sobe uma linha.
        val vizinhas = setOf(Nutrients.FOLATE, Nutrients.VITAMIN_B12, Nutrients.VITAMIN_C)
        cenaDeMetas(todasAsMetas { if (it in vizinhas) 0.6f else 1f }).grava("motor-metas-faltam-vizinhas")

        // Sem dado: contorno tracejado, nunca uma haste vazia.
        val semDado = setOf(Nutrients.FOLATE, Nutrients.VITAMIN_B12, Nutrients.VITAMIN_D, Nutrients.VITAMIN_E, Nutrients.VITAMIN_K, Nutrients.SELENIUM)
        cenaDeMetas(todasAsMetas { if (it in semDado) null else 0.6f }).grava("motor-metas-sem-dado")

        // Tudo fechado.
        cenaDeMetas(todasAsMetas { 1f }, cheio = true).grava("motor-metas-fechadas")
    }

    @Test
    fun motorChegadaEFesta() {
        val c = cena(StigMode.HOME, 345f, 577f)
        c.anda(0.2f)
        c.motor.arrive()
        c.anda(0.75f)
        c.grava("motor-chegada")
        val f = cena(StigMode.HOME, 345f, 577f, cheio = true)
        f.anda(0.2f)
        f.motor.celebrate()
        f.motor.flyXp(70f, 30f, null)
        f.anda(0.9f)
        f.grava("motor-festa")
        f.anda(4f)
        f.grava("motor-sol-inteiro")
    }

    @Test
    fun motorPrato() {
        val c = cena(StigMode.MEAL, 66f, 580f)
        c.motor.setBlobs(prato)
        c.anda(1.2f)
        c.grava("motor-prato")
        // arrasta o frango (primeiro da grade: coluna 1 de 3, linha 1 de 2) até a boca
        var comidos = 0
        c.motor.onBlobEaten = { comidos++ }
        val x0 = 8f + 344f / 6f - 8f
        val y0 = 70f + (398f - 70f) * 0.25f
        var agora = 0L
        c.motor.pointerDown(x0, y0, agora)
        for (i in 1..30) {
            agora += 16
            c.motor.pointerMove(x0 + (180f - x0) * i / 30f, y0 + (470f - y0) * i / 30f, agora)
            c.anda(1f / 60f)
        }
        c.grava("motor-prato-arrastando")
        for (i in 1..12) {
            agora += 16
            c.motor.pointerMove(180f, 470f + 60f * i / 12f, agora)
            c.anda(1f / 60f)
        }
        c.motor.pointerUp(180f, 530f, agora + 16)
        c.anda(0.16f)
        c.grava("motor-prato-mordida")
        c.anda(0.25f)
        c.grava("motor-prato-comeu")
        check(comidos == 1) { "arrastar até a boca devia comer 1 bichinho, comeu $comidos" }
        // soltar longe não come
        c.anda(1f)
        c.motor.eatAll()
        c.anda(0.5f)
        c.grava("motor-prato-comendo-tudo")
        c.anda(2f)
        check(comidos == 6) { "comer tudo devia fechar em 6, fechou em $comidos" }
    }

    @Test
    fun motorSoltarLongeNaoCome() {
        val c = cena(StigMode.MEAL, 66f, 580f)
        c.motor.setBlobs(prato)
        c.anda(1.2f)
        var comidos = 0
        c.motor.onBlobEaten = { comidos++ }
        val x0 = 8f + 344f / 6f - 8f
        val y0 = 70f + (398f - 70f) * 0.25f
        var agora = 0L
        // arrasta devagar para o lado e solta: fica na arena
        c.motor.pointerDown(x0, y0, agora)
        for (i in 1..40) {
            agora += 16
            c.motor.pointerMove(x0 + 60f * i / 40f, y0 + 30f * i / 40f, agora)
            c.anda(1f / 60f)
        }
        c.motor.pointerUp(x0 + 60f, y0 + 30f, agora + 16)
        c.anda(1.5f)
        check(comidos == 0) { "soltar longe não devia comer" }
        // arremessa para cima, longe da boca: também não
        c.motor.pointerDown(x0 + 60f, y0 + 30f, agora + 2000)
        agora += 2000
        for (i in 1..6) {
            agora += 16
            c.motor.pointerMove(x0 + 60f + 20f * i, y0 + 30f - 12f * i, agora)
            c.anda(1f / 60f)
        }
        c.motor.pointerUp(x0 + 180f, y0 - 42f, agora + 16)
        c.anda(1.5f)
        check(comidos == 0) { "arremessar para longe da boca não devia comer" }
    }

    @Test
    fun motorTreino() {
        val c = cena(StigMode.GYM, 110f, 445f)
        c.motor.setLoad(16f)
        c.anda(0.8f)
        c.grava("motor-treino-16kg")
        c.motor.lift()
        c.anda(0.4f)
        c.grava("motor-treino-levantando")
        c.anda(1.5f)
        c.motor.setLoad(40f)
        c.anda(1f)
        c.grava("motor-treino-40kg")
        c.motor.setLoad(null)
        c.anda(1f)
        c.grava("motor-treino-peso-do-corpo")
    }

    @Test
    fun motorTrocaDeFundo() {
        val c = cena(StigMode.HOME, 345f, 577f)
        c.anda(0.3f)
        c.motor.lookAt(250f, 600f)
        c.motor.setMode(StigMode.GYM)
        c.motor.setStage(110f, 445f)
        c.motor.setBackground(stigBackground(StigMode.GYM).toArgb())
        c.motor.setLoad(16f)
        c.anda(0.07f)
        c.grava("motor-troca-de-fundo")
    }
}
