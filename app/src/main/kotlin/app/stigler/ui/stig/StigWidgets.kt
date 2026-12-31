package app.stigler.ui.stig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import java.util.Locale

private val PtBr = Locale.forLanguageTag("pt-BR")

/**
 * Toque com a resposta do protótipo: o controle encolhe um pouco ao ser apertado (sem onda de
 * tinta) e ganha um contorno de tinta quando recebe foco pelo teclado.
 */
@Composable
private fun Modifier.stigClick(
    shape: Shape,
    pressedScale: Float,
    role: Role = Role.Button,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "aperto",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(if (focused) Modifier.border(3.dp, StigColors.ink, shape) else Modifier)
        .clip(shape)
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
}

// ---------------------------------------------------------------------------------------------
// Texto
// ---------------------------------------------------------------------------------------------

/**
 * Título do Stigler: Archivo estreita, peso 900, sempre em CAIXA ALTA (a conversão é feita aqui,
 * passe o texto normal). Marca-se como cabeçalho para o leitor de tela.
 */
@Composable
fun DisplayText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 34.sp,
    color: Color = StigColors.ink,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        // Tudo em caixa alta, menos a unidade de gramas depois de um número ("75 g").
        text = text.uppercase(PtBr).replace(Regex("(?<=\\d) G$"), " g"),
        modifier = modifier.semantics { heading() },
        style = StigType.display.copy(fontSize = fontSize),
        color = color,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Link de texto sublinhado ("Receita", "Progressão", "Desfazer"), com alvo de toque de 48 dp. */
@Composable
fun LinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = StigColors.ink,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .stigClick(RoundedCornerShape(10.dp), 0.95f, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = StigType.body.copy(fontWeight = FontWeight.W800, textDecoration = TextDecoration.Underline), color = color)
    }
}

/** Recado sobre fundo de véu ("No app, o próximo exercício seria…"). */
@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .fillMaxWidth()
            .background(StigColors.veil, RoundedCornerShape(16.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        style = StigType.body.copy(fontSize = 13.5.sp),
        color = StigColors.ink,
    )
}

// ---------------------------------------------------------------------------------------------
// Botões
// ---------------------------------------------------------------------------------------------

/** Variantes do [BigButton]. */
enum class BigButtonStyle {
    /** Pílula de tinta com texto creme: a ação principal da tela. */
    PRIMARY,

    /** Véu de tinta com texto de tinta, mais baixo: ação secundária. */
    ALT,

    /** Creme com texto de tinta: ação neutra dentro de folha. */
    CREAM,

    /** Rubi com texto creme: ação destrutiva (banir). */
    RUBI,
}

/**
 * Botão grande em pílula. [badge] é o selo amarelo ao lado do texto ("+50 XP").
 * Altura mínima de 60 dp (50 dp na variante [BigButtonStyle.ALT]).
 */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    style: BigButtonStyle = BigButtonStyle.PRIMARY,
    enabled: Boolean = true,
) {
    val bg = when (style) {
        BigButtonStyle.PRIMARY -> StigColors.ink
        BigButtonStyle.ALT -> StigColors.veil
        BigButtonStyle.CREAM -> StigColors.cream
        BigButtonStyle.RUBI -> StigColors.rubi
    }
    val fg = when (style) {
        BigButtonStyle.PRIMARY, BigButtonStyle.RUBI -> StigColors.cream
        BigButtonStyle.ALT, BigButtonStyle.CREAM -> StigColors.ink
    }
    val alt = style == BigButtonStyle.ALT
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (alt) 50.dp else 60.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .stigClick(shape, 0.96f, enabled = enabled, onClick = onClick)
            .background(bg)
            .padding(horizontal = 18.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = StigType.button.copy(fontSize = if (alt) 15.5.sp else 18.sp),
            color = fg,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (badge != null) {
            Text(
                badge,
                modifier = Modifier
                    .background(StigColors.sun, RoundedCornerShape(11.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                style = StigType.button.copy(fontSize = 12.5.sp),
                color = StigColors.ink,
                maxLines = 1,
            )
        }
    }
}

/** Ícones do [RoundButton]. */
enum class RoundIcon { BACK, CLOSE }

/**
 * Botão redondo de tinta de 48 dp com seta de voltar ou X de fechar.
 * [contentDescription] é obrigatório: o botão não tem texto.
 */
@Composable
fun RoundButton(
    icon: RoundIcon,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(48.dp)
            .stigClick(CircleShape, 0.92f, onClick = onClick)
            .background(StigColors.ink)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val u = size.width / 24f
            val stroke = Stroke(width = 2.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (icon) {
                RoundIcon.BACK -> {
                    val p = Path().apply {
                        moveTo(14.5f * u, 5f * u)
                        lineTo(7.5f * u, 12f * u)
                        lineTo(14.5f * u, 19f * u)
                    }
                    drawPath(p, StigColors.cream, style = stroke)
                }
                RoundIcon.CLOSE -> {
                    drawLine(StigColors.cream, Offset(6f * u, 6f * u), Offset(18f * u, 18f * u), 2.8f * u, StrokeCap.Round)
                    drawLine(StigColors.cream, Offset(18f * u, 6f * u), Offset(6f * u, 18f * u), 2.8f * u, StrokeCap.Round)
                }
            }
        }
    }
}

/** Pílula creme translúcida do topo ("2 sem", "R$ 27,86"). Sem [onClick] vira só um rótulo. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.stigClick(shape, 0.95f, onClick = onClick) else Modifier.clip(shape))
            .background(StigColors.creamPill)
            .padding(horizontal = 13.dp)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = StigType.body.copy(fontWeight = FontWeight.W800, fontSize = 14.5.sp), color = StigColors.ink, maxLines = 1)
    }
}

/**
 * Pílula de XP do topo: nível no círculo amarelo, "340 de 500 XP" e a barra de progresso.
 *
 * @param progress fração da barra; por padrão `xp / xpForNext`. Passe um valor próprio para
 *   segurar a barra até as faíscas do `StigController.flyXp` chegarem.
 */
@Composable
fun XpPill(
    level: Int,
    xp: Int,
    xpForNext: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = if (xpForNext > 0) xp / xpForNext.toFloat() else 0f,
) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700), label = "xp")
    Row(
        modifier
            .heightIn(min = 48.dp)
            .stigClick(RoundedCornerShape(24.dp), 0.95f, onClick = onClick)
            .background(StigColors.ink)
            .padding(start = 5.dp, end = 14.dp)
            .clearAndSetSemantics {
                contentDescription = "Nível $level, $xp de $xpForNext XP. Ver XP"
                progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
            },
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(StigColors.sun, CircleShape), contentAlignment = Alignment.Center) {
            Text("$level", style = StigType.body.copy(fontWeight = FontWeight.W900, fontSize = 18.sp), color = StigColors.ink)
        }
        Column {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.W900, fontSize = 14.sp)) { append("$xp") }
                    append(" de $xpForNext XP")
                },
                style = StigType.body.copy(fontWeight = FontWeight.W700, fontSize = 12.5.sp, lineHeight = 15.sp),
                color = StigColors.cream,
                maxLines = 1,
            )
            Box(
                Modifier
                    .padding(top = 3.dp)
                    .size(84.dp, 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(StigColors.cream.copy(alpha = 0.25f)),
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown).background(StigColors.sun, RoundedCornerShape(3.dp)))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Chips
// ---------------------------------------------------------------------------------------------

/** Estado de um momento do dia ou de uma série: já feito, é o de agora, fica para depois. */
enum class MomentState(internal val caption: String) {
    DONE("feito"),
    NOW("agora"),
    LATER("depois"),
}

private fun MomentState.background(): Color = when (this) {
    MomentState.DONE -> StigColors.creamDone
    MomentState.NOW -> StigColors.sun
    MomentState.LATER -> StigColors.veil
}

/** Chip de momento do dia ("Almoço · feito", "Treino A · agora", "Jantar · depois"). */
@Composable
fun MomentChip(
    label: String,
    state: MomentState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    Column(
        modifier
            .heightIn(min = 48.dp)
            .stigClick(RoundedCornerShape(16.dp), 0.94f, onClick = onClick)
            .background(state.background())
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                stateDescription = state.caption
                // Rótulo curto na tela ("Lanche"), nome inteiro para o leitor de tela.
                if (description != null && description != label) contentDescription = description
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = StigType.chip, color = StigColors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            state.caption,
            style = StigType.label.copy(fontSize = 10.5.sp),
            color = StigColors.ink.copy(alpha = 0.85f),
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/** Chip simples em pílula; [selected] pinta de amarelo. */
@Composable
fun Chip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    strikethrough: String? = null,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .stigClick(RoundedCornerShape(24.dp), 0.95f, onClick = onClick)
            .background(if (selected) StigColors.sun else StigColors.veil)
            .padding(horizontal = 14.dp)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            buildAnnotatedString {
                if (strikethrough != null) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(strikethrough) }
                    append(" · ")
                }
                append(text)
            },
            style = StigType.label.copy(fontSize = 13.sp),
            color = StigColors.ink,
            maxLines = 1,
        )
    }
}

/** Uma série na fileira do treino. */
@Immutable
data class SetChipUi(
    /** "16 kg × 10" (ou "× 10" no peso do corpo). */
    val title: String,
    /** "série 1". O estado feito acrescenta " · feita". */
    val caption: String,
    val state: MomentState,
)

/** Fileira das séries: feita (creme), a de agora (amarelo) e as próximas (véu). */
@Composable
fun SetChips(sets: List<SetChipUi>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        sets.forEach { set ->
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .background(
                        if (set.state == MomentState.DONE) StigColors.cream.copy(alpha = 0.34f) else set.state.background(),
                        RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .semantics(mergeDescendants = true) {
                        if (set.state == MomentState.NOW) stateDescription = "série atual"
                    },
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    set.title,
                    style = StigType.chip.copy(fontWeight = FontWeight.W900, fontSize = 16.sp),
                    color = StigColors.ink,
                    maxLines = 1,
                )
                Text(
                    if (set.state == MomentState.DONE) "${set.caption} · feita" else set.caption,
                    style = StigType.label.copy(fontSize = 11.5.sp),
                    color = StigColors.ink,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Seletor de quantas repetições sobraram (RIR), de 0 a 4. Cada bolinha tem 48 dp.
 */
@Composable
fun RirChips(selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("RIR\nsobrando", style = StigType.label.copy(lineHeight = 14.sp), color = StigColors.ink, modifier = Modifier.weight(1f))
        for (n in 0..4) {
            val on = selected == n
            Box(
                Modifier
                    .size(48.dp)
                    .stigClick(CircleShape, 0.9f, role = Role.RadioButton, onClick = { onSelect(n) })
                    .background(if (on) StigColors.sun else StigColors.veil)
                    .semantics {
                        this.selected = on
                        contentDescription = "RIR $n"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$n",
                    style = StigType.body.copy(fontWeight = FontWeight.W900, fontSize = 16.sp),
                    color = StigColors.ink,
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
    }
}

/**
 * Passo a passo: rótulo em cima, e embaixo "−  valor  +" com botões redondos de 48 dp.
 * O valor é texto pronto (quem formata é quem chama); muda de cor com [valueColor].
 */
@Composable
fun Stepper(
    label: String,
    value: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    valueColor: Color = StigColors.cream,
) {
    Column(modifier) {
        Text(label, style = StigType.label, color = StigColors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 3.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", "Menos $label", onDecrement)
            Text(
                value,
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "$label: $value"
                        liveRegion = LiveRegionMode.Polite
                    },
                style = StigType.display.copy(fontSize = 38.sp),
                color = valueColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            StepButton("+", "Mais $label", onIncrement)
        }
    }
}

@Composable
private fun StepButton(sign: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .stigClick(CircleShape, 0.88f, onClick = onClick)
            .background(StigColors.veil)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            sign,
            style = StigType.body.copy(fontWeight = FontWeight.W700, fontSize = 26.sp, lineHeight = 26.sp),
            color = StigColors.ink,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Carinhas, adesivos de comida, dias e números
// ---------------------------------------------------------------------------------------------

/** A carinha dos adesivos: dois olhos e um sorriso; dormindo, os olhos viram dois arcos. */
@Composable
fun StigFace(asleep: Boolean, modifier: Modifier = Modifier, color: Color = StigColors.ink) {
    Canvas(modifier.aspectRatio(40f / 30f)) {
        val u = size.width / 40f
        val stroke = Stroke(width = 3f * u, cap = StrokeCap.Round)
        val p = Path()
        if (asleep) {
            p.moveTo(7f * u, 11f * u)
            p.quadraticTo(11.5f * u, 15f * u, 16f * u, 11f * u)
            p.moveTo(24f * u, 11f * u)
            p.quadraticTo(28.5f * u, 15f * u, 33f * u, 11f * u)
        } else {
            drawCircle(color, 4f * u, Offset(11.5f * u, 10f * u))
            drawCircle(color, 4f * u, Offset(28.5f * u, 10f * u))
        }
        p.moveTo(15f * u, 21f * u)
        p.quadraticTo(20f * u, 25.5f * u, 25f * u, 21f * u)
        drawPath(p, color, style = stroke)
    }
}

/** Forma do adesivo para um `shapeIndex` (as mesmas cinco formas dos bichinhos da arena). */
private fun stickerShape(shapeIndex: Int): Shape = when (Math.floorMod(shapeIndex, 5)) {
    0 -> CircleShape
    1 -> RoundedCornerShape(34)
    2 -> RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 38, bottomStartPercent = 38)
    3 -> RoundedCornerShape(42)
    else -> CircleShape
}

/**
 * Adesivo de comida da semana: bichinho com carinha, gramas e nome. Toque abre as ações.
 *
 * @param colorIndex índice em [StigColors.foods]; @param shapeIndex forma (0 a 4).
 * @param locked mostra o cadeado de "travado neste dia".
 */
@Composable
fun FoodSticker(
    label: String,
    grams: Int,
    colorIndex: Int,
    shapeIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    contentDescription: String = "$label, $grams gramas" + if (locked) ", travado" else "",
) {
    Column(
        modifier
            .heightIn(min = 96.dp)
            .widthIn(min = 56.dp)
            .stigClick(RoundedCornerShape(14.dp), 0.9f, onClickLabel = "abrir ações", onClick = onClick)
            .clearAndSetSemantics { this.contentDescription = contentDescription },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(54.dp).background(StigColors.food(colorIndex), stickerShape(shapeIndex)),
                contentAlignment = Alignment.Center,
            ) {
                StigFace(asleep = false, modifier = Modifier.width(34.dp))
            }
            if (locked) LockBadge(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-3).dp))
        }
        Text(
            "$grams g",
            style = StigType.body.copy(fontWeight = FontWeight.W900, fontSize = 14.sp, lineHeight = 16.sp),
            color = StigColors.ink,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            label,
            style = StigType.label.copy(fontSize = 11.5.sp, lineHeight = 13.sp),
            color = StigColors.ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LockBadge(modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val u = size.width / 22f
        drawCircle(StigColors.ink)
        drawRoundRect(StigColors.cream, Offset(6.5f * u, 10f * u), Size(9f * u, 6.5f * u), CornerRadius(1.2f * u))
        drawArc(
            StigColors.cream,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(8f * u, 5.5f * u),
            size = Size(6f * u, 7f * u),
            style = Stroke(1.8f * u, cap = StrokeCap.Round),
        )
    }
}

/**
 * Quadradinho de um dia da semana: carinha acordada (hoje) ou dormindo (os outros dias), nome do
 * dia e uma legenda (o custo). [selected] ganha contorno de tinta e cresce um pouco.
 */
@Composable
fun DayTile(
    label: String,
    caption: String,
    colorIndex: Int,
    awake: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val scale by animateFloatAsState(if (selected) 1.04f else 1f, label = "dia")
    Column(
        modifier
            .aspectRatio(1f / 1.12f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .stigClick(shape, 0.95f, role = Role.Tab, onClick = onClick)
            .background(StigColors.day(colorIndex))
            .then(if (selected) Modifier.border(3.5.dp, StigColors.ink, shape) else Modifier)
            .semantics(mergeDescendants = true) { this.selected = selected },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StigFace(asleep = !awake, modifier = Modifier.fillMaxWidth(0.44f).padding(bottom = 2.dp))
        Text(label, style = StigType.body.copy(fontWeight = FontWeight.W900, fontSize = 15.sp, lineHeight = 17.sp), color = StigColors.ink, maxLines = 1)
        Text(caption, style = StigType.label.copy(fontSize = 11.5.sp, lineHeight = 13.sp), color = StigColors.ink, maxLines = 1)
    }
}

/** Número grande com legenda sobre um bloco de cor ("R$ 27,86 · custo do dia"). */
@Composable
fun StatTile(
    value: String,
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    contentColor: Color = StigColors.ink,
) {
    Column(
        modifier
            .background(color, RoundedCornerShape(20.dp))
            .padding(start = 12.dp, end = 12.dp, top = 11.dp, bottom = 12.dp)
            .semantics(mergeDescendants = true) { },
    ) {
        Text(
            // A unidade de gramas fica minúscula ("164 g"), como no resto do app.
            value.uppercase(PtBr).replace(Regex("(?<=\\d) G$"), " g"),
            // Valor comprido (ex.: "R$ 118,98") encolhe para caber no cartão, em vez de cortar.
            style = StigType.display.copy(
                fontSize = when {
                    value.length >= 9 -> if (large) 22.sp else 18.sp
                    value.length >= 7 -> if (large) 25.sp else 21.sp
                    else -> if (large) 29.sp else 24.sp
                },
            ),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
        Text(label, style = StigType.label, color = contentColor)
    }
}

/** Legenda do raio sem dado: um tracinho tracejado e a explicação. */
@Composable
fun NoDataLegend(text: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp, 14.dp).drawBehind {
                val inset = 1.dp.toPx()
                drawRoundRect(
                    StigColors.ink,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(size.height / 2f),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.5.dp.toPx()))),
                )
            },
        )
        Text(text, style = StigType.body.copy(fontSize = 13.sp), color = StigColors.ink)
    }
}

// ---------------------------------------------------------------------------------------------
// Folha, aviso e clarão
// ---------------------------------------------------------------------------------------------

/**
 * Folha de baixo: véu escuro, cantos de 30 dp em cima, cor de papel, título em caixa alta e botão
 * de fechar. Ocupa no máximo 84% da altura e rola por dentro. Coloque como último filho de um
 * `Box` que ocupa a tela; tocar no véu chama [onClose].
 */
@Composable
fun StigSheet(
    visible: Boolean,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val maxSheet = maxHeight * 0.84f
        AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(StigColors.scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "fechar",
                        onClick = onClose,
                    ),
            )
        }
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(360)) { it },
            exit = slideOutVertically(tween(220)) { it },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxSheet)
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(StigColors.bgPaper)
                    // a folha engole o toque para ele não cair no véu
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .semantics { paneTitle = title },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DisplayText(title, Modifier.weight(1f), fontSize = 26.sp)
                    RoundButton(RoundIcon.CLOSE, "Fechar", onClose)
                }
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * Aviso no topo da tela ("Banido: Moela"), com "Desfazer" opcional. Só o botão recebe toque: o
 * resto da tela continua funcionando por baixo. Quem controla o tempo na tela é quem chama.
 */
@Composable
fun StigToast(
    message: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
    onUndo: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        visible,
        modifier = modifier.fillMaxWidth(),
        enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { -it / 3 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { -it / 3 },
    ) {
        Row(
            Modifier
                .statusBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp)
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .background(StigColors.ink, RoundedCornerShape(22.dp))
                .padding(start = 18.dp, end = 8.dp, top = 3.dp, bottom = 3.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, style = StigType.body.copy(fontWeight = FontWeight.W700), color = StigColors.cream, modifier = Modifier.weight(1f))
            if (onUndo != null) LinkButton("Desfazer", onUndo, color = StigColors.sun)
        }
    }
}

/**
 * Clarão de XP: "+50 XP" gigante com uma legenda em pílula ("Treino A feito"). Não recebe toque.
 * Mostre junto com `StigController.celebrate()` e esconda depois de uns 2,2 s.
 */
@Composable
fun Flash(
    xp: Int,
    caption: String,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible,
        modifier = modifier.fillMaxWidth(),
        enter = fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.5f),
        exit = fadeOut(tween(380)) + slideOutVertically(tween(380)) { -it / 5 },
    ) {
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = "Mais $xp XP. $caption"
                liveRegion = LiveRegionMode.Polite
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row {
                Text("+$xp", modifier = Modifier.alignByBaseline(), style = StigType.display.copy(fontSize = 92.sp), color = StigColors.ink, maxLines = 1)
                Text(" XP", modifier = Modifier.alignByBaseline(), style = StigType.display.copy(fontSize = 34.sp), color = StigColors.ink, maxLines = 1)
            }
            Text(
                caption,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .background(StigColors.ink, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                style = StigType.body.copy(fontWeight = FontWeight.W800, fontSize = 14.sp),
                color = StigColors.cream,
            )
        }
    }
}

/** Bolinhas de progresso do treino: exercícios feitos, o atual e os que faltam. */
@Composable
fun ProgressDots(total: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.clearAndSetSemantics { contentDescription = "Exercício ${current + 1} de $total" },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until total) {
            val now = i == current
            Box(
                Modifier
                    .size(if (now) 20.dp else 12.dp)
                    .then(if (now) Modifier.border(3.dp, StigColors.ink, CircleShape).padding(4.dp) else Modifier)
                    .background(
                        when {
                            i < current -> StigColors.ink
                            now -> StigColors.stig
                            else -> StigColors.ink.copy(alpha = 0.18f)
                        },
                        CircleShape,
                    ),
            )
        }
    }
}

/** Barra de progresso chata (descanso, XP da folha). */
@Composable
fun StigBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 12.dp,
    color: Color = StigColors.cream,
    track: Color = StigColors.veil,
) {
    val f = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(track)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(f, 0f..1f) },
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(color, RoundedCornerShape(height / 2)))
    }
}
