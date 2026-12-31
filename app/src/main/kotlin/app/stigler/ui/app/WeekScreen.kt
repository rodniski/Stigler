package app.stigler.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.menu.RayState
import app.stigler.core.workout.WorkoutPlan
import app.stigler.ui.AppUi
import app.stigler.ui.MenuLine
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.Chip
import app.stigler.ui.stig.DayTile
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.FoodSticker
import app.stigler.ui.stig.NoDataLegend
import app.stigler.ui.stig.Note
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.stig.StatTile
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/** Semana: custo e nutrientes de cada dia, treinos, banidos e a geração do cardápio. */
@Composable
internal fun ColumnScope.WeekScreen(
    ui: AppUi,
    busy: Boolean,
    onBack: () -> Unit,
    onFood: (MenuLine) -> Unit,
    onGenerate: () -> Unit,
    onShopping: () -> Unit,
    onUnban: (String) -> Unit,
    onWorkout: (WorkoutPlan) -> Unit,
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val days = ui.days
    val day = days.getOrNull(selected) ?: days.firstOrNull()
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column {
            DisplayText("Semana")
            Text("toque num dia para ver o cardápio", style = StigType.body.copy(fontSize = 13.5.sp), color = StigColors.ink)
        }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val withMenu = days.filter { it.hasMenu }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            for (row in 0 until 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    for (col in 0 until 4) {
                        val i = row * 4 + col
                        val d = days.getOrNull(i)
                        if (d != null) {
                            DayTile(
                                if (i == 0) "Hoje" else weekdayShort(d.date),
                                if (d.hasMenu) money(d.cost) else "sem cardápio",
                                i,
                                awake = i == 0,
                                selected = i == selected,
                                onClick = { selected = i },
                                modifier = Modifier.weight(1f),
                            )
                        } else if (i == days.size) {
                            Column(
                                Modifier.weight(1f).aspectRatio(1f / 1.12f).background(StigColors.ink, RoundedCornerShape(22.dp)).padding(4.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                DisplayText("${withMenu.size} dias", fontSize = 20.sp, color = StigColors.cream)
                                Text(
                                    if (withMenu.isEmpty()) "sem\ncardápio" else "média de\n${money(withMenu.sumOf { it.cost } / withMenu.size)}",
                                    style = StigType.label.copy(fontSize = 11.5.sp, lineHeight = 13.sp),
                                    color = StigColors.cream,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (day != null && day.hasMenu) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                StatTile(money(day.cost), "custo do dia", StigColors.sun, Modifier.weight(1.25f), large = true)
                StatTile(day.protein?.let { "${num(it)} g" } ?: "sem dado", "proteína", StigColors.food(6), Modifier.weight(1f))
                StatTile(day.kcal?.let { num(it) } ?: "sem dado", "kcal", StigColors.food(5), Modifier.weight(1f))
            }
            if (day.offTargets.isNotEmpty()) {
                // Com muitas metas, um dia antigo pode destoar de várias: as três primeiras e quantas mais.
                val more = day.offTargets.size - 3
                val list = day.offTargets.take(3).joinToString("; ") {
                    "${inSentence(it.nutrient.name)} ${num(it.amount)} ${it.nutrient.unit} (${if (it.above) "máximo" else "mínimo"} ${num(it.limit)})"
                } + if (more > 0) "; e mais $more" else ""
                NoDataLegend(
                    "Este dia não segue as metas de agora: $list. Ele ficou de um plano anterior. " +
                        if (day.anyEaten) "Como já tem refeição registrada, o app não refaz este dia." else "Toque em Montar de novo para refazer.",
                )
            }
            val noData = ui.rays.filter { it.state == RayState.NO_DATA }.map { inSentence(it.nutrient.name) }
            if (noData.isNotEmpty()) {
                NoDataLegend("Sem dado na tabela: ${listInSentence(noData, limit = 6)}. ${if (noData.size == 1) "Não entra" else "Não entram"} como zero.")
            }
            day.meals.filter { !it.empty }.forEach { meal ->
                val which = meal.meal.label + if (meal.eaten) " · registrado" else ""
                val dish = meal.recipe?.title
                if (dish == null) {
                    DisplayText(which, fontSize = 24.sp)
                } else {
                    // O prato é a manchete; qual refeição é fica na linha miúda de cima.
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(which.uppercase(), style = StigType.label, color = StigColors.ink)
                        DisplayText(dish, fontSize = if (dish.length <= 30) 24.sp else 20.sp, maxLines = 2)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    meal.lines.chunked(4).forEach { line ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            line.forEach { f ->
                                FoodSticker(f.shortName, f.grams, colorIndex(f.foodId), shapeIndex(f.foodId), onClick = { onFood(f) }, modifier = Modifier.weight(1f), locked = f.locked)
                            }
                            repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            Text(
                "Toque num alimento para travar, banir ou informar o preço que você paga.",
                style = StigType.body.copy(fontSize = 12.5.sp),
                color = StigColors.ink,
            )
        } else if (ui.hasFoods) {
            Note("Este dia não tem cardápio. Monte a semana no botão abaixo: sai o mais barato que fecha todas as metas. Se não der para fechar, eu aviso em vez de afrouxar a meta.")
        }
        val routine = ui.routine
        if (routine != null) {
            DisplayText("Treinos da semana", fontSize = 24.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                routine.workouts.forEach { w ->
                    val ok = w.id in ui.weekWorkoutsDone
                    Chip(if (ok) "${w.name} ✓" else w.name, onClick = { onWorkout(w) }, modifier = Modifier.weight(1f), selected = ok)
                }
            }
            Text(
                "A semana fecha quando você faz todos os treinos da ficha, de segunda a domingo.",
                style = StigType.body.copy(fontSize = 12.5.sp),
                color = StigColors.ink,
            )
        }
        if (ui.banned.isNotEmpty()) {
            DisplayText("Banidos", fontSize = 24.sp)
            ui.banned.chunked(2).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    line.forEach { f -> Chip("voltar", onClick = { onUnban(f.id) }, strikethrough = f.shortName) }
                }
            }
        }
        if (ui.hasFoods) {
            BigButton(if (busy) "Montando…" else if (withMenu.isEmpty()) "Montar cardápio" else "Montar de novo", onClick = onGenerate, enabled = !busy)
            if (ui.shopping.isNotEmpty()) BigButton("Lista de compras", onClick = onShopping, style = BigButtonStyle.CREAM)
            Text(
                "Montar de novo não mexe nos dias com refeição registrada nem nos alimentos travados.",
                style = StigType.body.copy(fontSize = 12.5.sp),
                color = StigColors.ink,
            )
        }
    }
}
