package app.stigler.ui.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.model.Meal
import app.stigler.core.xp.XpReason
import app.stigler.ui.AppUi
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.MomentChip
import app.stigler.ui.stig.MomentState
import app.stigler.ui.stig.Pill
import app.stigler.ui.stig.RayUi
import app.stigler.ui.stig.XpPill
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/** Tela inicial: o Stig, os raios do dia e o próximo passo. */
@Composable
internal fun ColumnScope.HomeScreen(
    stage: Modifier,
    ui: AppUi,
    rays: List<RayUi>,
    selectedRay: Int?,
    hideHeadline: Boolean,
    busy: Boolean,
    onMeal: (Meal) -> Unit,
    onGym: () -> Unit,
    onWeek: () -> Unit,
    onData: () -> Unit,
    onGenerate: () -> Unit,
    onImport: () -> Unit,
    onExample: () -> Unit,
    onPoke: () -> Unit,
) {
    val day = ui.day
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XpPill(level = ui.level.level, xp = ui.level.xpInLevel, xpForNext = ui.level.xpForLevel, onClick = onPoke)
        Spacer(Modifier.weight(1f))
        if (ui.streakWeeks > 0) {
            Pill("${ui.streakWeeks} sem", contentDescription = "Sequência de ${ui.streakWeeks} semanas fechadas")
        }
        if (day != null && day.hasMenu) {
            Pill(money(day.cost), contentDescription = "Custo do cardápio de hoje: ${money(day.cost)}")
        }
    }
    val workout = ui.todayWorkout
    Column(
        Modifier.weight(1f).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (!hideHeadline && ui.loaded) {
            val missing = rays.count { it.fraction != null && !it.lit }
            val ray = selectedRay?.let { rays.getOrNull(it) }
            val title = when {
                !ui.hasFoods -> "Comece\npor aqui"
                !ui.hasMenuToday -> "Sem\ncardápio"
                ray != null -> ray.description.substringBefore(":")
                missing > 0 -> if (missing == 1) "Falta\n1 raio" else "Faltam\n$missing raios"
                else -> "Sol\ninteiro!"
            }
            val sub = when {
                !ui.hasFoods -> "Importe seus alimentos e sua ficha em JSON, ou conheça o app com dados de exemplo, que são fictícios."
                !ui.hasMenuToday -> "Gere o cardápio da semana: o solver monta o mais barato que fecha todas as metas."
                ray != null -> ray.description.substringAfter(": ")
                else -> buildString {
                    append(weekdayLong(ui.today))
                    if (workout != null) append(if (ui.workoutDoneToday) ", ${workout.name} feito" else ", dia de ${workout.name}")
                    append(". Toque num raio para ver o nutriente.")
                }
            }
            DisplayText(title, fontSize = if (ray != null) 44.sp else 56.sp)
            Text(sub, style = StigType.body.copy(fontSize = 14.5.sp), color = StigColors.ink, modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.9f))
            if (ui.exampleData) {
                Text(
                    "Dados de exemplo, fictícios.",
                    style = StigType.label,
                    color = StigColors.ink,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
    Spacer(stage.fillMaxWidth().height(232.dp))
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            !ui.loaded -> Spacer(Modifier.height(120.dp))
            !ui.hasFoods -> {
                BigButton("Importar arquivo", onClick = onImport, enabled = !busy)
                BigButton("Usar dados de exemplo", onClick = onExample, style = BigButtonStyle.ALT, enabled = !busy)
            }
            !ui.hasMenuToday -> {
                BigButton(if (busy) "Gerando…" else "Gerar cardápio", onClick = onGenerate, enabled = !busy)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (workout != null) BigButton(workout.name, onClick = onGym, modifier = Modifier.weight(1f), style = BigButtonStyle.ALT)
                    BigButton("Dados", onClick = onData, modifier = Modifier.weight(1f), style = BigButtonStyle.ALT)
                }
            }
            else -> {
                val next = ui.nextMeal
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    day?.meals?.filter { !it.empty }?.forEach { m ->
                        val state = when {
                            m.eaten -> MomentState.DONE
                            m.meal == next -> MomentState.NOW
                            else -> MomentState.LATER
                        }
                        MomentChip(m.meal.label, state, { onMeal(m.meal) }, Modifier.weight(1f))
                    }
                    if (workout != null) {
                        val state = when {
                            ui.workoutDoneToday -> MomentState.DONE
                            next == null -> MomentState.NOW
                            else -> MomentState.LATER
                        }
                        MomentChip(workout.name, state, onGym, Modifier.weight(1f))
                    }
                }
                when {
                    next != null -> BigButton(
                        "Registrar ${next.label.lowercase()}",
                        onClick = { onMeal(next) },
                        badge = if (XpReason.DAY_LOGGED !in ui.xpToday) "XP no fim do dia" else null,
                    )
                    workout != null && !ui.workoutDoneToday -> BigButton("Treinar: ${workout.name}", onClick = onGym, badge = "+${XpReason.WORKOUT_DONE.points} XP")
                    else -> BigButton("Ver a semana", onClick = onWeek)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("Semana", onClick = onWeek, modifier = Modifier.weight(1f), style = BigButtonStyle.ALT)
                    BigButton("Dados", onClick = onData, modifier = Modifier.weight(1f), style = BigButtonStyle.ALT)
                }
            }
        }
    }
}
