package app.stigler.widget

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.os.Build
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.stigler.ui.stig.StigMode
import app.stigler.ui.stig.drawStigPortrait
import app.stigler.ui.stig.stigBackground
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * O desenho do widget "Hoje": uma miniatura do início do app num bitmap só. O Glance não usa
 * fonte própria nem desenha formas, então o widget inteiro é uma imagem: o Stig sai do mesmo motor
 * da tela ([drawStigPortrait]) e o texto usa as famílias Archivo do tema.
 *
 * Largo (4x2): texto à esquerda, o Stig à direita nascendo do painel laranja, que leva a linha do
 * treino. Pequeno (2x2): só o título e o Stig com o arco da proteína. Alto: o texto em cima e o
 * Stig centrado embaixo.
 */
internal object TodayWidgetArt {
    /**
     * Lado maior do bitmap, em pixels. O RemoteViews tem teto de memória para bitmaps (uma vez e
     * meia a tela) e o Glance manda um bitmap por tamanho de widget; com este teto, sobra folga.
     */
    private const val MAX_SIDE_PX = 1100f

    /** Meia largura e altura acima da base do Stig com raios e arco, em raios da cabeça. */
    private const val FAN_HALF = 1.83f
    private const val FAN_TOP = 2.33f

    /** As mesmas medidas do Stig sem raio nenhum (dia sem cardápio): só a cabeça e os ombros. */
    private const val HEAD_HALF = 1.6f
    private const val HEAD_TOP = 1.45f

    /** Raio e espessura do arco da proteína, em raios da cabeça. Os raios do sol acabam em 1,72. */
    private const val ARC_RADIUS = 1.9f
    private const val ARC_WIDTH = 0.16f

    /** O leque do Stig, em graus do canvas: começa à esquerda (156°) e abre 132° até a direita. */
    private const val ARC_START = 204f
    private const val ARC_SWEEP = 132f

    /** Altura das maiúsculas e descida das minúsculas da Archivo, em relação ao corpo. */
    private const val CAP = 0.69f
    private const val DESC = 0.2f

    private val PtBr = Locale.forLanguageTag("pt-BR")

    /** Raio dos cantos dos widgets no aparelho, em dp. */
    fun systemCorner(context: Context): Float {
        if (Build.VERSION.SDK_INT < 31) return 24f
        val res = context.resources
        return (res.getDimension(android.R.dimen.system_app_widget_background_radius) / res.displayMetrics.density).coerceIn(16f, 30f)
    }

    /**
     * Desenha o widget de [size] e devolve o bitmap, em `size × density` pixels (menos, se passar
     * de [MAX_SIDE_PX]). [corner] é o raio dos cantos do fundo, em dp.
     */
    fun render(
        context: Context,
        model: TodayWidgetModel,
        look: WidgetLook,
        size: DpSize,
        density: Float = context.resources.displayMetrics.density,
        corner: Float = systemCorner(context),
    ): ImageBitmap {
        val w = size.width.value.coerceIn(48f, 2000f)
        val h = size.height.value.coerceIn(48f, 2000f)
        val k = min(density, MAX_SIDE_PX / max(w, h))
        val image = ImageBitmap(ceil(w * k).toInt(), ceil(h * k).toInt())
        // O texto é medido em dp (densidade 1) e desenhado com o canvas na escala do bitmap.
        val measurer = TextMeasurer(createFontFamilyResolver(context), Density(1f), LayoutDirection.Ltr, cacheSize = 0)
        CanvasDrawScope().draw(Density(k), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            Sheet(this, context, measurer, model, look, w, h, k, min(corner, min(w, h) / 2f)).paint()
        }
        return image
    }

    /** Uma folha de desenho: guarda as medidas (em dp) e a paleta de um widget. */
    private class Sheet(
        private val scope: DrawScope,
        private val context: Context,
        private val measurer: TextMeasurer,
        private val model: TodayWidgetModel,
        look: WidgetLook,
        private val w: Float,
        private val h: Float,
        private val k: Float,
        private val corner: Float,
    ) {
        // ----- paleta -----
        private val painted = look.background != WidgetBackground.NONE
        private val opacity = if (painted) look.opacity.coerceIn(0f, 1f) else 0f
        private val solid = if (look.background == WidgetBackground.COLOR) stigBackground(StigMode.HOME, model.full) else StigColors.night

        /**
         * Com o fundo sumindo, o texto fica sobre o papel de parede: creme com sombra. O rosa
         * translúcido sobre um papel escuro deixa de segurar a tinta ameixa antes do escuro.
         */
        private val overWallpaper = opacity < if (look.background == WidgetBackground.COLOR) 0.7f else 0.5f
        private val colorful = look.background == WidgetBackground.COLOR && !overWallpaper
        private val ink = if (colorful) StigColors.ink else StigColors.cream
        private val shadow = if (overWallpaper) Shadow(Color(0xE6000000), Offset(0f, 1f), 7f) else null
        private val track = when {
            overWallpaper -> StigColors.cream.copy(alpha = 0.32f)
            colorful -> lerp(solid, StigColors.ink, 0.13f)
            else -> lerp(solid, StigColors.cream, 0.17f)
        }

        // ----- medidas -----
        /** Cabe o texto todo? Abaixo disso (2x2) ficam só o título e o Stig. */
        private val rich = w >= 190f
        private val row = rich && w >= h * 1.3f
        private val pad = (min(w, h) * 0.085f).coerceIn(10f, 18f)
        private val padX = pad + 2f
        private val bandH = if (rich && (model.footer != null || model.streak != null)) (h * 0.17f).coerceIn(24f, 36f) else 0f
        private val baseY = h - bandH

        /** Com raios ou arco, o Stig ocupa o leque inteiro; sem eles, pode ser maior. */
        private val crowned = model.rays.isNotEmpty() || model.arc != ProteinArc.None
        private val figHalf = if (crowned) FAN_HALF else HEAD_HALF
        private val figTop = if (crowned) FAN_TOP else HEAD_TOP
        private val r = if (row) {
            min((baseY - 6f) / figTop, w * 0.47f / (2f * figHalf)).coerceAtMost(96f)
        } else {
            min(baseY * (if (rich) 0.5f else 0.64f) / figTop, (w - 8f) / (2f * figHalf))
        }
        private val cx = if (row) w - 6f - figHalf * r else w / 2f
        private val cy = baseY - 0.35f * r
        private val outer = if (crowned) (ARC_RADIUS + ARC_WIDTH / 2f) * r else r

        /** Onde o texto tem de parar: no painel (largo) ou em cima do Stig (empilhado). */
        private val textBottom = if (row) baseY - 6f else cy - outer - 6f

        /** Unidade dos tamanhos de letra: a altura no widget largo, a largura no empilhado. */
        private val unit = if (row) h else min(w * 0.5f, h * 0.5f)

        private fun style(base: TextStyle, size: Float, color: Color = ink) =
            base.copy(fontSize = size.sp, color = color, shadow = shadow)

        private val condensed = TextStyle(fontFamily = StigType.condensedFamily, fontWeight = FontWeight.W800, lineHeight = 1.2.em)

        /** Até onde, à direita, pode ir um texto que termina na altura [bottom]: contorna o Stig. */
        private fun limitX(bottom: Float): Float {
            if (!row) return w - padX
            val reach = outer + 5f
            val dy = cy - bottom
            if (dy >= reach) return w - padX
            // Perto da base mandam os ombros; mais acima, o círculo do arco (ou da cabeça).
            val half = if (dy < 0.45f * r) figHalf * r else min(figHalf * r, sqrt(reach * reach - dy * dy))
            return cx - half - 8f
        }

        private fun measure(
            text: AnnotatedString,
            style: TextStyle,
            maxWidth: Float? = null,
            maxLines: Int = 1,
            softWrap: Boolean = false,
        ): TextLayoutResult =
            measurer.measure(
                text = text,
                style = style,
                overflow = TextOverflow.Ellipsis,
                softWrap = softWrap,
                maxLines = maxLines,
                constraints = if (maxWidth == null) Constraints() else Constraints(maxWidth = max(1, floor(maxWidth).toInt())),
            )

        /** Desenha [layout] com o topo das maiúsculas da primeira linha em [capTop]. */
        private fun DrawScope.place(layout: TextLayoutResult, x: Float, capTop: Float, size: Float) {
            drawText(layout, topLeft = Offset(x, capTop - (layout.firstBaseline - CAP * size)))
        }

        fun paint() = with(scope) {
            val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner * k))) }
            val stig: DrawScope.() -> Unit = {
                drawStigPortrait(
                    context = context,
                    x = cx.dp,
                    base = baseY.dp,
                    radius = r.dp,
                    rays = model.rays,
                    happy = model.happy,
                    // Os feixes do sol inteiro são do fundo rosa do início; no escuro eles
                    // acinzentam o fundo e brigam com o texto, e sem fundo não há onde pintar.
                    full = model.full && colorful,
                    track = track,
                    line = ink,
                    // Os olhos acompanham o título.
                    lookAt = DpOffset((cx - (if (row) 1.1f else 0.5f) * r).dp, (cy - 1.1f * r).dp),
                )
            }
            if (painted) {
                // O painel laranja de baixo é o corpo do Stig, como no app: fica inteiro mesmo com o fundo translúcido.
                clipPath(shape) {
                    if (opacity > 0f) drawRect(solid.copy(alpha = opacity))
                    stig()
                }
                scale(k, pivot = Offset.Zero) { arc() }
            } else {
                // Sem fundo, o Stig e o arco ganham a mesma sombra suave do texto, para não
                // sumirem num papel de parede da cor deles. O corte na base tira o painel.
                val layer = ImageBitmap(size.width.toInt(), size.height.toInt())
                CanvasDrawScope().draw(this, layoutDirection, Canvas(layer), size) {
                    // Os ombros afinam até muito longe da cabeça: o corte dos lados tira o fio que sobra.
                    clipRect(left = (cx - 2.05f * r) * k, right = (cx + 2.05f * r) * k, bottom = (baseY - 1.5f) * k) { stig() }
                    scale(k, pivot = Offset.Zero) { arc() }
                }
                val blur = Paint().apply { maskFilter = BlurMaskFilter(7f * k, BlurMaskFilter.Blur.NORMAL) }
                val offset = IntArray(2)
                val halo = layer.asAndroidBitmap().extractAlpha(blur, offset)
                drawIntoCanvas {
                    it.nativeCanvas.drawBitmap(halo, offset[0].toFloat(), offset[1] + 1.5f * k, Paint().apply { color = 0x8C000000.toInt() })
                }
                halo.recycle()
                drawImage(layer)
            }
            scale(k, pivot = Offset.Zero) {
                val limit = if (rich) protein() else textBottom
                headline(limit)
                if (bandH > 0f) band()
            }
        }

        private fun DrawScope.arc() {
            val arc = model.arc
            if (arc == ProteinArc.None) return
            // Sem raios (não há metas), o arco encosta na cabeça.
            val radius = (if (model.rays.isEmpty()) 1.34f else ARC_RADIUS) * r
            val topLeft = Offset(cx - radius, cy - radius)
            val box = Size(radius * 2f, radius * 2f)
            when (arc) {
                is ProteinArc.Progress -> {
                    val stroke = Stroke(ARC_WIDTH * r, cap = StrokeCap.Round)
                    drawArc(track, ARC_START, ARC_SWEEP, useCenter = false, topLeft = topLeft, size = box, style = stroke)
                    if (arc.fraction > 0.01f) {
                        val color = if (arc.closed) StigColors.sun else ink
                        drawArc(color, ARC_START, ARC_SWEEP * arc.fraction, useCenter = false, topLeft = topLeft, size = box, style = stroke)
                    }
                }
                else -> drawArc(
                    color = ink,
                    startAngle = ARC_START,
                    sweepAngle = ARC_SWEEP,
                    useCenter = false,
                    topLeft = topLeft,
                    size = box,
                    style = Stroke(2f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4.5f))),
                )
            }
        }

        /** Rótulo e números da proteína, apoiados em [textBottom]. Devolve onde o bloco começa. */
        private fun DrawScope.protein(): Float {
            val p = model.protein ?: return textBottom
            val numeric = p.amount.any { it.isDigit() }
            val biggest = (unit * 0.19f).coerceIn(20f, 46f) * if (numeric) 1f else 0.8f
            val text = buildAnnotatedString {
                append(p.amount.uppercase(PtBr))
                withStyle(SpanStyle(color = ink.copy(alpha = if (overWallpaper) 0.84f else 0.62f))) { append(p.rest) }
            }
            var size = biggest
            var layout: TextLayoutResult
            var bottom: Float
            while (true) {
                bottom = textBottom - (if (numeric) DESC * size * 0.62f else 0f)
                layout = measure(text, style(StigType.display, size))
                if (layout.size.width <= limitX(bottom) - padX || size <= 14f) break
                size -= 1f
            }
            if (layout.size.width > limitX(bottom) - padX) layout = measure(text, style(StigType.display, size), limitX(bottom) - padX)
            val capTop = bottom - CAP * size
            place(layout, padX, capTop, size)

            val labelSize = (unit * 0.066f).coerceIn(9.5f, 13f)
            val labelBottom = capTop - (3.5f + size * 0.1f)
            val label = measure(
                AnnotatedString(p.label.uppercase(PtBr)),
                style(condensed, labelSize, ink.copy(alpha = 0.72f)).copy(letterSpacing = 0.06.em),
                limitX(labelBottom) - padX,
            )
            place(label, padX, labelBottom - CAP * labelSize, labelSize)
            return labelBottom - CAP * labelSize - 6f
        }

        /** Título em caixa alta no topo e, se couber, o texto de apoio. Tudo acima de [limit]. */
        private fun DrawScope.headline(limit: Float) {
            val top = pad + 1f
            val detail = model.detail?.takeIf { rich }
            val detailSize = (unit * 0.079f).coerceIn(12f, 15.5f)
            val lineHeight = detailSize * 1.2f
            val gap = detailSize * 0.45f + 2.5f
            fun detailBottom(titleBottom: Float, lines: Int) = titleBottom + gap + CAP * detailSize + (lines - 1) * lineHeight + DESC * detailSize

            class Title(val layout: TextLayoutResult, val size: Float, val bottom: Float)

            // O título em uma linha ou nas duas linhas marcadas: vale a versão que ficar maior
            // deixando [lines] linhas de apoio embaixo.
            fun title(lines: Int): Title? {
                val forms = listOf(model.title.replace('\n', ' '), model.title).distinct()
                val biggest = if (rich) (unit * 0.27f).coerceIn(22f, 64f) else (h * 0.24f).coerceIn(18f, 46f)
                var best: Title? = null
                for (form in forms) {
                    val text = AnnotatedString(form.uppercase(PtBr))
                    val rows = form.count { it == '\n' } + 1
                    var size = floor(biggest)
                    while (size >= 13f) {
                        // Sem largura máxima, a única quebra é a marcada no título.
                        val layout = measure(text, style(StigType.display, size), maxLines = rows, softWrap = rows > 1)
                        // A cedilha e a perna do Q descem um pouco abaixo da linha.
                        val bottom = top + CAP * size + (layout.lastBaseline - layout.firstBaseline) + 0.1f * size
                        val end = if (lines > 0) detailBottom(bottom, lines) + 1f else bottom
                        if (end <= limit && layout.size.width <= limitX(bottom) - padX) {
                            if (best == null || size > best.size) best = Title(layout, size, bottom)
                            break
                        }
                        size -= 1f
                    }
                }
                return best
            }

            val free = title(0)
            var chosen: Title? = null
            var support: TextLayoutResult? = null
            if (detail != null) {
                val text = AnnotatedString(detail)
                val detailStyle = style(condensed, detailSize, ink.copy(alpha = 0.88f))
                // Uma linha a mais de apoio enquanto o texto não couber inteiro, desde que o
                // título não encolha demais por causa disso.
                for (n in 1..3) {
                    val t = title(n) ?: break
                    if (free != null && t.size < free.size * 0.6f) break
                    chosen = t
                    support = measure(text, detailStyle, limitX(detailBottom(t.bottom, n)) - padX, maxLines = n, softWrap = true)
                    if (!support.hasVisualOverflow) break
                }
            }
            if (chosen == null) chosen = free
            if (chosen == null) {
                // Não coube nem no menor tamanho: uma linha, com reticências.
                val size = 13f
                val layout = measure(AnnotatedString(model.title.replace('\n', ' ').uppercase(PtBr)), style(StigType.display, size), limitX(top + size) - padX)
                chosen = Title(layout, size, top + size)
            }
            place(chosen.layout, padX, top, chosen.size)
            support?.let { place(it, padX, chosen.bottom + gap, detailSize) }
        }

        /** A linha de baixo, sobre o painel laranja: o treino à esquerda e a sequência à direita. */
        private fun DrawScope.band() {
            val color = if (painted) StigColors.ink else ink
            val size = (bandH * 0.42f).coerceIn(10.5f, 14f)
            val look = condensed.copy(fontSize = size.sp, color = color, letterSpacing = 0.03.em, shadow = if (painted) null else shadow)
            val capTop = baseY + (bandH - CAP * size) / 2f - if (painted) 0f else 1f
            var free = w - 2f * padX
            model.streak?.let {
                val layout = measure(AnnotatedString(it.uppercase(PtBr)), look, free)
                place(layout, w - padX - layout.size.width, capTop, size)
                free -= layout.size.width + 12f
            }
            model.footer?.let {
                if (free > 24f) place(measure(AnnotatedString(it.uppercase(PtBr)), look, free), padX, capTop, size)
            }
        }
    }
}
