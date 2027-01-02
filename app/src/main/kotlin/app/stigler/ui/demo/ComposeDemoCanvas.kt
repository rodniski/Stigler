package app.stigler.ui.demo

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import app.stigler.core.demo.DemoCanvas

/**
 * Adaptador de [DemoCanvas] sobre [DrawScope].
 *
 * Desenha direto no `Canvas` do escopo com um único [Path] e um único [Paint], reaproveitados:
 * nenhum objeto novo por quadro. Guarde a instância (com `remember`) e chame [attach] a cada
 * desenho, porque o escopo pode mudar de um quadro para o outro.
 */
class ComposeDemoCanvas(private var scope: DrawScope) : DemoCanvas {

    private val path = Path()
    private val paint = Paint().apply {
        isAntiAlias = true
        strokeJoin = StrokeJoin.Round
    }
    private var canvas: Canvas = scope.drawContext.canvas

    /** Gradiente do brilho com alfa cheio; o alfa de cada mancha entra pelo [Paint]. */
    private val glow: Shader by lazy(LazyThreadSafetyMode.NONE) {
        RadialGradientShader(
            center = Offset.Zero,
            radius = 1f,
            colors = DemoCanvas.GLOW_COLORS.map { Color(it) },
            colorStops = DemoCanvas.GLOW_STOPS.toList(),
        )
    }

    /** Passa a desenhar em [scope]. */
    fun attach(scope: DrawScope) {
        this.scope = scope
        canvas = scope.drawContext.canvas
    }

    override fun save() = canvas.save()
    override fun restore() = canvas.restore()

    override fun translate(dx: Float, dy: Float) = canvas.translate(dx, dy)
    override fun rotate(radians: Float) = canvas.rotate(radians * DEGREES)
    override fun scale(sx: Float, sy: Float) = canvas.scale(sx, sy)

    override fun beginPath() = path.rewind()
    override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
    override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
    override fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
        path.cubicTo(x1, y1, x2, y2, x3, y3)

    override fun closePath() = path.close()

    override fun fill(color: Int) {
        paint.shader = null
        paint.style = PaintingStyle.Fill
        paint.color = Color(color)
        canvas.drawPath(path, paint)
    }

    override fun stroke(color: Int, width: Float, roundCap: Boolean) {
        paint.shader = null
        paint.style = PaintingStyle.Stroke
        paint.strokeWidth = width
        paint.strokeCap = if (roundCap) StrokeCap.Round else StrokeCap.Butt
        paint.color = Color(color)
        canvas.drawPath(path, paint)
    }

    override fun clip() = canvas.clipPath(path)

    override fun fillGlow(alpha: Float) {
        paint.style = PaintingStyle.Fill
        // Com shader, do Paint só o alfa conta: ele multiplica o gradiente inteiro.
        paint.color = Color.Black
        paint.alpha = alpha.coerceIn(0f, 1f)
        paint.shader = glow
        canvas.drawCircle(Offset.Zero, 1f, paint)
        paint.shader = null
        paint.alpha = 1f
    }

    private companion object {
        const val DEGREES = (180.0 / Math.PI).toFloat()
    }
}
