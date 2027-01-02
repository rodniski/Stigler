package app.stigler.ui.demo

import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stigler.core.demo.DemoBeat
import app.stigler.core.demo.DemoExercise
import app.stigler.core.demo.DemoFrame
import app.stigler.core.demo.DemoLook
import app.stigler.core.demo.DemoPlayer
import app.stigler.core.demo.DemoRenderer
import app.stigler.core.demo.DemoTimeline

/**
 * Verdadeiro quando o sistema está com as animações desligadas (escala de duração do animador
 * em zero). É lido quando a tela entra na composição; não acompanha a mudança com a tela aberta.
 */
@Composable
fun rememberDemoReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Demonstração em loop. Para de animar quando [playing] é falso ou quando o sistema está com
 * animações desligadas (mostra a pose inicial).
 *
 * Com [scrub] (de 0 a 1) mostra esse ponto do ciclo, parado; ao voltar para `null` com [playing]
 * verdadeiro, o movimento continua dali. O cabelo ainda balança por um instante depois de parar
 * ou de arrastar, e então o desenho deixa de ser refeito.
 *
 * [margin] é a folga em volta do boneco; [maxScale] limita o tamanho dele, em dp por unidade do
 * desenho (o protótipo usa 2,3 na tela cheia). O chão ([floor]) é pintado só dentro da área; o
 * boneco não é recortado: quem quiser corta com `Modifier.clipToBounds()`.
 *
 * [onFrame] recebe a cada quadro o rótulo da fase ("desce 2", "sobe!"...), a repetição e a parte
 * do ciclo já percorrida. [onBeat] recebe as batidas do modo "Junto comigo"; vibrar é com a tela.
 */
@Composable
fun ExerciseDemo(
    exercise: DemoExercise,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    floor: Boolean = true,
    scrub: Float? = null,
    margin: Dp = 6.dp,
    maxScale: Float = 9f,
    reducedMotion: Boolean = rememberDemoReducedMotion(),
    onFrame: (caption: String, rep: Int, fraction: Float) -> Unit = { _, _, _ -> },
    onBeat: (DemoBeat) -> Unit = {},
) {
    val player = remember(exercise, reducedMotion) { DemoPlayer(exercise, reduced = reducedMotion) }
    val surface = remember { DemoSurface() }
    val captions = remember(exercise) { CaptionCache(exercise) }
    // Só o desenho lê este contador: cada quadro refaz o desenho, não a composição.
    val tick = remember { mutableIntStateOf(0) }
    val currentOnFrame by rememberUpdatedState(onFrame)
    val currentOnBeat by rememberUpdatedState(onBeat)

    LaunchedEffect(player, playing, scrub) {
        if (reducedMotion) {
            // Sem animação: um quadro só, na pose inicial ou no ponto arrastado.
            if (scrub != null) player.scrubTo(scrub)
            val frame = player.step(0f)
            currentOnFrame(captions.of(frame), player.rep, player.fraction)
            tick.intValue++
            return@LaunchedEffect
        }
        if (scrub != null) player.scrubTo(scrub) else player.playing = playing
        do {
            withFrameNanos { now ->
                // Mesmos limites do protótipo: aba parada ou quadro perdido não vira um salto.
                val dt = ((now - surface.lastFrameNanos) / 1e9f).coerceIn(.001f, .05f)
                surface.lastFrameNanos = now
                val frame = player.step(dt)
                val beats = player.drainBeats()
                for (i in beats.indices) currentOnBeat(beats[i])
                currentOnFrame(captions.of(frame), player.rep, player.fraction)
                tick.intValue++
            }
        } while (player.playing || !player.atRest)
    }

    val description = "Demonstração: ${exercise.name}"
    Spacer(
        modifier
            .semantics { contentDescription = description }
            .drawBehind {
                tick.intValue
                DemoRenderer.draw(
                    surface.on(this), size.width, size.height, exercise, player.frame.pose, player.look,
                    floor = floor, margin = margin.toPx(), maxScale = maxScale * density,
                )
            },
    )
}

/**
 * Pose parada (para listas e para a folha de poses). [poseIndex] 0 é a pose inicial. O fundo não
 * é pintado: use `DemoRenderer.background(exercise)` na área em volta.
 */
@Composable
fun ExercisePose(
    exercise: DemoExercise,
    poseIndex: Int,
    modifier: Modifier = Modifier,
    floor: Boolean = true,
    margin: Dp = 0.dp,
    maxScale: Float = 9f,
) {
    val surface = remember { DemoSurface() }
    val description = "${exercise.name}, pose ${poseIndex + 1} de ${exercise.poses.size}"
    Spacer(
        modifier
            .semantics { contentDescription = description }
            .drawBehind {
                DemoRenderer.draw(
                    surface.on(this), size.width, size.height, exercise, DemoTimeline.pose(exercise, poseIndex), STILL,
                    floor = floor, margin = margin.toPx(), maxScale = maxScale * density,
                )
            },
    )
}

private val STILL = DemoLook()

/** O que uma demonstração guarda entre quadros: o adaptador de desenho e a hora do último quadro. */
private class DemoSurface {
    private var canvas: ComposeDemoCanvas? = null
    var lastFrameNanos = 0L

    fun on(scope: DrawScope): ComposeDemoCanvas {
        val current = canvas ?: ComposeDemoCanvas(scope).also { canvas = it }
        current.attach(scope)
        return current
    }
}

/** O rótulo só muda quando muda a fase ou a contagem: não monta um texto novo a cada quadro. */
private class CaptionCache(private val exercise: DemoExercise) {
    private var key = -1
    private var text = ""

    fun of(frame: DemoFrame): String {
        val step = if (exercise.isometric) frame.secondsInPhase.toInt() else frame.count
        val now = frame.phaseIndex * 1000 + step
        if (now != key) {
            key = now
            text = DemoTimeline.caption(exercise, frame)
        }
        return text
    }
}
