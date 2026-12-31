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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.recipe.Recipe
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/**
 * A refeição como prato: situação e preço numa linha miúda, o nome do prato como manchete, os
 * alimentos com as gramas logo abaixo e o "Como fazer", que abre os passos no toque.
 *
 * Sem receita (prato vazio), a manchete é a própria situação, como era antes.
 */
@Composable
internal fun RecipeBlock(recipe: Recipe?, status: String, price: String?, foods: String, modifier: Modifier = Modifier) {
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
            // Nome comprido de prato ganha letra menor, para caber em três linhas.
            val size = when {
                recipe.title.length <= 22 -> 30.sp
                recipe.title.length <= 48 -> 24.sp
                else -> 20.sp
            }
            DisplayText(recipe.title, fontSize = size, color = StigColors.cream, maxLines = 3)
        }
        // Aberto, os passos já dizem cada alimento com as gramas: a lista some e sobra espaço para ler.
        if (!open) Text(foods, style = StigType.body.copy(fontSize = 13.sp), color = StigColors.ink, modifier = Modifier.heightIn(min = if (recipe == null) 36.dp else 0.dp))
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
            AnimatedVisibility(open) {
                // Com muitos passos a lista rola aqui dentro, para o botão de comer não sair da tela.
                Column(
                    Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState()).padding(bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(Recipe.LABEL.uppercase(), style = StigType.label, color = StigColors.ink)
                    recipe.steps.forEachIndexed { i, step ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${i + 1}", style = StigType.body.copy(fontSize = 14.sp, fontWeight = FontWeight.W900), color = StigColors.cream, modifier = Modifier.width(14.dp))
                            Text(step, style = StigType.body.copy(fontSize = 14.sp, lineHeight = 19.sp), color = StigColors.ink)
                        }
                    }
                    Text(Recipe.NOTE, style = StigType.body.copy(fontSize = 12.sp, lineHeight = 16.sp), color = StigColors.ink, overflow = TextOverflow.Clip)
                }
            }
        }
    }
}
