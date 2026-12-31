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
import androidx.compose.ui.graphics.ClipOp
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
import app.stigler.ui.stig.RayUi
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
 * O cartão do fundo não enche o bitmap: sobra uma margem transparente em cima e à direita, e o
 * Stig, apoiado no painel laranja de baixo, passa da borda do cartão com os raios e o arco da
 * proteína, como quem se debruça para fora de uma moldura.
 *
 * Largo (4x2): texto à esquerda, o Stig à direita; o painel leva a linha do treino. Pequeno
 * (2x2, 3x2): o Stig em cima e o título no painel, com os alimentos numa linha se houver
 * largura. Alto: o texto em cima e o Stig embaixo, saindo só pela direita.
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
    private const val HEAD_TOP = 1.35f

    /** Raio e espessura do arco da proteína, em raios da cabeça. Os raios do sol acabam em 1,72. */
    private const val ARC_RADIUS = 1.9f
    private const val ARC_WIDTH = 0.16f
    private const val RAY_TOP = 1.72f

    /** Quanto a ponta dos raios (ou o topo da cabeça, sem raios) sobe acima do cartão. */
    private const val RAY_POP = 0.13f
    private const val HEAD_POP = 0.2f

    /** O leque do Stig, em graus do canvas: começa à esquerda (156°) e abre 132° até a direita. */
    private const val ARC_START = 204f
    private const val ARC_SWEEP = 132f
    private const val SIN_END = 0.4067f // seno de 24°, a altura das pontas do leque

    /** Folga entre o Stig e a borda do widget: nada é cortado e a sombra tem onde cair. */
    private const val EDGE = 5f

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
     * de [MAX_SIDE_PX]). [corner] é o raio dos cantos do cartão, em dp.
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
            Sheet(this, context, measurer, model, look, w, h, k, corner).paint()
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
        corner: Float,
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

        /** Texto sobre o painel laranja: tinta, como no app. Sem fundo não há painel. */
        private val panelInk = if (painted) StigColors.ink else ink
        private val panelShadow = if (painted) null else shadow

        // ----- medidas -----
        /** Largo: o texto numa coluna à esquerda do Stig, que precisa de uns 100 dp. */
        private val row = w >= 280f && w >= h * 1.25f

        /** Alto: o texto em cima, de lado a lado, e o Stig embaixo. */
        private val tall = !row && w >= 190f && h >= 200f

        /** Pequeno: o Stig em cima e o título no painel; com largura, também o texto de apoio. */
        private val poster = !row && !tall
        private val posterDetail = poster && w >= 190f && model.detail != null
        private val pad = (min(w, h) * 0.065f).coerceIn(9f, 16f)
        private val padX = pad + 2f

        /** A faixa de baixo do painel, onde vai a linha do treino (ou o título, no pequeno). */
        private val bandH = when {
            posterDetail -> (h * 0.3f).coerceIn(42f, 58f)
            poster -> (h * 0.2f).coerceIn(26f, 40f)
            else -> (h * 0.15f).coerceIn(23f, 34f)
        }

        /** O cartão: margem transparente à direita e em cima; esquerda e base encostadas. */
        private val cardRight = w - if (poster) (w * 0.07f).coerceIn(8f, 14f) else (w * 0.045f).coerceIn(10f, 18f)

        /** Com raios ou arco, o Stig ocupa o leque inteiro; sem eles, só a cabeça, bem maior. */
        private val crowned = model.rays.isNotEmpty() || model.arc != ProteinArc.None

        // O Stig com a coroa de raios dá a medida do cartão, que assim é igual em todos os
        // estados do dia: o topo do cartão fica um pouco abaixo da ponta dos raios.
        private val crownR = when {
            row -> min((h - bandH - EDGE) / FAN_TOP, w * 0.62f / (2f * FAN_HALF))
            poster -> min((h - bandH - EDGE) / FAN_TOP, (w - 2f * EDGE) / (2f * FAN_HALF))
            else -> min((h - bandH) * 0.58f / FAN_TOP, (w - 2f * EDGE) / (2f * FAN_HALF))
        }

        /** Onde o Stig com coroa nasce. Sobrando altura, ele fica no alto e o painel engrossa. */
        private val crownBase = if (tall) h - bandH else min(h - bandH, EDGE + FAN_TOP * crownR)
        private val cardTop = if (tall) 0f else crownBase - (0.35f + RAY_TOP - RAY_POP) * crownR
        private val corner = min(corner, min(cardRight, h - cardTop) / 2f)

        private val r = if (crowned) {
            crownR
        } else {
            val wide = when {
                row -> w * 0.66f / (2f * HEAD_HALF)
                poster -> (w - 2f * EDGE) / (2f * HEAD_HALF)
                else -> (h - bandH) * 0.58f / HEAD_TOP
            }
            min(min(wide, (w - 2f * EDGE) / (2f * HEAD_HALF)), (h - bandH - EDGE) / HEAD_TOP)
        }

        /** A borda do painel. Sem raios, o Stig sobe até a cabeça passar do topo do cartão. */
        private val base = if (crowned || tall) crownBase else min(h - bandH, cardTop + (HEAD_TOP - HEAD_POP) * r)
        private val cx = when {
            crowned -> w - EDGE - FAN_HALF * r
            !row -> cardRight / 2f
            painted -> cardRight - 1.3f * r
            else -> w - 4f - 1.75f * r
        }
        private val cy = base - 0.35f * r
        private val arcRadius = (if (model.rays.isEmpty()) 1.34f else ARC_RADIUS) * r
        private val figTop = when {
            model.arc != ProteinArc.None -> cy - arcRadius - ARC_WIDTH * r / 2f
            crowned -> cy - RAY_TOP * r
            else -> cy - r
        }

        /** A área escura do cartão, onde vai o texto. */
        private val darkTop = cardTop + pad + 1f
        private val darkBottom = if (tall) figTop - 6f else base - 5f
        private val darkH = darkBottom - darkTop

        /**
         * O painel acima da faixa do treino. Com ele grosso, a proteína desce para lá (ou, no dia
         * sem raios, o texto de apoio) e o título e os alimentos respiram na área escura.
         */
        private val panelRoom = if (row) h - bandH - base else 0f
        private val proteinInPanel = model.protein != null && panelRoom >= 20f
        private val detailInPanel = !crowned && model.protein == null && model.detail != null && panelRoom >= 20f

        /** Sem nada no painel, a faixa do treino cresce um pouco para não sobrar laranja vazio. */
        private val bandTop = if (row && !proteinInPanel && !detailInPanel) max(base, h - bandH - 12f) else h - bandH

        /** Unidade dos tamanhos de letra pequenos. */
        private val unit = if (row) h.coerceAtMost(190f) else min(w * 0.5f, h * 0.5f)
        private val detailSize = (unit * 0.072f).coerceIn(11.5f, 15f)
        private val labelSize = (unit * 0.06f).coerceIn(9.5f, 12.5f)

        private fun style(base: TextStyle, size: Float, color: Color = ink, shade: Shadow? = shadow) =
            base.copy(fontSize = size.sp, color = color, shadow = shade)

        private val condensed = TextStyle(fontFamily = StigType.condensedFamily, fontWeight = FontWeight.W800, lineHeight = 1.16.em)

        /** A borda esquerda do ombro do Stig na altura [y], entre o centro da cabeça e a base. */
        private fun shoulderX(y: Float): Float {
            // A mesma curva do corpo no motor: de (-80, base+3) a (cx-r, cy).
            var lo = 0f
            var hi = 1f
            repeat(18) {
                val t = (lo + hi) / 2f
                val u = 1f - t
                val yt = (u * u * u + 3f * u * u * t) * (base + 3f) + 3f * u * t * t * base + t * t * t * cy
                if (yt > y) lo = t else hi = t
            }
            val t = (lo + hi) / 2f
            val u = 1f - t
            return u * u * u * -80f + 3f * u * u * t * (cx - 1.85f * r) + (3f * u * t * t + t * t * t) * (cx - r)
        }

        /** Até onde, à direita, pode ir um texto entre as alturas [top] e [bottom]: contorna o Stig. */
        private fun limitX(top: Float, bottom: Float): Float {
            val edge = cardRight - padX
            if (!row) return edge
            var x = Float.MAX_VALUE
            // Uma coroa (o arco ou os raios): um setor de círculo que acaba em [endBottom].
            fun crown(radius: Float, endBottom: Float) {
                if (top >= endBottom || bottom <= cy - radius) return
                val dy = cy - min(bottom, cy - radius * SIN_END)
                x = min(x, cx - sqrt(radius * radius - dy * dy))
            }
            if (model.arc != ProteinArc.None) {
                val half = ARC_WIDTH * r / 2f
                crown(arcRadius + half + 2f, cy - arcRadius * SIN_END + half + 3f)
            }
            if (model.rays.isNotEmpty()) crown(RAY_TOP * r + 2f, cy - 0.375f * r + 3f)
            if (bottom > cy - r) {
                x = min(x, if (bottom <= cy) cx - sqrt(r * r - (cy - bottom) * (cy - bottom)) else shoulderX(min(bottom, base)))
            }
            return min(edge, x - 8f)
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

        private fun DrawScope.stig(rays: List<RayUi>, full: Boolean) {
            drawStigPortrait(
                context = context,
                x = cx.dp,
                base = base.dp,
                radius = r.dp,
                rays = rays,
                happy = model.happy,
                full = full,
                track = track,
                line = ink,
                // Os olhos acompanham o título.
                lookAt = DpOffset((cx - (if (row) 1.1f else 0.5f) * r).dp, (cy - (if (poster) -1.1f else 1.1f) * r).dp),
            )
        }

        /** Desenha [layer] com uma sombra escura e suave por baixo; [outside] limita onde ela cai. */
        private fun DrawScope.withHalo(layer: ImageBitmap, outside: Path?) {
            val blur = Paint().apply { maskFilter = BlurMaskFilter(7f * k, BlurMaskFilter.Blur.NORMAL) }
            val offset = IntArray(2)
            val halo = layer.asAndroidBitmap().extractAlpha(blur, offset)
            val paint: DrawScope.() -> Unit = {
                drawIntoCanvas {
                    it.nativeCanvas.drawBitmap(halo, offset[0].toFloat(), offset[1] + 1.5f * k, Paint().apply { color = 0x8C000000.toInt() })
                }
            }
            if (outside == null) paint() else clipPath(outside, ClipOp.Difference) { paint() }
            halo.recycle()
            drawImage(layer)
        }

        fun paint() = with(scope) {
            val card = Path().apply { addRoundRect(RoundRect(0f, cardTop * k, cardRight * k, size.height, CornerRadius(corner * k))) }
            val layer = ImageBitmap(size.width.toInt(), size.height.toInt())
            if (painted) {
                // Dentro do cartão: o fundo, os feixes do sol inteiro (só no rosa do início; no
                // escuro eles acinzentam o fundo e brigam com o texto) e o corpo do Stig com o
                // painel laranja, que fica inteiro mesmo com o fundo translúcido.
                val inside: DrawScope.() -> Unit = { clipPath(card) { stig(rays = emptyList(), full = model.full && colorful) } }
                // Por cima, sem recorte: os raios, o arco e o alto da cabeça, que passam da borda
                // do cartão. O corte fica logo acima das bochechas, que são translúcidas e não
                // podem ser pintadas duas vezes; daí para baixo vale o que já está no cartão.
                val outside: DrawScope.() -> Unit = {
                    clipRect(bottom = (cy - 0.14f * r) * k) { stig(rays = model.rays, full = false) }
                    scale(k, pivot = Offset.Zero) { arc() }
                }
                clipPath(card) { if (opacity > 0f) drawRect(solid.copy(alpha = opacity)) }
                if (overWallpaper) {
                    // O fundo quase sumiu: o Stig e o painel ficam sobre o papel de parede e
                    // ganham, inteiros, a sombra suave do "sem fundo".
                    CanvasDrawScope().draw(this, layoutDirection, Canvas(layer), size) {
                        inside()
                        outside()
                    }
                    withHalo(layer, outside = null)
                } else {
                    // Só o que sai do cartão cai direto no papel de parede: a sombra vai só ali,
                    // para um raio amarelo não sumir num papel laranja.
                    inside()
                    CanvasDrawScope().draw(this, layoutDirection, Canvas(layer), size) { outside() }
                    withHalo(layer, outside = card)
                }
            } else {
                // Sem fundo não há cartão nem painel: o Stig inteiro com a sombra. O corte na
                // base tira o painel, e o dos lados, o fio em que os ombros afinam.
                CanvasDrawScope().draw(this, layoutDirection, Canvas(layer), size) {
                    clipRect(left = (cx - 2.05f * r) * k, right = (cx + 2.05f * r) * k, bottom = (base - 1.5f) * k) {
                        stig(rays = model.rays, full = false)
                    }
                    scale(k, pivot = Offset.Zero) { arc() }
                }
                withHalo(layer, outside = null)
            }
            scale(k, pivot = Offset.Zero) {
                if (poster) {
                    panelTitle()
                } else {
                    text()
                    band()
                }
            }
        }

        private fun DrawScope.text() {
            val panelBottom = h - bandH
            if (detailInPanel) panelDetail(base, panelBottom)
            if (proteinInPanel) {
                if (panelRoom >= 36f) {
                    val biggest = min((panelRoom - 23f) / (CAP + 0.12f), unit * 0.21f)
                    protein(panelBottom - 3f, biggest, panelInk, panelShadow, draw = true) { _, _ -> cardRight - padX }
                } else {
                    proteinLine(base, panelBottom)
                }
                headline(darkBottom, draw = true)
                return
            }
            if (model.protein == null) {
                headline(darkBottom, draw = true)
                return
            }
            // A proteína fica embaixo do texto. Se os alimentos não couberem inteiros, os números
            // encolhem antes de o texto ganhar reticências.
            val biggest = if (row) (darkH * 0.3f).coerceIn(18f, 34f) else (unit * 0.19f).coerceIn(20f, 46f)
            val sizes = if (row) listOf(biggest, (biggest + 18f) / 2f, 18f).distinct() else listOf(biggest)
            val size = sizes.firstOrNull { headline(protein(darkBottom, it, ink, shadow, draw = false, ::limitX), draw = false) } ?: biggest
            headline(protein(darkBottom, size, ink, shadow, draw = true, ::limitX), draw = true)
        }

        private fun DrawScope.arc() {
            val arc = model.arc
            if (arc == ProteinArc.None) return
            // Sem raios (não há metas), o arco encosta na cabeça.
            val topLeft = Offset(cx - arcRadius, cy - arcRadius)
            val box = Size(arcRadius * 2f, arcRadius * 2f)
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

        /**
         * Rótulo e números da proteína, apoiados em [bottomY], em [color]. [limit] diz até onde o
         * texto pode ir à direita entre duas alturas. Devolve onde o bloco começa.
         */
        private fun DrawScope.protein(
            bottomY: Float,
            biggest: Float,
            color: Color,
            shade: Shadow?,
            draw: Boolean,
            limit: (Float, Float) -> Float,
        ): Float {
            val p = model.protein ?: return bottomY
            val numeric = p.amount.any { it.isDigit() }
            val text = buildAnnotatedString {
                append(p.amount.uppercase(PtBr))
                withStyle(SpanStyle(color = color.copy(alpha = if (shade != null) 0.84f else 0.62f))) { append(p.rest) }
            }
            var size = floor(biggest * if (numeric) 1f else 0.82f)
            var layout: TextLayoutResult
            var bottom: Float
            var room: Float
            while (true) {
                bottom = bottomY - (if (numeric) DESC * size * 0.62f else 0f)
                layout = measure(text, style(StigType.display, size, color, shade))
                room = limit(bottom - CAP * size, bottom) - padX
                if (layout.size.width <= room || size <= 14f) break
                size -= 1f
            }
            if (layout.size.width > room) layout = measure(text, style(StigType.display, size, color, shade), room)
            val capTop = bottom - CAP * size
            if (draw) place(layout, padX, capTop, size)

            var labelSize = labelSize
            val labelBottom = capTop - (3.5f + size * 0.1f)
            val labelText = AnnotatedString(p.label.uppercase(PtBr))
            fun labelStyle() = style(condensed, labelSize, color.copy(alpha = 0.74f), shade).copy(letterSpacing = 0.06.em)
            var label = measure(labelText, labelStyle())
            // O rótulo comprido ("proteína · pelo menos") encolhe um pouco antes de ganhar reticências.
            while (label.size.width > limit(labelBottom - CAP * labelSize, labelBottom) - padX && labelSize > 8.5f) {
                labelSize -= 0.5f
                label = measure(labelText, labelStyle())
            }
            val labelRoom = limit(labelBottom - CAP * labelSize, labelBottom) - padX
            if (label.size.width > labelRoom) label = measure(labelText, labelStyle(), labelRoom)
            if (draw) place(label, padX, labelBottom - CAP * labelSize, labelSize)
            return labelBottom - CAP * labelSize - 5f
        }

        /** A proteína numa linha só, no painel: os números e, depois, o rótulo. */
        private fun DrawScope.proteinLine(top: Float, bottom: Float) {
            val p = model.protein ?: return
            val numeric = p.amount.any { it.isDigit() }
            val room = cardRight - 2f * padX
            val text = buildAnnotatedString {
                append(p.amount.uppercase(PtBr))
                withStyle(SpanStyle(color = panelInk.copy(alpha = if (panelShadow != null) 0.84f else 0.62f))) { append(p.rest) }
            }
            var size = floor(min((bottom - top - 8f) / (CAP + 0.13f), unit * 0.17f) * if (numeric) 1f else 0.72f)
            var layout = measure(text, style(StigType.display, size, panelInk, panelShadow))
            while (layout.size.width > room && size > 13f) {
                size -= 1f
                layout = measure(text, style(StigType.display, size, panelInk, panelShadow))
            }
            if (layout.size.width > room) layout = measure(text, style(StigType.display, size, panelInk, panelShadow), room)
            val capTop = top + (bottom - top - CAP * size) / 2f + 1f
            place(layout, padX, capTop, size)
            val x = padX + layout.size.width + 8f
            if (cardRight - padX - x < 40f) return
            val label = measure(
                AnnotatedString(p.label.uppercase(PtBr)),
                style(condensed, labelSize, panelInk.copy(alpha = 0.74f), panelShadow).copy(letterSpacing = 0.06.em),
                cardRight - padX - x,
            )
            place(label, x, capTop + CAP * size - CAP * labelSize, labelSize)
        }

        /** O texto de apoio no painel, de lado a lado, quando o Stig não tem raios. */
        private fun DrawScope.panelDetail(top: Float, bottom: Float) {
            val text = AnnotatedString(model.detail ?: return)
            val look = style(condensed, detailSize, panelInk.copy(alpha = 0.9f), panelShadow)
            val room = cardRight - 2f * padX
            var layout = measure(text, look, room)
            if (layout.hasVisualOverflow && bottom - top >= (CAP + 1.16f + DESC) * detailSize + 7f) {
                layout = measure(text, look, room, maxLines = 2, softWrap = true)
            }
            val height = CAP * detailSize + (layout.lineCount - 1) * detailSize * 1.16f
            place(layout, padX, top + (bottom - top - height) / 2f + 1f, detailSize)
        }

        /** Título em caixa alta no topo e, se couber, o texto de apoio. Tudo acima de [limit]. */
        private fun DrawScope.headline(limit: Float, draw: Boolean): Boolean {
            val top = darkTop
            val detail = model.detail.takeUnless { detailInPanel }
            val lineHeight = detailSize * 1.16f
            val gap = detailSize * 0.42f + 2f
            fun detailTop(titleBottom: Float) = titleBottom + gap
            fun detailBottom(titleBottom: Float, lines: Int) = detailTop(titleBottom) + CAP * detailSize + (lines - 1) * lineHeight + DESC * detailSize

            class Title(val layout: TextLayoutResult, val size: Float, val bottom: Float)

            // O título em uma linha ou nas duas linhas marcadas: vale a versão que ficar maior
            // deixando [lines] linhas de apoio embaixo.
            fun title(lines: Int): Title? {
                val forms = listOf(model.title.replace('\n', ' '), model.title).distinct()
                val biggest = if (row) ((limit - top) * if (lines == 0 && detail == null) 0.6f else 0.5f).coerceIn(20f, 50f) else (unit * 0.27f).coerceIn(22f, 64f)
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
                        if (end <= limit && layout.size.width <= limitX(top, bottom) - padX) {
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
                    support = measure(text, detailStyle, limitX(detailTop(t.bottom), detailBottom(t.bottom, n)) - padX, maxLines = n, softWrap = true)
                    if (!support.hasVisualOverflow) break
                }
            }
            if (chosen == null) chosen = free
            if (chosen == null) {
                // Não coube nem no menor tamanho: uma linha, com reticências.
                val size = 13f
                val layout = measure(AnnotatedString(model.title.replace('\n', ' ').uppercase(PtBr)), style(StigType.display, size), limitX(top, top + size) - padX)
                chosen = Title(layout, size, top + size)
            }
            if (draw) {
                place(chosen.layout, padX, top, chosen.size)
                support?.let { place(it, padX, detailTop(chosen.bottom), detailSize) }
            }
            // Cabe inteiro? Vale para escolher o tamanho dos números da proteína.
            return detail == null || support?.hasVisualOverflow == false
        }

        /** No widget pequeno, o título vai no painel laranja, embaixo do Stig. */
        private fun DrawScope.panelTitle() {
            val top = base + 7f
            val bottom = h - 7f
            val width = cardRight - 2f * padX
            // A cedilha desce abaixo da linha do título: a folga cobre isso.
            val gap = 8.5f
            // Embaixo do título, o texto de apoio: uma linha, ou duas se o painel for alto.
            val support = model.detail?.takeIf { posterDetail }?.let {
                val look = style(condensed, detailSize, panelInk.copy(alpha = 0.9f), panelShadow)
                val one = measure(AnnotatedString(it), look, width)
                if (one.hasVisualOverflow && bottom - top >= 62f) measure(AnnotatedString(it), look, width, maxLines = 2, softWrap = true) else one
            }
            val supportH = if (support == null) 0f else gap + (CAP + DESC) * detailSize + (support.lineCount - 1) * detailSize * 1.16f
            val room = bottom - top - supportH
            var best: TextLayoutResult? = null
            var bestSize = 0f
            var bestHeight = 0f
            for (form in listOf(model.title.replace('\n', ' '), model.title).distinct()) {
                val text = AnnotatedString(form.uppercase(PtBr))
                val rows = form.count { it == '\n' } + 1
                var size = 46f
                while (size >= 11f) {
                    val layout = measure(text, style(StigType.display, size, panelInk, panelShadow), maxLines = rows, softWrap = rows > 1)
                    val height = CAP * size + (layout.lastBaseline - layout.firstBaseline)
                    if (height <= room && layout.size.width <= width) {
                        if (size > bestSize) {
                            best = layout
                            bestSize = size
                            bestHeight = height
                        }
                        break
                    }
                    size -= 1f
                }
            }
            if (best == null) {
                bestSize = 11f
                bestHeight = CAP * bestSize
                best = measure(AnnotatedString(model.title.replace('\n', ' ').uppercase(PtBr)), style(StigType.display, bestSize, panelInk, panelShadow), width)
            }
            val start = top + (room - bestHeight) / 2f
            place(best, padX, start, bestSize)
            support?.let { place(it, padX, start + bestHeight + gap, detailSize) }
        }

        /** A linha de baixo, sobre o painel laranja: o treino à esquerda e a sequência à direita. */
        private fun DrawScope.band() {
            if (model.footer == null && model.streak == null) return
            val size = (bandH * 0.42f).coerceIn(10.5f, 14f)
            val look = condensed.copy(fontSize = size.sp, color = panelInk, letterSpacing = 0.03.em, shadow = panelShadow)
            val capTop = bandTop + (h - bandTop - CAP * size) / 2f - if (painted) 0f else 1f
            var free = cardRight - 2f * padX
            model.streak?.let {
                val layout = measure(AnnotatedString(it.uppercase(PtBr)), look, free)
                place(layout, cardRight - padX - layout.size.width, capTop, size)
                free -= layout.size.width + 12f
            }
            model.footer?.let {
                if (free > 24f) place(measure(AnnotatedString(it.uppercase(PtBr)), look, free), padX, capTop, size)
            }
        }
    }
}
