package app.stigler.core.demo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Superfície de desenho mínima. O app implementa com Compose; os testes, com java.awt.
 *
 * É de propósito bem pequena, para as duas implementações desenharem igual: um único caminho
 * corrente feito de retas e curvas cúbicas. Cápsula, círculo, elipse e retângulo arredondado são
 * montados pelo motor em cima disso (funções de extensão abaixo), então a geometria não depende
 * de quem desenha.
 *
 * Regras: cores em ARGB (`0xAARRGGBB`), com o alfa valendo; ângulos em radianos, positivos no
 * sentido horário da tela (y cresce para baixo); preenchimento pela regra "não zero", para vários
 * contornos no mesmo sentido virarem uma união; [save] guarda transformação e recorte, [restore]
 * devolve os dois; tudo com antialias.
 */
interface DemoCanvas {
    fun save()
    fun restore()

    fun translate(dx: Float, dy: Float)
    fun rotate(radians: Float)
    fun scale(sx: Float, sy: Float)

    /** Esvazia o caminho corrente. */
    fun beginPath()
    fun moveTo(x: Float, y: Float)
    fun lineTo(x: Float, y: Float)
    fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float)
    fun closePath()

    /** Preenche o caminho corrente. O caminho continua valendo. */
    fun fill(color: Int)

    /** Contorna o caminho corrente com emenda redonda; ponta redonda ou reta conforme [roundCap]. */
    fun stroke(color: Int, width: Float, roundCap: Boolean = true)

    /** Passa a desenhar só dentro do caminho corrente (somado ao recorte que já existir). */
    fun clip()

    /**
     * Brilho do músculo: preenche o disco de raio 1 em volta da origem da transformação atual com
     * o gradiente radial [GLOW_COLORS] / [GLOW_STOPS], com todos os alfas multiplicados por [alpha].
     */
    fun fillGlow(alpha: Float)

    companion object {
        /** Do centro para a borda: amarelo cheio, amarelo a 92% e transparente. */
        val GLOW_COLORS: IntArray get() = intArrayOf(0xFFFFE078.toInt(), 0xEBFFD86B.toInt(), 0x00FFD86B)
        val GLOW_STOPS: FloatArray get() = floatArrayOf(0f, .5f, 1f)
    }
}

/** Troca o alfa de [color] por `alfa atual × alpha`. */
internal fun fade(color: Int, alpha: Float): Int {
    val a = ((color ushr 24) * alpha + .5f).toInt().coerceIn(0, 255)
    return (a shl 24) or (color and 0xFFFFFF)
}

private const val HALF_PI = (PI / 2).toFloat()
private const val TAU = (PI * 2).toFloat()

/**
 * Arco de uma elipse com eixos ([ax], [ay]) e ([bx], [by]) em volta de ([cx], [cy]), do ângulo
 * [start] por [sweep] radianos, em cúbicas de no máximo um quarto de volta. Com [connect] liga o
 * ponto corrente ao começo do arco por uma reta; sem ele, começa um contorno novo.
 */
private fun DemoCanvas.arcOn(
    cx: Float, cy: Float, ax: Float, ay: Float, bx: Float, by: Float,
    start: Float, sweep: Float, connect: Boolean,
) {
    val c0 = cos(start)
    val s0 = sin(start)
    val x0 = cx + ax * c0 + bx * s0
    val y0 = cy + ay * c0 + by * s0
    if (connect) lineTo(x0, y0) else moveTo(x0, y0)
    val n = max(1, ceil(abs(sweep) / HALF_PI - 1e-4f).toInt())
    val step = sweep / n
    val k = 4f / 3f * tan(step / 4)
    var a = start
    for (i in 0 until n) {
        val b = a + step
        val ca = cos(a)
        val sa = sin(a)
        val cb = cos(b)
        val sb = sin(b)
        // Pontos de controle no círculo unitário, levados pelos dois eixos.
        val u1 = ca - k * sa
        val v1 = sa + k * ca
        val u2 = cb + k * sb
        val v2 = sb - k * cb
        cubicTo(
            cx + ax * u1 + bx * v1, cy + ay * u1 + by * v1,
            cx + ax * u2 + bx * v2, cy + ay * u2 + by * v2,
            cx + ax * cb + bx * sb, cy + ay * cb + by * sb,
        )
        a = b
    }
}

/** Arco de círculo, como o `arc` do canvas da web. */
internal fun DemoCanvas.arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, connect: Boolean) =
    arcOn(cx, cy, r, 0f, 0f, r, start, sweep, connect)

/** Acrescenta um círculo fechado ao caminho. */
internal fun DemoCanvas.circle(cx: Float, cy: Float, r: Float) {
    arc(cx, cy, r, 0f, TAU, connect = false)
    closePath()
}

/** Acrescenta uma elipse fechada, girada de [rotation] radianos. */
internal fun DemoCanvas.ellipse(cx: Float, cy: Float, rx: Float, ry: Float, rotation: Float = 0f) {
    val c = cos(rotation)
    val s = sin(rotation)
    arcOn(cx, cy, rx * c, rx * s, -ry * s, ry * c, 0f, TAU, connect = false)
    closePath()
}

/**
 * Acrescenta uma cápsula: a casca convexa de dois círculos, de raio [ra] em ([ax], [ay]) e [rb] em
 * ([bx], [by]). Se um círculo engole o outro, sobra só o maior.
 */
internal fun DemoCanvas.capsule(ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float) {
    val dx = bx - ax
    val dy = by - ay
    val d = hypot(dx, dy)
    if (d <= abs(ra - rb) + .01f) {
        if (ra >= rb) circle(ax, ay, ra) else circle(bx, by, rb)
        return
    }
    val t = atan2(dy, dx)
    val be = acos((ra - rb) / d)
    arc(ax, ay, ra, t + be, TAU - 2 * be, connect = false)
    arc(bx, by, rb, t - be, 2 * be, connect = true)
    closePath()
}

internal fun DemoCanvas.capsule(a: Vec, ra: Float, b: Vec, rb: Float) = capsule(a.x, a.y, ra, b.x, b.y, rb)

/** Acrescenta um retângulo de cantos arredondados; raios na ordem do canvas da web. */
internal fun DemoCanvas.roundRect(
    x: Float, y: Float, w: Float, h: Float,
    topLeft: Float, topRight: Float = topLeft, bottomRight: Float = topLeft, bottomLeft: Float = topLeft,
) {
    // Raios grandes demais encolhem todos juntos, como manda o canvas da web.
    val k = min(
        1f,
        min(
            min(w / max(topLeft + topRight, 1e-6f), w / max(bottomLeft + bottomRight, 1e-6f)),
            min(h / max(topLeft + bottomLeft, 1e-6f), h / max(topRight + bottomRight, 1e-6f)),
        ),
    ).coerceAtLeast(0f)
    val tl = topLeft * k
    val tr = topRight * k
    val br = bottomRight * k
    val bl = bottomLeft * k
    moveTo(x + tl, y)
    lineTo(x + w - tr, y)
    if (tr > 0) arc(x + w - tr, y + tr, tr, -HALF_PI, HALF_PI, connect = true)
    lineTo(x + w, y + h - br)
    if (br > 0) arc(x + w - br, y + h - br, br, 0f, HALF_PI, connect = true)
    lineTo(x + bl, y + h)
    if (bl > 0) arc(x + bl, y + h - bl, bl, HALF_PI, HALF_PI, connect = true)
    lineTo(x, y + tl)
    if (tl > 0) arc(x + tl, y + tl, tl, 2 * HALF_PI, HALF_PI, connect = true)
    closePath()
}

/** Acrescenta um retângulo. */
internal fun DemoCanvas.rect(x: Float, y: Float, w: Float, h: Float) {
    moveTo(x, y)
    lineTo(x + w, y)
    lineTo(x + w, y + h)
    lineTo(x, y + h)
    closePath()
}

/** Curva quadrática escrita como cúbica; ([x0], [y0]) é o ponto corrente. */
internal fun DemoCanvas.quadTo(x0: Float, y0: Float, cx: Float, cy: Float, x: Float, y: Float) = cubicTo(
    x0 + (cx - x0) * 2 / 3, y0 + (cy - y0) * 2 / 3,
    x + (cx - x) * 2 / 3, y + (cy - y) * 2 / 3,
    x, y,
)
