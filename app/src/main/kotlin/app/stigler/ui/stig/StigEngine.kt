package app.stigler.ui.stig

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.toArgb
import app.stigler.R
import app.stigler.ui.theme.StigColors
import kotlinx.coroutines.channels.Channel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/**
 * Mola do protótipo: integração semi-implícita, com rigidez [k] e amortecimento [c] próprios.
 * `x` é o valor, `v` a velocidade e `t` o alvo.
 */
internal class Spring(@JvmField var x: Float, private val k: Float = 120f, private val c: Float = 18f) {
    @JvmField var v = 0f
    @JvmField var t = x

    fun step(h: Float, reduced: Boolean) {
        if (reduced) {
            x = t
            v = 0f
            return
        }
        v += (-k * (x - t) - c * v) * h
        x += v * h
    }

    fun snap() {
        x = t
        v = 0f
    }

    fun settled(eps: Float = 0.01f): Boolean = abs(x - t) < eps && abs(v) < eps
}

/** Um bichinho de comida da arena: círculo com mola, sem gravidade. */
internal class Blob(@JvmField val id: String) {
    @JvmField var label = ""
    @JvmField var grams = 0
    @JvmField var gramsText = ""
    @JvmField var eatText = ""
    @JvmField var r = 30f
    @JvmField var x = 0f
    @JvmField var y = 0f
    @JvmField var vx = 0f
    @JvmField var vy = 0f
    @JvmField var rot = 0f
    @JvmField var color = 0
    @JvmField var shape = 0
    @JvmField var st = ON
    @JvmField val s = Spring(0f, 210f, 13f)
    @JvmField var ph = 0f
    @JvmField var fl = 0f
    @JvmField var t = 0f
    @JvmField var bk = 3f
    @JvmField var x0 = 0f
    @JvmField var y0 = 0f
    @JvmField var locked = false
    @JvmField var popDelay = 0f
    @JvmField var eatDelay = -1f
    @JvmField var placed = false
    @JvmField var seen = false

    val alive: Boolean get() = st == ON || st == ZZ

    companion object {
        const val ON = 0
        const val ZZ = 1
        const val EAT = 2
        const val GONE = 3
    }
}

/**
 * O motor do Stig: molas, física dos bichinhos, partículas e todo o desenho. É o porte direto do
 * protótipo em canvas 2D. Trabalha em dp (as mesmas unidades do protótipo); quem desenha aplica a
 * escala da densidade. Nada aqui aloca por quadro: `Path` e `Paint` são reaproveitados e as
 * partículas vivem em vetores de tamanho fixo.
 */
internal class StigEngine(context: Context) {
    /** Contador lido pelo desenho; cada incremento pede um novo quadro ao Compose. */
    val tick = mutableIntStateOf(0)

    /** Acorda o laço de quadros quando ele está dormindo. */
    val wake = Channel<Unit>(Channel.CONFLATED)

    // ----- entradas -----
    private var mode = StigMode.HIDDEN
    private var prevMode = StigMode.HIDDEN
    private var stageTop = 0f
    private var stageBottom = 0f
    private var reduced = false
    private var selected = -1
    private var happyProp = false
    private var hasLoad = false
    private var wDp = 0f
    private var hDp = 0f
    private var textScale = 1f

    var onRayTap: (Int?) -> Unit = {}
    var onBlobTap: (String) -> Unit = {}
    var onBlobEaten: (String) -> Unit = {}
    var onHaptic: (strong: Boolean) -> Unit = {}

    // ----- o boneco: tudo mola -----
    private val cx = Spring(180f, 90f, 16f)
    private val cy = Spring(1200f, 70f, 13f)
    private val rad = Spring(100f, 90f, 16f)
    private val yb = Spring(1200f, 90f, 17f)
    private val ray = Spring(1f, 90f, 13f)
    private val open = Spring(0f, 240f, 19f)
    private val sq = Spring(0f, 300f, 13f)
    private val band = Spring(0f, 120f, 16f)
    private val arm = Spring(0f, 110f, 15f)
    private val lift = Spring(0f, 150f, 12f)
    private val happy = Spring(0f, 120f, 18f)
    private val full = Spring(0f, 30f, 10f)
    private val lab = Spring(0f, 90f, 18f)
    private val kg = Spring(16f, 160f, 12f)
    private val lx = Spring(0f, 150f, 19f)
    private val ly = Spring(0f, 150f, 19f)

    /** 0 a 1: uma meta está escolhida, e as vizinhas abrem espaço para ela. */
    private val pick = Spring(0f, 170f, 20f)
    private val body = arrayOf(cx, cy, rad, yb, ray, open, sq, band, arm, lift, happy, full, lab, kg, lx, ly, pick)

    // ----- raios -----
    private var rayCount = 0
    private var rayLen = arrayOf<Spring>()
    private var rayLit = arrayOf<Spring>()
    private var rayWob = arrayOf<Spring>()
    private var rayLabel = arrayOf<String>()
    private var rayHasData = BooleanArray(0)
    private var rayPending = BooleanArray(0)
    private var rayGroup = arrayOf<String>()

    /** Ângulo de cada meta no leque, em graus, e o passo entre duas vizinhas da mesma família. */
    private var rayDeg = FloatArray(0)
    private var fanStep = A1 - A0

    /** Caixa do rótulo de cada meta (esquerda, topo, direita, base) e se ele é desenhado neste quadro. */
    private var labelBox = FloatArray(0)
    private var labelOn = BooleanArray(0)

    /** Em que linha o rótulo ficou: 0 junto à ponta da meta, 1 e 2 mais acima. */
    private var labelRing = IntArray(0)

    // ----- fundo -----
    private var bg = StigColors.bgPink.toArgb()
    private var bgSet = false
    private var wipeOn = false
    private var wipeFrom = 0
    private var wipeX = 0f
    private var wipeY = 0f
    private var wipeT = 0f

    // ----- tempo e rosto -----
    private var started = false
    private var dirty = true
    private var time = 0f // tempo "vivo": para com animações reduzidas
    private var clock = 0f // relógio de verdade, para temporizadores
    private var blink = 0f
    private var nextBlink = 2f
    private var chomp = 0f
    private var lookT = 0f
    private var wanderX = 0f
    private var wanderY = 0f
    private var nextWander = 3f
    private var happyUntil = -1f
    private var liftUntil = -1f
    private var arriving = -1f
    private var arriveKick = false

    // ----- toque -----
    private var ptrX = 180f
    private var ptrY = 300f
    private var ptrT = -9f
    private var tapX = 180f
    private var tapY = 600f
    private var tapT = -9f
    private var pullX = 0f
    private var pullS = 0f
    private var grabOn = false
    private var grabBlob: Blob? = null
    private var grabHead = false
    private var grabMoved = false
    private var grabX = 0f
    private var grabY = 0f
    private var grabTime = 0L
    private val trailX = FloatArray(TRAIL)
    private val trailY = FloatArray(TRAIL)
    private val trailT = LongArray(TRAIL)
    private var trailN = 0

    // ----- bichinhos -----
    private val blobs = ArrayList<Blob>()
    private var held: Blob? = null
    private var fresh = false
    private var arenaX = 8f
    private var arenaY = 80f
    private var arenaW = 340f
    private var arenaB = 400f

    // ----- partículas (vetores fixos, sem alocação) -----
    private val pKind = IntArray(MAX_P)
    private val pX = FloatArray(MAX_P)
    private val pY = FloatArray(MAX_P)
    private val pVx = FloatArray(MAX_P)
    private val pVy = FloatArray(MAX_P)
    private val pG = FloatArray(MAX_P)
    private val pT = FloatArray(MAX_P)
    private val pLife = FloatArray(MAX_P)
    private val pS = FloatArray(MAX_P)
    private val pCol = IntArray(MAX_P)
    private val pRot = FloatArray(MAX_P)
    private val pVr = FloatArray(MAX_P)
    private val pSh = IntArray(MAX_P)
    private val pTx = FloatArray(MAX_P)
    private val pTy = FloatArray(MAX_P)
    private val pLast = BooleanArray(MAX_P)
    private val pTxt = arrayOfNulls<String>(MAX_P)
    private var pCount = 0
    private var sparksDone: (() -> Unit)? = null

    // ----- tinta -----
    private val ink = StigColors.ink.toArgb()
    private val cream = StigColors.cream.toArgb()
    private val stig = StigColors.stig.toArgb()
    private val mouthCol = StigColors.mouth.toArgb()
    private val tongue = StigColors.tongue.toArgb()
    private val cheek = StigColors.cheek.toArgb()
    private val sun = StigColors.sun.toArgb()
    private val prog = StigColors.prog.toArgb()
    private val bandCol = StigColors.band.toArgb()
    private val foodCols = IntArray(StigColors.foods.size) { StigColors.foods[it].toArgb() }
    private val confCols = IntArray(StigColors.confetti.size) { StigColors.confetti[it].toArgb() }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dash = DashPathEffect(floatArrayOf(5f, 4.5f), 0f)
    private val dashFine = DashPathEffect(floatArrayOf(3f, 2.6f), 0f)

    // ----- retrato parado (widget): pose fixa, sem pintar o fundo, tinta dos raios trocável -----
    private var posed = false
    private var poseX = 0f
    private var poseR = 0f
    private var paintBackground = true
    private var showLabels = true
    private var trackInk = 0 // 0 = mistura do fundo com a tinta, como no app
    private var lineInk = ink
    private val text700 = textPaint(context, 700)
    private val text900 = textPaint(context, 900)
    private val path = Path()
    private val clip = Path()
    private val shapes = Array(5) { unitShape(it) }

    // ====================================================================================
    // Entradas
    // ====================================================================================

    fun setReduced(value: Boolean) {
        if (reduced != value) {
            reduced = value
            touch()
        }
    }

    /** Tamanho da cena em dp, vindo do layout. */
    fun setSize(widthDp: Float, heightDp: Float) {
        if (wDp != widthDp || hDp != heightDp) {
            wDp = widthDp
            hDp = heightDp
            touch()
        }
    }

    fun setMode(value: StigMode) {
        if (mode != value) {
            mode = value
            touch()
        }
    }

    fun setStage(topDp: Float, bottomDp: Float) {
        if (stageTop != topDp || stageBottom != bottomDp) {
            stageTop = topDp
            stageBottom = bottomDp
            touch()
        }
    }

    fun setHappy(value: Boolean) {
        if (happyProp != value) {
            happyProp = value
            touch()
        }
    }

    fun setFull(value: Boolean) {
        val t = if (value) 1f else 0f
        if (full.t != t) {
            full.t = t
            touch()
        }
    }

    fun setLoad(kgValue: Float?) {
        val has = kgValue != null
        if (kgValue != null && kg.t != kgValue) {
            // Mais carga empurra o Stig para baixo; menos carga alivia.
            if (started && hasLoad) sq.v += if (kgValue > kg.t) 1.1f else -0.8f
            kg.t = kgValue
            touch()
        }
        if (hasLoad != has) {
            hasLoad = has
            touch()
        }
    }

    /**
     * Retrato parado, para desenhar um quadro só fora da tela (o widget): o Stig do início, com a
     * cabeça de raio [r] centrada em [x] e nascendo de [base] (tudo em dp), sem rótulo nos raios
     * e sem pintar o fundo, que fica por conta de quem chama. [track] é a cor do trilho dos raios
     * e [line] a do tracejado de "sem dado", para fundos em que a tinta ameixa não aparece.
     * Liga o modo sem animação: depois de um [step], o [draw] já sai na pose final.
     */
    fun portrait(x: Float, base: Float, r: Float, track: Int, line: Int) {
        posed = true
        poseX = x
        poseR = r
        mode = StigMode.HOME
        stageTop = base - r * 2f
        stageBottom = base
        reduced = true
        paintBackground = false
        showLabels = false
        trackInk = track
        lineInk = line
        touch()
    }

    fun setBackground(argb: Int) {
        if (bgSet && argb == bg) return
        if (bgSet && !reduced && started) {
            wipeOn = true
            wipeFrom = bg
            wipeT = 0f
            if (mode == prevMode || clock - tapT > 1.2f) {
                wipeX = cx.x
                wipeY = min(cy.x, hDp)
            } else {
                wipeX = tapX
                wipeY = tapY
            }
        }
        bg = argb
        bgSet = true
        prevMode = mode
        touch()
    }

    fun setSelected(index: Int?) {
        val i = index ?: -1
        if (i == selected) return
        selected = i
        if (i in 0 until rayCount) {
            rayLen[i].v += 2.5f
            rayWob[i].v += 2f
        }
        touch()
    }

    fun setRays(list: List<RayUi>) {
        if (list.size != rayCount) {
            rayCount = list.size
            rayLen = Array(rayCount) { Spring(0f, 110f, 12f) }
            rayLit = Array(rayCount) { Spring(0f, 90f, 16f) }
            rayWob = Array(rayCount) { Spring(0f, 150f, 8f) }
            rayLabel = Array(rayCount) { "" }
            rayHasData = BooleanArray(rayCount)
            rayPending = BooleanArray(rayCount)
            rayGroup = Array(rayCount) { "" }
            rayDeg = fanDegrees(list.map { it.group })
            labelBox = FloatArray(rayCount * 4)
            labelOn = BooleanArray(rayCount)
            labelRing = IntArray(rayCount)
            for (i in 0 until rayCount) {
                val r = list[i]
                rayLen[i].t = (r.fraction ?: 0f).coerceIn(0f, 1f)
                rayLit[i].t = if (r.lit && r.fraction != null) 1f else 0f
                if (!started) {
                    rayLen[i].snap()
                    rayLit[i].snap()
                }
            }
        }
        var regroup = false
        for (i in 0 until rayCount) {
            val r = list[i]
            if (rayLabel[i] != r.label || rayPending[i] != r.pending) touch()
            if (rayGroup[i] != r.group) regroup = true
            rayLabel[i] = r.label
            rayPending[i] = r.pending
            rayGroup[i] = r.group
            rayHasData[i] = r.fraction != null
            val len = (r.fraction ?: 0f).coerceIn(0f, 1f)
            val lit = if (r.lit && r.fraction != null) 1f else 0f
            val was = rayLit[i].t
            if (rayLen[i].t != len || was != lit) touch()
            rayLen[i].t = len
            rayLit[i].t = lit
            if (lit == 1f && was == 0f && started) {
                rayLen[i].v += 4f
                rayWob[i].v += if (i % 2 == 1) 2.5f else -2.5f
                sparkle(i)
            }
        }
        if (regroup) {
            rayDeg = fanDegrees(list.map { it.group })
            touch()
        }
        fanStep = if (rayCount > 1) rayDeg[0] - rayDeg[1] else A1 - A0
        for (i in 2 until rayCount) fanStep = min(fanStep, rayDeg[i - 1] - rayDeg[i])
    }

    fun setBlobs(list: List<FoodBlobUi>) {
        val wasEmpty = blobs.isEmpty()
        for (i in blobs.indices) blobs[i].seen = false
        var added = 0
        for (i in list.indices) {
            val ui = list[i]
            var b: Blob? = null
            for (j in blobs.indices) if (blobs[j].id == ui.id) {
                b = blobs[j]
                break
            }
            if (b == null) {
                b = Blob(ui.id)
                b.ph = blobs.size * 2.1f
                b.bk = 2f + Random.nextFloat() * 4f
                b.popDelay = if (reduced) 0f else 0.12f + added * 0.07f
                if (reduced) {
                    b.s.t = 1f
                    b.s.x = 1f
                }
                blobs.add(b)
                added++
            }
            b.seen = true
            b.label = ui.label
            if (b.grams != ui.grams || b.gramsText.isEmpty()) {
                b.grams = ui.grams
                b.gramsText = "${ui.grams} g"
                b.eatText = "+${ui.grams} g"
                b.r = (20f + sqrt(ui.grams.toFloat().coerceAtLeast(0f)) * 1.55f).coerceIn(26f, 44f)
            }
            b.color = foodCols[Math.floorMod(ui.colorIndex, foodCols.size)]
            b.shape = Math.floorMod(ui.shapeIndex, 5)
            b.locked = ui.locked
            if (b.alive) b.st = if (ui.asleep) Blob.ZZ else Blob.ON
        }
        var i = blobs.size - 1
        while (i >= 0) {
            val b = blobs[i]
            if (!b.seen) {
                // Saiu da lista sem ser comido (banido, por exemplo): some em migalhas.
                if (b.alive && b.placed && mode == StigMode.MEAL) crumbs(b.x, b.y, b.color, 16)
                if (held === b) held = null
                if (grabBlob === b) {
                    grabBlob = null
                    grabOn = false
                }
                blobs.removeAt(i)
            }
            i--
        }
        if (added > 0 && wasEmpty) fresh = true
        if (added > 0 || list.isEmpty()) touch()
    }

    /** Qualquer mudança acorda o laço e pede um quadro. */
    fun touch() {
        dirty = true
        tick.intValue++
        wake.trySend(Unit)
    }

    /** Verdadeiro quando o laço pode dormir: cena parada e escondida (ou sem animação). */
    fun idle(): Boolean {
        if (dirty || pCount > 0 || wipeOn) return false
        if (!started) return true // ainda sem tamanho ou sem área livre: espera o layout
        if (!(reduced || mode == StigMode.HIDDEN)) return false
        if (clock < happyUntil || clock < liftUntil || arriving >= 0f) return false
        for (i in blobs.indices) if (blobs[i].st == Blob.EAT || blobs[i].eatDelay >= 0f) return false
        return cx.settled() && cy.settled(0.5f) && rad.settled(0.5f) && yb.settled(0.5f) && sq.settled(0.002f)
    }

    // ====================================================================================
    // Efeitos (chamados pelo StigController)
    // ====================================================================================

    fun celebrate() {
        happyUntil = clock + 2.6f
        sq.v -= 3.2f
        confetti(70)
        onHaptic(true)
        touch()
    }

    fun chomp() {
        chomp = 0.2f
        sq.v += 2.4f
        crumbs(cx.x, cy.x + rad.x * 0.3f, cream, 12)
        touch()
    }

    fun lift() {
        lift.t = 1f
        liftUntil = clock + 0.52f
        sq.v -= 1.6f
        sweat()
        onHaptic(true)
        touch()
    }

    fun poke() {
        sq.v += 2.6f
        lookT = 0.16f
        wobbleRays(2.5f)
        touch()
    }

    fun sweat() {
        if (reduced) return
        val r = rad.x
        for (s in -1..1 step 2) {
            val i = spawn()
            if (i < 0) return
            pKind[i] = P_DROP
            pX[i] = cx.x + s * r * 0.78f
            pY[i] = cy.x - r * 0.5f
            pVx[i] = s * 90f
            pVy[i] = -120f
            pG[i] = 700f
            pLife[i] = 0.9f
            pS[i] = r * 0.09f
            pCol[i] = cream
        }
        touch()
    }

    fun confetti(n: Int = 70) {
        if (reduced) return
        for (k in 0 until n) {
            val i = spawn()
            if (i < 0) break
            pKind[i] = P_CONF
            pX[i] = Random.nextFloat() * wDp
            pY[i] = -20f - Random.nextFloat() * hDp * 0.35f
            pVx[i] = (Random.nextFloat() - 0.5f) * 160f
            pVy[i] = 120f + Random.nextFloat() * 260f
            pG[i] = 420f
            pLife[i] = 2.2f + Random.nextFloat() * 1.2f
            pS[i] = 6f + Random.nextFloat() * 8f
            pCol[i] = confCols[k % confCols.size]
            pRot[i] = Random.nextFloat() * TAU
            pVr[i] = (Random.nextFloat() - 0.5f) * 12f
            pSh[i] = k % 3
        }
        touch()
    }

    /** Faíscas que saem do topo da cabeça e voam até ([toX], [toY]) em dp. */
    fun flyXp(toX: Float, toY: Float, done: (() -> Unit)?) {
        if (reduced) {
            done?.invoke()
            return
        }
        val n = 30
        val x0 = cx.x
        val y0 = cy.x - rad.x
        sparksDone = done
        var lastIndex = -1
        for (k in 0 until n) {
            val i = spawn()
            if (i < 0) break
            val a = Random.nextFloat() * TAU
            val v = 160f + Random.nextFloat() * 320f
            pKind[i] = P_HOME
            pX[i] = x0
            pY[i] = y0
            pVx[i] = cos(a) * v
            pVy[i] = sin(a) * v
            pTx[i] = toX
            pTy[i] = toY
            pLife[i] = 0.2f + Random.nextFloat() * 0.35f // espera antes de voar para o alvo
            pS[i] = 3f + Random.nextFloat() * 4f
            pCol[i] = if (k % 3 != 0) sun else cream
            pLast[i] = false
            lastIndex = i
        }
        if (lastIndex >= 0) pLast[lastIndex] = true else done?.invoke()
        touch()
    }

    fun eatAll() {
        var n = 0
        for (i in blobs.indices) {
            val b = blobs[i]
            if (b.st == Blob.ON && b.eatDelay < 0f) {
                b.eatDelay = if (reduced) 0f else n * 0.15f
                n++
            }
        }
        touch()
    }

    fun eat(id: String) {
        for (i in blobs.indices) if (blobs[i].id == id) eatStart(blobs[i])
        touch()
    }

    /** A chegada: o Stig sobe de trás do próprio corpo e os raios abrem em leque. */
    fun arrive() {
        if (reduced || !started) return
        aim()
        cy.x = cy.t + rad.t * 2.6f
        cy.v = 0f
        ray.x = 0f
        for (i in 0 until rayCount) {
            rayLen[i].x = 0f
            rayLit[i].x = 0f
        }
        arriving = 0f
        arriveKick = false
        touch()
    }

    fun lookAt(xDp: Float, yDp: Float) {
        ptrX = xDp
        ptrY = yDp
        ptrT = clock
        tapX = xDp
        tapY = yDp
        tapT = clock
        touch()
    }

    // ====================================================================================
    // Toque
    // ====================================================================================

    /** Devolve verdadeiro quando o toque pegou um bichinho ou a cabeça (a cena fica com o gesto). */
    fun pointerDown(x: Float, y: Float, timeMs: Long): Boolean {
        lookAt(x, y)
        grabOn = true
        grabX = x
        grabY = y
        grabTime = timeMs
        grabMoved = false
        grabBlob = null
        grabHead = false
        trailN = 0
        if (mode == StigMode.MEAL) {
            var best: Blob? = null
            var bd = 1e9f
            for (i in blobs.indices) {
                val b = blobs[i]
                if (!b.alive || !b.placed) continue
                val d = hypot(x - b.x, y - b.y)
                if (d < b.r + 10f && d < bd) {
                    bd = d
                    best = b
                }
            }
            if (best != null) {
                held = best
                grabBlob = best
                onHaptic(false)
                return true
            }
        }
        grabHead = mode != StigMode.HIDDEN && hypot(x - cx.x, y - cy.x) < rad.x
        return grabHead
    }

    fun pointerMove(x: Float, y: Float, timeMs: Long) {
        ptrX = x
        ptrY = y
        ptrT = clock
        if (!grabOn) return
        if (!grabMoved && hypot(x - grabX, y - grabY) > 8f) grabMoved = true
        if (grabBlob != null) {
            if (trailN == TRAIL) {
                for (i in 1 until TRAIL) {
                    trailX[i - 1] = trailX[i]
                    trailY[i - 1] = trailY[i]
                    trailT[i - 1] = trailT[i]
                }
                trailN--
            }
            trailX[trailN] = x
            trailY[trailN] = y
            trailT[trailN] = timeMs
            trailN++
        } else if (grabHead && grabMoved) {
            pullX = ((x - grabX) * 0.55f).coerceIn(-46f, 46f)
            pullS = ((y - grabY) * 0.0035f).coerceIn(-0.22f, 0.3f)
        }
        touch()
    }

    fun pointerUp(x: Float, y: Float, timeMs: Long) {
        if (!grabOn) return
        grabOn = false
        val b = grabBlob
        grabBlob = null
        val hx = cx.x
        val hy = cy.x
        val r = rad.x
        touch()
        if (grabHead && grabMoved) {
            pullX = 0f
            pullS = 0f
            wobbleRays(3f)
            onHaptic(false)
            return
        }
        if (b != null) {
            held = null
            if (!grabMoved && timeMs - grabTime < 450) {
                onBlobTap(b.id)
                return
            }
            if (trailN >= 2 && trailT[trailN - 1] > trailT[0]) {
                val k = 1000f / (trailT[trailN - 1] - trailT[0])
                b.vx = ((trailX[trailN - 1] - trailX[0]) * k).coerceIn(-1700f, 1700f)
                b.vy = ((trailY[trailN - 1] - trailY[0]) * k).coerceIn(-1700f, 1700f)
            }
            if (b.st == Blob.ON) {
                if (hypot(b.x - hx, b.y - hy) < r * 1.15f) {
                    eatStart(b)
                } else {
                    // Arremesso: só vale se for rápido e na direção da boca.
                    val sp = hypot(b.vx, b.vy)
                    val dx = hx - b.x
                    val dy = hy - b.y
                    val dd = max(1f, hypot(dx, dy))
                    if (sp > 260f && (b.vx * dx + b.vy * dy) / (sp * dd) > 0.75f) b.fl = 0.9f
                }
            }
            return
        }
        if (grabMoved || mode == StigMode.HIDDEN) return
        val d = hypot(x - hx, y - hy)
        if (d < r) {
            sq.v += 2.6f
            lookT = 0.16f
            onHaptic(false)
            wobbleRays(2.5f)
            if (mode == StigMode.HOME && selected >= 0) onRayTap(null)
            return
        }
        if (mode == StigMode.HOME && rayCount > 0) {
            val deg = atan2(-(y - hy), x - hx) * 180f / PI.toFloat()
            if (d > r * 1.02f && d < r * 1.63f + 34f && deg > A0 - 8f && deg < A1 + 8f) {
                // A meta mais perto do toque, já contando o espaço que a escolhida abriu.
                var i = 0
                for (k in 1 until rayCount) if (abs(shownDeg(k) - deg) < abs(shownDeg(i) - deg)) i = k
                if (selected != i) onHaptic(false)
                onRayTap(if (selected == i) null else i)
            } else if (selected >= 0) {
                onRayTap(null)
            }
        }
    }

    fun pointerCancel() {
        held = null
        grabBlob = null
        grabOn = false
        pullX = 0f
        pullS = 0f
        touch()
    }

    private fun wobbleRays(amount: Float) {
        for (i in 0 until rayCount) rayWob[i].v += if (i % 2 == 1) amount else -amount
    }

    // ====================================================================================
    // Quadro
    // ====================================================================================

    /** Ângulo da meta [i], em radianos: um leque de 156° (esquerda) a 24° (direita). */
    private fun rayAngle(i: Int): Float = shownDeg(i) * PI.toFloat() / 180f

    /**
     * Ângulo da meta [i] como está na tela, em graus. Com o leque cheio, as vizinhas da meta
     * escolhida se afastam um pouco dela, para o contorno da escolhida não cair em cima das outras.
     */
    private fun shownDeg(i: Int): Float {
        val base = rayDeg[i]
        val k = pick.x
        if (selected !in 0 until rayCount || i == selected || k < 0.01f) return base
        val push = (PICK_ROOM - fanStep).coerceIn(0f, PICK_ROOM) * k
        if (push <= 0f) return base
        val far = abs(i - selected)
        if (far > PICK_REACH) return base
        val moved = push * (1f - (far - 1f) / PICK_REACH)
        return (if (i < selected) base + moved else base - moved).coerceIn(A0 - 3f, A1 + 3f)
    }

    /** Mira: para onde cada mola quer ir, a partir do modo e da área livre do layout. */
    private fun aim() {
        cx.t = wDp / 2f + pullX
        sq.t = pullS
        ray.t = when (mode) {
            StigMode.HOME -> 1f
            StigMode.MEAL -> 0.45f
            else -> 0f
        }
        lab.t = if (mode == StigMode.HOME) 1f else 0f
        pick.t = if (mode == StigMode.HOME && selected >= 0) 1f else 0f
        band.t = if (mode == StigMode.GYM) 1f else 0f
        arm.t = if (mode == StigMode.GYM && hasLoad) 1f else 0f
        if (posed) {
            cx.t = poseX
            rad.t = poseR
            cy.t = stageBottom - poseR * 0.35f
            yb.t = stageBottom
            return
        }
        val h = stageBottom - stageTop
        if (mode == StigMode.HIDDEN || h <= 0f) {
            cy.t = hDp + rad.x * 2.4f
            yb.t = hDp + 80f
            return
        }
        val r = stigRadius(mode, wDp, h)
        rad.t = r
        cy.t = stageBottom - r * 0.35f
        yb.t = stageBottom
        if (mode == StigMode.MEAL) {
            val oldY = arenaY
            val oldB = arenaB
            arenaX = 8f
            arenaW = wDp - 16f
            arenaY = stageTop + 4f
            arenaB = stageBottom - r * 0.35f - r * 1.13f - r * 0.5f * 0.45f - r * 0.1f - 4f
            when {
                fresh -> spread()
                oldY != arenaY || oldB != arenaB -> {
                    refit(oldY, oldB)
                    placeNew()
                }
                else -> placeNew()
            }
        }
    }

    /**
     * A área dos bichinhos mudou (o painel de baixo cresceu ou encolheu, ou a tela acabou de
     * abrir e a medida certa só chegou agora): leva cada um para o lugar equivalente na área
     * nova, em vez de deixá-lo onde estava, por cima do painel. Sem animação não há física para
     * desencostá-los depois, então eles voltam para a grade.
     */
    private fun refit(oldY: Float, oldB: Float) {
        if (reduced) {
            if (held == null && blobs.any { it.placed }) spread()
            return
        }
        val oldH = max(1f, oldB - oldY)
        val h = max(0f, arenaB - arenaY)
        for (i in blobs.indices) {
            val b = blobs[i]
            if (!b.placed || b === held || b.st == Blob.EAT) continue
            b.y = arenaY + ((b.y - oldY) / oldH).coerceIn(0f, 1f) * h
        }
    }

    private fun spread() {
        val n = blobs.size
        if (n == 0) return
        val cols = if (n > 4) 3 else 2
        val rows = ceil(n / cols.toFloat()).toInt()
        val h = arenaB - arenaY
        for (i in 0 until n) {
            val b = blobs[i]
            b.x = arenaX + arenaW * ((i % cols) + 0.5f) / cols + if (i % 2 == 1) 8f else -8f
            b.y = arenaY + h * ((i / cols) + 0.5f) / rows
            b.vx = (Random.nextFloat() - 0.5f) * 60f
            b.vy = (Random.nextFloat() - 0.5f) * 60f
            b.placed = true
        }
        fresh = false
    }

    private fun placeNew() {
        for (i in blobs.indices) {
            val b = blobs[i]
            if (b.placed) continue
            b.x = arenaX + arenaW * (0.25f + Random.nextFloat() * 0.5f)
            b.y = arenaY + (arenaB - arenaY) * (0.25f + Random.nextFloat() * 0.4f)
            b.placed = true
        }
    }

    /** Avança a simulação em [dtRaw] segundos. */
    fun step(dtRaw: Float) {
        dirty = false
        if (wDp <= 0f) return
        val dt = dtRaw.coerceIn(0.001f, 0.034f)
        clock += dt
        if (!reduced) time += dt
        if (!started) {
            start()
            if (!started) return
        }
        aim()

        // temporizadores
        happy.t = if (happyProp || clock < happyUntil) 1f else 0f
        if (liftUntil >= 0f && clock >= liftUntil) {
            liftUntil = -1f
            lift.t = 0f
            sq.v += 1.8f
            sweat()
        }
        if (arriving >= 0f) {
            arriving += dt
            if (!arriveKick && arriving > 0.42f) {
                arriveKick = true
                sq.v -= 2.2f
                lookT = 0.16f
            }
            var all = true
            for (i in 0 until rayCount) {
                val at = 0.52f + i * 0.06f
                if (arriving < at) {
                    // segura o raio fechado até a vez dele
                    rayLen[i].x = 0f
                    rayLen[i].v = 0f
                    rayLit[i].x = 0f
                    rayLit[i].v = 0f
                    all = false
                } else if (arriving - dt < at) {
                    rayWob[i].v += if (i % 2 == 1) 2f else -2f
                }
            }
            if (all) arriving = -1f
        }

        // boca: fome no prato, abre mais quando a comida chega perto, fecha na mordida
        var op = 0f
        if (chomp > 0f) chomp -= dt
        var anyFood = false
        var near: Blob? = held
        if (mode == StigMode.MEAL) {
            for (i in blobs.indices) {
                val b = blobs[i]
                if (b.st == Blob.ON || b.st == Blob.EAT) anyFood = true
                if (near == null && b.st == Blob.EAT) near = b
            }
            if (near == null) for (i in blobs.indices) if (blobs[i].fl > 0f) {
                near = blobs[i]
                break
            }
        }
        if (anyFood) {
            op = 0.34f
            if (near != null) {
                val d = hypot(near.x - cx.x, near.y - cy.x)
                op = 0.5f + 0.6f * (1f - (d - rad.x) / (rad.x * 2.4f)).coerceIn(0f, 1f)
            }
            if (chomp > 0f) op = 0f
        } else if (happy.t > 0.5f) {
            op = 0.62f
        } else if (mode == StigMode.HOME && selected >= 0) {
            op = 0.16f
        }
        open.t = op

        // olhos: seguem o dedo, a comida na mão ou passeiam
        var tx: Float
        var ty: Float
        val r = rad.x
        val h = held
        var firstOn: Blob? = null
        if (mode == StigMode.MEAL) for (i in blobs.indices) if (blobs[i].st == Blob.ON) {
            firstOn = blobs[i]
            break
        }
        if (h != null) {
            tx = ((h.x - cx.x) / (r * 1.6f)).coerceIn(-1f, 1f)
            ty = ((h.y - cy.x) / (r * 1.6f)).coerceIn(-1f, 1f)
        } else if (clock - ptrT < 1.6f) {
            tx = ((ptrX - cx.x) / (r * 1.6f)).coerceIn(-1f, 1f)
            ty = ((ptrY - cy.x) / (r * 1.6f)).coerceIn(-1f, 1f)
        } else if (firstOn != null) {
            tx = ((firstOn.x - cx.x) / (r * 2f)).coerceIn(-1f, 1f)
            ty = -0.8f
        } else {
            if (time > nextWander) {
                nextWander = time + 1.6f + Random.nextFloat() * 3f
                if (Random.nextFloat() < 0.4f) {
                    wanderX = 0f
                    wanderY = 0f
                } else {
                    wanderX = (Random.nextFloat() - 0.5f) * 1.4f
                    wanderY = (Random.nextFloat() - 0.6f) * 0.9f
                }
            }
            tx = wanderX
            ty = wanderY
        }
        lx.t = tx
        ly.t = ty
        if (time > nextBlink) {
            lookT = 0.16f
            nextBlink = time + 2f + Random.nextFloat() * 3.5f
        }
        if (lookT > 0f) {
            lookT -= dt
            blink = if (reduced) 0f else sin((1f - lookT / 0.16f).coerceIn(0f, 1f) * PI.toFloat())
        } else {
            blink = 0f
        }

        // molas em dois meios-passos, como no protótipo
        val half = dt / 2f
        for (k in 0 until 2) {
            for (i in body.indices) body[i].step(half, reduced)
            for (i in 0 until rayCount) {
                rayLen[i].step(half, reduced)
                rayLit[i].step(half, reduced)
                rayWob[i].step(half, reduced)
            }
            for (i in blobs.indices) blobs[i].s.step(half, reduced)
        }
        for (i in blobs.indices) {
            val b = blobs[i]
            if (b.popDelay > 0f) {
                b.popDelay -= dt
            } else if (b.s.t != 1f) {
                b.s.t = 1f
            }
            if (b.eatDelay >= 0f) {
                b.eatDelay -= dt
                if (b.eatDelay < 0f) eatStart(b)
            }
        }
        if (mode == StigMode.MEAL) {
            physics(half)
            physics(half)
        }
        if (wipeOn) {
            wipeT += dt / 0.55f
            if (wipeT >= 1f) wipeOn = false
        }
        stepParticles(dt)
        tick.intValue++
    }

    private fun start() {
        if (stageBottom - stageTop <= 0f && mode != StigMode.HIDDEN) return
        aim()
        if (mode == StigMode.HIDDEN) rad.t = 100f
        happy.t = if (happyProp) 1f else 0f
        for (i in body.indices) body[i].snap()
        aim() // o alvo escondido depende do raio já assentado
        cy.snap()
        yb.snap()
        for (i in 0 until rayCount) {
            rayLen[i].snap()
            rayLit[i].snap()
        }
        started = true
    }

    private fun physics(dt: Float) {
        val hx = cx.x
        val hy = cy.x
        val hr = rad.x
        for (i in blobs.indices) {
            val b = blobs[i]
            if (b.st == Blob.EAT) {
                b.t += dt / if (reduced) 0.01f else 0.24f
                if (b.t >= 1f) swallow(b)
                continue
            }
            if (b.st == Blob.GONE || !b.placed) continue
            if (b === held) {
                val k = min(1f, dt * 24f)
                b.vx = (ptrX - b.x) * k / dt * 0.5f
                b.vy = (ptrY - b.y) * k / dt * 0.5f
                b.x += (ptrX - b.x) * k
                b.y += (ptrY - b.y) * k
                continue
            }
            if (!reduced) {
                b.vx += cos(time * 0.55f + b.ph) * 9f * dt
                b.vy += sin(time * 0.45f + b.ph * 1.7f) * 9f * dt
            }
            b.vx *= 1f - 1.5f * dt
            b.vy *= 1f - 1.5f * dt
            if (b.fl > 0f) {
                b.fl -= dt
                if (b.st == Blob.ON && hypot(b.x - hx, b.y - hy) < hr * 0.95f) {
                    eatStart(b)
                    continue
                }
            }
            b.x += b.vx * dt
            b.y += b.vy * dt
            if (b.x < arenaX + b.r) {
                b.x = arenaX + b.r
                b.vx = abs(b.vx) * 0.55f
            }
            if (b.x > arenaX + arenaW - b.r) {
                b.x = arenaX + arenaW - b.r
                b.vx = -abs(b.vx) * 0.55f
            }
            if (b.y < arenaY + b.r) {
                b.y = arenaY + b.r
                b.vy = abs(b.vy) * 0.55f
            }
            val floor = arenaB - b.r - 16f
            if (b.y > floor && b.fl <= 0f) b.vy -= (b.y - floor) * 26f * dt + b.vy * 4f * dt
            b.rot += ((b.vx * 0.0014f).coerceIn(-0.45f, 0.45f) - b.rot) * min(1f, dt * 6f)
        }
        for (i in blobs.indices) for (j in i + 1 until blobs.size) {
            val a = blobs[i]
            val b = blobs[j]
            if (!a.alive || !b.alive || !a.placed || !b.placed) continue
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d = max(0.01f, hypot(dx, dy))
            val minD = a.r + b.r + 10f
            if (d >= minD) continue
            val nx = dx / d
            val ny = dy / d
            val ov = (minD - d) * 0.6f
            val wa = if (a === held) 0f else if (b === held) 1f else 0.5f
            val wb = 1f - wa
            a.x -= nx * ov * wa
            a.y -= ny * ov * wa
            b.x += nx * ov * wb
            b.y += ny * ov * wb
            val vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny
            if (vn < 0f) {
                val jImp = -1.4f * vn / 2f
                if (a !== held) {
                    a.vx -= jImp * nx
                    a.vy -= jImp * ny
                }
                if (b !== held) {
                    b.vx += jImp * nx
                    b.vy += jImp * ny
                }
            }
        }
    }

    private fun eatStart(b: Blob) {
        if (b.st != Blob.ON) return
        b.st = Blob.EAT
        b.t = 0f
        b.x0 = b.x
        b.y0 = b.y
        b.eatDelay = -1f
        if (held === b) held = null
    }

    private fun swallow(b: Blob) {
        b.st = Blob.GONE
        val mx = cx.x
        val my = cy.x + rad.x * 0.3f
        chomp = 0.2f
        sq.v += 2.4f
        crumbs(mx, my, b.color, 12)
        floatText(mx + (Random.nextFloat() - 0.5f) * rad.x * 1.1f, my - rad.x * (0.8f + Random.nextFloat() * 0.5f), b.eatText, cream)
        onHaptic(false)
        onBlobEaten(b.id)
    }

    // ====================================================================================
    // Partículas
    // ====================================================================================

    private fun spawn(): Int {
        if (pCount >= MAX_P) return -1
        val i = pCount++
        pT[i] = 0f
        pRot[i] = 0f
        pVr[i] = 0f
        pSh[i] = 0
        pTxt[i] = null
        pLast[i] = false
        return i
    }

    private fun kill(i: Int) {
        val l = --pCount
        if (i != l) {
            pKind[i] = pKind[l]; pX[i] = pX[l]; pY[i] = pY[l]; pVx[i] = pVx[l]; pVy[i] = pVy[l]
            pG[i] = pG[l]; pT[i] = pT[l]; pLife[i] = pLife[l]; pS[i] = pS[l]; pCol[i] = pCol[l]
            pRot[i] = pRot[l]; pVr[i] = pVr[l]; pSh[i] = pSh[l]; pTx[i] = pTx[l]; pTy[i] = pTy[l]
            pLast[i] = pLast[l]; pTxt[i] = pTxt[l]
        }
        pTxt[l] = null
    }

    private fun crumbs(x: Float, y: Float, col: Int, n: Int) {
        if (reduced) return
        for (k in 0 until n) {
            val i = spawn()
            if (i < 0) return
            val a = -PI.toFloat() / 2f + (Random.nextFloat() - 0.5f) * 2.6f
            val v = 140f + Random.nextFloat() * 260f
            pKind[i] = P_DOT
            pX[i] = x
            pY[i] = y
            pVx[i] = cos(a) * v
            pVy[i] = sin(a) * v
            pG[i] = 900f
            pLife[i] = 0.5f + Random.nextFloat() * 0.4f
            pS[i] = 3f + Random.nextFloat() * 4f
            pCol[i] = col
        }
    }

    private fun floatText(x: Float, y: Float, txt: String, col: Int) {
        if (reduced) return
        val i = spawn()
        if (i < 0) return
        pKind[i] = P_TXT
        pX[i] = x
        pY[i] = y
        pVx[i] = 0f
        pVy[i] = -70f
        pG[i] = 60f
        pLife[i] = 1.1f
        pS[i] = 20f
        pCol[i] = col
        pTxt[i] = txt
    }

    /** Brilho na ponta do raio que acabou de fechar. */
    private fun sparkle(index: Int) {
        if (reduced) return
        val a = rayAngle(index)
        val r = rad.x * (1.13f + 0.5f * ray.x)
        val x = cx.x + cos(a) * r
        val y = cy.x - sin(a) * r
        for (k in 0 until 6) {
            val i = spawn()
            if (i < 0) return
            val b = Random.nextFloat() * TAU
            pKind[i] = P_DOT
            pX[i] = x
            pY[i] = y
            pVx[i] = cos(b) * 110f
            pVy[i] = sin(b) * 110f
            pG[i] = 0f
            pLife[i] = 0.45f
            pS[i] = 3.5f
            pCol[i] = cream
        }
    }

    private fun stepParticles(dt: Float) {
        var i = pCount - 1
        while (i >= 0) {
            pT[i] += dt
            if (pKind[i] == P_HOME) {
                val wait = pLife[i]
                if (pT[i] > wait) {
                    val dx = pTx[i] - pX[i]
                    val dy = pTy[i] - pY[i]
                    val d = max(1f, hypot(dx, dy))
                    val k = min(1f, (pT[i] - wait) * 3f)
                    pVx[i] += (dx / d * 1000f * k - pVx[i] * 4f) * dt * 3f
                    pVy[i] += (dy / d * 1000f * k - pVy[i] * 4f) * dt * 3f
                    if (d < 18f || pT[i] > 2.2f) {
                        if (pLast[i]) {
                            val done = sparksDone
                            sparksDone = null
                            done?.invoke()
                        }
                        kill(i)
                        i--
                        continue
                    }
                } else {
                    pVx[i] *= 1f - 3f * dt
                    pVy[i] *= 1f - 3f * dt
                }
            } else {
                pVy[i] += pG[i] * dt
                if (pKind[i] == P_CONF) {
                    pVx[i] *= 1f - 0.8f * dt
                    pVy[i] = min(pVy[i], 420f)
                    pRot[i] += pVr[i] * dt
                }
                if (pT[i] >= pLife[i] || pY[i] > hDp + 40f) {
                    kill(i)
                    i--
                    continue
                }
            }
            pX[i] += pVx[i] * dt
            pY[i] += pVy[i] * dt
            i--
        }
    }

    // ====================================================================================
    // Desenho
    // ====================================================================================

    /**
     * Desenha a cena inteira. [widthPx] e [heightPx] são o tamanho do canvas em pixels; o desenho
     * aplica a escala [density] e trabalha em dp.
     */
    fun draw(canvas: Canvas, widthPx: Float, heightPx: Float, density: Float, fontScale: Float) {
        val w = widthPx / density
        val h = heightPx / density
        wDp = w
        hDp = h
        textScale = fontScale.coerceIn(0.85f, 1.3f)
        if (!started) start()
        if (reduced && started) {
            // Sem animação o desenho se basta: alvo direto, sem depender do laço.
            aim()
            happy.t = if (happyProp) 1f else 0f
            for (i in body.indices) body[i].snap()
            for (i in 0 until rayCount) {
                rayLen[i].snap()
                rayLit[i].snap()
                rayWob[i].snap()
            }
            for (i in blobs.indices) {
                blobs[i].s.t = 1f
                blobs[i].s.snap()
            }
        }
        canvas.save()
        canvas.scale(density, density)
        if (paintBackground) canvas.drawColor(bg)
        if (wipeOn) {
            // A cor antiga cobre tudo e a nova abre em círculo a partir do toque.
            val e = 1f - (1f - min(1f, wipeT)).pow(3)
            canvas.drawColor(wipeFrom)
            fill.color = bg
            canvas.drawCircle(wipeX, wipeY, e * hypot(w, h) * 1.05f, fill)
        }
        if (started) {
            drawStig(canvas)
            if (mode == StigMode.MEAL) {
                for (i in blobs.indices) if (blobs[i] !== held) drawBlob(canvas, blobs[i])
                for (i in blobs.indices) if (blobs[i] !== held) drawBlobLabel(canvas, blobs[i])
                held?.let {
                    drawBlob(canvas, it)
                    drawBlobLabel(canvas, it)
                }
            }
            drawParticles(canvas)
        }
        canvas.restore()
    }

    private fun drawStig(c: Canvas) {
        val x = cx.x
        val y = cy.x
        val r = max(10f, rad.x)
        val base = yb.x
        val s = sq.x
        if (full.x > 0.02f && lab.x > 0.3f) {
            // Sol inteiro: leque de feixes creme girando devagar atrás de tudo.
            c.save()
            fill.color = cream
            fill.alpha = (255f * 0.3f * full.x.coerceIn(0f, 1f) * lab.x.coerceIn(0f, 1f)).toInt()
            c.translate(x, y)
            c.rotate(time * 0.05f * DEG)
            val far = max(hDp, wDp) * 1.2f
            path.rewind()
            path.moveTo(0f, 0f)
            path.lineTo(far, -far * 0.085f)
            path.lineTo(far, far * 0.085f)
            path.close()
            for (k in 0 until 14) {
                c.rotate(360f / 14f)
                c.drawPath(path, fill)
            }
            fill.alpha = 255
            c.restore()
        }
        fill.color = stig
        c.drawRect(-2f, base - 1f, wDp + 2f, hDp + 4f, fill)
        c.save()
        c.translate(x, base)
        c.scale(1f + s * 0.55f, 1f - s)
        c.translate(-x, -base)
        drawRays(c, x, y, r)
        drawArms(c, x, y, r)
        fill.color = stig
        path.rewind()
        path.moveTo(-80f, base + 3f)
        path.cubicTo(x - r * 1.85f, base + 3f, x - r, base, x - r, y)
        path.arcTo(x - r, y - r, x + r, y + r, 180f, 180f, false)
        path.cubicTo(x + r, base, x + r * 1.85f, base + 3f, wDp + 80f, base + 3f)
        path.close()
        c.drawPath(path, fill)
        val bd = band.x
        if (bd > 0.04f) {
            // Faixa da testa: duas tiras recortadas pelo círculo da cabeça. O recorte é feito
            // por interseção de caminhos (e não por clipPath) para não depender do recorte do canvas.
            val a = (255f * bd.coerceIn(0f, 1f)).toInt()
            val by = y - r * 0.9f
            clip.rewind()
            clip.addCircle(x, y, r + 0.5f, Path.Direction.CW)
            path.rewind()
            path.addRect(x - r, by, x + r, by + r * 0.24f, Path.Direction.CW)
            path.op(clip, Path.Op.INTERSECT)
            fill.color = cream
            fill.alpha = a
            c.drawPath(path, fill)
            path.rewind()
            path.addRect(x - r, by + r * 0.08f, x + r, by + r * 0.16f, Path.Direction.CW)
            path.op(clip, Path.Op.INTERSECT)
            fill.color = bandCol
            fill.alpha = a
            c.drawPath(path, fill)
            fill.alpha = 255
        }
        drawFace(c, x, y, r)
        c.restore()
    }

    private fun drawRays(c: Canvas, x: Float, y: Float, r: Float) {
        val sc = ray.x
        if (sc < 0.04f || rayCount == 0) return
        val r0 = r * 1.13f
        val len = r * 0.5f * sc
        // A largura de sempre enquanto cabe. Com muitas metas, cada uma afina até sobrar um vão
        // entre ela e a vizinha no pé do leque, onde elas ficam mais juntas.
        val pitch = r0 * fanStep * PI.toFloat() / 180f
        val w = min(r * 0.17f, pitch * 0.66f) * min(1f, 0.4f + sc * 0.7f)
        val sel = mode == StigMode.HOME && selected in 0 until rayCount
        for (i in 0 until rayCount) if (!(sel && i == selected)) drawRay(c, x, y, r0, len, w, i, if (sel) 0.38f else 1f, false)
        // A escolhida vai por último, por cima das vizinhas, mais gorda quando as outras são finas.
        if (sel) drawRay(c, x, y, r0, len, max(w, min(r * 0.17f, w * 1.7f)), selected, 1f, true)
        stroke.alpha = 255
        val la = if (showLabels) lab.x.coerceIn(0f, 1f) else 0f
        if (la > 0.05f) drawRayLabels(c, x, y, r0 + len + w / 2f, la, sel)
    }

    private fun drawRay(c: Canvas, x: Float, y: Float, r0: Float, len: Float, w: Float, i: Int, dim: Float, me: Boolean) {
        val track = if (trackInk != 0) trackInk else mix(bg, ink, 0.13f)
        val trackAlpha = (track ushr 24).toFloat()
        val muted = if (trackInk != 0) mix(prog, lineInk, 0.55f) else mix(bg, ink, 0.3f)
        val a = rayAngle(i) + rayWob[i].x * min(0.06f, fanStep * 0.008f) + if (reduced) 0f else sin(time * 1.1f + i * 0.7f) * min(0.012f, fanStep * 0.0015f)
        val co = cos(a)
        val si = -sin(a)
        val x0 = x + co * r0
        val y0 = y + si * r0
        val x1 = x + co * (r0 + len)
        val y1 = y + si * (r0 + len)
        val deg = atan2(y1 - y0, x1 - x0) * DEG
        if (!rayHasData[i]) {
            // Sem dado: só o contorno tracejado. Nunca uma meta vazia, que pareceria zero.
            stroke.color = lineInk
            stroke.alpha = (255f * dim).toInt()
            stroke.strokeWidth = (w * 0.22f).coerceIn(0.8f, 2f)
            stroke.pathEffect = if (w < 8f) dashFine else dash
            capsule(c, x0, y0, deg, len, w / 2f)
            stroke.pathEffect = null
        } else {
            stroke.color = track
            stroke.alpha = (trackAlpha * dim).toInt()
            stroke.strokeWidth = w
            c.drawLine(x0, y0, x1, y1, stroke)
            val p = rayLen[i].x.coerceIn(0f, 1.12f)
            val lit = rayLit[i].x.coerceIn(0f, 1f)
            if (p > 0.03f) {
                val pl = len * p
                // Aberta e fora da conta do "faltam" (meta só acompanhada): cor apagada, para não
                // parecer pendência. Fechando, fica amarela como as outras.
                val open = if (rayPending[i]) prog else muted
                stroke.color = mix(open, sun, lit)
                stroke.alpha = (255f * dim).toInt()
                stroke.strokeWidth = w * (1f + 0.14f * lit)
                c.drawLine(x0, y0, x + co * (r0 + pl), y + si * (r0 + pl), stroke)
            }
        }
        if (me) {
            stroke.color = ink
            stroke.alpha = 255
            stroke.strokeWidth = 2.5f
            // A folga do contorno encolhe com o leque cheio, para ele não cobrir as vizinhas.
            capsule(c, x0, y0, deg, len, w * 0.5f + (r0 * fanStep * PI.toFloat() / 180f * 0.45f).coerceIn(2.5f, 5f))
        }
    }

    /**
     * Os nomes em volta do leque. Não cabe um nome por meta quando elas são muitas, então, pela
     * ordem:
     *
     * 1. com uma meta escolhida, só o nome dela;
     * 2. se todos os nomes cabem sem encostar um no outro, todos (é o leque de poucas metas);
     * 3. se cabem os das metas que ainda faltam, só esses: é o que a pessoa quer ler no fim do dia
     *    (o nome que não cabe junto à ponta sobe uma ou duas linhas, com um fio até a haste);
     * 4. senão, o nome de cada família, com um traço em arco sobre as metas dela.
     *
     * [edge] é a distância do centro até a ponta das metas.
     */
    private fun drawRayLabels(c: Canvas, x: Float, y: Float, edge: Float, la: Float, sel: Boolean) {
        val lr = edge + 11f
        if (sel) {
            text900.textSize = 12.5f * textScale
            text900.color = ink
            text900.alpha = (255f * la).toInt()
            val a = rayAngle(selected) + rayWob[selected].x * min(0.06f, fanStep * 0.008f)
            val label = rayLabel[selected]
            val tw = text900.measureText(label) / 2f + 4f
            // O nome fica além do contorno da escolhida: quanto mais deitada a haste, mais longe,
            // porque o nome é largo e baixo.
            val tip = edge + 8f
            val out = tip + 6f + tw * abs(cos(a)) * 0.55f + 5f * abs(sin(a))
            val ideal = x + cos(a) * out
            val tx = if (tw * 2f >= wDp) wDp / 2f else ideal.coerceIn(tw, wDp - tw)
            var ty = y - sin(a) * out + 4f
            // Na ponta do leque não há tela para os lados: o nome sobe para cima da ponta da haste.
            if (abs(tx - ideal) > 0.5f) ty = min(ty, y - sin(a) * tip - 12f)
            c.drawText(label, tx, ty, text900)
            return
        }
        text700.textSize = 11f * textScale
        text700.color = ink
        var named = placeLabels(x, y, lr, onlyPending = false, rings = 1)
        if (!named) named = placeLabels(x, y, lr, onlyPending = true, rings = 3)
        if (named) {
            for (i in 0 until rayCount) {
                if (!labelOn[i]) continue
                val k = i * 4
                val tx = (labelBox[k] + labelBox[k + 2]) / 2f
                val a = rayDeg[i] * PI.toFloat() / 180f
                val tipX = x + cos(a) * (edge + 3f)
                val tipY = y - sin(a) * (edge + 3f)
                // Nome que subiu uma linha: um fio fino diz de qual haste ele é.
                if (labelRing[i] > 0) {
                    stroke.color = ink
                    stroke.alpha = (255f * la * 0.4f).toInt()
                    stroke.strokeWidth = 1.2f
                    c.drawLine(tipX, tipY, tx, labelBox[k + 3] + 1f, stroke)
                }
                text700.alpha = (255f * la * 0.78f).toInt()
                c.drawText(rayLabel[i], tx, labelBox[k + 3] - 3f * textScale, text700)
            }
            stroke.alpha = 255
            return
        }
        // Famílias: um arco fino sobre as metas de cada uma e o nome por fora.
        var first = 0
        while (first < rayCount) {
            var last = first
            while (last + 1 < rayCount && rayGroup[last + 1] == rayGroup[first]) last++
            val group = rayGroup[first]
            if (group.isNotEmpty()) {
                val from = rayDeg[first] + fanStep * 0.3f
                val to = rayDeg[last] - fanStep * 0.3f
                val ra = edge + 6f
                stroke.color = ink
                stroke.alpha = (255f * la * 0.3f).toInt()
                stroke.strokeWidth = 1.5f
                c.drawArc(x - ra, y - ra, x + ra, y + ra, -from, from - to, false, stroke)
                val mid = (rayDeg[first] + rayDeg[last]) / 2f * PI.toFloat() / 180f
                val tw = text700.measureText(group) / 2f + 4f
                val out = ra + 13f
                // Nas laterais o nome é empurrado para fora na horizontal; no alto, para cima.
                val tx = if (tw * 2f >= wDp) wDp / 2f else (x + cos(mid) * (out + tw * abs(cos(mid)) * 0.6f)).coerceIn(tw, wDp - tw)
                text700.alpha = (255f * la * 0.78f).toInt()
                c.drawText(group, tx, y - sin(mid) * out + 4f, text700)
            }
            first = last + 1
        }
        stroke.alpha = 255
    }

    /**
     * Tenta dar lugar aos nomes (de todas as metas, ou só das que faltam) sem um encostar no outro.
     * Com mais de um [rings], o nome que não cabe junto à ponta sobe uma linha. Devolve `false` se algum
     * nome ficou sem lugar, ou se não havia nome nenhum para pôr; as caixas ficam em [labelBox].
     */
    private fun placeLabels(x: Float, y: Float, lr: Float, onlyPending: Boolean, rings: Int): Boolean {
        var any = false
        val line = 13f * textScale
        for (i in 0 until rayCount) {
            labelOn[i] = false
            if (onlyPending && !rayPending[i]) continue
            val label = rayLabel[i]
            if (label.isEmpty()) continue
            val tw = text700.measureText(label) / 2f + 3f
            val a = rayDeg[i] * PI.toFloat() / 180f
            var placed = false
            for (ring in 0 until rings) {
                val out = lr + ring * line
                val tx = if (tw * 2f >= wDp) wDp / 2f else (x + cos(a) * out).coerceIn(tw, wDp - tw)
                val base = y - sin(a) * out + 4f
                val l = tx - tw
                val t = base - 10f * textScale
                val r = tx + tw
                val b = base + 3f * textScale
                var free = true
                for (j in 0 until i) {
                    if (!labelOn[j]) continue
                    val k = j * 4
                    if (l < labelBox[k + 2] && r > labelBox[k] && t < labelBox[k + 3] && b > labelBox[k + 1]) {
                        free = false
                        break
                    }
                }
                if (free) {
                    val k = i * 4
                    labelBox[k] = l
                    labelBox[k + 1] = t
                    labelBox[k + 2] = r
                    labelBox[k + 3] = b
                    labelOn[i] = true
                    labelRing[i] = ring
                    placed = true
                    break
                }
            }
            if (!placed) return false
            any = true
        }
        return any
    }

    /** Contorno de cápsula de (x0,y0) por [len] na direção [deg], com raio [g]. */
    private fun capsule(c: Canvas, x0: Float, y0: Float, deg: Float, len: Float, g: Float) {
        c.save()
        c.translate(x0, y0)
        c.rotate(deg)
        c.drawRoundRect(-g, -g, len + g, g, g, g, stroke)
        c.restore()
    }

    private fun drawArms(c: Canvas, x: Float, y: Float, r: Float) {
        val a = arm.x
        if (a < 0.04f) return
        val lf = lift.x
        val load = kg.x
        for (s in -1..1 step 2) {
            val sx = x + s * r * 0.88f
            val sy = y + r * 0.32f
            val hx = x + s * r * (1.14f - 0.08f * lf)
            val hy = lerp(y + r * 0.5f, y - r * (0.22f + 0.98f * lf), a)
            stroke.color = stig
            stroke.alpha = 255
            stroke.strokeWidth = r * 0.2f
            path.rewind()
            path.moveTo(sx, sy)
            path.quadTo(x + s * r * 1.34f, (sy + hy) / 2f + r * 0.16f, hx, hy)
            c.drawPath(path, stroke)
            // halter: barra, duas anilhas grandes e duas pequenas; cresce com a carga
            val bw = r * 0.6f
            val ph = r * (0.24f + load * 0.011f).coerceIn(0.26f, 0.7f)
            val pw = r * 0.13f
            val al = (255f * (a * 1.4f - 0.2f).coerceIn(0f, 1f)).toInt()
            stroke.color = ink
            stroke.alpha = al
            stroke.strokeWidth = r * 0.075f
            c.drawLine(hx - bw / 2f, hy, hx + bw / 2f, hy, stroke)
            stroke.alpha = 255
            fill.color = ink
            fill.alpha = al
            for (e in -1..1 step 2) {
                val px = hx + e * bw / 2f
                c.drawRoundRect(px - pw / 2f, hy - ph / 2f, px + pw / 2f, hy + ph / 2f, pw * 0.45f, pw * 0.45f, fill)
                val qx = hx + e * (bw / 2f + pw * 0.95f)
                c.drawRoundRect(qx - pw * 0.35f, hy - ph * 0.36f, qx + pw * 0.35f, hy + ph * 0.36f, pw * 0.3f, pw * 0.3f, fill)
            }
            fill.color = stig
            fill.alpha = 255
            c.drawCircle(hx, hy, r * 0.125f, fill)
        }
    }

    private fun drawFace(c: Canvas, x: Float, y: Float, r: Float) {
        val ex = r * 0.37f
        val ey = y - r * 0.34f
        val er = r * 0.25f
        val hp = happy.x.coerceIn(0f, 1f)
        val effort = lift.x > 0.25f && band.x > 0.5f
        for (s in -1..1 step 2) {
            val px = x + s * ex
            if (effort) {
                // esforço: olhos > <
                stroke.color = ink
                stroke.strokeWidth = r * 0.08f
                path.rewind()
                path.moveTo(px - s * er * 0.55f, ey - er * 0.5f)
                path.lineTo(px + s * er * 0.45f, ey)
                path.lineTo(px - s * er * 0.55f, ey + er * 0.5f)
                c.drawPath(path, stroke)
            } else if (hp > 0.6f) {
                stroke.color = ink
                stroke.strokeWidth = r * 0.08f
                val ar = er * 0.72f
                val ay = ey + er * 0.3f
                c.drawArc(px - ar, ay - ar, px + ar, ay + ar, 205.2f, 129.6f, false, stroke)
            } else {
                val op = 1f - blink
                val eh = max(1.6f, er * op)
                fill.color = cream
                c.drawOval(px - er, ey - eh, px + er, ey + eh, fill)
                if (op > 0.35f) {
                    val qx = px + lx.x * er * 0.44f
                    val qy = ey + ly.x * er * 0.44f
                    fill.color = ink
                    c.drawCircle(qx, qy, er * 0.52f, fill)
                    fill.color = cream
                    c.drawCircle(qx + er * 0.17f, qy - er * 0.19f, er * 0.14f, fill)
                }
            }
        }
        fill.color = cheek
        fill.alpha = 140
        for (s in -1..1 step 2) {
            val bx = x + s * r * 0.7f
            val by = y - r * 0.02f
            c.drawOval(bx - r * 0.13f, by - r * 0.085f, bx + r * 0.13f, by + r * 0.085f, fill)
        }
        fill.alpha = 255
        val o = open.x.coerceIn(0f, 1.25f)
        val my = y + r * 0.1f
        if (o < 0.1f) {
            stroke.color = ink
            stroke.strokeWidth = r * 0.08f
            val mw = r * (0.2f + 0.1f * hp)
            path.rewind()
            path.moveTo(x - mw, my)
            path.quadTo(x, my + r * (0.16f + 0.1f * hp), x + mw, my)
            c.drawPath(path, stroke)
        } else {
            val mw = r * (0.24f + 0.17f * min(o, 1f))
            val mh = r * 0.52f * o
            val y0 = my - r * 0.05f
            clip.rewind()
            clip.moveTo(x - mw, y0)
            clip.lineTo(x + mw, y0)
            clip.cubicTo(x + mw, y0 + mh * 0.95f, x + mw * 0.55f, y0 + mh, x, y0 + mh)
            clip.cubicTo(x - mw * 0.55f, y0 + mh, x - mw, y0 + mh * 0.95f, x - mw, y0)
            clip.close()
            fill.color = mouthCol
            c.drawPath(clip, fill)
            // língua e dentes só aparecem dentro da boca: interseção de caminhos
            val ty = y0 + mh * 1.08f
            path.rewind()
            path.addOval(x - mw * 0.66f, ty - mh * 0.44f, x + mw * 0.66f, ty + mh * 0.44f, Path.Direction.CW)
            path.op(clip, Path.Op.INTERSECT)
            fill.color = tongue
            c.drawPath(path, fill)
            val tw = mw * 0.34f
            val th = min(mh * 0.34f, r * 0.11f)
            path.rewind()
            path.addRoundRect(x - tw - 1.5f, y0 - 4f, x - 1.5f, y0 + th, 3f, 3f, Path.Direction.CW)
            path.addRoundRect(x + 1.5f, y0 - 4f, x + 1.5f + tw, y0 + th, 3f, 3f, Path.Direction.CW)
            path.op(clip, Path.Op.INTERSECT)
            fill.color = cream
            c.drawPath(path, fill)
        }
    }

    private fun drawBlob(c: Canvas, b: Blob) {
        if (b.st == Blob.GONE || !b.placed) return
        var s = b.s.x
        var x = b.x
        var y = b.y
        val eating = b.st == Blob.EAT
        if (eating) {
            val e = b.t * b.t
            val mx = cx.x
            val my = cy.x + rad.x * 0.3f
            x = lerp(b.x0, mx, e)
            y = lerp(b.y0, my, e) - sin(b.t * PI.toFloat()) * 26f
            s *= 1f - 0.8f * e
        }
        if (s < 0.03f) return
        val r = b.r
        val hd = b === held
        val k = s * if (hd) 1.1f else 1f
        c.save()
        c.translate(x, y)
        c.rotate(b.rot * DEG)
        c.scale(k, k)
        c.save()
        c.scale(r, r)
        fill.color = b.color
        c.drawPath(shapes[b.shape], fill)
        c.restore()
        val ex = r * 0.3f
        val ey = -r * 0.2f
        val e = r * 0.1f
        fill.color = ink
        stroke.color = ink
        stroke.strokeWidth = r * 0.075f
        val closed = b.st == Blob.ZZ || (!reduced && (time + b.bk) % b.bk < 0.12f)
        for (sd in -1..1 step 2) {
            if (closed) {
                val ar = e * 1.1f
                val ay = ey - e * 0.3f
                c.drawArc(sd * ex - ar, ay - ar, sd * ex + ar, ay + ar, 27f, 126f, false, stroke)
            } else {
                c.drawCircle(sd * ex, ey, if (hd || eating) e * 1.35f else e, fill)
            }
        }
        if (hd || eating) {
            val oy = ey + r * 0.3f
            c.drawOval(-r * 0.1f, oy - r * 0.13f, r * 0.1f, oy + r * 0.13f, fill)
        } else if (b.st == Blob.ZZ) {
            c.drawLine(-r * 0.08f, ey + r * 0.3f, r * 0.08f, ey + r * 0.3f, stroke)
        } else {
            val ar = r * 0.14f
            val ay = ey + r * 0.2f
            c.drawArc(-ar, ay - ar, ar, ay + ar, 27f, 126f, false, stroke)
        }
        text900.color = ink
        text900.textSize = max(10.5f, r * 0.32f)
        c.drawText(b.gramsText, 0f, r * 0.62f, text900)
        c.restore()
        if (!eating) {
            if (b.locked) {
                // cadeado: travado neste dia
                val lxp = x + r * 0.72f
                val lyp = y - r * 0.72f
                fill.color = ink
                c.drawCircle(lxp, lyp, 10f, fill)
                fill.color = cream
                c.drawRect(lxp - 4.5f, lyp - 1f, lxp + 4.5f, lyp + 5.5f, fill)
                stroke.color = cream
                stroke.strokeWidth = 1.8f
                c.drawArc(lxp - 3f, lyp - 4.5f, lxp + 3f, lyp + 1.5f, 180f, 180f, false, stroke)
            }
        }
    }

    /**
     * Nome do bichinho, desenhado depois de todos eles: assim nenhum bichinho cobre o nome do
     * vizinho. Vai sobre uma plaquinha clara e nunca sai pela lateral da tela.
     */
    private fun drawBlobLabel(c: Canvas, b: Blob) {
        if (b.st == Blob.GONE || b.st == Blob.EAT || !b.placed || b.label.isEmpty()) return
        val s = b.s.x
        if (s < 0.03f) return
        text700.textSize = 11.5f * textScale
        val half = text700.measureText(b.label) / 2f + 5f
        val x = if (wDp > half * 2f + 8f) b.x.coerceIn(half + 4f, wDp - half - 4f) else b.x
        val base = b.y + b.r * s + 13f
        val a = (255f * min(1f, s)).toInt().coerceIn(0, 255)
        fill.color = cream
        fill.alpha = a * 200 / 255
        c.drawRoundRect(x - half, base - 11.5f * textScale, x + half, base + 4.5f * textScale, 8f, 8f, fill)
        fill.alpha = 255
        text700.color = ink
        text700.alpha = a
        c.drawText(b.label, x, base, text700)
        text700.alpha = 255
    }

    private fun drawParticles(c: Canvas) {
        for (i in 0 until pCount) {
            val kind = pKind[i]
            var al = 1f
            if (kind != P_HOME) al = ((pLife[i] - pT[i]) / min(0.35f, pLife[i])).coerceIn(0f, 1f)
            val a = (255f * al).toInt()
            when (kind) {
                P_TXT -> {
                    text900.color = pCol[i]
                    text900.alpha = a
                    text900.textSize = pS[i]
                    pTxt[i]?.let { c.drawText(it, pX[i], pY[i], text900) }
                    text900.alpha = 255
                }
                P_CONF -> {
                    val s = pS[i]
                    fill.color = pCol[i]
                    fill.alpha = a
                    c.save()
                    c.translate(pX[i], pY[i])
                    c.rotate(pRot[i] * DEG)
                    c.scale(1f, cos(pT[i] * 7f + s))
                    when (pSh[i]) {
                        0 -> c.drawRect(-s / 2f, -s * 0.3f, s / 2f, s * 0.3f, fill)
                        1 -> c.drawCircle(0f, 0f, s * 0.42f, fill)
                        else -> {
                            path.rewind()
                            path.moveTo(0f, -s * 0.55f)
                            path.lineTo(s * 0.5f, s * 0.4f)
                            path.lineTo(-s * 0.5f, s * 0.4f)
                            path.close()
                            c.drawPath(path, fill)
                        }
                    }
                    c.restore()
                }
                else -> {
                    fill.color = pCol[i]
                    fill.alpha = a
                    c.drawCircle(pX[i], pY[i], pS[i] * if (kind == P_DOT) al else 1f, fill)
                }
            }
        }
        fill.alpha = 255
    }

    companion object {
        private const val MAX_P = 512
        private const val TRAIL = 5
        private const val TAU = (PI * 2).toFloat()
        private const val DEG = (180.0 / PI).toFloat()
        private const val P_DOT = 0
        private const val P_CONF = 1
        private const val P_TXT = 2
        private const val P_HOME = 3
        private const val P_DROP = 4

        /** Leque das metas: do ângulo [A1] (esquerda) ao [A0] (direita), em graus. */
        const val A0 = 24f
        const val A1 = 156f

        /** Folga a mais entre duas famílias de metas, em passos do leque. */
        private const val FAMILY_GAP = 0.9f

        /** Espaço que a meta escolhida pede de cada lado, em graus, e até quantas vizinhas se mexem. */
        private const val PICK_ROOM = 8.5f
        private const val PICK_REACH = 6

        /**
         * Ângulo de cada meta, em graus, da esquerda ([A1]) para a direita ([A0]): uma haste por
         * meta, sempre. Entre duas vizinhas de famílias diferentes ([groups]) fica uma folga, para
         * dar para achar uma meta no meio de muitas.
         */
        fun fanDegrees(groups: List<String>): FloatArray {
            val n = groups.size
            if (n <= 1) return FloatArray(n) { 90f }
            var gaps = 0
            for (i in 1 until n) if (groups[i] != groups[i - 1]) gaps++
            val step = (A1 - A0) / ((n - 1) + gaps * FAMILY_GAP)
            val out = FloatArray(n)
            var deg = A1
            for (i in 0 until n) {
                if (i > 0) deg -= step * if (groups[i] != groups[i - 1]) 1f + FAMILY_GAP else 1f
                out[i] = deg
            }
            return out
        }

        fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        /** Mistura duas cores ARGB opacas. */
        fun mix(a: Int, b: Int, t: Float): Int {
            val r = lerp((a shr 16 and 0xFF).toFloat(), (b shr 16 and 0xFF).toFloat(), t).toInt()
            val g = lerp((a shr 8 and 0xFF).toFloat(), (b shr 8 and 0xFF).toFloat(), t).toInt()
            val bl = lerp((a and 0xFF).toFloat(), (b and 0xFF).toFloat(), t).toInt()
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        }

        /**
         * Raio da cabeça do Stig, em dp, para um modo, a largura da cena e a altura da área livre.
         * É a mesma conta do protótipo; o centro da cabeça fica 0,35·R acima da borda do painel.
         */
        fun stigRadius(mode: StigMode, widthDp: Float, stageHeightDp: Float): Float {
            val r = when (mode) {
                StigMode.HOME -> min((widthDp / 2f - 38f) / 1.489f, (stageHeightDp - 24f) / 1.98f)
                StigMode.MEAL -> (stageHeightDp * 0.2f).coerceIn(56f, 92f)
                StigMode.GYM -> min(104f, min((stageHeightDp - 24f) / 1.85f, (widthDp / 2f - 14f) / 1.52f))
                StigMode.HIDDEN -> 100f
            }
            return max(44f, r)
        }

        private fun textPaint(context: Context, weight: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
            isSubpixelText = true
            try {
                typeface = context.resources.getFont(R.font.archivo)
                fontVariationSettings = "'wght' $weight, 'wdth' 100"
            } catch (_: Exception) {
                // Sem a fonte (pré-visualização sem recursos): cai na fonte do sistema em negrito.
                typeface = Typeface.DEFAULT_BOLD
            }
        }

        /** As cinco formas dos bichinhos, em raio 1: círculo, quadrado, triângulo, flor e pílula. */
        private fun unitShape(index: Int): Path = Path().apply {
            when (index) {
                0 -> addCircle(0f, 0f, 1f, Path.Direction.CW)
                1 -> addRoundRect(-0.92f, -0.92f, 0.92f, 0.92f, 0.46f, 0.46f, Path.Direction.CW)
                2 -> roundedPolygon(this, floatArrayOf(0f, -1.2f, 1.12f, 0.82f, -1.12f, 0.82f), 0.36f)
                3 -> {
                    for (k in 0 until 6) {
                        val a = k * TAU / 6f
                        addCircle(cos(a) * 0.62f, sin(a) * 0.62f, 0.42f, Path.Direction.CW)
                    }
                    addCircle(0f, 0f, 0.7f, Path.Direction.CW)
                }
                else -> addRoundRect(-1.06f, -0.8f, 1.06f, 0.8f, 0.8f, 0.8f, Path.Direction.CW)
            }
        }

        /** Polígono com cantos em arco de raio [radius] (o `arcTo` do canvas 2D). */
        private fun roundedPolygon(path: Path, pts: FloatArray, radius: Float) {
            val n = pts.size / 2
            for (i in 0 until n) {
                val px = pts[i * 2]
                val py = pts[i * 2 + 1]
                val ax = pts[((i + n - 1) % n) * 2]
                val ay = pts[((i + n - 1) % n) * 2 + 1]
                val bx = pts[((i + 1) % n) * 2]
                val by = pts[((i + 1) % n) * 2 + 1]
                var ux = ax - px
                var uy = ay - py
                var wx = bx - px
                var wy = by - py
                val ul = hypot(ux, uy)
                val wl = hypot(wx, wy)
                ux /= ul; uy /= ul; wx /= wl; wy /= wl
                val theta = kotlin.math.acos((ux * wx + uy * wy).coerceIn(-1f, 1f)) // ângulo interno
                val sweep = PI.toFloat() - theta
                val t = radius / tan(theta / 2f)
                val handle = 4f / 3f * tan(sweep / 4f) * radius
                val sx = px + ux * t
                val sy = py + uy * t
                val ex = px + wx * t
                val ey = py + wy * t
                if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                path.cubicTo(sx - ux * handle, sy - uy * handle, ex - wx * handle, ey - wy * handle, ex, ey)
            }
            path.close()
        }
    }
}
