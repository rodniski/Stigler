package app.stigler.ui.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.foods.FoodBase
import app.stigler.core.profile.MenuStyle
import app.stigler.core.model.Allergen
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import app.stigler.data.ProfileEntity
import app.stigler.ui.AppUi
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.LinkButton
import app.stigler.ui.stig.Note
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.stig.Stepper
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import java.time.LocalDate
import java.time.Period

/** Resumo das respostas, em uma frase por linha. Pergunta pulada aparece como "não informado". */
private fun profileLines(p: ProfileEntity?, today: LocalDate): List<String> {
    if (p == null) return listOf("Você ainda não respondeu as perguntas.")
    fun <E : Enum<E>> names(text: String, values: List<E>, label: (E) -> String) =
        text.split(',').mapNotNull { n -> values.firstOrNull { it.name == n.trim() } }.map(label)
    val age = p.birthDate?.let { runCatching { Period.between(LocalDate.parse(it), today).years }.getOrNull() }
    val body = listOfNotNull(
        p.weightKg?.let { "${kg(it)} kg" },
        p.heightCm?.let { "${it.toInt()} cm" },
        age?.let { "$it anos" },
    )
    val goal = when (p.goal) {
        "LOSE_FAT" -> "perder gordura"
        "GAIN_MUSCLE" -> "ganhar massa"
        "MAINTAIN" -> "manter"
        else -> null
    }
    val allergens = names(p.allergens, Allergen.entries) { it.label.lowercase() }
    val avoided = names(p.avoidedGroups, FoodGroup.entries) { it.label.lowercase() }
    return listOf(
        if (body.isEmpty()) "Peso, altura e idade: não informado." else body.joinToString(" · "),
        "Objetivo: ${goal ?: "não informado (conta como manter)"}.",
        "Treino: ${p.trainingDays?.let { if (it == 1) "1 dia por semana" else "$it dias por semana" } ?: "não informado (conta como 3 dias)"}.",
        "Alergias: ${if (allergens.isEmpty()) "nenhuma" else allergens.joinToString(", ")}.",
        "Não como: ${if (avoided.isEmpty()) "nada marcado" else avoided.joinToString(", ")}.",
        "Cardápio: ${(MenuStyle.entries.firstOrNull { it.name == p.menuStyle } ?: MenuStyle.BALANCED).label.lowercase()}.",
    )
}

/** Ajustes: perfil e metas, peso, preços, fonte dos dados e, em "Avançado", arquivos e solver. */
@Composable
internal fun ColumnScope.SettingsScreen(
    ui: AppUi,
    busy: Boolean,
    tolerance: Int,
    onProfile: () -> Unit,
    onMath: () -> Unit,
    onMeals: (Set<Meal>) -> Unit,
    onGenerate: () -> Unit,
    version: String,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onBackup: () -> Unit,
    onExample: () -> Unit,
    onTolerance: (Int) -> Unit,
    onWeight: (Double) -> Unit,
    onDeleteWeight: (String) -> Unit,
    onDiagnostics: () -> Unit,
    onPoses: () -> Unit,
) {
    var weight by rememberSaveable { mutableStateOf("") }
    var advanced by rememberSaveable { mutableStateOf(false) }
    // O aviso de gerar de novo fica até o cardápio ser refeito aqui ou a pessoa sair da tela.
    var mealsChanged by rememberSaveable { mutableStateOf(false) }
    var regenerating by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (busy && mealsChanged) regenerating = true
        if (!busy && regenerating) {
            regenerating = false
            mealsChanged = false
        }
    }
    val small = StigType.body.copy(fontSize = 13.sp)
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column {
            DisplayText("Ajustes")
            Text("tudo fica só neste aparelho", style = StigType.body.copy(fontSize = 13.5.sp), color = StigColors.ink)
        }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (ui.exampleData) Note("Você está usando dados de exemplo, fictícios. Responda as perguntas de novo para trocar pelos alimentos de verdade.")

        DisplayText("Você", fontSize = 24.sp)
        profileLines(ui.profile, ui.today).forEach { Text(it, style = StigType.body, color = StigColors.ink) }
        BigButton("Rever respostas", onClick = onProfile, enabled = !busy)
        BigButton("Ver a conta das metas", onClick = onMath, style = BigButtonStyle.CREAM)
        Text(
            "As metas são uma estimativa geral feita no aparelho. Não substituem nutricionista ou médico.",
            style = small,
            color = StigColors.ink,
        )

        DisplayText("Refeições", fontSize = 24.sp)
        Text("Marque as que você faz. $MEALS_MINIMUM", style = small, color = StigColors.ink)
        MealPicker(ui.meals) {
            mealsChanged = true
            onMeals(it)
        }
        if (mealsChanged && ui.hasFoods) {
            Note("As refeições mudaram. Monte o cardápio de novo para ele seguir a escolha.")
            BigButton(if (busy) "Montando…" else "Montar de novo", onClick = onGenerate, enabled = !busy)
            Text("Montar de novo mantém os dias que já têm refeição registrada e os alimentos travados.", style = small, color = StigColors.ink)
        }

        DisplayText("Peso", fontSize = 24.sp)
        Text("É só registro, para você acompanhar. Peso nunca vale XP.", style = small, color = StigColors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = weight,
                onValueChange = { v -> weight = v.filter { it.isDigit() || it == ',' || it == '.' }.take(6) },
                label = { Text("Hoje, em kg") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            BigButton(
                "Registrar",
                onClick = {
                    weight.replace(',', '.').toDoubleOrNull()?.let(onWeight)
                    weight = ""
                },
                modifier = Modifier.weight(1f),
                style = BigButtonStyle.ALT,
                enabled = weight.replace(',', '.').toDoubleOrNull() != null,
            )
        }
        ui.weights.take(5).forEach { w ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val date = runCatching { LocalDate.parse(w.date) }.getOrNull()
                Text(
                    (date?.let { "%02d/%02d".format(it.dayOfMonth, it.monthValue) } ?: w.date) + "  ·  ${kg(w.kg)} kg",
                    style = StigType.body,
                    color = StigColors.ink,
                    modifier = Modifier.weight(1f),
                )
                LinkButton("apagar", onClick = { onDeleteWeight(w.date) })
            }
        }

        DisplayText("Preços", fontSize = 24.sp)
        Text(
            if (ui.estimatedPrices > 0) {
                "${ui.estimatedPrices} alimentos estão com preço estimado. Serve só para dar uma noção: o custo do cardápio e das compras fica aproximado até você pôr os seus preços. Para mudar um preço, toque no alimento na tela Semana."
            } else {
                "Nenhum alimento está com preço estimado."
            },
            style = small,
            color = StigColors.ink,
        )

        DisplayText("Alimentos", fontSize = 24.sp)
        Text(FoodBase.sourceNote, style = small, color = StigColors.ink)

        LinkButton(if (advanced) "Fechar avançado" else "Avançado", onClick = { advanced = !advanced })
        if (advanced) {
            Text(
                "Importe em JSON seus próprios alimentos com preços e metas, uma ficha de treino ou um backup. O formato de cada arquivo está descrito na página do projeto.",
                style = small,
                color = StigColors.ink,
            )
            BigButton("Importar arquivo", onClick = onImport, style = BigButtonStyle.ALT, enabled = !busy)
            BigButton("Salvar backup", onClick = onBackup, style = BigButtonStyle.CREAM, enabled = !busy && ui.hasFoods)
            Text(
                "O backup leva suas respostas, alimentos, metas, ficha, cardápio, treinos, peso e XP. Ele fica onde você salvar; o app não envia nada. Restaurar um backup substitui o que está no app.",
                style = small,
                color = StigColors.ink,
            )
            Stepper("Folga de custo (%)", "$tolerance", { onTolerance(tolerance - 1) }, { onTolerance(tolerance + 1) }, valueColor = StigColors.ink)
            Text(
                "O cardápio pode custar até $tolerance% a mais que o mínimo possível. Com mais folga ele sai mais rápido; com zero, eu procuro o mínimo exato. As metas nunca são afrouxadas.",
                style = small,
                color = StigColors.ink,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LinkButton("Diagnóstico", onDiagnostics)
                LinkButton("Exercícios", onPoses)
            }
            if (!ui.hasFoods || ui.exampleData) {
                LinkButton("Carregar dados de exemplo (fictícios)", onClick = onExample)
            }
        }
        Text("Stigler $version · código aberto, licença MIT", style = small, color = StigColors.ink)
    }
}
