package app.stigler.ui.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.ui.MealUi
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.LinkButton
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/** Refeição: os alimentos viram bichinhos na cena; aqui ficam o resumo e as ações. */
@Composable
internal fun ColumnScope.MealScreen(
    stage: Modifier,
    meal: MealUi,
    busy: Boolean,
    onBack: () -> Unit,
    onEatAll: () -> Unit,
    onUndo: () -> Unit,
) {
    val eaten = meal.lines.count { it.eaten }
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column {
            DisplayText(meal.meal.label)
            Text(
                when {
                    meal.empty -> "nada neste prato"
                    meal.eaten -> "já registrado"
                    else -> "arraste cada um até a boca, ou toque para travar ou banir"
                },
                style = StigType.body.copy(fontSize = 13.5.sp),
                color = StigColors.ink,
            )
        }
    }
    Spacer(stage.fillMaxWidth().weight(1f))
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DisplayText(
                when {
                    meal.empty -> "Prato vazio"
                    meal.eaten -> "Registrado"
                    eaten > 0 -> "$eaten de ${meal.lines.size}"
                    else -> "Tá na mesa"
                },
                modifier = Modifier.weight(1f),
                color = StigColors.cream,
            )
            if (!meal.empty) Text(money(meal.lines.sumOf { it.cost }), style = StigType.label, color = StigColors.ink)
        }
        Text(
            if (meal.empty) {
                "Este prato ficou sem alimentos. Gere o cardápio de novo na tela da semana. Nada foi registrado."
            } else {
                meal.lines.joinToString(" · ") { "${it.shortName} ${it.grams} g" }
            },
            style = StigType.body.copy(fontSize = 13.sp),
            color = StigColors.ink,
            modifier = Modifier.heightIn(min = 36.dp),
        )
        Spacer(Modifier.height(4.dp))
        if (meal.eaten || meal.empty) {
            BigButton("Voltar para o Stig", onClick = onBack, style = BigButtonStyle.ALT)
            if (meal.eaten) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    LinkButton("Desfazer registro", onUndo)
                }
            }
        } else {
            BigButton("Comer tudo", onClick = onEatAll, enabled = !busy)
        }
    }
}
