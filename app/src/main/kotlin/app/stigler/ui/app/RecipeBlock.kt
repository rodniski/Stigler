package app.stigler.ui.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.recipe.Recipe
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/**
 * A refeição como prato: situação e preço numa linha miúda, o nome do prato como manchete e o
 * "Como fazer", que abre os passos no toque.
 *
 * A lista de alimentos com gramas só aparece com [showFoods]: antes do registro, os bichinhos da
 * cena já mostram cada alimento, e a lista só faria o painel crescer e apertar a cena. Para o
 * leitor de tela ela está sempre na descrição do nome do prato.
 *
 * Sem receita (prato vazio), a manchete é a própria situação e [foods] é o recado da tela.
 */
@Composable
internal fun RecipeBlock(recipe: Recipe?, status: String, price: String?, foods: String, showFoods: Boolean, modifier: Modifier = Modifier) {
    var open by rememberSaveable(recipe?.title) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (recipe == null) {
                DisplayText(status, modifier = Modifier.weight(1f), color = StigColors.cream)
            } else {
                Text(status.uppercase(), style = StigType.label, color = StigColors.ink, modifier = Modifier.weight(1f))
            }
            if (price != null) Text(price, style = StigType.label, color = StigColors.ink)
        }
        if (recipe != null) {
            DisplayText(
                recipe.title,
                modifier = Modifier.semantics { contentDescription = "${recipe.title}. $foods" },
                fontSize = dishTitleSize(recipe.title),
                color = StigColors.cream,
                maxLines = 2,
            )
        }
        if (recipe == null || (showFoods && !open)) {
            Text(foods, style = StigType.body.copy(fontSize = 13.sp), color = StigColors.ink, modifier = Modifier.heightIn(min = if (recipe == null) 36.dp else 0.dp))
        }
        if (recipe != null) {
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClickLabel = if (open) "Fechar o preparo" else "Abrir o preparo") { open = !open }
                    .semantics { stateDescription = if (open) "aberto" else "fechado" }
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Como fazer",
                    style = StigType.body.copy(fontWeight = FontWeight.W800, textDecoration = TextDecoration.Underline),
                    color = StigColors.ink,
                )
                Text(recipe.time, style = StigType.body.copy(fontSize = 13.sp), color = StigColors.ink)
                // A setinha é só desenho: o leitor de tela já ouve "aberto" ou "fechado".
                Text(if (open) "▴" else "▾", style = StigType.body.copy(fontWeight = FontWeight.W900), color = StigColors.ink, modifier = Modifier.clearAndSetSemantics { })
            }
            AnimatedVisibility(open) { RecipeSteps(recipe) }
        }
    }
}

/**
 * Os passos, numa área de altura limitada que rola por dentro: o painel não empurra a cena para
 * fora da tela nem esconde o botão de comer. Onde ainda há texto para lá da borda, a borda
 * esmaece, para a última linha não parecer cortada e ficar claro que a lista continua.
 */
@Composable
private fun RecipeSteps(recipe: Recipe) {
    val scroll = rememberScrollState()
    // Pouco mais de um quinto da altura da tela, para a cena dos bichinhos continuar com espaço.
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.22f).coerceIn(120f, 200f).dp
    Column(
        Modifier
            .heightIn(max = maxHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val edge = 30.dp.toPx().coerceAtMost(size.height / 2f)
                if (scroll.canScrollBackward) {
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = edge), blendMode = BlendMode.DstIn)
                }
                if (scroll.canScrollForward) {
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - edge, endY = size.height),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
            .verticalScroll(scroll)
            .padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text(Recipe.LABEL.uppercase(), style = StigType.label, color = StigColors.ink)
        recipe.steps.forEachIndexed { i, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${i + 1}", style = StigType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.W900), color = StigColors.cream, modifier = Modifier.width(14.dp))
                Text(step, style = StigType.body.copy(fontSize = 14.sp, lineHeight = 19.sp), color = StigColors.ink)
            }
        }
        Text(Recipe.NOTE, style = StigType.body.copy(fontSize = 12.sp, lineHeight = 16.sp), color = StigColors.ink)
    }
}

/**
 * Tamanho da letra do nome do prato para ele caber em duas linhas na largura de um celular. O
 * construtor de receitas não passa de 50 letras; nome curto ganha letra maior.
 */
internal fun dishTitleSize(title: String): TextUnit = when {
    title.length <= 20 -> 30.sp
    title.length <= 38 -> 24.sp
    else -> 20.sp
}
