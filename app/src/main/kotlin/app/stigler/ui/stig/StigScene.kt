package app.stigler.ui.stig

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.stigler.ui.theme.StigColors
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Em que tela o Stig está. Cada modo muda tamanho, raios, faixa e braços; a troca é por mola. */
enum class StigMode {
    /** Início: Stig grande, raios abertos com rótulo. */
    HOME,

    /** Prato: Stig menor, de boca aberta, com a arena dos bichinhos de comida acima dele. */
    MEAL,

    /** Treino: faixa na testa e halteres nos ombros. */
    GYM,

    /** Fora da tela (semana, listas): o Stig desce para trás do painel e o laço de quadros para. */
    HIDDEN,
}

/**
 * Um raio do sol, que é um nutriente.
 *
 * @param label rótulo curto desenhado na ponta do raio ("Prot", "Vit C").
 * @param fraction quanto da meta já foi cumprido, de 0 a 1. `null` significa SEM DADO: o raio
 *   vira um contorno tracejado. Nunca use 0 para "não sei"; zero é um valor medido.
 * @param lit meta fechada: o raio fica amarelo e um pouco mais gordo.
 * @param description texto lido pelo leitor de tela ("Proteína: 126 de 190 g, em andamento").
 * @param pending a meta ainda conta como "falta": tem dado, não fechou e o cardápio promete
 *   fechá-la. Meta só acompanhada (vitamina D, por exemplo) não fica pendente.
 * @param group família da meta ("Vitaminas"). Metas vizinhas da mesma família ficam juntas no
 *   leque, com uma folga entre uma família e a outra; vazio = sem família.
 */
@Immutable
data class RayUi(
    val label: String,
    val fraction: Float?,
    val lit: Boolean,
    val description: String = label,
    val pending: Boolean = fraction != null && !lit,
    val group: String = "",
)

/**
 * Um bichinho de comida da arena do prato.
 *
 * @param id identificador estável; é o que volta em `onBlobTap` e `onBlobEaten`.
 * @param label nome curto desenhado embaixo ("Frango").
 * @param grams peso mostrado na barriga; também define o tamanho do bichinho.
 * @param colorIndex índice em [StigColors.foods] (dá a volta).
 * @param shapeIndex forma: 0 círculo, 1 quadrado, 2 triângulo, 3 flor, 4 pílula (dá a volta).
 * @param asleep dormindo (refeição já registrada): dá para arrastar, mas o Stig não come.
 * @param locked mostra o cadeado de "travado neste dia".
 */
@Immutable
data class FoodBlobUi(
    val id: String,
    val label: String,
    val grams: Int,
    val colorIndex: Int,
    val shapeIndex: Int,
    val asleep: Boolean = false,
    val locked: Boolean = false,
)

/**
 * Controle remoto dos efeitos do Stig. Crie com `remember { StigController() }`, entregue à
 * [StigScene] e chame os métodos a partir de eventos (clique, fim de série, XP ganho). Chamadas
 * feitas antes de a cena existir ficam na fila e rodam quando ela aparece.
 */
@Stable
class StigController {
    private var engine: StigEngine? = null
    private var density = 1f
    private val pending = ArrayList<(StigEngine) -> Unit>()

    internal fun attach(engine: StigEngine, density: Float) {
        this.engine = engine
        this.density = density
        if (pending.isNotEmpty()) {
            val copy = pending.toList()
            pending.clear()
            copy.forEach { it(engine) }
        }
    }

    internal fun detach(engine: StigEngine) {
        if (this.engine === engine) this.engine = null
    }

    private inline fun run(crossinline block: (StigEngine) -> Unit) {
        val e = engine
        if (e != null) block(e) else if (pending.size < 16) pending.add { block(it) }
    }

    /** Festa: carinha feliz por uns 2,6 s, pulo e chuva de confete. */
    fun celebrate() = run { it.celebrate() }

    /** Mordida avulsa: fecha a boca, amassa e solta migalhas. */
    fun chomp() = run { it.chomp() }

    /** Uma repetição rápida: braços sobem com os halteres, olhos de esforço (> <) e suor. */
    fun lift() = run { it.lift() }

    /** Cutucão: o Stig amassa como gelatina, pisca e os raios balançam. */
    fun poke() = run { it.poke() }

    /** Duas gotas de suor saem da testa. */
    fun sweat() = run { it.sweat() }

    /** Só o confete, sem mudar a carinha. */
    fun confetti() = run { it.confetti() }

    /**
     * Faíscas de XP saem do topo da cabeça e voam até [to] (pixels, nas coordenadas da cena).
     * [onArrive] roda quando a última chega; é a hora de encher a barra de XP.
     */
    fun flyXp(to: Offset, onArrive: () -> Unit = {}) {
        val d = density
        run { it.flyXp(to.x / d, to.y / d, onArrive) }
    }

    /** O Stig come todos os bichinhos acordados, um a cada 150 ms. */
    fun eatAll() = run { it.eatAll() }

    /** A chegada do dia: o Stig sobe de trás do painel e os raios abrem em leque. */
    fun arrive() = run { it.arrive() }

    /**
     * Avisa a cena de um toque fora dela (num botão do painel, por exemplo), em pixels nas
     * coordenadas da cena: os olhos acompanham e a próxima troca de fundo abre a partir dali.
     * O [StigScreenLayout] já faz isso sozinho.
     */
    fun lookAt(position: Offset) {
        val d = density
        run { it.lookAt(position.x / d, position.y / d) }
    }
}

/** Cor de fundo padrão de cada modo do protótipo. */
fun stigBackground(mode: StigMode, full: Boolean = false): Color = when (mode) {
    StigMode.HOME -> if (full) StigColors.bgFull else StigColors.bgPink
    StigMode.MEAL -> StigColors.bgMint
    StigMode.GYM -> StigColors.bgLilac
    StigMode.HIDDEN -> StigColors.bgPaper
}

/** Verdadeiro quando "remover animações" está ligado no sistema (escala do animador igual a 0). */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * A cena do Stig: fundo, sol, rosto, braços, bichinhos de comida e partículas, tudo desenhado num
 * `Canvas` a cada quadro, com molas próprias (nenhuma animação do Compose por propriedade).
 *
 * A cena ocupa a tela inteira e fica ATRÁS do layout normal. O layout diz onde sobra espaço por
 * meio de [stageBounds]; o Stig "nasce" da borda de baixo dessa área (centro da cabeça em
 * `bottom − 0,35·R`) e o corpo laranja preenche dali até o fim da tela, servindo de painel para os
 * controles. Use o [StigScreenLayout] para medir a área sem escrever essa conta.
 *
 * Toques que a cena trata sozinha: olhos seguem o dedo; tocar na cabeça amassa; arrastar a cabeça
 * estica como gelatina; no modo [StigMode.MEAL] dá para arrastar cada bichinho até a boca ou
 * arremessar na direção dela (soltar longe, ou arremessar para outro lado, não come).
 *
 * Com "remover animações" ligado no sistema a cena mostra direto o estado final, sem laço.
 *
 * @param mode tela atual.
 * @param rays raios do sol, da esquerda para a direita. Raio com `fraction == null` sai
 *   tracejado. Aparecem inteiros no início, pequenos no prato e somem no treino.
 * @param selectedRay índice do raio em destaque, ou `null`.
 * @param onRayTap pedido de nova seleção: o índice tocado, ou `null` para limpar (toque no mesmo
 *   raio, na cabeça ou fora do leque). A cena não guarda a seleção: devolva em [selectedRay].
 * @param stageBounds área livre do layout, em pixels nas coordenadas da cena.
 * @param blobs bichinhos do prato (modo MEAL). Quem sai da lista sem ser comido some em migalhas.
 * @param onBlobTap toque curto num bichinho (abrir a ficha da comida).
 * @param onBlobEaten chamado uma vez por bichinho, na hora da mordida.
 * @param loadKg carga por halter no modo GYM; `null` = peso do corpo (sem braços nem halter).
 * @param happy mantém a carinha feliz enquanto for verdadeiro.
 * @param full sol inteiro: liga os feixes de luz girando atrás do Stig no início.
 * @param background cor de fundo. Quando muda, a cor nova abre em círculo a partir do último toque.
 * @param controller dispara efeitos pontuais (festa, série feita, faíscas de XP).
 * @param reducedMotion força o modo sem animação; por padrão segue o sistema.
 */
@Composable
fun StigScene(
    mode: StigMode,
    rays: List<RayUi>,
    selectedRay: Int?,
    onRayTap: (Int?) -> Unit,
    stageBounds: Rect,
    modifier: Modifier = Modifier,
    blobs: List<FoodBlobUi> = emptyList(),
    onBlobTap: (String) -> Unit = {},
    onBlobEaten: (String) -> Unit = {},
    loadKg: Float? = null,
    happy: Boolean = false,
    full: Boolean = false,
    background: Color = stigBackground(mode, full),
    controller: StigController = remember { StigController() },
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val engine = remember { StigEngine(context.applicationContext) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    SideEffect {
        val d = density.density
        engine.onRayTap = onRayTap
        engine.onBlobTap = onBlobTap
        engine.onBlobEaten = onBlobEaten
        engine.onHaptic = { strong ->
            haptics.performHapticFeedback(if (strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
        }
        engine.setReduced(reducedMotion)
        engine.setMode(mode)
        engine.setStage(stageBounds.top / d, stageBounds.bottom / d)
        engine.setBackground(background.toArgb())
        engine.setRays(rays)
        engine.setSelected(selectedRay)
        engine.setBlobs(blobs)
        engine.setLoad(loadKg)
        engine.setHappy(happy)
        engine.setFull(full)
        engine.touch()
    }
    DisposableEffect(controller, engine, density.density) {
        controller.attach(engine, density.density)
        onDispose { controller.detach(engine) }
    }
    // O laço de quadros. Dorme (sem pedir quadro nenhum) quando a cena está parada e escondida,
    // ou quando o sistema pediu para remover animações; qualquer mudança de entrada acorda.
    LaunchedEffect(engine) {
        var last = 0L
        while (true) {
            if (engine.idle()) {
                last = 0L
                engine.wake.receive()
            }
            withFrameNanos { now ->
                val dt = if (last == 0L) 1f / 60f else (now - last) / 1e9f
                last = now
                engine.step(dt)
            }
        }
    }

    Box(
        modifier.onSizeChanged {
            size = it
            engine.setSize(it.width / density.density, it.height / density.density)
        },
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(engine) {
                    val d = this.density
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val mine = engine.pointerDown(down.position.x / d, down.position.y / d, down.uptimeMillis)
                        if (mine) down.consume()
                        var finished = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.changedToUp()) {
                                    engine.pointerUp(change.position.x / d, change.position.y / d, change.uptimeMillis)
                                    if (mine) change.consume()
                                    finished = true
                                    break
                                }
                                if (!mine && change.isConsumed) break
                                engine.pointerMove(change.position.x / d, change.position.y / d, change.uptimeMillis)
                                if (mine) change.consume()
                            }
                        } finally {
                            if (!finished) engine.pointerCancel()
                        }
                    }
                },
        ) {
            engine.tick.intValue // lido aqui: cada quadro do motor invalida só o desenho
            drawStig(engine)
        }
        StigSemantics(
            mode = mode,
            size = size,
            stageBounds = stageBounds,
            rays = rays,
            selectedRay = selectedRay,
            onRayTap = onRayTap,
            blobs = blobs,
            onBlobTap = onBlobTap,
            onFeed = { engine.eat(it) },
        )
    }
}

/**
 * Um quadro do motor neste `DrawScope`, que tem de ser do tamanho da cena. É o mesmo desenho na
 * tela do app e fora dela (o retrato do widget, num bitmap).
 */
internal fun DrawScope.drawStig(engine: StigEngine) {
    drawIntoCanvas { engine.draw(it.nativeCanvas, size.width, size.height, density, fontScale) }
}

/**
 * O Stig do início, parado, num `DrawScope` qualquer: para desenhar fora da tela, onde não há
 * laço de quadros (o widget). O `DrawScope` é a cena inteira; a cabeça de raio [radius] fica
 * centrada em [x] e nasce de [base]. Não pinta o fundo. Raios, carinha feliz e sol inteiro valem
 * o mesmo que na [StigScene]; [track] e [line] são as cores do trilho dos raios e do tracejado de
 * "sem dado" (ver [StigEngine.portrait]); [lookAt] é para onde os olhos apontam.
 */
internal fun DrawScope.drawStigPortrait(
    context: Context,
    x: Dp,
    base: Dp,
    radius: Dp,
    rays: List<RayUi>,
    happy: Boolean,
    full: Boolean,
    track: Color,
    line: Color,
    lookAt: DpOffset? = null,
) {
    val engine = StigEngine(context.applicationContext)
    engine.portrait(x.value, base.value, radius.value, track.toArgb(), line.toArgb())
    engine.setSize(size.width / density, size.height / density)
    engine.setRays(rays)
    engine.setHappy(happy)
    engine.setFull(full)
    lookAt?.let { engine.lookAt(it.x.value, it.y.value) }
    engine.step(1f / 60f)
    drawStig(engine)
}

/**
 * Alternativa acessível ao que só existe como desenho: um nó invisível de 48 dp sobre cada raio
 * (início) e um por bichinho (prato). Não interceptam toque; só existem para o leitor de tela e
 * para o acesso por teclado ou switch.
 */
@Composable
private fun StigSemantics(
    mode: StigMode,
    size: IntSize,
    stageBounds: Rect,
    rays: List<RayUi>,
    selectedRay: Int?,
    onRayTap: (Int?) -> Unit,
    blobs: List<FoodBlobUi>,
    onBlobTap: (String) -> Unit,
    onFeed: (String) -> Unit,
) {
    if (size.width == 0 || stageBounds.height <= 0f) return
    val d = LocalDensity.current.density
    val half = 24f * d
    val r = StigEngine.stigRadius(mode, size.width / d, stageBounds.height / d) * d
    val cx = size.width / 2f
    val cy = stageBounds.bottom - r * 0.35f
    if (mode == StigMode.HOME) {
        val degrees = remember(rays) { StigEngine.fanDegrees(rays.map { it.group }) }
        rays.forEachIndexed { i, ray ->
            val a = degrees[i] * PI.toFloat() / 180f
            val x = cx + cos(a) * r * 1.38f
            val y = cy - sin(a) * r * 1.38f
            val isSelected = selectedRay == i
            Box(
                Modifier
                    .offset { IntOffset((x - half).roundToInt(), (y - half).roundToInt()) }
                    .size(48.dp)
                    .semantics {
                        contentDescription = if (ray.fraction == null) "${ray.description}, sem dado" else ray.description
                        role = Role.Button
                        selected = isSelected
                        onClick(label = if (isSelected) "fechar" else "ver o nutriente") {
                            onRayTap(if (isSelected) null else i)
                            true
                        }
                    },
            )
        }
    }
    if (mode == StigMode.MEAL && blobs.isNotEmpty()) {
        val top = stageBounds.top + 4f * d
        val bottom = cy - r * 1.455f - 4f * d
        val cols = if (blobs.size > 4) 3 else 2
        val rows = ceil(blobs.size / cols.toFloat()).toInt()
        blobs.forEachIndexed { i, blob ->
            val x = 8f * d + (size.width - 16f * d) * ((i % cols) + 0.5f) / cols
            val y = top + (bottom - top) * ((i / cols) + 0.5f) / rows
            Box(
                Modifier
                    .offset { IntOffset((x - half).roundToInt(), (y - half).roundToInt()) }
                    .size(48.dp)
                    .semantics {
                        contentDescription = buildString {
                            append(blob.label).append(", ").append(blob.grams).append(" gramas")
                            if (blob.locked) append(", travado")
                            if (blob.asleep) append(", já registrado")
                        }
                        role = Role.Button
                        onClick(label = "abrir ações") {
                            onBlobTap(blob.id)
                            true
                        }
                        if (!blob.asleep) {
                            customActions = listOf(
                                CustomAccessibilityAction("Dar para o Stig") {
                                    onFeed(blob.id)
                                    true
                                },
                            )
                        }
                    },
            )
        }
    }
}

/**
 * Esqueleto de uma tela com o Stig: a [scene] atrás, ocupando tudo, e o [content] numa coluna por
 * cima. O conteúdo recebe um `Modifier` para marcar a área livre onde o Stig vive (normalmente um
 * `Spacer(stage.weight(1f))` entre o cabeçalho e o painel de baixo); os limites medidos voltam
 * para a [scene] como `stageBounds`. Também repassa cada toque ao [controller], para os olhos
 * seguirem o dedo mesmo quando ele cai num botão.
 */
@Composable
fun StigScreenLayout(
    controller: StigController,
    modifier: Modifier = Modifier,
    scene: @Composable (stageBounds: Rect) -> Unit,
    content: @Composable ColumnScope.(stage: Modifier) -> Unit,
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    // A ordem em que o Compose avisa a raiz e a área livre não é garantida: guarda as duas
    // coordenadas e refaz a conta quando qualquer uma muda.
    val probe = remember {
        object {
            var root: LayoutCoordinates? = null
            var stage: LayoutCoordinates? = null
            fun measure() {
                val r = root
                val s = stage
                if (r != null && s != null && r.isAttached && s.isAttached) {
                    val measured = r.localBoundingBoxOf(s, clipBounds = false)
                    if (measured != bounds) bounds = measured
                }
            }
        }
    }
    val stage = remember {
        Modifier.onGloballyPositioned {
            probe.stage = it
            probe.measure()
        }
    }
    Box(
        modifier
            .onGloballyPositioned {
                probe.root = it
                probe.measure()
            }
            .pointerInput(controller) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.firstOrNull()?.let { if (it.pressed) controller.lookAt(it.position) }
                    }
                }
            },
    ) {
        scene(bounds)
        Column(Modifier.fillMaxSize()) { content(stage) }
    }
}
