package app.stigler.core.demo

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import java.awt.image.BufferedImage

/** [DemoCanvas] sobre java.awt, só para os testes: é com ele que as poses viram PNG. */
class AwtDemoCanvas(private val g: Graphics2D) : DemoCanvas {

    private val path = Path2D.Double(Path2D.WIND_NON_ZERO)
    private val stack = ArrayDeque<Pair<AffineTransform, Shape?>>()

    init {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    }

    override fun save() {
        stack.addLast(g.transform to g.clip)
    }

    override fun restore() {
        val (transform, clip) = stack.removeLast()
        g.transform = transform
        g.clip = clip
    }

    override fun translate(dx: Float, dy: Float) = g.translate(dx.toDouble(), dy.toDouble())
    override fun rotate(radians: Float) = g.rotate(radians.toDouble())
    override fun scale(sx: Float, sy: Float) = g.scale(sx.toDouble(), sy.toDouble())

    override fun beginPath() = path.reset()
    override fun moveTo(x: Float, y: Float) = path.moveTo(x.toDouble(), y.toDouble())
    override fun lineTo(x: Float, y: Float) = path.lineTo(x.toDouble(), y.toDouble())
    override fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
        path.curveTo(x1.toDouble(), y1.toDouble(), x2.toDouble(), y2.toDouble(), x3.toDouble(), y3.toDouble())

    override fun closePath() = path.closePath()

    override fun fill(color: Int) {
        g.color = Color(color, true)
        g.fill(path)
    }

    override fun stroke(color: Int, width: Float, roundCap: Boolean) {
        g.color = Color(color, true)
        g.stroke = BasicStroke(width, if (roundCap) BasicStroke.CAP_ROUND else BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)
        g.draw(path)
    }

    override fun clip() = g.clip(path)

    override fun fillGlow(alpha: Float) {
        val colors = DemoCanvas.GLOW_COLORS.map { Color(fade(it, alpha), true) }.toTypedArray()
        val old = g.paint
        g.paint = RadialGradientPaint(Point2D.Float(0f, 0f), 1f, DemoCanvas.GLOW_STOPS, colors)
        g.fill(Ellipse2D.Float(-1f, -1f, 2f, 2f))
        g.paint = old
    }

    companion object {
        /**
         * Desenha num quadro [width] x [height] já com o fundo do grupo. O java.awt recorta sem
         * antialias, então o desenho é feito [oversample] vezes maior e reduzido pela média.
         */
        fun render(
            ex: DemoExercise,
            pose: DemoPose,
            look: DemoLook = DemoLook(),
            width: Int = 300,
            height: Int = 300,
            floor: Boolean = true,
            margin: Float = 0f,
            oversample: Int = 3,
        ): BufferedImage {
            val big = BufferedImage(width * oversample, height * oversample, BufferedImage.TYPE_INT_ARGB)
            val g = big.createGraphics()
            g.color = Color(DemoRenderer.background(ex), true)
            g.fillRect(0, 0, big.width, big.height)
            g.scale(oversample.toDouble(), oversample.toDouble())
            DemoRenderer.draw(AwtDemoCanvas(g), width.toFloat(), height.toFloat(), ex, pose, look, floor, margin)
            g.dispose()
            if (oversample == 1) return big
            val out = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            val n = oversample * oversample
            for (y in 0 until height) {
                for (x in 0 until width) {
                    var r = 0
                    var gr = 0
                    var b = 0
                    for (dy in 0 until oversample) {
                        for (dx in 0 until oversample) {
                            val p = big.getRGB(x * oversample + dx, y * oversample + dy)
                            r += p shr 16 and 0xFF
                            gr += p shr 8 and 0xFF
                            b += p and 0xFF
                        }
                    }
                    out.setRGB(x, y, (r / n shl 16) or (gr / n shl 8) or (b / n))
                }
            }
            return out
        }
    }
}
