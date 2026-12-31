package app.stigler.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.demo.DemoExercise
import app.stigler.core.xp.XpReason
import app.stigler.ui.GymUi
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.Chip
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.LinkButton
import app.stigler.ui.stig.Pill
import app.stigler.ui.stig.RirChips
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.stig.Stepper
import app.stigler.ui.demo.ExerciseDemo
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/** Treino: o Stig demonstra o exercício em loop ao lado das séries. */
@Composable
internal fun ColumnScope.GymScreen(
    stage: Modifier,
    gym: GymUi,
    demo: DemoExercise?,
    loadStep: Double,
    busy: Boolean,
    onBack: () -> Unit,
    onExercise: (Int) -> Unit,
    onToggleAlternative: () -> Unit,
    onLoad: (Double?) -> Unit,
    onReps: (Int) -> Unit,
    onRir: (Int) -> Unit,
    onSet: () -> Unit,
    onUndoSet: () -> Unit,
    onFinish: () -> Unit,
    onOpenDemo: () -> Unit,
) {
    val plan = gym.plan
    val done = gym.setsDone
    var caption by remember(demo) { mutableStateOf("") }
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column(Modifier.weight(1f)) {
            // Nome comprido ("Costas e bíceps A") encolhe para caber numa linha.
            val nameSize = when {
                gym.workout.name.length > 14 -> 23.sp
                gym.workout.name.length > 10 -> 27.sp
                else -> 34.sp
            }
            DisplayText(gym.workout.name, fontSize = nameSize, maxLines = 1)
            Text(
                if (gym.finished) "treino concluído" else "exercício ${gym.index + 1} de ${gym.workout.exercises.size}",
                style = StigType.body.copy(fontSize = 13.5.sp),
                color = StigColors.ink,
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        gym.workout.exercises.forEachIndexed { i, e ->
            val ok = gym.doneCount(e) >= e.sets
            Chip(if (ok) "${i + 1} ✓" else "${i + 1}", onClick = { onExercise(i) }, modifier = Modifier.weight(1f), selected = i == gym.index)
        }
    }
    Spacer(stage.fillMaxWidth().height(1.dp))
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DisplayText(gym.displayName, fontSize = 27.sp)
        Text(
            prescription(plan) + (demo?.let { " · ${it.muscle}" } ?: ""),
            style = StigType.body.copy(fontSize = 13.5.sp),
            color = StigColors.ink,
        )
        Row(Modifier.fillMaxWidth().height(216.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .weight(if (demo != null && demo.poses.isNotEmpty() && isWide(demo)) 1.35f else 1f)
                    .fillMaxHeight()
                    .testTag("demo")
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(enabled = demo != null, role = Role.Button, onClickLabel = "Abrir a demonstração em tela cheia", onClick = onOpenDemo),
            ) {
                if (demo != null) {
                    ExerciseDemo(
                        exercise = demo,
                        modifier = Modifier.fillMaxSize().padding(top = 36.dp),
                        floor = false,
                        margin = 4.dp,
                        maxScale = 4f,
                        onFrame = { text, _, _ -> if (text != caption) caption = text },
                    )
                    if (caption.isNotEmpty()) Pill(caption, Modifier.padding(start = 2.dp, top = 2.dp))
                } else {
                    Text(
                        "Sem demonstração para este exercício.",
                        style = StigType.body.copy(fontSize = 13.sp),
                        color = StigColors.ink,
                        modifier = Modifier.align(Alignment.Center).padding(12.dp),
                    )
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
                repeat(plan.sets) { i ->
                    val set = done.getOrNull(i)
                    val now = set == null && i == done.size
                    val text = when {
                        set != null -> (set.loadKg?.let { "${kg(it)} kg × " } ?: "× ") + set.reps + if (plan.timed) " s" else ""
                        now -> (gym.loadKg?.let { "${kg(it)} kg × " } ?: "× ") + gym.reps + if (plan.timed) " s" else ""
                        else -> ""
                    }
                    val bg = when {
                        set != null -> StigColors.ink
                        now -> StigColors.cream
                        else -> StigColors.veil
                    }
                    val fg = if (set != null) StigColors.cream else StigColors.ink
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .background(bg, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .semantics(mergeDescendants = true) {
                                contentDescription = "Série ${i + 1}" + when {
                                    set != null -> ", feita: $text"
                                    now -> ", agora: $text"
                                    else -> ", depois"
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(if (set != null) "Série ${i + 1} feita" else "Série ${i + 1}", style = StigType.label.copy(fontSize = 12.sp), color = fg)
                            if (text.isNotEmpty()) Text(text, style = StigType.chip.copy(fontSize = 15.sp), color = fg)
                        }
                    }
                }
            }
        }
        if (!gym.exerciseDone && !gym.finished) {
            val hint = suggestionText(plan, gym.suggestion, bodyweight = demo?.bodyweight == true)
            if (hint.isNotEmpty() && done.isEmpty()) Text(hint, style = StigType.body.copy(fontSize = 13.sp), color = StigColors.ink)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val load = gym.loadKg
                Stepper(
                    "Carga (kg)",
                    if (load == null) "0" else kg(load),
                    { onLoad(if (load == null || load - loadStep <= 0.0) null else load - loadStep) },
                    { onLoad((load ?: 0.0) + loadStep) },
                    Modifier.weight(1f),
                    valueColor = StigColors.ink,
                )
                val stepReps = if (plan.timed) 5 else 1
                Stepper(if (plan.timed) "Segundos" else "Repetições", "${gym.reps}", { onReps(gym.reps - stepReps) }, { onReps(gym.reps + stepReps) }, Modifier.weight(1f), valueColor = StigColors.ink)
            }
            if (gym.loadKg == null && demo?.bodyweight == true) Text("Carga 0 é só o peso do corpo.", style = StigType.body.copy(fontSize = 12.5.sp), color = StigColors.ink)
            Text(if (plan.timed) "Quantos segundos ainda aguentava?" else "Quantas repetições sobraram?", style = StigType.label, color = StigColors.ink)
            RirChips(selected = gym.rir, onSelect = onRir)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val alt = plan.alternative
            if (alt != null && !gym.finished) {
                LinkButton(if (gym.usingAlternative) "Usar o da ficha" else "Sem o equipamento? Trocar", onToggleAlternative)
            } else {
                Spacer(Modifier.height(1.dp))
            }
            if (done.isNotEmpty() && !gym.finished) LinkButton("Desfazer série", onUndoSet)
        }
        val altText = plan.alternative
        if (altText != null && !gym.usingAlternative && !gym.finished) {
            Text("Troca por: $altText", style = StigType.body.copy(fontSize = 12.5.sp), color = StigColors.ink)
        }
        Spacer(Modifier.height(4.dp))
    }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
        when {
            gym.finished -> BigButton("Voltar para o Stig", onClick = onBack, style = BigButtonStyle.ALT)
            gym.allDone -> BigButton("Concluir treino", onClick = onFinish, badge = "+${XpReason.WORKOUT_DONE.points} XP", enabled = !busy)
            gym.exerciseDone -> {
                val next = gym.workout.exercises.indices.firstOrNull { gym.doneCount(gym.workout.exercises[it]) < gym.workout.exercises[it].sets }
                BigButton("Próximo exercício", onClick = { if (next != null) onExercise(next) })
            }
            else -> BigButton("Série ${done.size + 1} feita", onClick = onSet, enabled = gym.reps > 0)
        }
    }
}

internal fun isWide(demo: DemoExercise): Boolean = app.stigler.core.demo.DemoRenderer.aspect(demo) > 1.1f
