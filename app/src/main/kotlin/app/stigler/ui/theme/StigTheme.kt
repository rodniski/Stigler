package app.stigler.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.stigler.R

/**
 * Cores do Stigler. Cor chapada, sem degradê: tinta ameixa no lugar de preto e creme no lugar de
 * branco. Cada tela tem uma cor de fundo inteira (ver os `bg*`), e o corpo laranja do Stig é o
 * painel de baixo.
 */
object StigColors {
    /** Tinta ameixa: texto, traços e botões principais. */
    val ink = Color(0xFF3B1F2B)

    /** Creme: texto sobre tinta e brilho dos olhos. */
    val cream = Color(0xFFFFF4E4)

    /** Laranja do corpo do Stig e do painel de baixo. */
    val stig = Color(0xFFEB5B30)

    /** Amarelo do raio fechado, do selo e do item "agora". */
    val sun = Color(0xFFFFD86B)

    /** Laranja claro do raio em andamento. */
    val prog = Color(0xFFFA8C62)

    /** Interior da boca. */
    val mouth = Color(0xFF6E1C32)

    /** Língua. */
    val tongue = Color(0xFFFF8FA3)

    /** Bochecha (desenhada com 55% de opacidade). */
    val cheek = Color(0xFFFF8A5C)

    /** Vermelho rubi das ações destrutivas (banir). */
    val rubi = Color(0xFFD4483F)

    /** Lilás da faixa da testa. */
    val band = Color(0xFFB9A2F2)

    /** Fundo do início. */
    val bgPink = Color(0xFFF6B4C8)

    /** Fundo do início com o sol inteiro. */
    val bgFull = Color(0xFFFAAABA)

    /** Fundo do prato. */
    val bgMint = Color(0xFF9EDDB8)

    /** Fundo do treino. */
    val bgLilac = Color(0xFFC6B4F2)

    /** Fundo da semana e das folhas. */
    val bgPaper = Color(0xFFFBEBD3)

    /** Fundo atrás do aparelho (só aparece em telas largas). */
    val night = Color(0xFF2A1620)

    /** Véu de tinta a 15% para controles secundários sobre qualquer fundo. */
    val veil = Color(0x263B1F2B)

    /** Véu escuro atrás das folhas. */
    val scrim = Color(0x802A1620)

    /** Creme a 72% das pílulas do topo. */
    val creamPill = Color(0xB8FFF4E4)

    /** Creme a 30% dos itens já feitos sobre o laranja. */
    val creamDone = Color(0x4DFFF4E4)

    /** Paleta dos bichinhos de comida, indexada por `colorIndex`. */
    val foods: List<Color> = listOf(
        Color(0xFFF58FB0),
        Color(0xFFB9A2F2),
        Color(0xFFFFD05A),
        Color(0xFFF4846A),
        Color(0xFFFFF4E4),
        Color(0xFFC9E265),
        Color(0xFFF7B36B),
    )

    /** Paleta dos dias da semana (segunda a domingo). */
    val days: List<Color> = listOf(
        Color(0xFFF58FB0),
        Color(0xFFB9A2F2),
        Color(0xFFFFD05A),
        Color(0xFF7FD3A6),
        Color(0xFFF4846A),
        Color(0xFFC9E265),
        Color(0xFFF7B36B),
    )

    /** Cores do confete. */
    val confetti: List<Color> = listOf(sun, cream, band, Color(0xFFC9E265), Color(0xFFF4846A), ink)

    /** Cor de comida para um índice qualquer (dá a volta na paleta). */
    fun food(index: Int): Color = foods[Math.floorMod(index, foods.size)]

    /** Cor de dia para um índice qualquer (dá a volta na paleta). */
    fun day(index: Int): Color = days[Math.floorMod(index, days.size)]
}

/**
 * Tipografia do Stigler: tudo em Archivo variável (eixos de peso e de largura).
 *
 * [display] é o título gigante: peso 900, largura 78, sempre em caixa alta (quem passa o texto
 * para maiúsculas é o `DisplayText`). [body] é o texto corrido; [chip] usa a variante de largura
 * 88.
 */
object StigType {
    private val weights = listOf(FontWeight.W500, FontWeight.W600, FontWeight.W700, FontWeight.W800, FontWeight.W900)

    private fun family(width: Float): FontFamily = FontFamily(
        weights.map { w ->
            Font(
                resId = R.font.archivo,
                weight = w,
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(w.weight),
                    FontVariation.width(width),
                ),
            )
        },
    )

    /** Archivo na largura normal, pesos de 500 a 900. */
    val bodyFamily: FontFamily = family(100f)

    /** Archivo estreita (largura 78) para o display. */
    val displayFamily: FontFamily = family(78f)

    /** Archivo meio estreita (largura 88) para chips e números de série. */
    val condensedFamily: FontFamily = family(88f)

    /** Título em caixa alta. Ajuste o tamanho com `copy(fontSize = …)`. */
    val display = TextStyle(
        fontFamily = displayFamily,
        fontWeight = FontWeight.W900,
        fontSize = 34.sp,
        lineHeight = 0.94.em,
        letterSpacing = (-0.005).em,
    )

    /** Texto corrido. */
    val body = TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.W600,
        fontSize = 15.sp,
        lineHeight = 1.35.em,
    )

    /** Rótulo de botão. */
    val button = TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.W800,
        fontSize = 18.sp,
        lineHeight = 1.15.em,
    )

    /** Rótulo pequeno (legenda de campo, texto fino). */
    val label = TextStyle(
        fontFamily = bodyFamily,
        fontWeight = FontWeight.W700,
        fontSize = 12.sp,
        lineHeight = 1.2.em,
    )

    /** Texto de chip, meio estreito. */
    val chip = TextStyle(
        fontFamily = condensedFamily,
        fontWeight = FontWeight.W800,
        fontSize = 13.5.sp,
        lineHeight = 1.1.em,
    )
}

private val StiglerColorScheme = lightColorScheme(
    primary = StigColors.ink,
    onPrimary = StigColors.cream,
    primaryContainer = StigColors.sun,
    onPrimaryContainer = StigColors.ink,
    secondary = StigColors.stig,
    onSecondary = StigColors.cream,
    secondaryContainer = Color(0xFFF7D9C4),
    onSecondaryContainer = StigColors.ink,
    tertiary = Color(0xFF7A4B8C),
    onTertiary = StigColors.cream,
    tertiaryContainer = Color(0xFFE2D6F7),
    onTertiaryContainer = StigColors.ink,
    error = StigColors.rubi,
    onError = StigColors.cream,
    errorContainer = Color(0xFFF7D0C8),
    onErrorContainer = StigColors.ink,
    background = StigColors.bgPaper,
    onBackground = StigColors.ink,
    surface = StigColors.bgPaper,
    onSurface = StigColors.ink,
    surfaceVariant = Color(0xFFF1DDC2),
    onSurfaceVariant = Color(0xFF5A3A47),
    surfaceTint = StigColors.ink,
    surfaceContainerLowest = StigColors.cream,
    surfaceContainerLow = Color(0xFFFDF0DC),
    surfaceContainer = Color(0xFFF8E6CC),
    surfaceContainerHigh = Color(0xFFF4E0C4),
    surfaceContainerHighest = Color(0xFFF0DABC),
    inverseSurface = StigColors.ink,
    inverseOnSurface = StigColors.cream,
    inversePrimary = StigColors.sun,
    outline = Color(0xFF8A6E78),
    outlineVariant = Color(0xFFD9C3AE),
    scrim = StigColors.night,
)

private val StiglerTypography: Typography = Typography().let { base ->
    fun TextStyle.archivo(weight: FontWeight) = copy(fontFamily = StigType.bodyFamily, fontWeight = weight)
    fun TextStyle.titulo() = copy(fontFamily = StigType.displayFamily, fontWeight = FontWeight.W900)
    Typography(
        displayLarge = base.displayLarge.titulo(),
        displayMedium = base.displayMedium.titulo(),
        displaySmall = base.displaySmall.titulo(),
        headlineLarge = base.headlineLarge.titulo(),
        headlineMedium = base.headlineMedium.titulo(),
        headlineSmall = base.headlineSmall.titulo(),
        titleLarge = base.titleLarge.archivo(FontWeight.W800),
        titleMedium = base.titleMedium.archivo(FontWeight.W800),
        titleSmall = base.titleSmall.archivo(FontWeight.W700),
        bodyLarge = base.bodyLarge.archivo(FontWeight.W600),
        bodyMedium = base.bodyMedium.archivo(FontWeight.W600),
        bodySmall = base.bodySmall.archivo(FontWeight.W600),
        labelLarge = base.labelLarge.archivo(FontWeight.W800),
        labelMedium = base.labelMedium.archivo(FontWeight.W700),
        labelSmall = base.labelSmall.archivo(FontWeight.W700),
    )
}

/**
 * Tema do app. O Stigler tem identidade própria: não usa a cor dinâmica do sistema e, por
 * enquanto, só existe em tema claro.
 */
@Composable
fun StiglerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = StiglerColorScheme, typography = StiglerTypography, content = content)
}
