package app.stigler.core.demo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A cara do Stig num quadro. [effort]: olhos apertados, dentes e gotas de suor; [blink]: olhos
 * fechados; [hairLag] e [hairStretch]: quanto o cabelo ficou para trás e esticou (ver
 * [DemoPlayer]); [glow]: pulso da luz do músculo, de 0 a 1; [time]: relógio que balança as gotas.
 */
data class DemoLook(
    val effort: Boolean = false,
    val blink: Boolean = false,
    val hairLag: Float = 0f,
    val hairStretch: Float = 0f,
    val glow: Float = 1f,
    val time: Float = 0f,
)

/** Desenha o Stig e os aparelhos. Porte do desenho do motor de referência (canvas 2D). */
object DemoRenderer {

    // Cores do motor de referência (`COR`), em ARGB.
    private const val INK = 0xFF3B1F2B.toInt()
    private const val CREAM = 0xFFFFF4E4.toInt()
    private const val STIG = 0xFFEB5B30.toInt()
    private const val FAR = 0xFFC6451F.toInt()
    private const val BORDER = 0xFF96300F.toInt()
    private const val BELLY = 0xFFF6906A.toInt()
    private const val SUN = 0xFFFFD86B.toInt()
    private const val SUN_BORDER = 0xFFE2A93C.toInt()
    private const val MOUTH = 0xFF6E1C32.toInt()
    private const val CHEEK = 0xFFFF9A76.toInt()
    private const val PAD = 0xFF7B4B69.toInt()
    private const val PAD_LIGHT = 0xFF9A6A8A.toInt()
    private const val LILAC = 0xFFB9A2F2.toInt()
    private const val SHOE = 0xFFFFF4E4.toInt()
    private const val SHOE_FAR = 0xFFE9D8C3.toInt()
    private const val IRON = 0xFF3B1F2B.toInt()
    private const val IRON_FAR = 0xFF5C3A4C.toInt()

    /** Sombra no chão e o próprio chão: tinta a 13%. */
    private val SHADE = fade(INK, .13f)

    private const val OW = DemoDims.OUTLINE
    private const val FLOOR = DemoDims.FLOOR
    private const val R = DemoDims.HEAD_RADIUS
    private const val RAD = DemoDims.RAD
    private const val HALF_PI = (PI / 2).toFloat()

    // Raios de perna (quadril, joelho, tornozelo) e de braço (ombro, cotovelo, pulso).
    private const val LEG0 = 19f
    private const val LEG1 = 14.5f
    private const val LEG2 = 10.5f
    private const val ARM0 = 14f
    private const val ARM1 = 11.5f
    private const val ARM2 = 9f

    /**
     * Desenha o exercício ocupando [width] x [height], com o chão embaixo (mesma conta de
     * `limites` + `desenha` do motor de referência). [margin] é a folga em volta, na unidade do
     * quadro; [maxScale] limita o tamanho do boneco em quadros muito grandes. O chão só é pintado
     * dentro do quadro; o boneco não é recortado.
     */
    fun draw(
        canvas: DemoCanvas,
        width: Float,
        height: Float,
        ex: DemoExercise,
        pose: DemoPose,
        look: DemoLook,
        floor: Boolean = true,
        margin: Float = 6f,
        maxScale: Float = 9f,
    ) {
        val b = ex.bounds
        val s = min(min((width - margin * 2) / b.width, (height - margin * 2) / b.height), maxScale)
        if (!(s > 0f)) return
        val tx = (width - b.width * s) / 2 - b.left * s
        val ty = height - margin - b.bottom * s
        canvas.save()
        canvas.translate(tx, ty)
        canvas.scale(s, s)
        if (floor) {
            // No canvas da web é uma faixa enorme que o próprio quadro corta. Aqui já sai cortada.
            val left = max(-2000f, -tx / s)
            val right = min(2340f, (width - tx) / s)
            val bottom = min(FLOOR + 900, (height - ty) / s)
            if (right > left && bottom > FLOOR) fillRect(canvas, left, FLOOR, right - left, bottom - FLOOR, SHADE)
        }
        val light = .62f + .38f * look.glow
        val j = DemoSkeleton.of(ex, pose)
        if (ex.view == DemoView.FRONT) drawFront(canvas, ex, j, look, light) else drawSide(canvas, ex, pose, j, look, light)
        canvas.restore()
    }

    /** Centro da cabeça no espaço do boneco, para o cabelo com atraso. */
    fun headCenter(ex: DemoExercise, pose: DemoPose): Vec = DemoSkeleton.of(ex, pose).head

    /** Largura dividida pela altura da caixa que contém o exercício inteiro. */
    fun aspect(ex: DemoExercise): Float = ex.bounds.width / ex.bounds.height

    /** Cor de fundo do grupo do exercício, em ARGB. */
    fun background(ex: DemoExercise): Int = DemoLibrary.backgrounds[ex.group] ?: CREAM

    // ---------- formas ----------

    private fun fillRect(c: DemoCanvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        c.beginPath()
        c.rect(x, y, w, h)
        c.fill(color)
    }

    private fun fillRound(c: DemoCanvas, x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
        c.beginPath()
        c.roundRect(x, y, w, h, r)
        c.fill(color)
    }

    private fun fillCircle(c: DemoCanvas, x: Float, y: Float, r: Float, color: Int) {
        c.beginPath()
        c.circle(x, y, r)
        c.fill(color)
    }

    private fun fillEllipse(c: DemoCanvas, x: Float, y: Float, rx: Float, ry: Float, rotation: Float, color: Int) {
        c.beginPath()
        c.ellipse(x, y, rx, ry, rotation)
        c.fill(color)
    }

    private fun line(c: DemoCanvas, a: Vec, b: Vec, width: Float, color: Int, roundCap: Boolean = true) =
        line(c, a.x, a.y, b.x, b.y, width, color, roundCap)

    private fun line(
        c: DemoCanvas, x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int, roundCap: Boolean = true,
    ) {
        c.beginPath()
        c.moveTo(x0, y0)
        c.lineTo(x1, y1)
        c.stroke(color, width, roundCap)
    }

    /** Mancha de luz: elipse com gradiente radial, girada de [rotation]. */
    private fun glow(c: DemoCanvas, x: Float, y: Float, rx: Float, ry: Float, rotation: Float, alpha: Float) {
        c.save()
        c.translate(x, y)
        c.rotate(rotation)
        c.scale(rx, ry)
        c.fillGlow(alpha)
        c.restore()
    }

    /** Luz nas partes do tronco: a elipse cresce 25%, como no motor de referência. */
    private fun glowEllipse(c: DemoCanvas, p: Vec, rx: Float, ry: Float, rotation: Float, alpha: Float) =
        glow(c, p.x, p.y, rx * 1.25f, ry * 1.25f, rotation, alpha)

    /** Acende um pedaço de um segmento: [side] 0 = inteiro, 1 = frente, -1 = trás. */
    private fun lightUp(c: DemoCanvas, a: Vec, ra: Float, b: Vec, rb: Float, side: Int, alpha: Float) {
        val t = (b - a).unit()
        val d = (b - a).length
        val r = (ra + rb) / 2
        val mx = lerp(a.x, b.x, .46f) + t.y * side * r * .42f
        val my = lerp(a.y, b.y, .46f) - t.x * side * r * .42f
        c.save()
        c.beginPath()
        c.capsule(a, ra, b, rb)
        c.clip()
        glow(c, mx, my, d * .66f + r * .5f, r * (if (side != 0) 1.05f else 1.25f), atan2(t.y, t.x), alpha)
        c.restore()
    }

    /** Dois segmentos com um contorno só em volta da união. */
    private fun limb(c: DemoCanvas, a: Vec, j: Vec, b: Vec, r0: Float, r1: Float, r2: Float, color: Int) {
        c.beginPath()
        c.capsule(a, r0, j, r1)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.capsule(j, r1, b, r2)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.capsule(a, r0, j, r1)
        c.fill(color)
        c.beginPath()
        c.capsule(j, r1, b, r2)
        c.fill(color)
    }

    private fun hand(c: DemoCanvas, p: Vec, far: Boolean) {
        c.beginPath()
        c.circle(p.x, p.y, 10f)
        c.stroke(BORDER, OW * 2)
        c.fill(if (far) FAR else STIG)
    }

    private fun dumbbell(c: DemoCanvas, p: Vec, angle: Float, type: DemoDumbbellType, far: Boolean) {
        val iron = if (far) IRON_FAR else IRON
        c.save()
        c.translate(p.x, p.y)
        if (type == DemoDumbbellType.ROUND) {
            fillCircle(c, 0f, 0f, 15.5f, iron)
            fillCircle(c, 0f, 0f, 10f, PAD)
            fillCircle(c, 0f, 0f, 3.6f, iron)
        } else {
            c.rotate(angle)
            fillRound(c, -16f, -3.6f, 32f, 7.2f, 3f, iron)
            // Um lado e o seu espelho.
            fillRound(c, 12f, -15.5f, 9.5f, 31f, 4f, iron)
            fillRound(c, 21f, -10.5f, 6f, 21f, 3f, iron)
            fillRound(c, 14.2f, -11.5f, 2.2f, 9f, 1.1f, PAD_LIGHT)
            fillRound(c, -21.5f, -15.5f, 9.5f, 31f, 4f, iron)
            fillRound(c, -27f, -10.5f, 6f, 21f, 3f, iron)
            fillRound(c, -16.4f, -11.5f, 2.2f, 9f, 1.1f, PAD_LIGHT)
        }
        c.restore()
    }

    private fun dumbbellAngle(type: DemoDumbbellType, elbow: Vec, hand: Vec): Float = when (type) {
        DemoDumbbellType.VERTICAL -> HALF_PI
        DemoDumbbellType.ACROSS_FOREARM -> atan2(hand.y - elbow.y, hand.x - elbow.x) + HALF_PI
        else -> 0f
    }

    private fun shoePath(c: DemoCanvas) {
        c.moveTo(-10f, 13f)
        c.lineTo(-10f, -2f)
        c.cubicTo(-10f, -8f, -5f, -9.5f, 0f, -8.5f)
        c.lineTo(4f, -6.5f)
        c.cubicTo(8f, -1f, 15f, 1.5f, 20.5f, 3.5f)
        c.cubicTo(26f, 5.5f, 27.5f, 9.5f, 26.5f, 13f)
        c.closePath()
    }

    /** Tênis de lado; [angle] em graus. */
    private fun shoe(c: DemoCanvas, p: Vec, angle: Float, far: Boolean) {
        c.save()
        c.translate(p.x, p.y)
        c.rotate(angle * RAD)
        c.translate(0f, 13f)
        c.scale(1.2f, 1.2f)
        c.translate(0f, -13f)
        c.beginPath()
        shoePath(c)
        c.stroke(INK, 3.4f)
        c.fill(if (far) SHOE_FAR else SHOE)
        c.save()
        c.clip()
        fillRect(c, -12f, 9.6f, 42f, 6f, INK)
        fillRect(c, 2f, -9f, 3.4f, 12f, STIG)
        c.restore()
        c.restore()
    }

    /** Tênis de frente; [s] é 1 no pé direito do desenho e -1 no esquerdo. */
    private fun shoeFront(c: DemoCanvas, p: Vec, s: Int) {
        c.beginPath()
        c.roundRect(p.x - 14 + s * 3, p.y - 6, 28f, 20f, 10f, 10f, 6f, 6f)
        c.stroke(INK, 3.4f)
        c.fill(SHOE)
        c.save()
        c.clip()
        fillRect(c, p.x - 18, p.y + 10, 38f, 6f, INK)
        fillRect(c, p.x + s * 3 - 1.7f, p.y - 4, 3.4f, 10f, STIG)
        c.restore()
    }

    // ---------- cabeça ----------

    private fun head(c: DemoCanvas, center: Vec, rotation: Float, front: Boolean, look: DemoLook) {
        val e = if (front) 0f else 9.5f
        c.save()
        c.translate(center.x, center.y)
        c.rotate(rotation * RAD)
        // Cabelo: raios de sol que chegam atrasados.
        val turn = if (front) 0f else -12f
        val stretch = 1 + look.hairStretch * .012f
        for (i in 0 until 7) {
            val weight = .55f + .11f * (if (front) abs(i - 3) else i)
            val a = (-75 + i * 25 + turn + look.hairLag * weight) * RAD
            val s = sin(a)
            val k = -cos(a)
            c.beginPath()
            c.capsule(s * (R - 8), k * (R - 8), 8f, s * (R + 17 * stretch), k * (R + 17 * stretch), 4.6f)
            c.stroke(SUN_BORDER, 3f)
            c.fill(SUN)
        }
        c.beginPath()
        c.circle(0f, 0f, R)
        c.stroke(BORDER, OW * 2)
        c.fill(STIG)
        // Faixa e bochechas, só por dentro do rosto.
        c.save()
        c.clip()
        fillRect(c, -R, -R * .74f, R * 2, R * .27f, CREAM)
        fillRect(c, -R, -R * .65f, R * 2, R * .09f, LILAC)
        fillEllipse(c, e - 24, 10f, 6.2f, 4f, 0f, fade(CHEEK, .75f))
        fillEllipse(c, e + 24, 10f, 6.2f, 4f, 0f, fade(CHEEK, .75f))
        c.restore()
        if (look.effort) {
            val bob = sin(look.time * 7) * 1.5f
            sweat(c, -R - 7, -10 + bob, 1f)
            sweat(c, -R - 15, 4 + bob * .78f, .78f)
        }
        // Olhos.
        val ey = -1.5f
        for (i in 0..1) {
            val s = if (i == 1) 1 else -1
            val x = e + s * 13
            val r = if (i == 1 && !front) 8.5f else 9.8f
            when {
                look.effort -> {
                    c.beginPath()
                    c.moveTo(x - s * r * .55f, ey - r * .52f)
                    c.lineTo(x + s * r * .4f, ey)
                    c.lineTo(x - s * r * .55f, ey + r * .52f)
                    c.stroke(INK, 2.8f)
                }
                look.blink -> line(c, x - r * .7f, ey, x + r * .7f, ey, 2.6f, INK)
                else -> {
                    fillEllipse(c, x, ey, r * (if (i == 1 && !front) .86f else 1f), r, 0f, CREAM)
                    val px = x + (if (front) 0f else 2.1f)
                    fillCircle(c, px, ey, r * .54f, INK)
                    fillCircle(c, px + 1.4f, ey - 1.6f, 1.25f, CREAM)
                }
            }
        }
        // Boca.
        if (look.effort) {
            c.beginPath()
            c.roundRect(e - 9.5f, 12.5f, 19f, 9.5f, 4f)
            c.stroke(INK, 2.6f)
            c.fill(CREAM)
            c.beginPath()
            c.moveTo(e, 13f)
            c.lineTo(e, 21.5f)
            c.moveTo(e - 4.8f, 13f)
            c.lineTo(e - 4.8f, 21.5f)
            c.moveTo(e + 4.8f, 13f)
            c.lineTo(e + 4.8f, 21.5f)
            c.stroke(INK, 1.5f)
        } else {
            c.beginPath()
            c.moveTo(e - 7, 14f)
            c.quadTo(e - 7, 14f, e, 21.5f, e + 7, 14f)
            c.stroke(INK, 2.8f)
        }
        c.restore()
    }

    /** Gota de suor. */
    private fun sweat(c: DemoCanvas, x: Float, y: Float, size: Float) {
        c.save()
        c.translate(x, y)
        c.scale(size, size)
        c.beginPath()
        c.moveTo(0f, -7f)
        c.cubicTo(5f, -1f, 5f, 5f, 0f, 5f)
        c.cubicTo(-5f, 5f, -5f, -1f, 0f, -7f)
        c.closePath()
        c.fill(CREAM)
        c.restore()
    }

    // ---------- aparelhos ----------

    private fun bench(c: DemoCanvas, x0: Float, x1: Float, y: Float) {
        fillRound(c, x0 + 12, y + 8, 7f, FLOOR - y - 8, 2f, IRON)
        fillRound(c, x1 - 19, y + 8, 7f, FLOOR - y - 8, 2f, IRON)
        fillRound(c, x0 + 4, FLOOR - 5, 23f, 5f, 2.5f, IRON)
        fillRound(c, x1 - 27, FLOOR - 5, 23f, 5f, 2.5f, IRON)
        fillRound(c, x0, y, x1 - x0, 15f, 7.5f, PAD)
        fillRound(c, x0 + 7, y + 3, x1 - x0 - 14, 3.2f, 1.6f, PAD_LIGHT)
    }

    private fun cushion(c: DemoCanvas, ax: Float, ay: Float, bx: Float, by: Float, thickness: Float) {
        val d = hypot(bx - ax, by - ay)
        c.save()
        c.translate(ax, ay)
        c.rotate(if (d == 0f) 0f else atan2(by - ay, bx - ax))
        fillRound(c, 0f, -thickness / 2, d, thickness, thickness / 2, PAD)
        fillRound(c, 7f, -thickness / 2 + 3, d - 14, 3.2f, 1.6f, PAD_LIGHT)
        c.restore()
    }

    private fun column(c: DemoCanvas, x: Float, y: Float) {
        fillRound(c, x - 4, y - 6, 8f, FLOOR - y + 6, 3f, IRON)
        fillRound(c, x - 17, FLOOR - 6, 34f, 6f, 3f, IRON)
        fillCircle(c, x, y, 8f, PAD)
        fillCircle(c, x, y, 3f, IRON)
    }

    /** Desenha os aparelhos da camada pedida: os da frente ([front]) ou todos os outros. */
    private fun props(c: DemoCanvas, ex: DemoExercise, j: DemoSkeleton, front: Boolean) {
        for (prop in ex.props) {
            if (prop.drawnInFront != front) continue
            val v = prop.numbers
            when (prop.kind) {
                DemoPropKind.BENCH -> bench(c, v[0], v[1], v[2])
                DemoPropKind.BOX -> {
                    fillRound(c, v[0], v[2], v[1] - v[0], FLOOR - v[2], 6f, PAD)
                    fillRound(c, v[0] + 6, v[2] + 4, v[1] - v[0] - 12, 3.2f, 1.6f, PAD_LIGHT)
                }
                DemoPropKind.BACKREST -> {
                    val mx = lerp(v[0], v[2], .62f)
                    val my = lerp(v[1], v[3], .62f)
                    val foot = mx + prop.n(4)
                    line(c, mx, my, foot, FLOOR - 2, 7f, IRON)
                    fillRound(c, foot - 13, FLOOR - 5, 26f, 5f, 2.5f, IRON)
                    cushion(c, v[0], v[1], v[2], v[3], 15f)
                }
                DemoPropKind.SUPPORT -> {
                    line(c, v[0], v[1], v[2], v[3], 7f, IRON)
                    cushion(c, v[4], v[5], v[6], v[7], 13f)
                }
                DemoPropKind.PULLEY -> {
                    column(c, v[0], v[1])
                    val h = j.at(prop.anchor!!)
                    line(c, v[0], v[1], h.x, h.y, 1.8f, IRON)
                    if (prop.bar) line(c, h.x - 9, h.y, h.x + 9, h.y, 5f, IRON)
                }
                DemoPropKind.PLATFORM -> {
                    val h = j.at(prop.anchor!!)
                    val angle = v[0] * RAD
                    val t = Vec(cos(angle), sin(angle))
                    val distance = prop.n(1).let { if (it == 0f) 16f else it }
                    val pc = h + t * distance
                    line(c, pc + t * 6f, pc + t * -120f, 6f, IRON)
                    c.save()
                    c.translate(pc.x, pc.y)
                    c.rotate(angle)
                    fillRound(c, -2f, -34f, 11f, 68f, 4f, PAD)
                    fillRound(c, 7f, -22f, 26f, 8f, 3f, IRON)
                    c.restore()
                }
                DemoPropKind.ROLLER -> {
                    val h = j.at(prop.anchor!!)
                    val dir = (h - j.knee).unit()
                    val px = h.x - dir.y * v[2]
                    val py = h.y + dir.x * v[2]
                    line(c, v[0], v[1], px, py, 6f, IRON)
                    fillCircle(c, px, py, 10f, PAD)
                    fillCircle(c, px - 2, py - 3, 3f, PAD_LIGHT)
                }
                DemoPropKind.LEVER -> {
                    val h = j.at(prop.anchor!!)
                    line(c, v[0], v[1], h.x, h.y, 6f, IRON)
                    fillCircle(c, v[0], v[1], 7f, PAD)
                }
                DemoPropKind.HAND_BAR -> {
                    val a = j.hand2
                    val b = j.hand
                    val t = (b - a).unit()
                    line(c, a - t * v[0], b + t * v[0], 5.5f, IRON)
                    if (v.size > 1) {
                        val mx = lerp(a.x, b.x, .5f)
                        line(c, mx, lerp(a.y, b.y, .5f), mx, v[1], 1.8f, IRON)
                    }
                }
                DemoPropKind.PULL_UP_BAR -> {
                    line(c, v[0], v[2], v[1], v[2], 6f, IRON)
                    line(c, v[0] + 8, v[2], v[0] + 8, v[2] - 70, 6f, IRON, roundCap = false)
                    line(c, v[1] - 8, v[2], v[1] - 8, v[2] - 70, 6f, IRON, roundCap = false)
                }
                DemoPropKind.BAND -> {
                    val bx = lerp(j.ankle2.x, j.ankle.x, .5f)
                    val by = lerp(j.ankle2.y, j.ankle.y, .5f)
                    val spread = prop.n(2).let { if (it == 0f) 7f else it }
                    c.beginPath()
                    c.moveTo(v[0] - spread, v[1])
                    c.lineTo(bx - 11, by + 15)
                    c.lineTo(bx + 11, by + 15)
                    c.lineTo(v[0] + spread, v[1])
                    // Duas passadas no mesmo caminho: contorno escuro e a faixa creme por cima.
                    c.stroke(INK, 8.6f)
                    c.stroke(CREAM, 4.4f)
                }
                DemoPropKind.RAILS -> for (side in 0..1) {
                    val s = if (side == 0) -1 else 1
                    val x = v[0] + s * v[1]
                    fillRound(c, x - 3.5f, v[2], 7f, FLOOR - v[2], 3f, IRON)
                    val h = if (s > 0) j.hand else j.hand2
                    line(c, x, h.y, h.x, h.y, 6f, IRON)
                    fillRound(c, x - 8, h.y - 9, 16f, 18f, 4f, PAD)
                }
                DemoPropKind.SEAT -> {
                    val half = DemoSkeleton.seatHalfWidth(prop)
                    fillRound(c, v[0] - half, v[1], half * 2, 14f, 7f, PAD)
                    fillRound(c, v[0] - 4, v[1] + 12, 8f, FLOOR - v[1] - 12, 3f, IRON)
                    fillRound(c, v[0] - 20, FLOOR - 5, 40f, 5f, 2.5f, IRON)
                    val backTop = prop.n(3)
                    if (backTop != 0f) fillRound(c, v[0] - 22, backTop, 44f, v[1] - backTop + 4, 10f, PAD)
                }
            }
        }
    }

    // ---------- boneco de lado ----------

    private fun sideArm(c: DemoCanvas, ex: DemoExercise, j: DemoSkeleton, light: Float, far: Boolean) {
        val o = if (far) j.armRoot2 else j.armRoot
        val e = if (far) j.elbow2 else j.elbow
        val h = if (far) j.hand2 else j.hand
        limb(c, o, e, h, ARM0, ARM1, ARM2, if (far) FAR else STIG)
        if (!far) {
            if (ex.lights(DemoMuscle.BICEPS)) {
                lightUp(c, o, ARM0, e, ARM1, 1, light)
            } else if (ex.lights(DemoMuscle.TRICEPS)) {
                lightUp(c, o, ARM0, e, ARM1, -1, light)
            }
            if (ex.lights(DemoMuscle.SHOULDER)) lightUp(c, o, ARM0, o + (e - o).unit() * 14f, ARM0, 0, light)
        }
        // De lado, o halter de `m` aparece nas duas mãos (o de `m2` não é desenhado), a não ser
        // que o exercício use um halter só: aí a mão de lá fica vazia.
        if (!(far && ex.singleDumbbell)) {
            for (d in ex.dumbbells) {
                if (!d.otherHand) dumbbell(c, h, dumbbellAngle(d.type, e, h), d.type, far)
            }
        }
        hand(c, h, far)
    }

    private fun sideLeg(c: DemoCanvas, ex: DemoExercise, pose: DemoPose, j: DemoSkeleton, light: Float, far: Boolean) {
        val a = if (far) j.legRoot2 else j.legRoot
        val k = if (far) j.knee2 else j.knee
        val b = if (far) j.ankle2 else j.ankle
        limb(c, a, k, b, LEG0, LEG1, LEG2, if (far) FAR else STIG)
        if (!far) {
            if (ex.lights(DemoMuscle.THIGH)) {
                lightUp(c, a, LEG0, k, LEG1, 0, light)
            } else if (ex.lights(DemoMuscle.HAMSTRING)) {
                lightUp(c, a, LEG0, k, LEG1, -1, light)
            }
            if (ex.lights(DemoMuscle.CALF)) lightUp(c, k, LEG1, b, LEG2, 0, light)
        }
        shoe(c, b, if (far) pose.foot2 else pose.foot, far)
    }

    private fun drawSide(c: DemoCanvas, ex: DemoExercise, pose: DemoPose, j: DemoSkeleton, look: DemoLook, light: Float) {
        val q = j.hip
        val u = j.up
        val f = j.front
        props(c, ex, j, front = false)
        // Sombra.
        val x0 = min(min(min(j.ankle.x, j.ankle2.x), min(q.x, j.shoulder.x)), j.head.x) - 16
        val x1 = max(max(max(j.ankle.x, j.ankle2.x), max(q.x, j.shoulder.x)), j.head.x) + 22
        fillEllipse(c, (x0 + x1) / 2, FLOOR + 3, (x1 - x0) / 2, 5f, 0f, SHADE)

        sideArm(c, ex, j, light, far = true)
        sideLeg(c, ex, pose, j, light, far = true)
        if (ex.armBehind) sideArm(c, ex, j, light, far = false)
        sideLeg(c, ex, pose, j, light, far = false)

        // Tronco: quadril, peito, barriga e bumbum num contorno só.
        val chest = q + u * 58f
        val belly = q + u * 27f + f * 8f
        val bottom = q + u * 2f - f * 6f
        c.beginPath()
        c.capsule(q, 23f, chest, 27f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.circle(belly.x, belly.y, 26.5f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.circle(bottom.x, bottom.y, 22.5f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.capsule(q, 23f, chest, 27f)
        c.circle(belly.x, belly.y, 26.5f)
        c.circle(bottom.x, bottom.y, 22.5f)
        c.fill(STIG)
        c.save()
        c.clip()
        val ru = atan2(u.y, u.x)
        val tummy = q + u * 30f + f * 20f
        fillEllipse(c, tummy.x, tummy.y, 25f, 13f, ru, BELLY)
        if (ex.lights(DemoMuscle.CHEST)) glowEllipse(c, q + u * 58f + f * 17f, 20f, 17f, ru, light)
        if (ex.lights(DemoMuscle.ABS)) glowEllipse(c, q + u * 28f + f * 19f, 27f, 17f, ru, light)
        if (ex.lights(DemoMuscle.BACK)) glowEllipse(c, q + u * 48f - f * 17f, 30f, 17f, ru, light)
        if (ex.lights(DemoMuscle.GLUTE)) glowEllipse(c, q + u * -2f - f * 12f, 21f, 21f, 0f, light)
        c.restore()

        head(c, j.head, j.headRotation, front = false, look = look)
        if (!ex.armBehind) sideArm(c, ex, j, light, far = false)
        props(c, ex, j, front = true)
    }

    // ---------- boneco de frente ----------

    private fun drawFront(c: DemoCanvas, ex: DemoExercise, j: DemoSkeleton, look: DemoLook, light: Float) {
        val q = j.hip
        val o = j.shoulder
        val cx = q.x
        props(c, ex, j, front = false)
        fillEllipse(c, cx, FLOOR + 3, abs(j.ankle.x - cx) + 26, 5f, 0f, SHADE)
        for (side in 0..1) {
            val s = if (side == 0) 1 else -1
            val a = if (s > 0) j.legRoot else j.legRoot2
            val k = if (s > 0) j.knee else j.knee2
            val b = if (s > 0) j.ankle else j.ankle2
            limb(c, a, k, b, LEG0, LEG1, LEG2, STIG)
            if (ex.lights(DemoMuscle.THIGH)) lightUp(c, a, LEG0, k, LEG1, 0, light)
            if (ex.lights(DemoMuscle.CALF)) lightUp(c, k, LEG1, b, LEG2, 0, light)
            shoeFront(c, b, s)
        }
        // Tronco.
        val top = o.y + 20
        val low = q.y - 6
        val mid = (o.y + q.y) / 2
        c.beginPath()
        c.capsule(o.x - 14, top, 25f, cx - 11, low, 25f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.capsule(o.x + 14, top, 25f, cx + 11, low, 25f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.capsule(o.x - 14, top, 25f, o.x + 14, top, 25f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.capsule(cx - 11, low, 25f, cx + 11, low, 25f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.circle(cx, mid + 12, 38f)
        c.stroke(BORDER, OW * 2)
        c.beginPath()
        c.capsule(o.x - 14, top, 25f, cx - 11, low, 25f)
        c.capsule(o.x + 14, top, 25f, cx + 11, low, 25f)
        c.capsule(o.x - 14, top, 25f, o.x + 14, top, 25f)
        c.capsule(cx - 11, low, 25f, cx + 11, low, 25f)
        c.circle(cx, mid + 12, 38f)
        c.fill(STIG)
        c.save()
        c.clip()
        fillEllipse(c, cx, mid + 15, 23f, 26f, 0f, BELLY)
        if (ex.lights(DemoMuscle.CHEST)) {
            glowEllipse(c, Vec(cx - 17, o.y + 24), 16f, 14f, 0f, light)
            glowEllipse(c, Vec(cx + 17, o.y + 24), 16f, 14f, 0f, light)
        }
        if (ex.lights(DemoMuscle.ABS)) glowEllipse(c, Vec(cx, mid + 15), 21f, 27f, 0f, light)
        if (ex.lights(DemoMuscle.LATS)) {
            glowEllipse(c, Vec(cx - 31, o.y + 38), 15f, 28f, .2f, light)
            glowEllipse(c, Vec(cx + 31, o.y + 38), 15f, 28f, -.2f, light)
        }
        c.restore()

        head(c, j.head, 0f, front = true, look = look)
        val armLit = ex.lights(DemoMuscle.BICEPS) || ex.lights(DemoMuscle.TRICEPS)
        for (side in 0..1) {
            val s = if (side == 0) 1 else -1
            val root = if (s > 0) j.armRoot else j.armRoot2
            val e = if (s > 0) j.elbow else j.elbow2
            val h = if (s > 0) j.hand else j.hand2
            limb(c, root, e, h, ARM0, ARM1, ARM2, STIG)
            if (armLit) lightUp(c, root, ARM0, e, ARM1, 0, light)
            if (ex.lights(DemoMuscle.SHOULDER)) lightUp(c, root, ARM0, root + (e - root).unit() * 14f, ARM0, 0, light)
        }
        for (side in 0..1) {
            val s = if (side == 0) 1 else -1
            val e = if (s > 0) j.elbow else j.elbow2
            val h = if (s > 0) j.hand else j.hand2
            for (d in ex.dumbbells) {
                if (d.otherHand == (s < 0)) dumbbell(c, h, dumbbellAngle(d.type, e, h), d.type, far = false)
            }
            hand(c, h, far = false)
        }
        props(c, ex, j, front = true)
    }
}
